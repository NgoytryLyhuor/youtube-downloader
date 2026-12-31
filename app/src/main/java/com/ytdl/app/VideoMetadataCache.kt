package com.ytdl.app

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class VideoMetadata(
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
)

/**
 * Thread-safe, modification-aware cache for local video metadata (duration & resolution).
 * Keyed by canonical/absolute path + lastModified + length so replaced files invalidate automatically.
 */
object VideoMetadataCache {
    private val cache = ConcurrentHashMap<String, VideoMetadata>()

    fun cacheKey(file: File): String =
        "${file.absolutePath}:${file.lastModified()}:${file.length()}"

    fun getCached(file: File): VideoMetadata? = cache[cacheKey(file)]

    fun putCached(file: File, metadata: VideoMetadata) {
        cache[cacheKey(file)] = metadata
    }

    fun clear() {
        cache.clear()
    }

    suspend fun getOrExtract(file: File): VideoMetadata {
        if (!file.exists() || !file.isFile) return VideoMetadata()
        val key = cacheKey(file)
        cache[key]?.let { return it }

        val extracted = withContext(Dispatchers.IO) {
            extractMetadata(file)
        }
        cache[key] = extracted
        return extracted
    }

    private fun extractMetadata(file: File): VideoMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            VideoMetadata(durationMs = durationMs, width = width, height = height)
        } catch (_: Exception) {
            VideoMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatResolution(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return ""
        val minDim = minOf(width, height)
        return when {
            minDim >= 2160 -> "4K"
            minDim >= 1440 -> "1440p"
            minDim >= 1080 -> "1080p"
            minDim >= 720 -> "720p"
            minDim >= 480 -> "480p"
            minDim >= 360 -> "360p"
            else -> "${width}×${height}"
        }
    }
}
