package com.ytdl.app

import java.io.File

data class DashboardCounts(
    val downloading: Int = 0,
    val waiting: Int = 0,
    val paused: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0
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
        for (s in states) {
            when (s.status) {
                ItemStatus.DOWNLOADING -> downloading++
                ItemStatus.QUEUED, ItemStatus.RETRYING -> waiting++
                ItemStatus.PAUSED -> paused++
                ItemStatus.DONE -> completed++
                ItemStatus.FAILED, ItemStatus.SKIPPED -> failed++
            }
        }
        return DashboardCounts(
            downloading = downloading,
            waiting = waiting,
            paused = paused,
            completed = completed,
            failed = failed
        )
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
