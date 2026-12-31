package com.ytdl.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

data class PlaybackBookmark(
    val id: String = UUID.randomUUID().toString(),
    val positionMs: Long,
    val title: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Small app-private preferences/helpers for the player: per-video playback speed,
 * bookmarks, external subtitle reference, and human-readable labels.
 * No media library database or network access.
 */
object PlayerPreferences {
    const val PREFS_NAME = "ytdl_player_prefs"
    const val MAX_BOOKMARKS = 50
    const val MAX_EXTERNAL_SUBTITLE_BYTES = 10 * 1024 * 1024

    val SPEEDS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    private const val KEY_SPEED_PREFIX = "speed_v1:"
    private const val KEY_BOOKMARKS_PREFIX = "bookmarks_v1:"
    private const val KEY_EXTERNAL_SUB_PREFIX = "ext_sub_v1:"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun videoKey(path: String): String =
        runCatching { File(path).canonicalPath }.getOrDefault(path)

    /** Collision-resistant, filesystem-safe cache key derived from the canonical video path. */
    fun subtitleCacheKey(path: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(videoKey(path).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.US, it) }.take(32)
    }

    fun speedLabel(speed: Float): String = when (speed) {
        0.5f -> "0.5x"
        0.75f -> "0.75x"
        1.0f -> "1x"
        1.25f -> "1.25x"
        1.5f -> "1.5x"
        2.0f -> "2x"
        else -> String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.') + "x"
    }

    fun formatTimestamp(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatTrackLabel(
        label: String?,
        language: String?,
        trackIndex: Int,
        locale: Locale = Locale.getDefault()
    ): String {
        val trimmedLabel = label?.trim().orEmpty()
        if (trimmedLabel.isNotEmpty() && !trimmedLabel.equals("und", ignoreCase = true)) {
            return trimmedLabel
        }
        val lang = language?.trim().orEmpty()
        if (lang.isNotEmpty() && !lang.equals("und", ignoreCase = true) && lang.length <= 8) {
            runCatching {
                val display = Locale(lang).getDisplayLanguage(locale)
                if (display.isNotBlank() && display != lang) return display
            }
            return lang.uppercase(Locale.US)
        }
        return "Track ${trackIndex + 1}"
    }

    fun isSupportedSubtitleFileName(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower.endsWith(".srt") || lower.endsWith(".vtt")
    }

    fun subtitleMimeType(fileName: String): String =
        if (fileName.lowercase(Locale.US).endsWith(".vtt")) "text/vtt" else "application/x-subrip"

    fun bookmarkJson(bookmarks: List<PlaybackBookmark>): String {
        val arr = JSONArray()
        for (b in bookmarks.sortedBy { it.positionMs }.take(MAX_BOOKMARKS)) {
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("positionMs", b.positionMs)
                put("title", b.title)
                put("createdAtMs", b.createdAtMs)
            })
        }
        return arr.toString()
    }

    fun parseBookmarks(raw: String?): List<PlaybackBookmark> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<PlaybackBookmark>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pos = obj.optLong("positionMs", -1L)
                if (pos < 0L) continue
                result += PlaybackBookmark(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    positionMs = pos,
                    title = obj.optString("title"),
                    createdAtMs = obj.optLong("createdAtMs", 0L)
                )
            }
            result.sortedBy { it.positionMs }.take(MAX_BOOKMARKS)
        }.getOrDefault(emptyList())
    }

    fun addBookmark(
        existing: List<PlaybackBookmark>,
        positionMs: Long,
        title: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<PlaybackBookmark> {
        val pos = positionMs.coerceAtLeast(0L)
        val cleanTitle = title.trim()
        val entry = PlaybackBookmark(
            positionMs = pos,
            title = cleanTitle.ifBlank { formatTimestamp(pos) },
            createdAtMs = nowMs
        )
        val updated = existing.filter { absDiff(it.positionMs, pos) > 1_000L } + entry
        return updated.sortedBy { it.positionMs }.take(MAX_BOOKMARKS)
    }

    private fun absDiff(a: Long, b: Long): Long = kotlin.math.abs(a - b)

    fun loadSpeed(context: Context, path: String): Float {
        val saved = prefs(context).getFloat(KEY_SPEED_PREFIX + videoKey(path), 1.0f)
        return if (saved in SPEEDS) saved else 1.0f
    }

    fun saveSpeed(context: Context, path: String, speed: Float) {
        val valid = SPEEDS.firstOrNull { kotlin.math.abs(it - speed) < 0.01f } ?: 1.0f
        prefs(context).edit().putFloat(KEY_SPEED_PREFIX + videoKey(path), valid).apply()
    }

    fun loadBookmarks(context: Context, path: String): List<PlaybackBookmark> =
        parseBookmarks(prefs(context).getString(KEY_BOOKMARKS_PREFIX + videoKey(path), null))

    fun saveBookmarks(context: Context, path: String, bookmarks: List<PlaybackBookmark>) {
        prefs(context).edit()
            .putString(KEY_BOOKMARKS_PREFIX + videoKey(path), bookmarkJson(bookmarks))
            .apply()
    }

    fun loadExternalSubtitlePath(context: Context, path: String): String? =
        prefs(context).getString(KEY_EXTERNAL_SUB_PREFIX + videoKey(path), null)?.takeIf { it.isNotBlank() }

    fun saveExternalSubtitlePath(context: Context, path: String, subtitlePath: String?) {
        prefs(context).edit()
            .let { editor ->
                if (subtitlePath.isNullOrBlank()) editor.remove(KEY_EXTERNAL_SUB_PREFIX + videoKey(path))
                else editor.putString(KEY_EXTERNAL_SUB_PREFIX + videoKey(path), subtitlePath)
            }
            .apply()
    }
}
