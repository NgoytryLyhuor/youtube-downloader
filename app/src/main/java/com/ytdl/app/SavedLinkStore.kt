package com.ytdl.app

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class SavedPreviewState { PENDING, READY, FAILED }

data class SavedLink(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String = "",
    val thumbnailUrl: String? = null,
    val durationText: String = "",
    val isPlaylist: Boolean = false,
    val itemCount: Int = 0,
    val platform: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val previewState: SavedPreviewState = SavedPreviewState.PENDING
)

object SavedLinkStore {
    private const val PREFS_NAME = "saved_links"
    private const val KEY_ENTRIES = "entries_json"
    private const val BACKUP_FILE_NAME = "saved-links.txt"
    private const val LEGACY_BACKUP_FILE_NAME = "saved-links.txt"
    const val MAX_ENTRIES = 500

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun backupFile(): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YouTubeDownloader"
        )
        if (!dir.exists()) dir.mkdirs()
        return File(dir, BACKUP_FILE_NAME)
    }

    private fun legacyBackupFile(): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YouTubeDownloader"
        )
        return File(dir, LEGACY_BACKUP_FILE_NAME)
    }

    private fun appBackupFile(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "backup")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, BACKUP_FILE_NAME)
    }

    private fun writeBackup(context: Context, json: String) {
        runCatching { backupFile().writeText(json) }
        runCatching { appBackupFile(context).writeText(json) }
        // Also write a .json copy for clarity/migration.
        runCatching {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "YouTubeDownloader")
            if (!dir.exists()) dir.mkdirs()
            File(dir, "saved-links.json").writeText(json)
        }
    }

    private fun readBackup(context: Context): String? {
        val candidates = listOf(backupFile(), legacyBackupFile(), appBackupFile(context))
        for (file in candidates) {
            val text = runCatching { if (file.exists()) file.readText() else null }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    fun load(context: Context): List<SavedLink> {
        val raw = prefs(context).getString(KEY_ENTRIES, null)
        val fromPrefs = fromJson(raw)
        if (fromPrefs.isNotEmpty()) {
            // Keep backup in sync (helps migration / reinstall safety).
            val json = toJson(fromPrefs)
            writeBackup(context, json)
            return fromPrefs
        }
        val backup = readBackup(context)
        val fromBackup = fromJson(backup)
        if (fromBackup.isNotEmpty()) {
            // Restore into prefs after reinstall.
            prefs(context).edit().putString(KEY_ENTRIES, toJson(fromBackup)).apply()
        }
        return fromBackup
    }

    fun saveAll(context: Context, entries: List<SavedLink>) {
        val trimmed = entries.take(MAX_ENTRIES)
        val json = toJson(trimmed)
        prefs(context).edit().putString(KEY_ENTRIES, json).apply()
        writeBackup(context, json)
    }

    fun add(context: Context, entry: SavedLink): List<SavedLink> {
        val current = load(context).toMutableList()
        val existingIndex = current.indexOfFirst { sameLink(it.url, entry.url) }
        if (existingIndex >= 0) {
            val existing = current.removeAt(existingIndex)
            current.add(0, existing.copy(createdAtMs = entry.createdAtMs))
        } else {
            current.add(0, entry)
        }
        val trimmed = current.take(MAX_ENTRIES)
        saveAll(context, trimmed)
        return trimmed
    }

    fun findByUrl(context: Context, url: String): SavedLink? =
        load(context).firstOrNull { sameLink(it.url, url) }

    fun updatePreview(
        context: Context,
        id: String,
        title: String? = null,
        thumbnailUrl: String? = null,
        durationText: String? = null,
        isPlaylist: Boolean? = null,
        itemCount: Int? = null,
        platform: String? = null,
        previewState: SavedPreviewState? = null
    ): List<SavedLink> {
        val current = load(context).toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val old = current[idx]
            current[idx] = old.copy(
                title = title ?: old.title,
                thumbnailUrl = thumbnailUrl ?: old.thumbnailUrl,
                durationText = durationText ?: old.durationText,
                isPlaylist = isPlaylist ?: old.isPlaylist,
                itemCount = itemCount ?: old.itemCount,
                platform = platform ?: old.platform,
                previewState = previewState ?: old.previewState
            )
            saveAll(context, current)
        }
        return current
    }

    fun delete(context: Context, id: String): List<SavedLink> {
        val updated = load(context).filterNot { it.id == id }
        saveAll(context, updated)
        return updated
    }

    fun deleteByUrl(context: Context, url: String): List<SavedLink> {
        val normalized = normalizeUrl(url)
        val updated = load(context).filterNot { sameLink(it.url, normalized) || it.url.trim() == url.trim() }
        saveAll(context, updated)
        return updated
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        val ytId = YouTubeUrl.videoId(trimmed)
        return if (ytId != null) "https://www.youtube.com/watch?v=$ytId" else trimmed.trimEnd('/')
    }

    fun sameLink(a: String, b: String): Boolean = normalizeUrl(a) == normalizeUrl(b)

    fun toJson(entries: List<SavedLink>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("url", e.url)
                put("title", e.title)
                put("thumbnailUrl", e.thumbnailUrl.orEmpty())
                put("durationText", e.durationText)
                put("isPlaylist", e.isPlaylist)
                put("itemCount", e.itemCount)
                put("platform", e.platform)
                put("createdAtMs", e.createdAtMs)
                put("previewState", e.previewState.name)
            })
        }
        return arr.toString()
    }

    fun fromJson(raw: String?): List<SavedLink> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<SavedLink>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isEmpty()) continue
                val stateName = obj.optString("previewState", SavedPreviewState.READY.name)
                val state = runCatching { SavedPreviewState.valueOf(stateName) }
                    .getOrDefault(SavedPreviewState.READY)
                result += SavedLink(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    url = url,
                    title = obj.optString("title"),
                    thumbnailUrl = obj.optString("thumbnailUrl").ifBlank { null },
                    durationText = obj.optString("durationText"),
                    isPlaylist = obj.optBoolean("isPlaylist", false),
                    itemCount = obj.optInt("itemCount", 0),
                    platform = obj.optString("platform"),
                    createdAtMs = obj.optLong("createdAtMs", 0L),
                    previewState = state
                )
            }
            result
        }.getOrDefault(emptyList())
    }
}
