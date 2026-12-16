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
    fun parseItems_handlesEmptyAndInvalidJson() {
        assertTrue(ScheduledDownloadWorker.parseItems(null).isEmpty())
        assertTrue(ScheduledDownloadWorker.parseItems("").isEmpty())
        assertTrue(ScheduledDownloadWorker.parseItems("not json").isEmpty())
    }
}
