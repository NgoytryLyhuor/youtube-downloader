package com.ytdl.app

import android.os.StatFs
import java.io.File

data class StorageSummary(
    val downloadBytes: Long = 0L,
    val videoCount: Int = 0,
    val staleBytes: Long = 0L,
    val staleCount: Int = 0,
    val freeBytes: Long = 0L
)

/**
 * Inspects FlowSave's download directory for completed MP4 videos, stale temp/partial
 * artifacts (using [DownloadArtifacts.isStaleArtifact]), and available device storage.
 */
object StorageInspector {

    fun scan(baseDir: File, includeFreeSpace: Boolean = true): StorageSummary {
        var downloadBytes = 0L
        var videoCount = 0
        var staleBytes = 0L
        var staleCount = 0

        if (baseDir.exists() && baseDir.isDirectory) {
            baseDir.walkTopDown().forEach { file ->
                if (!file.isFile) return@forEach
                val name = file.name
                val size = file.length().coerceAtLeast(0L)
                if (DownloadArtifacts.isStaleArtifact(name)) {
                    staleCount++
                    staleBytes += size
                } else if (!name.startsWith(".") && file.extension.equals("mp4", ignoreCase = true)) {
                    videoCount++
                    downloadBytes += size
                }
            }
        }

        val freeBytes = if (includeFreeSpace && baseDir.exists()) {
            runCatching { StatFs(baseDir.absolutePath).availableBytes }.getOrDefault(0L)
        } else {
            0L
        }

        return StorageSummary(
            downloadBytes = downloadBytes,
            videoCount = videoCount,
            staleBytes = staleBytes,
            staleCount = staleCount,
            freeBytes = freeBytes
        )
    }

    /**
     * Deletes only stale/partial download artifacts inside [baseDir].
     * Never deletes completed MP4 videos or unrelated user files.
     * Returns Pair(removedFileCount, freedBytes).
     */
    fun cleanStaleArtifacts(baseDir: File): Pair<Int, Long> {
        if (!baseDir.exists() || !baseDir.isDirectory) return 0 to 0L
        var removed = 0
        var freed = 0L
        baseDir.walkTopDown().toList().forEach { file ->
            if (!file.isFile) return@forEach
            if (!DownloadArtifacts.isStaleArtifact(file.name)) return@forEach
            val size = file.length().coerceAtLeast(0L)
            if (file.delete()) {
                removed++
                freed += size
            }
        }
        return removed to freed
    }
}
