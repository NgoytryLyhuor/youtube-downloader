package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

class LanShareServerTest {

    @Test
    fun isSafeChildPath_blocksTraversal() {
        val root = File("/storage/emulated/0/Download/YouTubeDownloader").path
        val child = File(root, "video.mp4").path
        val sibling = File("/storage/emulated/0/Download/YouTubeDownloader2/secret.mp4").path
        val outside = File("/etc/passwd").path
        assertTrue(LanShareServer.isSafeChildPath(root, child))
        assertFalse(LanShareServer.isSafeChildPath(root, sibling))
        assertFalse(LanShareServer.isSafeChildPath(root, outside))
    }

    @Test
    fun parseRangeHeader_handlesValidAndInvalidRanges() {
        assertEquals(0L..1023L, LanShareServer.parseRangeHeader("bytes=0-1023", 4096L))
        assertEquals(1024L..4095L, LanShareServer.parseRangeHeader("bytes=1024-", 4096L))
        assertEquals(0L..4095L, LanShareServer.parseRangeHeader("bytes=0-99999", 4096L))
        assertNull(LanShareServer.parseRangeHeader("bytes=5000-6000", 4096L))
        assertNull(LanShareServer.parseRangeHeader("invalid", 4096L))
        assertNull(LanShareServer.parseRangeHeader(null, 4096L))
    }

    @Test
    fun escapeHtml_escapesSpecialCharacters() {
        assertEquals("&lt;script&gt;&amp;&quot;&#39;", LanShareServer.escapeHtml("<script>&\"'"))
    }

    @Test
    fun generateToken_isRandomAndNonTrivial() {
        val t1 = LanShareServer.generateToken()
        val t2 = LanShareServer.generateToken()
        assertTrue(t1.length >= 32)
        assertTrue(t2.length >= 32)
        assertNotEquals(t1, t2)
        assertTrue(t1.matches(Regex("[0-9a-f]+")))
    }

    @Test
    fun constantTimeEquals_matchesExactValueOnly() {
        val token = "abc123DEF"
        assertTrue(LanShareServer.constantTimeEquals(token, token))
        assertFalse(LanShareServer.constantTimeEquals(token, "abc123DEf"))
        assertFalse(LanShareServer.constantTimeEquals(token, "abc123DEFx"))
        assertFalse(LanShareServer.constantTimeEquals(token, ""))
    }

    @Test
    fun extractTokenFromQuery_readsTokenAndDecodes() {
        assertEquals("tok en", LanShareServer.extractTokenFromQuery("t=tok%20en&x=1"))
        assertEquals("abc", LanShareServer.extractTokenFromQuery("foo=1&t=abc"))
        assertNull(LanShareServer.extractTokenFromQuery("foo=1"))
        assertNull(LanShareServer.extractTokenFromQuery(""))
    }

    @Test
    fun buildAuthenticatedPath_appendsToken() {
        val path = LanShareServer.buildAuthenticatedPath("/stream/a.mp4", "a b")
        assertTrue(path.startsWith("/stream/a.mp4?t="))
        assertTrue(path.contains("a+b") || path.contains("a%20b"))
    }

    @Test
    fun server_requiresValidToken_andRevokesOnStop() {
        val root = tempDirWithVideo()
        val port = freePort()
        var now = 1_000_000L
        val server = LanShareServer(rootDir = root, port = port, sessionTtlMs = 60_000L, nowProvider = { now })
        assertTrue(server.start())
        try {
            val token = tokenFromServer(server)
            assertTrue(server.isAuthorized(token))
            assertFalse(server.isAuthorized(null))
            assertFalse(server.isAuthorized(""))
            assertFalse(server.isAuthorized("wrong-$token"))

            assertEquals(401, httpStatus("http://127.0.0.1:$port/"))
            assertEquals(401, httpStatus("http://127.0.0.1:$port/?t=wrong"))
            assertEquals(200, httpStatus("http://127.0.0.1:$port/?t=$token"))

            server.stop()
            assertFalse(server.isRunning)
            assertFalse(server.isAuthorized(token))
            assertNull(server.buildShareUrl("127.0.0.1"))
        } finally {
            server.stop()
            root.deleteRecursively()
        }
    }

    @Test
    fun server_rejectsExpiredToken() {
        val root = tempDirWithVideo()
        val port = freePort()
        var now = 10_000L
        val server = LanShareServer(rootDir = root, port = port, sessionTtlMs = 1_000L, nowProvider = { now })
        assertTrue(server.start())
        try {
            val token = tokenFromServer(server)
            assertEquals(200, httpStatus("http://127.0.0.1:$port/?t=$token"))
            now += 2_000L
            assertFalse(server.isAuthorized(token))
            assertEquals(401, httpStatus("http://127.0.0.1:$port/?t=$token"))
        } finally {
            server.stop()
            root.deleteRecursively()
        }
    }

