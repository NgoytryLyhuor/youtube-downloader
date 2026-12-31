package com.ytdl.app

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Lightweight zero-dependency LAN HTTP server so users can browse, stream, and download
 * saved MP4 files from any PC/phone browser on the same Wi-Fi network.
 */
class LanShareServer(
    private val rootDir: File,
    val port: Int = DEFAULT_PORT,
    private val sessionTtlMs: Long = DEFAULT_SESSION_TTL_MS,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_SESSION_TTL_MS: Long = 60L * 60L * 1000L
        const val TOKEN_QUERY_PARAM = "t"
        private const val CHUNK_SIZE = 64 * 1024
        private const val TOKEN_BYTES = 32

        fun findLocalIpAddress(): String? = runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress
                        if (!ip.isNullOrBlank()) return@runCatching ip
                    }
                }
            }
            null
        }.getOrNull()

        /** Prevents path-traversal attacks by requiring target to live strictly under root. */
        fun isSafeChildPath(rootCanonicalPath: String, targetCanonicalPath: String): Boolean {
            val rootPrefix = if (rootCanonicalPath.endsWith(File.separator)) {
                rootCanonicalPath
            } else {
                rootCanonicalPath + File.separator
            }
            return targetCanonicalPath.startsWith(rootPrefix)
        }

        /** Parses an HTTP Range header like `bytes=0-1023` or `bytes=1024-`. */
        fun parseRangeHeader(rangeHeader: String?, fileLength: Long): LongRange? {
            if (rangeHeader.isNullOrBlank() || fileLength <= 0L) return null
            val trimmed = rangeHeader.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            val spec = trimmed.substring(6).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val startStr = spec.substring(0, dash).trim()
            val endStr = spec.substring(dash + 1).trim()
            val start = if (startStr.isEmpty()) 0L else startStr.toLongOrNull() ?: return null
            val end = if (endStr.isEmpty()) fileLength - 1L else endStr.toLongOrNull() ?: return null
            if (start < 0L || start >= fileLength || end < start) return null
            return start..end.coerceAtMost(fileLength - 1L)
        }

        fun escapeHtml(text: String): String = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

        fun generateToken(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(TOKEN_BYTES)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun constantTimeEquals(expected: String, actual: String): Boolean {
            val expectedBytes = expected.toByteArray(Charsets.UTF_8)
            val actualBytes = actual.toByteArray(Charsets.UTF_8)
            return MessageDigest.isEqual(expectedBytes, actualBytes)
        }

        fun extractTokenFromQuery(rawQuery: String?): String? {
            if (rawQuery.isNullOrBlank()) return null
            for (part in rawQuery.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val rawKey = if (eq >= 0) part.substring(0, eq) else part
                val rawValue = if (eq >= 0) part.substring(eq + 1) else ""
                val key = runCatching { URLDecoder.decode(rawKey, "UTF-8") }.getOrNull() ?: continue
                if (key != TOKEN_QUERY_PARAM) continue
                val value = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrNull() ?: return null
                return value.takeIf { it.isNotBlank() }
            }
            return null
        }

        fun extractTokenFromHeaders(headers: Map<String, String>, rawQuery: String?): String? {
            extractTokenFromQuery(rawQuery)?.let { return it }
            val auth = headers["authorization"] ?: return null
            val prefix = "Bearer "
            if (!auth.startsWith(prefix, ignoreCase = true)) return null
            return auth.substring(prefix.length).trim().takeIf { it.isNotEmpty() }
        }

        fun buildAuthenticatedPath(path: String, token: String): String {
            val encoded = URLEncoder.encode(token, "UTF-8")
            return if (path.contains('?')) "$path&$TOKEN_QUERY_PARAM=$encoded" else "$path?$TOKEN_QUERY_PARAM=$encoded"
        }

        fun buildHtmlListing(rootDir: File, files: List<File>, token: String): String {
            val rootPrefix = rootDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
            val rows = if (files.isEmpty()) {
                "<p style=\"color:#9aa3b8\">No MP4 videos found yet.</p>"
            } else {
                files.joinToString("\n") { file ->
                    val rel = file.canonicalPath.removePrefix(rootPrefix).replace(File.separatorChar, '/')
                    val encoded = rel.split('/').joinToString("/") {
                        URLEncoder.encode(it, "UTF-8").replace("+", "%20")
                    }
                    val streamHref = escapeHtml(buildAuthenticatedPath("/stream/$encoded", token))
                    val downloadHref = escapeHtml(buildAuthenticatedPath("/download/$encoded", token))
                    val size = PlaylistParser.formatFileSize(file.length())
                    """
                    <div class="card">
                      <div class="meta">
                        <div class="name">${escapeHtml(file.name)}</div>
                        <div class="sub">${escapeHtml(rel)} · $size</div>
                      </div>
                      <div class="actions">
                        <a class="btn" href="$streamHref" target="_blank">Play</a>
                        <a class="btn primary" href="$downloadHref">Download</a>
                      </div>
                    </div>
                    """.trimIndent()
                }
            }
            return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8"/>
                  <meta name="viewport" content="width=device-width,initial-scale=1"/>
                  <title>FlowSave LAN Share</title>
                  <style>
                    body{font-family:system-ui,sans-serif;background:#0f1221;color:#f4f6fb;margin:0;padding:20px;max-width:860px;margin-inline:auto}
                    h1{font-size:22px;margin:0 0 6px}
                    .hint{color:#9aa3b8;font-size:13px;margin:0 0 18px}
                    .card{background:#181c33;border:1px solid #2b3152;border-radius:14px;padding:12px 14px;margin-bottom:10px;display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
                    .name{font-weight:600;font-size:14px;word-break:break-word}
                    .sub{color:#9aa3b8;font-size:12px;margin-top:3px;word-break:break-all}
                    .actions{display:flex;gap:8px}
                    .btn{padding:8px 14px;border-radius:999px;background:#252a48;color:#fff;text-decoration:none;font-size:13px}
                    .btn.primary{background:#6d5ef6}
                  </style>
                </head>
                <body>
                  <h1>FlowSave LAN Share</h1>
                  <p class="hint">${files.size} MP4 video(s) available on this Wi-Fi network.</p>
                  $rows
                </body>
                </html>
            """.trimIndent()
        }
    }

    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile var isRunning: Boolean = false
        private set
    @Volatile private var sessionToken: String? = null
    @Volatile private var sessionExpiresAtMillis: Long = 0L

    fun start(): Boolean {
        if (isRunning) return true
        return runCatching {
            val socket = ServerSocket(port)
            serverSocket = socket
            sessionToken = generateToken()
            sessionExpiresAtMillis = nowProvider() + sessionTtlMs
            isRunning = true
            pool.execute {
                while (isRunning && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    pool.execute { handleClient(client) }
                }
            }
            true
        }.getOrElse {
            isRunning = false
            sessionToken = null
            sessionExpiresAtMillis = 0L
            false
        }
    }

    fun stop() {
        isRunning = false
        sessionToken = null
        sessionExpiresAtMillis = 0L
        runCatching { serverSocket?.close() }
        serverSocket = null
        pool.shutdownNow()
    }

    fun sessionExpiresAt(): Long = sessionExpiresAtMillis

    fun buildShareUrl(ip: String): String? {
        val token = sessionToken ?: return null
        return buildAuthenticatedPath("http://$ip:$port/", token)
    }

    fun isAuthorized(providedToken: String?): Boolean {
        val expected = sessionToken ?: return false
        if (providedToken.isNullOrBlank()) return false
        if (nowProvider() > sessionExpiresAtMillis) return false
        return constantTimeEquals(expected, providedToken)
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val out = s.getOutputStream()
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                sendSimple(out, 400, "Bad Request", "Bad request")
                return
            }
            val method = parts[0]
            if (method != "GET" && method != "HEAD") {
                sendSimple(out, 405, "Method Not Allowed", "Method not allowed")
                return
            }

            val headers = linkedMapOf<String, String>()
            var rangeHeader: String? = null
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[name] = value
                    if (name == "range") rangeHeader = value
                }
            }

            val rawTarget = parts[1]
            val rawPath = rawTarget.substringBefore('?')
            val rawQuery = rawTarget.substringAfter('?', "")
            val token = extractTokenFromHeaders(headers, rawQuery)
            if (!isAuthorized(token)) {
                sendSimple(out, 401, "Unauthorized", "Unauthorized")
                return
            }

            val activeToken = sessionToken ?: run {
                sendSimple(out, 401, "Unauthorized", "Unauthorized")
                return
            }

            when {
                rawPath == "/" || rawPath.isEmpty() -> {
                    val files = listMp4Files()
                    val html = buildHtmlListing(rootDir, files, activeToken).toByteArray(Charsets.UTF_8)
                    val header = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: text/html; charset=utf-8\r\n")
                        append("Content-Length: ${html.size}\r\n")
                        append("Cache-Control: no-store\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    if (method == "GET") out.write(html)
                    out.flush()
                }
                rawPath.startsWith("/download/") -> {
                    val rel = rawPath.removePrefix("/download/")
                    serveFile(out, rel, asAttachment = true, rangeHeader = rangeHeader, headOnly = method == "HEAD")
                }
                rawPath.startsWith("/stream/") -> {
                    val rel = rawPath.removePrefix("/stream/")
                    serveFile(out, rel, asAttachment = false, rangeHeader = rangeHeader, headOnly = method == "HEAD")
                }
                else -> sendSimple(out, 404, "Not Found", "Not found")
            }
        }
    }

    private fun listMp4Files(): List<File> {
        if (!rootDir.isDirectory) return emptyList()
        return rootDir.walkTopDown()
            .maxDepth(4)
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.equals("mp4", true) }
            .sortedByDescending { it.lastModified() }
            .toList()
    }

    private fun serveFile(
        out: OutputStream,
        encodedRel: String,
        asAttachment: Boolean,
        rangeHeader: String?,
        headOnly: Boolean = false
    ) {
        val decoded = runCatching { URLDecoder.decode(encodedRel, "UTF-8") }.getOrNull()
        if (decoded.isNullOrBlank()) {
            sendSimple(out, 400, "Bad Request", "Invalid path")
            return
        }
        val rootCanonical = rootDir.canonicalPath
        val target = File(rootDir, decoded)
        val targetCanonical = runCatching { target.canonicalPath }.getOrNull()
        if (targetCanonical == null || !isSafeChildPath(rootCanonical, targetCanonical) || !target.isFile) {
            sendSimple(out, 404, "Not Found", "File not found")
            return
        }

        val length = target.length()
        val range = parseRangeHeader(rangeHeader, length)
        val start = range?.first ?: 0L
        val end = range?.last ?: (length - 1L).coerceAtLeast(0L)
        val contentLength = if (length == 0L) 0L else (end - start + 1L)
        val status = if (range != null) "206 Partial Content" else "200 OK"
        val safeName = target.name.replace("\"", "_")

        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: video/mp4\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Cache-Control: no-store\r\n")
            if (asAttachment) {
                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
            }
            if (range != null) {
                append("Content-Range: bytes $start-$end/$length\r\n")
            }
            append("Content-Length: $contentLength\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))

        if (!headOnly && contentLength > 0L) {
            RandomAccessFile(target, "r").use { raf ->
                raf.seek(start)
                val buffer = ByteArray(CHUNK_SIZE)
                var remaining = contentLength
                while (remaining > 0L) {
                    val toRead = remaining.coerceAtMost(buffer.size.toLong()).toInt()
                    val read = raf.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
            }
        }
        out.flush()
    }

    private fun sendSimple(out: OutputStream, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            if (code == 401) append("WWW-Authenticate: Bearer realm=\"FlowSave\"\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }
}
