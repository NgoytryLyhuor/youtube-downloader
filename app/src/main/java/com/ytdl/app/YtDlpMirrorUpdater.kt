package com.ytdl.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fallback updater for yt-dlp that downloads the official zipapp binary directly
 * from GitHub's non-API release redirect URL, bypassing GitHub REST API's
 * 60 req/hr per-IP rate limit that breaks youtubedl-android's default updater.
 */
object YtDlpMirrorUpdater {

    const val DIRECT_RELEASE_URL =
        "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"
    private const val MIN_VALID_BYTES = 100 * 1024L // real yt-dlp zipapp is > 2 MB

    data class UpdateResult(val success: Boolean, val message: String, val bytes: Long = 0L)

    /** Verifies the downloaded file starts with a Python zipapp (`PK`) or `#!` shebang. */
    fun isValidYtDlpBinary(header: ByteArray, totalBytes: Long): Boolean {
        if (totalBytes < MIN_VALID_BYTES || header.size < 2) return false
        val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() // "PK"
        val isShebang = header[0] == 0x23.toByte() && header[1] == 0x21.toByte() // "#!"
        return isZip || isShebang
    }

    /** Finds the existing `yt-dlp` binary inside youtubedl-android's internal packages directory. */
    fun findInstalledYtDlpFile(noBackupDir: File): File? {
        val standard = File(noBackupDir, "youtubedl-android/yt-dlp/yt-dlp")
        if (standard.isFile) return standard

        val alt = File(noBackupDir, "youtubedl-android/packages/yt-dlp/yt-dlp")
        if (alt.isFile) return alt

        val base = File(noBackupDir, "youtubedl-android")
        if (!base.isDirectory) return null
        return base.walkTopDown()
            .maxDepth(4)
            .firstOrNull { it.isFile && (it.name == "yt-dlp" || it.name == "yt-dlp.bin") }
    }

    fun downloadAndInstall(context: Context, releaseUrl: String = DIRECT_RELEASE_URL): UpdateResult {
        val target = findInstalledYtDlpFile(context.noBackupFilesDir)
            ?: return UpdateResult(false, "Could not locate installed yt-dlp binary.")

        val temp = File(context.cacheDir, "yt-dlp-update.tmp")
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(releaseUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "FlowSave-Android")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return UpdateResult(false, "Mirror returned HTTP $code")
            }
            conn.inputStream.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            val size = temp.length()
            val header = ByteArray(4)
            val read = temp.inputStream().use { it.read(header) }
            if (read < 2 || !isValidYtDlpBinary(header, size)) {
                temp.delete()
                return UpdateResult(false, "Downloaded file is not a valid yt-dlp binary.")
            }
            val backup = File(target.parentFile, "${target.name}.bak")
            if (backup.exists()) backup.delete()
            target.copyTo(backup, overwrite = true)
            temp.copyTo(target, overwrite = true)
            target.setExecutable(true, false)
            temp.delete()
            backup.delete()
            UpdateResult(true, "Updated via direct mirror", size)
        } catch (e: Exception) {
            temp.delete()
            UpdateResult(false, e.message ?: "Mirror update failed")
        } finally {
            conn?.disconnect()
        }
    }
}
