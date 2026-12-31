package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DownloadDashboardHelperTest {

    @Test
    fun computeCounts_talliesAllStatusesAccurately() {
        val states = listOf(
            ItemState(title = "t1", status = ItemStatus.DOWNLOADING),
            ItemState(title = "t2", status = ItemStatus.DOWNLOADING),
            ItemState(title = "t3", status = ItemStatus.QUEUED),
            ItemState(title = "t4", status = ItemStatus.PAUSED),
            ItemState(title = "t5", status = ItemStatus.DONE),
            ItemState(title = "t6", status = ItemStatus.FAILED),
            ItemState(title = "t7", status = ItemStatus.SKIPPED)
        )
        val counts = DownloadDashboardHelper.computeCounts(states)
        assertEquals(2, counts.downloading)
        assertEquals(1, counts.waiting)
        assertEquals(1, counts.paused)
        assertEquals(1, counts.completed)
        assertEquals(2, counts.failed)
    }

    @Test
    fun filterRecentDownloads_skipsMissingFilesAndDeduplicates() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "dash_recent_test_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val existing = File(tempDir, "video1.mp4").apply { writeBytes(ByteArray(128)) }
            val missing = File(tempDir, "missing.mp4")

            val history = listOf(
                HistoryEntry(url = "u1", title = "video1", platform = "YouTube", targetPath = existing.absolutePath),
                HistoryEntry(url = "u1_dup", title = "video1", platform = "YouTube", targetPath = existing.absolutePath),
                HistoryEntry(url = "u2", title = "missing", platform = "TikTok", targetPath = missing.absolutePath)
            )
            val recent = DownloadDashboardHelper.filterRecentDownloads(history, maxItems = 5)
            assertEquals(1, recent.size)
            assertEquals(existing.absolutePath, recent[0].file.absolutePath)
            assertEquals(128L, recent[0].sizeBytes)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
