package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueFormattersTest {

    @Test
    fun parseSpeed_handlesYtDlpNativeFormat() {
        val line = "[download]  12.3% of 50.00MiB at 2.45MiB/s ETA 00:18"
        assertEquals("2.45MiB/s", QueueFormatters.parseSpeed(line))
    }

    @Test
    fun parseSpeed_handlesAria2cFormatWithoutPerSecondSuffix() {
        val line = "[#2089b0 12MiB/50MiB(24%) CN:8 DL:3.4MiB ETA:11s]"
        assertEquals("3.4MiB/s", QueueFormatters.parseSpeed(line))
    }

    @Test
    fun parseSpeed_handlesAria2cFormatWithPerSecondSuffix() {
        val line = "[#2089b0 12MiB/50MiB(24%) CN:8 DL:950KiB/s ETA:11s]"
        assertEquals("950KiB/s", QueueFormatters.parseSpeed(line))
    }

    @Test
    fun parseSpeed_handlesGenericRateAndBlankLines() {
        assertEquals("450.2 KB/s", QueueFormatters.parseSpeed("speed: 450.2 KB/s"))
        assertEquals("1.1 MB/s", QueueFormatters.parseSpeed("Downloading 1.1 MB/s"))
        assertEquals("", QueueFormatters.parseSpeed("[download] Destination: video.mp4"))
        assertEquals("", QueueFormatters.parseSpeed(""))
        assertEquals("", QueueFormatters.parseSpeed(null))
    }

    @Test
    fun formatEta_formatsSecondsMinutesAndHours() {
        assertEquals("", QueueFormatters.formatEta(0L))
        assertEquals("", QueueFormatters.formatEta(-5L))
        assertEquals("45s", QueueFormatters.formatEta(45L))
        assertEquals("2m 10s", QueueFormatters.formatEta(130L))
        assertEquals("1h 04m", QueueFormatters.formatEta(3840L))
    }

    @Test
    fun buildQueueSummary_countsActiveAndFailedWithoutFinishedNoise() {
        val states = listOf(
            ItemState(ItemStatus.DOWNLOADING),
            ItemState(ItemStatus.RETRYING),
            ItemState(ItemStatus.PAUSED),
            ItemState(ItemStatus.QUEUED),
            ItemState(ItemStatus.FAILED),
            ItemState(ItemStatus.DONE),
            ItemState(ItemStatus.SKIPPED)
        )
        assertEquals(
            "2 downloading · 1 paused · 1 waiting · 1 failed",
            QueueFormatters.buildQueueSummary(states)
        )
    }

    @Test
    fun buildQueueSummary_showsFinishedWhenNothingActiveOrFailed() {
        val states = listOf(
            ItemState(ItemStatus.DONE),
            ItemState(ItemStatus.SKIPPED)
        )
        assertEquals("2 finished", QueueFormatters.buildQueueSummary(states))
        assertEquals("", QueueFormatters.buildQueueSummary(emptyList()))
    }
}
