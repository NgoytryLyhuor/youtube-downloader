package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistParserTest {

    @Test
    fun sanitizeFilename_replacesInvalidChars() {
        assertEquals("My_ Playlist _ Part_1_", PlaylistParser.sanitizeFilename("My: Playlist / Part*1?"))
        assertEquals("playlist", PlaylistParser.sanitizeFilename("   ..."))
    }

    @Test
    fun formatDuration_handlesMinutesAndHours() {
        assertEquals("--:--", PlaylistParser.formatDuration(null))
        assertEquals("02:05", PlaylistParser.formatDuration(125.0))
        assertEquals("1:01:01", PlaylistParser.formatDuration(3661.0))
    }

    @Test
    fun formatFileSize_formatsBytesKbMbGb() {
        assertEquals("512 B", PlaylistParser.formatFileSize(512))
        assertEquals("2.0 KB", PlaylistParser.formatFileSize(2048))
        assertEquals("1.5 MB", PlaylistParser.formatFileSize(1572864))
        assertEquals("1.50 GB", PlaylistParser.formatFileSize(1610612736L))
    }

    @Test
    fun formatForQuality_mapsAllOptions() {
        assertTrue(PlaylistParser.formatForQuality("720p").contains("height<=720"))
        assertTrue(PlaylistParser.formatForQuality("1080p").contains("height<=1080"))
        assertTrue(PlaylistParser.formatForQuality("2K (1440p)").contains("height<=1440"))
        assertFalse(PlaylistParser.formatForQuality("Best").contains("height<="))
    }

    @Test
    fun findNextVideoName_returnsNextSortedMp4() {
        val files = listOf("03 - Part 3.mp4", "notes.txt", "01 - Part 1.mp4", "02 - Part 2.mp4")
        assertEquals("02 - Part 2.mp4", PlaylistParser.findNextVideoName("01 - Part 1.mp4", files))
        assertEquals("03 - Part 3.mp4", PlaylistParser.findNextVideoName("02 - Part 2.mp4", files))
        assertEquals(null, PlaylistParser.findNextVideoName("03 - Part 3.mp4", files))
    }

    @Test
    fun parseInspectJson_parsesPlaylistEntries() {
        val json = """
            {
              "title": "Stranded Deep",
              "entries": [
                {"id": "abc123", "title": "Part 1", "duration": 1858},
                null,
                {"id": "def456", "title": "Part 2", "duration_string": "31:44"}
              ]
            }
        """.trimIndent()

        val result = PlaylistParser.parseInspectJson(json, "https://youtube.com/playlist?list=PL1")
        assertTrue(result.isPlaylist)
        assertEquals("Stranded Deep", result.title)
        assertEquals(2, result.items.size)
        assertEquals("https://www.youtube.com/watch?v=abc123", result.items[0].url)
        assertEquals("30:58", result.items[0].duration)
        assertEquals("31:44", result.items[1].duration)
    }

    @Test
    fun parseInspectJson_parsesSingleVideo() {
        val json = """
            {
              "title": "Single Video",
              "webpage_url": "https://www.youtube.com/watch?v=xyz",
              "duration": 90
            }
        """.trimIndent()

        val result = PlaylistParser.parseInspectJson(json, "https://youtu.be/xyz")
        assertFalse(result.isPlaylist)
        assertEquals(1, result.items.size)
        assertEquals("01:30", result.items[0].duration)
    }

    @Test
    fun parseInspectJson_handlesNullEntriesAndLeadingNoise() {
        val raw = """
            [TikTok] Extracting URL: https://vt.tiktok.com/ZMabc/
            {
              "title": "Public TikTok Clip",
              "webpage_url": "https://www.tiktok.com/@demo/video/12345",
              "duration": 22,
              "entries": null,
              "thumbnail": "https://p16-sign.tiktokcdn.com/thumb.jpg"
            }
            trailing info
        """.trimIndent()

        val result = PlaylistParser.parseInspectJson(raw, "https://vt.tiktok.com/ZMabc/")
        assertFalse(result.isPlaylist)
        assertEquals("Public TikTok Clip", result.title)
        assertEquals(1, result.items.size)
        assertEquals("00:22", result.items[0].duration)
        assertEquals("https://p16-sign.tiktokcdn.com/thumb.jpg", result.items[0].thumbnailUrl)
    }

    @Test
    fun parseInspectJson_parsesFacebookReel() {
        val json = """
            {
              "title": "Public FB Reel",
              "webpage_url": "https://www.facebook.com/reel/987654",
              "duration": 45
            }
        """.trimIndent()

        val result = PlaylistParser.parseInspectJson(json, "https://fb.watch/xyz/")
        assertFalse(result.isPlaylist)
        assertEquals("Public FB Reel", result.title)
        assertEquals("https://www.facebook.com/reel/987654", result.items[0].url)
        assertEquals("00:45", result.items[0].duration)
    }
}
