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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object ThumbnailLoader {

    private val cache = object : LruCache<String, Bitmap>(64) {}
    private val scope = CoroutineScope(Dispatchers.Main)

    fun applyRoundedCorners(imageView: ImageView, radiusDp: Float = 10f) {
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
            imageView.setImageResource(R.drawable.ic_xmas_logo)
            return
        }

        cache.get(url)?.let {
            imageView.setImageBitmap(it)
            return
        }

        imageView.setImageResource(R.drawable.bg_thumb_placeholder)
        val job = scope.launch {
            val bmp = withContext(Dispatchers.IO) { fetchBitmap(url) }
            if (bmp != null && imageView.getTag(R.id.tag_thumb_url) == url) {
                cache.put(url, bmp)
                imageView.setImageBitmap(bmp)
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
        if (targetVideo == null || !targetVideo.exists()) {
            imageView.setImageResource(R.drawable.ic_xmas_logo)
            return
        }

        cache.get(key)?.let {
            imageView.setImageBitmap(it)
            return
        }

        imageView.setImageResource(R.drawable.bg_thumb_placeholder)
        val job = scope.launch {
            val bmp = withContext(Dispatchers.IO) { extractVideoFrame(targetVideo) }
            if (bmp != null && imageView.getTag(R.id.tag_thumb_url) == key) {
                cache.put(key!!, bmp)
                imageView.setImageBitmap(bmp)
            } else if (imageView.getTag(R.id.tag_thumb_url) == key) {
                imageView.setImageResource(R.drawable.ic_xmas_logo)
            }
        }
        imageView.setTag(R.id.tag_thumb_job, job)
    }

    private fun fetchBitmap(urlStr: String): Bitmap? {
        return try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = true
            conn.inputStream.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractVideoFrame(videoFile: File): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            raw?.let {
                val targetW = 240
                val targetH = 135
                Bitmap.createScaledBitmap(it, targetW, targetH, true)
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
