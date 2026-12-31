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

data class LegacySavedLinksMigration(
    val discoveredFiles: List<File> = emptyList(),
    val recoveredEntries: List<SavedLink> = emptyList(),
    val corruptedFiles: List<File> = emptyList(),
    val alreadyImported: Boolean = false
)

object SavedLinkStore {
    private const val PREFS_NAME = "saved_links"
    private const val KEY_ENTRIES = "entries_json"
    private const val KEY_LEGACY_MIGRATION_DONE = "legacy_migration_done"
    private const val BACKUP_FILE_NAME = "saved-links.txt"
    private const val LEGACY_BACKUP_FILE_NAME = "saved-links.txt"
    private const val LEGACY_JSON_BACKUP_FILE_NAME = "saved-links.json"
    const val MAX_ENTRIES = 500

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun legacyDownloadsDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "YouTubeDownloader"
    )

    private fun appBackupFile(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "backup")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, BACKUP_FILE_NAME)
    }

    /** Legacy plaintext backup locations (public Downloads + old app-external backup). */
    fun legacyBackupFiles(context: Context): List<File> {
        val downloads = legacyDownloadsDir()
        val candidates = listOf(
            File(downloads, LEGACY_BACKUP_FILE_NAME),
            File(downloads, LEGACY_JSON_BACKUP_FILE_NAME),
            appBackupFile(context)
        )
        val seen = HashSet<String>()
        return candidates.filter { file ->
            val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            file.exists() && file.isFile && seen.add(key)
        }
    }

    fun hasLegacyBackups(context: Context): Boolean = legacyBackupFiles(context).isNotEmpty()

    fun load(context: Context): List<SavedLink> {
        val raw = prefs(context).getString(KEY_ENTRIES, null)
        return fromJson(raw)
    }

    fun saveAll(context: Context, entries: List<SavedLink>) {
        val trimmed = normalizeEntries(entries).take(MAX_ENTRIES)
        val json = toJson(trimmed)
        prefs(context).edit().putString(KEY_ENTRIES, json).apply()
    }

    fun add(context: Context, entry: SavedLink): List<SavedLink> {
        val current = load(context).toMutableList()
        val existingIndex = current.indexOfFirst { sameLink(it.url, entry.url) }
        if (existingIndex >= 0) {
            val existing = current.removeAt(existingIndex)
            current.add(0, mergeEntry(existing, entry))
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

    fun detectLegacyMigration(context: Context): LegacySavedLinksMigration {
        val files = legacyBackupFiles(context)
        if (files.isEmpty()) return LegacySavedLinksMigration()
        val alreadyImported = prefs(context).getBoolean(KEY_LEGACY_MIGRATION_DONE, false)
        val recovered = LinkedHashMap<String, SavedLink>()
        val corrupted = ArrayList<File>()
        for (file in files) {
            val raw = runCatching { file.readText() }.getOrNull()
            if (raw.isNullOrBlank()) {
                corrupted += file
                continue
            }
            val parsed = fromJsonStrict(raw)
            if (parsed == null) {
                corrupted += file
                continue
            }
            for (entry in parsed) {
                val key = normalizeUrl(entry.url)
                val existing = recovered[key]
                recovered[key] = if (existing == null) entry else mergeEntry(existing, entry)
            }
        }
        return LegacySavedLinksMigration(
            discoveredFiles = files,
            recoveredEntries = recovered.values.toList(),
            corruptedFiles = corrupted,
            alreadyImported = alreadyImported
        )
    }

    fun importLegacyData(
        context: Context,
        replaceExisting: Boolean,
        migration: LegacySavedLinksMigration = detectLegacyMigration(context)
    ): List<SavedLink> {
        val existing = if (replaceExisting) emptyList() else load(context)
        val merged = mergeEntries(existing, migration.recoveredEntries)
        saveAll(context, merged)
        prefs(context).edit().putBoolean(KEY_LEGACY_MIGRATION_DONE, true).apply()
        return merged
    }

    fun deleteLegacyBackupFiles(context: Context): Int {
        var deleted = 0
        for (file in legacyBackupFiles(context)) {
            if (runCatching { file.delete() }.getOrDefault(false)) deleted++
        }
        return deleted
    }

    fun markLegacyMigrationHandled(context: Context) {
        prefs(context).edit().putBoolean(KEY_LEGACY_MIGRATION_DONE, true).apply()
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        val ytId = YouTubeUrl.videoId(trimmed)
        return if (ytId != null) "https://www.youtube.com/watch?v=$ytId" else trimmed.trimEnd('/')
    }

    fun sameLink(a: String, b: String): Boolean = normalizeUrl(a) == normalizeUrl(b)

    fun mergeEntries(existing: List<SavedLink>, incoming: List<SavedLink>): List<SavedLink> {
        val merged = LinkedHashMap<String, SavedLink>()
        for (entry in normalizeEntries(existing)) {
            merged[normalizeUrl(entry.url)] = entry
        }
        for (entry in normalizeEntries(incoming)) {
            val key = normalizeUrl(entry.url)
            val current = merged[key]
            merged[key] = if (current == null) entry else mergeEntry(current, entry)
        }
        return merged.values.sortedByDescending { it.createdAtMs }.take(MAX_ENTRIES)
    }

    private fun normalizeEntries(entries: List<SavedLink>): List<SavedLink> {
        val out = LinkedHashMap<String, SavedLink>()
        for (entry in entries) {
            val url = entry.url.trim()
            if (url.isEmpty()) continue
            val normalized = entry.copy(
                url = url,
                title = entry.title.trim(),
                durationText = entry.durationText.trim(),
                platform = entry.platform.trim()
            )
            val key = normalizeUrl(normalized.url)
            val current = out[key]
            out[key] = if (current == null) normalized else mergeEntry(current, normalized)
        }
        return out.values.sortedByDescending { it.createdAtMs }
    }

    private fun mergeEntry(existing: SavedLink, incoming: SavedLink): SavedLink {
        val preferred = if (incoming.createdAtMs >= existing.createdAtMs) incoming else existing
        val secondary = if (preferred === incoming) existing else incoming
        return preferred.copy(
            id = existing.id.ifBlank { preferred.id },
            url = preferred.url.ifBlank { secondary.url },
            title = preferred.title.ifBlank { secondary.title },
            thumbnailUrl = preferred.thumbnailUrl ?: secondary.thumbnailUrl,
            durationText = preferred.durationText.ifBlank { secondary.durationText },
            isPlaylist = preferred.isPlaylist || secondary.isPlaylist,
            itemCount = maxOf(preferred.itemCount, secondary.itemCount),
            platform = preferred.platform.ifBlank { secondary.platform },
            createdAtMs = maxOf(existing.createdAtMs, incoming.createdAtMs),
            previewState = when {
                preferred.previewState == SavedPreviewState.READY -> SavedPreviewState.READY
                secondary.previewState == SavedPreviewState.READY -> SavedPreviewState.READY
                preferred.previewState == SavedPreviewState.PENDING -> SavedPreviewState.PENDING
                secondary.previewState == SavedPreviewState.PENDING -> SavedPreviewState.PENDING
                else -> preferred.previewState
            }
        )
    }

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
        return runCatching { parseJsonArray(JSONArray(raw), strict = false) }.getOrDefault(emptyList())
    }

    /** Strict parser for imports/migration: rejects malformed JSON or malformed entries. */
    fun fromJsonStrict(raw: String?): List<SavedLink>? {
        if (raw.isNullOrBlank()) return null
        return runCatching { parseJsonArray(JSONArray(raw), strict = true) }.getOrNull()
    }

    private fun parseJsonArray(arr: JSONArray, strict: Boolean): List<SavedLink> {
        val result = ArrayList<SavedLink>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
            if (obj == null) {
                if (strict) throw IllegalArgumentException("Invalid saved link entry")
                continue
            }
            val url = obj.optString("url").trim()
            if (url.isEmpty()) {
                if (strict) throw IllegalArgumentException("Missing URL")
                continue
            }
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
        return normalizeEntries(result)
    }
}
