package com.ytdl.app

/**
 * Pure formatting and parsing helpers for Queue speed, ETA, and summary text.
 */
object QueueFormatters {

    private val ARIA2_SPEED_REGEX = Regex(
        """\bDL:\s*([0-9]+(?:\.[0-9]+)?\s*(?:B|KiB|MiB|GiB|KB|MB|GB)(?:/s)?)""",
        RegexOption.IGNORE_CASE
    )
    private val YTDLP_SPEED_REGEX = Regex(
        """(?i)(?:\bat\b|\bspeed[:\s])\s*([0-9]+(?:\.[0-9]+)?\s*(?:B|KiB|MiB|GiB|KB|MB|GB)/s)"""
    )
    private val GENERIC_RATE_REGEX = Regex(
        """([0-9]+(?:\.[0-9]+)?\s*(?:KiB|MiB|GiB|KB|MB|GB)/s)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Extracts a normalized transfer speed string from yt-dlp native or aria2c output lines.
     * Examples:
     * - "[download]  12.3% of 50.00MiB at 2.45MiB/s ETA 00:18" -> "2.45MiB/s"
     * - "[#2089b0 12MiB/50MiB(24%) CN:8 DL:3.4MiB ETA:11s]" -> "3.4MiB/s"
     * - "speed: 450.2 KB/s" -> "450.2 KB/s"
     */
    fun parseSpeed(line: String?): String {
        if (line.isNullOrBlank()) return ""
        ARIA2_SPEED_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            return if (raw.endsWith("/s", ignoreCase = true)) raw else "$raw/s"
        }
        YTDLP_SPEED_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()?.let { return it }
        GENERIC_RATE_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()?.let { return it }
        return ""
    }

    /**
     * Formats an ETA in seconds into a concise human-readable label.
     * Returns empty string when unknown or non-positive.
     */
    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return ""
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hours > 0L -> "${hours}h ${minutes.toString().padStart(2, '0')}m"
            minutes > 0L -> "${minutes}m ${secs.toString().padStart(2, '0')}s"
            else -> "${secs}s"
        }
    }

    /**
     * Builds a concise queue summary from persisted item states.
     * Does not count finished items as active.
     */
    fun buildQueueSummary(states: Collection<ItemState>): String {
        if (states.isEmpty()) return ""
        val downloadingCount = states.count {
            it.status == ItemStatus.DOWNLOADING || it.status == ItemStatus.RETRYING
        }
        val pausedCount = states.count { it.status == ItemStatus.PAUSED }
        val waitingCount = states.count { it.status == ItemStatus.QUEUED }
        val failedCount = states.count { it.status == ItemStatus.FAILED }
        val finishedCount = states.count {
            it.status == ItemStatus.DONE || it.status == ItemStatus.SKIPPED
        }
        val activeCount = downloadingCount + pausedCount + waitingCount

        val parts = buildList {
            if (downloadingCount > 0) add("$downloadingCount downloading")
            if (pausedCount > 0) add("$pausedCount paused")
            if (waitingCount > 0) add("$waitingCount waiting")
            if (failedCount > 0) add("$failedCount failed")
            if (finishedCount > 0 && activeCount == 0 && failedCount == 0) {
                add("$finishedCount finished")
            }
        }
        return parts.joinToString(" · ")
    }
}
