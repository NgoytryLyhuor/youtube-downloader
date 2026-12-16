package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanShareServerTest {

    @Test
    fun isSafeChildPath_blocksTraversal() {
        assertTrue(
            LanShareServer.isSafeChildPath(
                "/storage/emulated/0/Download/YouTubeDownloader",
                "/storage/emulated/0/Download/YouTubeDownloader/video.mp4"
            )
        )
        assertFalse(
            LanShareServer.isSafeChildPath(
                "/storage/emulated/0/Download/YouTubeDownloader",
                "/storage/emulated/0/Download/YouTubeDownloader2/secret.mp4"
            )
        )
        assertFalse(
            LanShareServer.isSafeChildPath(
                "/storage/emulated/0/Download/YouTubeDownloader",
                "/etc/passwd"
            )
        )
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
}
