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
    const val BACKUP_VERSION = 1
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

    data class BackupPayload(
        val version: Int = BACKUP_VERSION,
        val createdAtMs: Long = System.currentTimeMillis(),
        val savedLinks: List<SavedLink> = emptyList(),
        val downloadHistory: List<HistoryEntry> = emptyList()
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
        val payload = BackupPayload(
            savedLinks = SavedLinkStore.load(context),
            downloadHistory = DownloadHistoryStore.load(context)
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
            try {
                SavedLinkStore.saveAll(context, finalSaved)
                DownloadHistoryStore.replaceAll(context, finalHistory)
            } catch (t: Throwable) {
                runCatching { SavedLinkStore.saveAll(context, prevSaved) }
                runCatching { DownloadHistoryStore.replaceAll(context, prevHistory) }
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
        if (version != BACKUP_VERSION) throw ImportException(Error.UNSUPPORTED_VERSION)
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
        // Explicitly no cookies / tokens / passwords.
        return root.toString()
    }

    private fun parsePayload(root: JSONObject): BackupPayload {
        val type = root.optString("type")
        val version = root.optInt("version", -1)
        if (type != "flowsave_privacy_backup" || version != BACKUP_VERSION) {
            if (version != BACKUP_VERSION) throw ImportException(Error.UNSUPPORTED_VERSION)
            throw ImportException(Error.INVALID_FORMAT)
        }
        val createdAtMs = root.optLong("createdAtMs", 0L)
        val savedArr = root.optJSONArray("savedLinks") ?: throw ImportException(Error.CORRUPTED)
        val histArr = root.optJSONArray("downloadHistory") ?: throw ImportException(Error.CORRUPTED)
        val saved = SavedLinkStore.fromJsonStrict(savedArr.toString()) ?: throw ImportException(Error.CORRUPTED)
        val history = DownloadHistoryStore.fromJsonStrict(histArr.toString()) ?: throw ImportException(Error.CORRUPTED)
        return BackupPayload(version = version, createdAtMs = createdAtMs, savedLinks = saved, downloadHistory = history)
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
