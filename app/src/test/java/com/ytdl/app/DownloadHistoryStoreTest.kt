package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadHistoryStoreTest {

    @Test
    fun roundTripJson_preservesAllFields() {
        val entries = listOf(
            HistoryEntry(
                url = "https://www.tiktok.com/@demo/video/1",
                title = "Demo TikTok",
                platform = "TikTok",
                targetPath = "/storage/emulated/0/Download/YouTubeDownloader/TikTok",
                thumbnailUrl = "https://example.com/thumb.jpg",
                quality = "1080p",
                completedAtMs = 1700000000000L
            ),
            HistoryEntry(
                url = "https://x.com/demo/status/2",
                title = "Demo X",
                platform = "X",
                targetPath = "/storage/emulated/0/Download/YouTubeDownloader/X",
                thumbnailUrl = null,
                quality = "720p",
                completedAtMs = 1700000001000L
            )
        )
        val json = DownloadHistoryStore.toJson(entries)
        val parsed = DownloadHistoryStore.fromJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Demo TikTok", parsed[0].title)
        assertEquals("TikTok", parsed[0].platform)
        assertEquals("https://example.com/thumb.jpg", parsed[0].thumbnailUrl)
        assertNull(parsed[1].thumbnailUrl)
    }

    @Test
    fun fromJson_handlesEmptyAndCorruptInput() {
        assertTrue(DownloadHistoryStore.fromJson(null).isEmpty())
        assertTrue(DownloadHistoryStore.fromJson("").isEmpty())
        assertTrue(DownloadHistoryStore.fromJson("{broken json").isEmpty())
    }

    @Test
    fun addEntry_deduplicatesAndCapsSize() {
        val e1 = HistoryEntry("https://youtu.be/aaa", "A", "YouTube", "/dir", quality = "720p")
        val e2 = HistoryEntry("https://youtu.be/bbb", "B", "YouTube", "/dir", quality = "1080p")
        val e1Updated = e1.copy(title = "A updated", quality = "1080p")

        val list = DownloadHistoryStore.addEntry(listOf(e1, e2), e1Updated, maxEntries = 2)
        assertEquals(2, list.size)
        assertEquals("A updated", list[0].title)
        assertEquals("B", list[1].title)

        val e3 = HistoryEntry("https://youtu.be/ccc", "C", "YouTube", "/dir")
        val capped = DownloadHistoryStore.addEntry(list, e3, maxEntries = 2)
        assertEquals(2, capped.size)
        assertEquals("C", capped[0].title)
    }
}
