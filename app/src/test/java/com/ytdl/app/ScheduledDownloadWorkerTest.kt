package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledDownloadWorkerTest {

    @Test
    fun serializeAndParseItems_roundTripsCleanly() {
        val items = listOf(
            DownloadTaskItem(1, "First video", "https://youtu.be/abc", "https://img/1.jpg"),
            DownloadTaskItem(2, "Second reel", "https://www.instagram.com/reel/xyz/", null)
        )
        val json = ScheduledDownloadWorker.serializeItems(items)
        val parsed = ScheduledDownloadWorker.parseItems(json)
        assertEquals(2, parsed.size)
        assertEquals(1, parsed[0].index)
        assertEquals("First video", parsed[0].title)
        assertEquals("https://img/1.jpg", parsed[0].thumbnailUrl)
        assertNull(parsed[1].thumbnailUrl)
    }

    @Test
    fun serializeAndParseItems_preservesSavedSourceMetadata() {
        val items = listOf(
            DownloadTaskItem(
                index = 3,
                title = "Saved playlist video",
                url = "https://www.youtube.com/watch?v=abc123def45",
                savedSourceUrl = "https://www.youtube.com/playlist?list=PL1",
                isPlaylist = true
            )
        )
        val parsed = ScheduledDownloadWorker.parseItems(ScheduledDownloadWorker.serializeItems(items))
        assertEquals(1, parsed.size)
        assertEquals("https://www.youtube.com/playlist?list=PL1", parsed[0].savedSourceUrl)
        assertTrue(parsed[0].isPlaylist)
    }

    @Test
    fun parseItems_handlesEmptyAndInvalidJson() {
        assertTrue(ScheduledDownloadWorker.parseItems(null).isEmpty())
        assertTrue(ScheduledDownloadWorker.parseItems("").isEmpty())
        assertTrue(ScheduledDownloadWorker.parseItems("not json").isEmpty())
    }
}
