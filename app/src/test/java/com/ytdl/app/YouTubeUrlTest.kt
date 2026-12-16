package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeUrlTest {

    @Test
    fun videoId_parsesWatchUrls() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeUrl.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123&index=4")
        )
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeUrl.videoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ")
        )
    }

    @Test
    fun videoId_parsesShortAndPathForms() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://youtu.be/dQw4w9WgXcQ?si=abc123"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrl.videoId("https://www.youtube.com/v/dQw4w9WgXcQ"))
    }

    @Test
    fun videoId_rejectsNonYouTubeUrls() {
        assertNull(YouTubeUrl.videoId("https://vimeo.com/12345"))
        assertNull(YouTubeUrl.videoId("https://www.youtube.com/playlist?list=PL123"))
        assertNull(YouTubeUrl.videoId("not a url"))
        assertNull(YouTubeUrl.videoId(null))
    }

    @Test
    fun extractFirst_findsUrlInsideSharedText() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ",
            YouTubeUrl.extractFirst("Check this out!\nhttps://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeUrl.extractFirst("Look: https://www.youtube.com/watch?v=dQw4w9WgXcQ.")
        )
    }

    @Test
    fun extractFirst_ignoresNonYouTubeAndEmptyText() {
        assertNull(YouTubeUrl.extractFirst("https://vimeo.com/12345"))
        assertNull(YouTubeUrl.extractFirst(""))
        assertNull(YouTubeUrl.extractFirst(null))
    }

    @Test
    fun platformLabel_identifiesYouTubeAndFacebook() {
        assertEquals("YouTube", YouTubeUrl.platformLabel("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("YouTube", YouTubeUrl.platformLabel("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("Facebook", YouTubeUrl.platformLabel("https://www.facebook.com/watch/?v=12345"))
        assertEquals("Facebook", YouTubeUrl.platformLabel("https://m.facebook.com/video.php?v=12345"))
        assertEquals("Facebook", YouTubeUrl.platformLabel("https://web.facebook.com/reel/12345"))
        assertEquals("Facebook", YouTubeUrl.platformLabel("https://fb.watch/abc123/"))
        assertEquals("TikTok", YouTubeUrl.platformLabel("https://www.tiktok.com/@demo/video/123456"))
        assertEquals("TikTok", YouTubeUrl.platformLabel("https://vm.tiktok.com/ZMabc123/"))
        assertEquals("Instagram", YouTubeUrl.platformLabel("https://www.instagram.com/reel/abc123/"))
        assertEquals("X", YouTubeUrl.platformLabel("https://x.com/demo/status/123456"))
        assertEquals("X", YouTubeUrl.platformLabel("https://twitter.com/demo/status/123456"))
        assertEquals("", YouTubeUrl.platformLabel("https://vimeo.com/12345"))
        assertEquals("", YouTubeUrl.platformLabel(null))
    }

    @Test
    fun parseBatch_separatesValidDuplicatesAndInvalidLines() {
        val raw = """
            https://youtu.be/dQw4w9WgXcQ
            https://fb.watch/abc123/

            https://youtu.be/dQw4w9WgXcQ
            https://vimeo.com/12345
            not a url
        """.trimIndent()
        val result = YouTubeUrl.parseBatch(raw)
        assertEquals(
            listOf("https://youtu.be/dQw4w9WgXcQ", "https://fb.watch/abc123/"),
            result.validUrls
        )
        assertEquals(1, result.duplicateCount)
        assertEquals(listOf("https://vimeo.com/12345", "not a url"), result.invalidLines)
    }
}
