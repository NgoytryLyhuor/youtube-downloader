package com.ytdl.app

import java.io.File

enum class QueueStatusFilter {
    ALL,
    DOWNLOADING,
    WAITING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
    SKIPPED
}

data class DashboardCounts(
    val downloading: Int = 0,
    val waiting: Int = 0,
    val paused: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0,
    val cancelled: Int = 0,
    val skipped: Int = 0
)

data class RecentDownloadItem(
    val entry: HistoryEntry,
    val file: File,
    val sizeBytes: Long
)

object DownloadDashboardHelper {

    fun computeCounts(states: Collection<ItemState>): DashboardCounts {
        var downloading = 0
        var waiting = 0
        var paused = 0
        var completed = 0
        var failed = 0
        var cancelled = 0
        var skipped = 0
        for (s in states) {
            when (s.status) {
                ItemStatus.DOWNLOADING -> downloading++
                ItemStatus.QUEUED, ItemStatus.RETRYING -> waiting++
                ItemStatus.PAUSED -> paused++
                ItemStatus.DONE -> completed++
                ItemStatus.FAILED -> failed++
                ItemStatus.CANCELLED -> cancelled++
                ItemStatus.SKIPPED -> {
                    if (s.message.equals("Cancelled", ignoreCase = true)) cancelled++ else skipped++
                }
            }
        }
        return DashboardCounts(
            downloading = downloading,
            waiting = waiting,
            paused = paused,
            completed = completed,
            failed = failed,
            cancelled = cancelled,
            skipped = skipped
        )
    }

    fun filterQueueStates(states: Map<Int, ItemState>, filter: QueueStatusFilter): Map<Int, ItemState> {
        if (filter == QueueStatusFilter.ALL) return states
        return states.filterValues { s ->
            when (filter) {
                QueueStatusFilter.ALL -> true
                QueueStatusFilter.DOWNLOADING -> s.status == ItemStatus.DOWNLOADING
                QueueStatusFilter.WAITING -> s.status == ItemStatus.QUEUED || s.status == ItemStatus.RETRYING
                QueueStatusFilter.PAUSED -> s.status == ItemStatus.PAUSED
                QueueStatusFilter.COMPLETED -> s.status == ItemStatus.DONE
                QueueStatusFilter.FAILED -> s.status == ItemStatus.FAILED
                QueueStatusFilter.CANCELLED -> s.status == ItemStatus.CANCELLED ||
                    (s.status == ItemStatus.SKIPPED && s.message.equals("Cancelled", ignoreCase = true))
                QueueStatusFilter.SKIPPED -> s.status == ItemStatus.SKIPPED &&
                    !s.message.equals("Cancelled", ignoreCase = true)
            }
        }
    }

    fun filterRecentDownloads(history: List<HistoryEntry>, maxItems: Int = 5): List<RecentDownloadItem> {
        val result = ArrayList<RecentDownloadItem>()
        val seenPaths = HashSet<String>()
        for (entry in history) {
            if (result.size >= maxItems) break
            val target = File(entry.targetPath)
            val resolvedFile = when {
                target.isFile && target.exists() -> target
                target.isDirectory && target.exists() -> {
                    val sanitizedTitle = entry.title.trim()
                    target.listFiles { f ->
                        f.isFile && f.extension.equals("mp4", ignoreCase = true) &&
                            (sanitizedTitle.isEmpty() || f.nameWithoutExtension.contains(sanitizedTitle, ignoreCase = true))
                    }?.maxByOrNull { it.lastModified() }
                }
                else -> null
            } ?: continue

            val canonical = runCatching { resolvedFile.canonicalPath }.getOrDefault(resolvedFile.absolutePath)
            if (seenPaths.add(canonical)) {
                result.add(
                    RecentDownloadItem(
                        entry = entry,
                        file = resolvedFile,
                        sizeBytes = resolvedFile.length().coerceAtLeast(0L)
                    )
                )
            }
        }
        return result
    }
}