    @Test
    fun restart_generatesDifferentToken() {
        val root = tempDirWithVideo()
        val port = freePort()
        val server = LanShareServer(rootDir = root, port = port, sessionTtlMs = 60_000L)
        assertTrue(server.start())
        val token1 = tokenFromServer(server)
        server.stop()
        // wait briefly for socket release
        Thread.sleep(100)
        val server2 = LanShareServer(rootDir = root, port = port, sessionTtlMs = 60_000L)
        assertTrue(server2.start())
        try {
            val token2 = tokenFromServer(server2)
            assertNotEquals(token1, token2)
            assertEquals(401, httpStatus("http://127.0.0.1:$port/?t=$token1"))
            assertEquals(200, httpStatus("http://127.0.0.1:$port/?t=$token2"))
        } finally {
            server2.stop()
            root.deleteRecursively()
        }
    }

    @Test
    fun server_protectsListingDownloadAndStreaming_andSupportsRange() {
        val root = tempDirWithVideo(bytes = 4096)
        val port = freePort()
        val server = LanShareServer(rootDir = root, port = port, sessionTtlMs = 60_000L)
        assertTrue(server.start())
        try {
            val token = tokenFromServer(server)
            val encoded = "video.mp4"

            // Unauthorized
            assertEquals(401, httpStatus("http://127.0.0.1:$port/"))
            assertEquals(401, httpStatus("http://127.0.0.1:$port/download/$encoded"))
            assertEquals(401, httpStatus("http://127.0.0.1:$port/stream/$encoded"))

            // Authorized listing contains authenticated links
            val listing = httpText("http://127.0.0.1:$port/?t=$token")
            assertTrue(listing.first.contains("FlowSave LAN Share"))
            assertTrue(listing.first.contains("t="))

            // Download
            val download = httpBytes("http://127.0.0.1:$port/download/$encoded?t=$token")
            assertEquals(200, download.status)
            assertEquals(4096, download.body.size)
            assertTrue(download.headers["Content-Disposition"]?.contains("attachment") == true)

            // Stream full
            val stream = httpBytes("http://127.0.0.1:$port/stream/$encoded?t=$token")
            assertEquals(200, stream.status)
            assertEquals(4096, stream.body.size)

            // Range stream
            val range = httpBytes("http://127.0.0.1:$port/stream/$encoded?t=$token", rangeHeader = "bytes=0-99")
            assertEquals(206, range.status)
            assertEquals(100, range.body.size)
            assertTrue(range.headers["Content-Range"]?.startsWith("bytes 0-99/4096") == true)
        } finally {
            server.stop()
            root.deleteRecursively()
        }
    }

    @Test
    fun server_blocksPathTraversal_evenWithEncodedPath() {
        val root = tempDirWithVideo()
        val outside = File(root.parentFile, "secret.mp4")
        outside.writeBytes(ByteArray(16) { 7 })
        val port = freePort()
        val server = LanShareServer(rootDir = root, port = port, sessionTtlMs = 60_000L)
        assertTrue(server.start())
        try {
            val token = tokenFromServer(server)
            assertEquals(404, httpStatus("http://127.0.0.1:$port/download/%2e%2e/secret.mp4?t=$token"))
            assertEquals(404, httpStatus("http://127.0.0.1:$port/stream/%2e%2e%2fsecret.mp4?t=$token"))
        } finally {
            server.stop()
            outside.delete()
            root.deleteRecursively()
        }
    }

    private data class HttpResult(val status: Int, val body: ByteArray, val headers: Map<String, String>)

    private fun tempDirWithVideo(bytes: Int = 128): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "flowsave-lan-test-${System.nanoTime()}")
        dir.mkdirs()
        val video = File(dir, "video.mp4")
        video.writeBytes(ByteArray(bytes) { (it % 251).toByte() })
        return dir
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun tokenFromServer(server: LanShareServer): String {
        val url = server.buildShareUrl("127.0.0.1") ?: error("missing share url")
        val query = URL(url).query
        return LanShareServer.extractTokenFromQuery(query) ?: error("missing token in $url")
    }

    private fun httpStatus(url: String): Int = httpBytes(url).status

    private fun httpText(url: String): Pair<String, Int> {
        val res = httpBytes(url)
        return res.body.toString(Charsets.UTF_8) to res.status
    }

    private fun httpBytes(url: String, rangeHeader: String? = null): HttpResult {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3000
            readTimeout = 3000
            if (rangeHeader != null) setRequestProperty("Range", rangeHeader)
        }
        return try {
            val status = conn.responseCode
            val stream = (if (status >= 400) conn.errorStream else conn.inputStream) ?: BufferedInputStream(null)
            val body = stream.use { it.readBytes() }
            val headers = conn.headerFields.mapNotNull { (k, v) ->
                if (k == null) null else k to (v?.firstOrNull().orEmpty())
            }.toMap()
            HttpResult(status, body, headers)
        } finally {
            conn.disconnect()
        }
    }
}
