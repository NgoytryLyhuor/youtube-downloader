package com.ytdl.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val url: String,
    val title: String,
    val platform: String,
    val targetPath: String,
    val thumbnailUrl: String? = null,
    val quality: String = "1080p",
    val completedAtMs: Long = System.currentTimeMillis()
)

/**
 * Durable list of completed downloads so users can review history,
 * jump straight to the downloaded folder in Library, or redownload a video.
 */
object DownloadHistoryStore {

    private const val PREFS_NAME = "download_history"
    private const val KEY_ENTRIES = "entries_json"
    const val MAX_ENTRIES = 100

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): List<HistoryEntry> {
        val raw = prefs(context).getString(KEY_ENTRIES, null)
        return fromJson(raw)
    }

    fun record(context: Context, entry: HistoryEntry) {
        val current = load(context)
        val updated = addEntry(current, entry)
        prefs(context).edit().putString(KEY_ENTRIES, toJson(updated)).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_ENTRIES).apply()
    }

    fun addEntry(
        existing: List<HistoryEntry>,
        entry: HistoryEntry,
        maxEntries: Int = MAX_ENTRIES
    ): List<HistoryEntry> {
        val filtered = existing.filterNot { it.url == entry.url && it.targetPath == entry.targetPath }
        return (listOf(entry) + filtered).take(maxEntries.coerceAtLeast(1))
    }

    fun toJson(entries: List<HistoryEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("url", e.url)
                    put("title", e.title)
                    put("platform", e.platform)
                    put("targetPath", e.targetPath)
                    put("thumbnailUrl", e.thumbnailUrl.orEmpty())
                    put("quality", e.quality)
                    put("completedAtMs", e.completedAtMs)
                }
            )
        }
        return arr.toString()
    }

    fun fromJson(raw: String?): List<HistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<HistoryEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isEmpty()) continue
                result += HistoryEntry(
                    url = url,
                    title = obj.optString("title"),
                    platform = obj.optString("platform"),
                    targetPath = obj.optString("targetPath"),
                    thumbnailUrl = obj.optString("thumbnailUrl").ifBlank { null },
                    quality = obj.optString("quality", "1080p").ifBlank { "1080p" },
                    completedAtMs = obj.optLong("completedAtMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyList())
    }
}
