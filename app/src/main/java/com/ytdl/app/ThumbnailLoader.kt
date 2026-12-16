package com.ytdl.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

object ThumbnailLoader {

    private const val MAX_REMOTE_WIDTH = 320
    private const val LOCAL_FRAME_WIDTH = 240
    private const val LOCAL_FRAME_HEIGHT = 135
    private const val MAX_FAILED_URLS = 128
    private const val TIMEOUT_MS = 5_000
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/120.0 Mobile Safari/537.36"

    /** Cache is sized in bytes (1/8 of the heap, capped at 32 MB) to avoid OOM. */
    private val cache = object : LruCache<String, Bitmap>(
        minOf(Runtime.getRuntime().maxMemory() / 8, 32L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val failedUrls = Collections.synchronizedSet(HashSet<String>())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun applyRoundedCorners(imageView: ImageView, radiusDp: Float = 8f) {
        val radiusPx = radiusDp * imageView.resources.displayMetrics.density
        imageView.clipToOutline = true
        imageView.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }
    }

    fun loadRemote(imageView: ImageView, url: String?) {
        val prevJob = imageView.getTag(R.id.tag_thumb_job) as? Job
        prevJob?.cancel()
        imageView.setTag(R.id.tag_thumb_url, url)

        if (url.isNullOrBlank()) {
            imageView.setImageResource(R.drawable.ic_thumb_placeholder)
            return
        }

        val thumbUrl = url
        if (failedUrls.contains(thumbUrl)) {
            imageView.setImageResource(R.drawable.ic_thumb_placeholder)
            return
        }

        cache.get(thumbUrl)?.let {
            imageView.setImageBitmap(it)
            return
        }

        imageView.setImageResource(R.drawable.bg_thumb_placeholder)
        val job = scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { fetchBitmap(thumbUrl) }
                if (bmp != null) {
                    cache.put(thumbUrl, bmp)
                    if (imageView.getTag(R.id.tag_thumb_url) == thumbUrl) {
                        imageView.setImageBitmap(bmp)
                    }
                } else {
                    rememberFailure(thumbUrl)
                    if (imageView.getTag(R.id.tag_thumb_url) == thumbUrl) {
                        imageView.setImageResource(R.drawable.ic_thumb_placeholder)
                    }
                }
            } catch (_: Exception) {
                // A single failed thumbnail must never break the whole loader.
            }
        }
        imageView.setTag(R.id.tag_thumb_job, job)
    }

    fun loadLocalVideo(imageView: ImageView, file: File) {
        val prevJob = imageView.getTag(R.id.tag_thumb_job) as? Job
        prevJob?.cancel()

        val targetVideo = if (file.isDirectory) {
            file.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }
                ?.sortedBy { it.name.lowercase() }
                ?.firstOrNull()
        } else {
            file
        }

        val key = targetVideo?.absolutePath
        imageView.setTag(R.id.tag_thumb_url, key)
        if (targetVideo == null || key == null || !targetVideo.exists()) {
            imageView.setImageResource(R.drawable.ic_thumb_placeholder)
            return
        }

        cache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }

        imageView.setImageResource(R.drawable.bg_thumb_placeholder)
        val job = scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { extractVideoFrame(targetVideo) }
                if (bmp != null) {
                    cache.put(key, bmp)
                    if (imageView.getTag(R.id.tag_thumb_url) == key) {
                        imageView.setImageBitmap(bmp)
                    }
                } else if (imageView.getTag(R.id.tag_thumb_url) == key) {
                    imageView.setImageResource(R.drawable.ic_thumb_placeholder)
                }
            } catch (_: Exception) {
                if (imageView.getTag(R.id.tag_thumb_url) == key) {
                    imageView.setImageResource(R.drawable.ic_thumb_placeholder)
                }
            }
        }
        imageView.setTag(R.id.tag_thumb_job, job)
    }

    private fun rememberFailure(url: String) {
        failedUrls.add(url)
        if (failedUrls.size > MAX_FAILED_URLS) failedUrls.clear()
    }

    private fun fetchBitmap(urlStr: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            val connection = URL(urlStr).openConnection() as HttpURLConnection
            conn = connection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "image/*")
            if (connection.responseCode !in 200..299) return null
            val bytes = connection.inputStream.use { it.readBytes() }
            decodeSampled(bytes, MAX_REMOTE_WIDTH)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeSampled(bytes: ByteArray, targetWidth: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= targetWidth) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun extractVideoFrame(videoFile: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            raw?.let {
                // Keep the original aspect ratio (portrait Reels must not be squashed);
                // ImageView centerCrop handles the final framing.
                val maxSide = 360
                val longest = maxOf(it.width, it.height)
                if (longest <= maxSide) {
                    it
                } else {
                    val scale = maxSide.toFloat() / longest
                    Bitmap.createScaledBitmap(
                        it,
                        (it.width * scale).toInt().coerceAtLeast(1),
                        (it.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
