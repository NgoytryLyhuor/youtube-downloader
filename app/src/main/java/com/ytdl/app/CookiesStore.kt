package com.ytdl.app

import android.content.Context
import java.io.File

/**
 * Privately stores an optional Netscape-format `cookies.txt` file inside app-private
 * storage (`filesDir/ytdlp-cookies.txt`) so yt-dlp can authenticate requests for
 * login-walled public Reels (e.g. Instagram) or restricted videos the user can view.
 */
object CookiesStore {

    private const val FILE_NAME = "ytdlp-cookies.txt"
    private const val MAX_BYTES = 5 * 1024 * 1024 // 5 MB safety limit

    fun cookieFile(context: Context): File = File(context.filesDir, FILE_NAME)

    fun activeFile(context: Context): File? {
        val file = cookieFile(context)
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    fun looksLikeNetscapeCookies(content: String?): Boolean {
        if (content.isNullOrBlank()) return false
        if (content.length > MAX_BYTES) return false
        var hasHeader = false
        var validLines = 0
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("# Netscape HTTP Cookie File", ignoreCase = true) ||
                line.startsWith("# HTTP Cookie File", ignoreCase = true)
            ) {
                hasHeader = true
                continue
            }
            val candidate = if (line.startsWith("#HttpOnly_", ignoreCase = true)) {
                line.removePrefix("#HttpOnly_")
            } else if (line.startsWith("#")) {
                continue
            } else {
                line
            }
            if (candidate.split('\t').size >= 7) {
                validLines++
            }
        }
        return validLines > 0 || (hasHeader && validLines > 0)
    }

    fun countEntries(content: String?): Int {
        if (content.isNullOrBlank()) return 0
        var count = 0
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val candidate = if (line.startsWith("#HttpOnly_", ignoreCase = true)) {
                line.removePrefix("#HttpOnly_")
            } else if (line.startsWith("#")) {
                continue
            } else {
                line
            }
            if (candidate.split('\t').size >= 7) count++
        }
        return count
    }

    fun save(context: Context, content: String): Int {
        val count = countEntries(content)
        val file = cookieFile(context)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        return count
    }

    fun clear(context: Context): Boolean {
        val file = cookieFile(context)
        return !file.exists() || file.delete()
    }

    fun activeCount(context: Context): Int {
        val file = activeFile(context) ?: return 0
        return runCatching { countEntries(file.readText(Charsets.UTF_8)) }.getOrDefault(0)
    }
}
