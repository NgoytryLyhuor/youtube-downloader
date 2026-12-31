package com.ytdl.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object PrivacyBackupManager {
    const val BACKUP_VERSION = 3
    const val MIN_SUPPORTED_VERSION = 1
    const val MAX_SUBTITLE_FILE_BYTES = 10 * 1024 * 1024
    const val MAX_TOTAL_SUBTITLE_BYTES = 50 * 1024 * 1024
    const val FILE_EXTENSION = ".flowsave-backup"
    private const val MAGIC = "FLOWSAVE_BACKUP"
    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val DEFAULT_ITERATIONS = 120_000
    private const val MIN_PASSWORD_LEN = 6

    data class BackupSettings(
        val wifiOnly: Boolean? = null,
        val pipEnabled: Boolean? = null,
        val batterySaver: Boolean? = null,
        val themeMode: String? = null,
        val language: String? = null,
        val bgAudioEnabled: Boolean? = null,
        val folderMode: String? = null,
        val customSubfolder: String? = null,
        val customFolderPath: String? = null
    )

    data class PlayerPrefEntry(
        val key: String,
        val type: String,
        val value: String
    )

    data class BackupSubtitle(
        val prefKey: String,
        val fileName: String,
        val contentBase64: String
    )

    data class BackupPayload(
        val version: Int = BACKUP_VERSION,
        val createdAtMs: Long = System.currentTimeMillis(),
        val savedLinks: List<SavedLink> = emptyList(),
        val downloadHistory: List<HistoryEntry> = emptyList(),
        val settings: BackupSettings? = null,
        val playerPrefs: List<PlayerPrefEntry> = emptyList(),
        val subtitles: List<BackupSubtitle> = emptyList()
    )

    data class InspectResult(
        val version: Int,
        val createdAtMs: Long,
        val savedLinksCount: Int,
        val historyCount: Int
    )

    sealed class ImportResult {
        data class Success(val restoredSavedLinks: Int, val restoredHistory: Int, val version: Int, val createdAtMs: Long) : ImportResult()
        data class Failure(val error: Error) : ImportResult()
    }

    enum class Error {
        WRONG_PASSWORD_OR_TAMPERED,
        INVALID_FORMAT,
        UNSUPPORTED_VERSION,
        CORRUPTED,
        STORAGE,
        PASSWORD_TOO_SHORT
    }

    fun suggestedFileName(nowMs: Long = System.currentTimeMillis()): String {
        val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date(nowMs))
        return "flowsave-backup-$ts$FILE_EXTENSION"
    }

    fun exportToUri(context: Context, uri: android.net.Uri, password: CharArray): Result<InspectResult> {
        if (password.size < MIN_PASSWORD_LEN) return Result.failure(IllegalArgumentException("PASSWORD_TOO_SHORT"))
        val playerPrefs = readPlayerPrefs(context)
        val subtitles = readExternalSubtitles(playerPrefs)
        val payload = BackupPayload(
            savedLinks = SavedLinkStore.load(context),
            downloadHistory = DownloadHistoryStore.load(context),
            settings = readAppSettings(context),
            playerPrefs = playerPrefs,
            subtitles = subtitles
        )
        return runCatching {
            val bytes = encrypt(payload, password)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Unable to open output")
            InspectResult(payload.version, payload.createdAtMs, payload.savedLinks.size, payload.downloadHistory.size)
        }
    }

    fun inspectUri(context: Context, uri: android.net.Uri, password: CharArray): Result<InspectResult> {
        return runCatching {
            val bytes = readUriBytes(context, uri)
            val payload = decrypt(bytes, password)
            InspectResult(payload.version, payload.createdAtMs, payload.savedLinks.size, payload.downloadHistory.size)
        }
    }

    fun importFromUri(
        context: Context,
        uri: android.net.Uri,
        password: CharArray,
        replaceExisting: Boolean
    ): ImportResult {
        val bytes = try {
            readUriBytes(context, uri)
        } catch (_: Exception) {
            return ImportResult.Failure(Error.INVALID_FORMAT)
        }
        val payload = try {
            decrypt(bytes, password)
        } catch (e: ImportException) {
            return ImportResult.Failure(e.error)
        } catch (_: Exception) {
            return ImportResult.Failure(Error.INVALID_FORMAT)
        }

        // Validate fully before mutating state.
        val safeSaved = SavedLinkStore.mergeEntries(emptyList(), payload.savedLinks)
        val safeHistory = DownloadHistoryStore.mergeEntries(emptyList(), payload.downloadHistory)

        return try {
            val finalSaved = if (replaceExisting) safeSaved else SavedLinkStore.mergeEntries(SavedLinkStore.load(context), safeSaved)
            val finalHistory = if (replaceExisting) safeHistory else DownloadHistoryStore.mergeEntries(DownloadHistoryStore.load(context), safeHistory)
            // Write saved links first? No - write both only after validation; if second fails, attempt rollback.
            val prevSaved = SavedLinkStore.load(context)
            val prevHistory = DownloadHistoryStore.load(context)
            val prevPlayerPrefs = readPlayerPrefs(context)
            try {
                SavedLinkStore.saveAll(context, finalSaved)
                DownloadHistoryStore.replaceAll(context, finalHistory)
                payload.settings?.let { applyAppSettings(context, it) }
                if (payload.playerPrefs.isNotEmpty() || replaceExisting) {
                    applyPlayerPrefs(context, payload.playerPrefs, replaceExisting)
                }
                if (payload.subtitles.isNotEmpty()) {
                    restoreExternalSubtitles(context, payload.subtitles, replaceExisting)
                }
            } catch (t: Throwable) {
                runCatching { SavedLinkStore.saveAll(context, prevSaved) }
                runCatching { DownloadHistoryStore.replaceAll(context, prevHistory) }
                runCatching { applyPlayerPrefs(context, prevPlayerPrefs, replaceExisting = true) }
                throw t
            }
            ImportResult.Success(finalSaved.size, finalHistory.size, payload.version, payload.createdAtMs)
        } catch (_: Exception) {
            ImportResult.Failure(Error.STORAGE)
        }
    }

    fun encrypt(payload: BackupPayload, password: CharArray, random: SecureRandom = SecureRandom(), iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        if (password.size < MIN_PASSWORD_LEN) throw ImportException(Error.PASSWORD_TOO_SHORT)
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = payloadToJson(payload).toByteArray(Charsets.UTF_8)
        val cipherText = cipher.doFinal(plain)

        val out = ByteArrayOutputStream()
        val header = JSONObject().apply {
            put("magic", MAGIC)
            put("version", BACKUP_VERSION)
            put("kdf", KDF)
            put("iterations", iterations)
            put("salt", base64Encode(salt))
            put("iv", base64Encode(iv))
            put("cipher", "AES-256-GCM")
        }.toString().toByteArray(Charsets.UTF_8)
        // Simple container: [4-byte header len][header json][ciphertext]
        out.write(intToBytes(header.size))
        out.write(header)
        out.write(cipherText)
        return out.toByteArray()
    }

    fun decrypt(bytes: ByteArray, password: CharArray): BackupPayload {
        if (bytes.size < 8) throw ImportException(Error.INVALID_FORMAT)
        val input = ByteArrayInputStream(bytes)
        val headerLen = bytesToInt(input.readNBytesCompat(4))
        if (headerLen <= 0 || headerLen > bytes.size - 4) throw ImportException(Error.INVALID_FORMAT)
        val headerBytes = input.readNBytesCompat(headerLen)
        val cipherText = input.readRemainingCompat()
        if (cipherText.isEmpty()) throw ImportException(Error.INVALID_FORMAT)
        val header = runCatching { JSONObject(String(headerBytes, Charsets.UTF_8)) }
            .getOrElse { throw ImportException(Error.INVALID_FORMAT) }
        val magic = header.optString("magic")
        val version = header.optInt("version", -1)
        val kdf = header.optString("kdf")
        val cipherName = header.optString("cipher")
        val iterations = header.optInt("iterations", 0)
        if (magic != MAGIC || kdf != KDF || cipherName != "AES-256-GCM" || iterations < 10_000) {
            throw ImportException(Error.INVALID_FORMAT)
        }
        if (version !in MIN_SUPPORTED_VERSION..BACKUP_VERSION) throw ImportException(Error.UNSUPPORTED_VERSION)
        val salt = runCatching { base64Decode(header.optString("salt")) }.getOrElse { throw ImportException(Error.INVALID_FORMAT) }
        val iv = runCatching { base64Decode(header.optString("iv")) }.getOrElse { throw ImportException(Error.INVALID_FORMAT) }
        if (salt.size != SALT_LEN || iv.size != IV_LEN) throw ImportException(Error.INVALID_FORMAT)

        val plain = try {
            val key = deriveKey(password, salt, iterations)
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherText)
        } catch (_: Exception) {
            throw ImportException(Error.WRONG_PASSWORD_OR_TAMPERED)
        }

        val root = runCatching { JSONObject(String(plain, Charsets.UTF_8)) }
            .getOrElse { throw ImportException(Error.CORRUPTED) }
        return parsePayload(root)
    }

    private fun payloadToJson(payload: BackupPayload): String {
        val root = JSONObject()
        root.put("type", "flowsave_privacy_backup")
        root.put("version", payload.version)
        root.put("createdAtMs", payload.createdAtMs)
        root.put("savedLinks", JSONArray(payload.savedLinks.map { entry ->
            JSONObject().apply {
                put("id", entry.id)
                put("url", entry.url)
                put("title", entry.title)
                put("thumbnailUrl", entry.thumbnailUrl.orEmpty())
                put("durationText", entry.durationText)
                put("isPlaylist", entry.isPlaylist)
                put("itemCount", entry.itemCount)
                put("platform", entry.platform)
                put("createdAtMs", entry.createdAtMs)
                put("previewState", entry.previewState.name)
            }
        }))
        root.put("downloadHistory", JSONArray(payload.downloadHistory.map { e ->
            JSONObject().apply {
                put("url", e.url)
                put("title", e.title)
                put("platform", e.platform)
                put("targetPath", e.targetPath)
                put("thumbnailUrl", e.thumbnailUrl.orEmpty())
                put("quality", e.quality)
                put("completedAtMs", e.completedAtMs)
            }
        }))
        if (payload.settings != null) {
            root.put("settings", JSONObject().apply {
                payload.settings.wifiOnly?.let { put("wifiOnly", it) }
                payload.settings.pipEnabled?.let { put("pipEnabled", it) }
                payload.settings.batterySaver?.let { put("batterySaver", it) }
                payload.settings.themeMode?.let { put("themeMode", it) }
                payload.settings.language?.let { put("language", it) }
                payload.settings.bgAudioEnabled?.let { put("bgAudioEnabled", it) }
                payload.settings.folderMode?.let { put("folderMode", it) }
                payload.settings.customSubfolder?.let { put("customSubfolder", it) }
                payload.settings.customFolderPath?.let { put("customFolderPath", it) }
            })
        }
        if (payload.playerPrefs.isNotEmpty()) {
            root.put("playerPrefs", JSONArray(payload.playerPrefs.map { p ->
                JSONObject().apply {
                    put("key", p.key)
                    put("type", p.type)
                    put("value", p.value)
                }
            }))
        }
        if (payload.subtitles.isNotEmpty()) {
            root.put("subtitles", JSONArray(payload.subtitles.map { s ->
                JSONObject().apply {
                    put("prefKey", s.prefKey)
                    put("fileName", s.fileName)
                    put("contentBase64", s.contentBase64)
                }
            }))
        }
        // Explicitly no cookies / tokens / passwords.
        return root.toString()
    }

    private fun parsePayload(root: JSONObject): BackupPayload {
        val type = root.optString("type")
        val version = root.optInt("version", -1)
        if (version !in MIN_SUPPORTED_VERSION..BACKUP_VERSION) {
            throw ImportException(Error.UNSUPPORTED_VERSION)
        }
        if (type != "flowsave_privacy_backup") {
            throw ImportException(Error.INVALID_FORMAT)
        }
        val createdAtMs = root.optLong("createdAtMs", 0L)
        val savedArr = root.optJSONArray("savedLinks") ?: throw ImportException(Error.CORRUPTED)
        val histArr = root.optJSONArray("downloadHistory") ?: throw ImportException(Error.CORRUPTED)
        val saved = SavedLinkStore.fromJsonStrict(savedArr.toString()) ?: throw ImportException(Error.CORRUPTED)
        val history = DownloadHistoryStore.fromJsonStrict(histArr.toString()) ?: throw ImportException(Error.CORRUPTED)
        val settingsObj = root.optJSONObject("settings")
        val settings = settingsObj?.let { obj ->
            BackupSettings(
                wifiOnly = if (obj.has("wifiOnly")) obj.optBoolean("wifiOnly") else null,
                pipEnabled = if (obj.has("pipEnabled")) obj.optBoolean("pipEnabled") else null,
                batterySaver = if (obj.has("batterySaver")) obj.optBoolean("batterySaver") else null,
                themeMode = if (obj.has("themeMode")) obj.optString("themeMode") else null,
                language = if (obj.has("language")) obj.optString("language") else null,
                bgAudioEnabled = if (obj.has("bgAudioEnabled")) obj.optBoolean("bgAudioEnabled") else null,
                folderMode = if (obj.has("folderMode")) obj.optString("folderMode") else null,
                customSubfolder = if (obj.has("customSubfolder")) obj.optString("customSubfolder") else null,
                customFolderPath = if (obj.has("customFolderPath")) obj.optString("customFolderPath") else null
            )
        }
        val prefsArr = root.optJSONArray("playerPrefs")
        val playerPrefs = if (prefsArr != null) {
            (0 until prefsArr.length()).mapNotNull { i ->
                val o = prefsArr.optJSONObject(i) ?: return@mapNotNull null
                val k = o.optString("key")
                val t = o.optString("type")
                val v = o.optString("value")
                if (k.isNotEmpty() && t.isNotEmpty()) PlayerPrefEntry(k, t, v) else null
            }
        } else {
            emptyList()
        }
        val subsArr = root.optJSONArray("subtitles")
        val subtitles = if (subsArr != null) {
            (0 until subsArr.length()).mapNotNull { i ->
                val o = subsArr.optJSONObject(i) ?: return@mapNotNull null
                val pk = o.optString("prefKey")
                val fn = o.optString("fileName")
                val b64 = o.optString("contentBase64")
                if (pk.isNotEmpty() && fn.isNotEmpty() && b64.isNotEmpty()) BackupSubtitle(pk, fn, b64) else null
            }
        } else {
            emptyList()
        }
        return BackupPayload(
            version = version,
            createdAtMs = createdAtMs,
            savedLinks = saved,
            downloadHistory = history,
            settings = settings,
            playerPrefs = playerPrefs,
            subtitles = subtitles
        )
    }

    private fun readExternalSubtitles(playerPrefs: List<PlayerPrefEntry>): List<BackupSubtitle> {
        val result = ArrayList<BackupSubtitle>()
        var totalBytes = 0L
        for (entry in playerPrefs) {
            if (!entry.key.startsWith("ext_sub_v1:") || entry.type != "string") continue
            val file = File(entry.value)
            if (!file.isFile || !file.exists()) continue
            if (!PlayerPreferences.isSupportedSubtitleFileName(file.name)) continue
            val len = file.length()
            if (len <= 0L || len > MAX_SUBTITLE_FILE_BYTES) continue
            if (totalBytes + len > MAX_TOTAL_SUBTITLE_BYTES) break
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
            totalBytes += bytes.size
            result.add(BackupSubtitle(entry.key, file.name, base64Encode(bytes)))
        }
        return result
    }

    private fun restoreExternalSubtitles(context: Context, subtitles: List<BackupSubtitle>, replaceExisting: Boolean) {
        val subDir = File(context.filesDir, "player-subtitles").apply { if (!exists()) mkdirs() }
        val subDirCanonical = runCatching { subDir.canonicalPath }.getOrDefault(subDir.absolutePath)
        val stagingDir = File(context.filesDir, "player-subtitles-staging-${System.currentTimeMillis()}").apply { mkdirs() }
        val backupDir = File(context.filesDir, "player-subtitles-bak-${System.currentTimeMillis()}").apply { mkdirs() }
        val prefs = context.getSharedPreferences(PlayerPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val stagedFiles = ArrayList<Triple<String, File, File>>() // prefKey, stagedFile, destFile
        var totalBytes = 0L

        try {
            for (sub in subtitles) {
                val safeName = File(sub.fileName).name
                if (safeName != sub.fileName || safeName.contains("..") || !PlayerPreferences.isSupportedSubtitleFileName(safeName)) continue
                if (sub.contentBase64.length > MAX_SUBTITLE_FILE_BYTES * 2) continue
                if (!replaceExisting && prefs.contains(sub.prefKey)) {
                    val existingPath = prefs.getString(sub.prefKey, null)
                    if (existingPath != null && File(existingPath).isFile) continue
                }
                val bytes = runCatching { base64Decode(sub.contentBase64) }.getOrNull() ?: continue
                if (bytes.size > MAX_SUBTITLE_FILE_BYTES || totalBytes + bytes.size > MAX_TOTAL_SUBTITLE_BYTES) continue
                val dest = File(subDir, safeName)
                val destCanonical = runCatching { dest.canonicalPath }.getOrDefault(dest.absolutePath)
                if (!destCanonical.startsWith(subDirCanonical + File.separator)) continue

                val staged = File(stagingDir, safeName)
                staged.writeBytes(bytes)
                totalBytes += bytes.size
                stagedFiles.add(Triple(sub.prefKey, staged, dest))
            }

            // Back up any existing destination files before committing staged files.
            val backedUp = ArrayList<Pair<File, File>>() // backupFile, originalDest
            val committed = ArrayList<File>()
            try {
                for ((_, staged, dest) in stagedFiles) {
                    if (dest.exists()) {
                        val bak = File(backupDir, dest.name)
                        dest.copyTo(bak, overwrite = true)
                        backedUp.add(bak to dest)
                    }
                    staged.copyTo(dest, overwrite = true)
                    committed.add(dest)
                }
                val editor = prefs.edit()
                for ((prefKey, _, dest) in stagedFiles) {
                    editor.putString(prefKey, dest.absolutePath)
                }
                if (!editor.commit()) {
                    throw IllegalStateException("Failed to commit subtitle preferences")
                }
            } catch (t: Throwable) {
                committed.forEach { runCatching { it.delete() } }
                backedUp.forEach { (bak, orig) -> runCatching { bak.copyTo(orig, overwrite = true) } }
                throw t
            }
        } finally {
            runCatching { stagingDir.deleteRecursively() }
            runCatching { backupDir.deleteRecursively() }
        }
    }

    private fun readAppSettings(context: Context): BackupSettings {
        val prefs = context.getSharedPreferences("ytdl_settings", Context.MODE_PRIVATE)
        return BackupSettings(
            wifiOnly = AppSettings.wifiOnly(context),
            pipEnabled = AppSettings.pipEnabled(context),
            batterySaver = AppSettings.batterySaver(context),
            themeMode = AppSettings.themeMode(context),
            language = AppSettings.language(context),
            bgAudioEnabled = prefs.getBoolean("bg_audio_enabled", false),
            folderMode = prefs.getString("folder_mode", AppSettings.FOLDER_MODE_PLATFORM),
            customSubfolder = prefs.getString("custom_subfolder", ""),
            customFolderPath = prefs.getString("custom_folder_path", "")
        )
    }

    private fun applyAppSettings(context: Context, s: BackupSettings) {
        s.wifiOnly?.let { AppSettings.setWifiOnly(context, it) }
        s.pipEnabled?.let { AppSettings.setPipEnabled(context, it) }
        s.batterySaver?.let { AppSettings.setBatterySaver(context, it) }
        s.themeMode?.let { AppSettings.setThemeMode(context, it) }
        s.language?.let { AppSettings.setLanguage(context, it) }
        val prefs = context.getSharedPreferences("ytdl_settings", Context.MODE_PRIVATE).edit()
        s.bgAudioEnabled?.let { prefs.putBoolean("bg_audio_enabled", it) }
        s.folderMode?.let { prefs.putString("folder_mode", it) }
        s.customSubfolder?.let { prefs.putString("custom_subfolder", it) }
        s.customFolderPath?.let { prefs.putString("custom_folder_path", it) }
        prefs.apply()
    }

    private fun readPlayerPrefs(context: Context): List<PlayerPrefEntry> {
        val prefs = context.getSharedPreferences(PlayerPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.all.entries.mapNotNull { (k, v) ->
            when (v) {
                is String -> PlayerPrefEntry(k, "string", v)
                is Float -> PlayerPrefEntry(k, "float", v.toString())
                is Int -> PlayerPrefEntry(k, "int", v.toString())
                is Long -> PlayerPrefEntry(k, "long", v.toString())
                is Boolean -> PlayerPrefEntry(k, "boolean", v.toString())
                else -> null
            }
        }
    }

    private fun applyPlayerPrefs(context: Context, entries: List<PlayerPrefEntry>, replaceExisting: Boolean) {
        val prefs = context.getSharedPreferences(PlayerPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (replaceExisting) {
            editor.clear()
        }
        for (entry in entries) {
            if (!replaceExisting && prefs.contains(entry.key)) continue
            when (entry.type) {
                "string" -> editor.putString(entry.key, entry.value)
                "float" -> entry.value.toFloatOrNull()?.let { editor.putFloat(entry.key, it) }
                "int" -> entry.value.toIntOrNull()?.let { editor.putInt(entry.key, it) }
                "long" -> entry.value.toLongOrNull()?.let { editor.putLong(entry.key, it) }
                "boolean" -> editor.putBoolean(entry.key, entry.value.toBoolean())
            }
        }
        editor.apply()
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(KDF)
            val bytes = factory.generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun readUriBytes(context: Context, uri: android.net.Uri): ByteArray {
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ImportException(Error.INVALID_FORMAT)
    }

    private fun intToBytes(v: Int): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte()
    )

    private fun bytesToInt(bytes: ByteArray): Int {
        if (bytes.size != 4) return -1
        return ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)
    }

    private fun base64Encode(bytes: ByteArray): String {
        return try {
            // Android API 26+ / JVM
            java.util.Base64.getEncoder().withoutPadding().encodeToString(bytes)
        } catch (_: Throwable) {
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }
    }

    private fun base64Decode(s: String): ByteArray {
        return try {
            java.util.Base64.getDecoder().decode(s)
        } catch (_: Throwable) {
            android.util.Base64.decode(s, android.util.Base64.DEFAULT)
        }
    }

    private class ImportException(val error: Error) : RuntimeException(error.name)

    private fun ByteArrayInputStream.readNBytesCompat(n: Int): ByteArray {
        val out = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = this.read(out, read, n - read)
            if (r <= 0) break
            read += r
        }
        if (read != n) throw ImportException(Error.INVALID_FORMAT)
        return out
    }

    private fun ByteArrayInputStream.readRemainingCompat(): ByteArray = this.readBytes()
}
