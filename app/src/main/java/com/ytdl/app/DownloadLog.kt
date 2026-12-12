package com.ytdl.app

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Small on-device download log. It records what yt-dlp reported so a failed download can be
 * diagnosed without adb: the user can open the log inside the app or export it as a .txt file.
 *
 * The log is intentionally plain text and capped in memory; it is also written to
 * Download/YouTubeDownloader/download-log.txt after every run (with a fallback to app storage).
 */
object DownloadLog {
    private const val MAX_LINES = 2000
    private const val LOG_FILE_NAME = "download-log.txt"

    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    fun log(message: String) {
        val ts = timeFormat.get().format(Date())
        val line = "[$ts] $message"
        synchronized(lock) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        // Mirror to Logcat too so adb users still see it.
        android.util.Log.d("YtdlDownload", message)
    }

    fun log(tag: String, message: String) = log("$tag: $message")

    fun logError(tag: String, message: String, throwable: Throwable? = null) {
        log("$tag: $message")
        if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = timeFormat.get().format(Date())
            synchronized(lock) {
                sw.toString().lineSequence().forEach { line ->
                    if (line.isNotBlank()) {
                        lines.addLast("[$ts] $tag:   $line")
                        while (lines.size > MAX_LINES) lines.removeFirst()
                    }
                }
            }
            android.util.Log.e("YtdlDownload", message, throwable)
        }
    }

    fun snapshot(maxLines: Int = Int.MAX_VALUE): String = synchronized(lock) {
        if (lines.isEmpty()) {
            "(no download log yet)"
        } else {
            val selected = if (lines.size <= maxLines) lines.toList() else lines.toList().takeLast(maxLines)
            selected.joinToString("\n")
        }
    }

    fun clear() {
        synchronized(lock) { lines.clear() }
        log("Log cleared")
    }

    fun logDeviceInfo(context: Context, ytdlpVersion: String?) {
        log("=== Download session ===")
        log("app=${context.packageName} version=${BuildConfigSafe.versionName(context)}")
        log("android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER} ${Build.MODEL}")
        log("abi=${Build.SUPPORTED_ABIS.joinToString()}")
        log("yt-dlp=$ytdlpVersion")
    }

    fun file(context: Context): File {
        val base = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YouTubeDownloader"
        )
        if (!base.exists()) base.mkdirs()
        return File(base, LOG_FILE_NAME)
    }

    /**
     * Writes the current log to Downloads/YouTubeDownloader/download-log.txt. If that public
     * folder is not writable (scoped storage), falls back to the app's own external files dir so
     * the log can still be shared. Returns null only if both locations fail.
     */
    fun export(context: Context): File? {
        val text = buildString {
            appendLine("YouTube 1080p Downloader - download log")
            appendLine("Exported: ${timeFormat.get().format(Date())}")
            appendLine()
            appendLine(snapshot())
        }

        val publicFile = runCatching {
            val out = file(context)
            out.writeText(text)
            out
        }.getOrNull()
        if (publicFile != null) return publicFile

        return runCatching {
            val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "logs").apply { mkdirs() }
            val out = File(dir, LOG_FILE_NAME)
            out.writeText(text)
            out
        }.getOrNull()
    }
}

/** Avoids a hard dependency on BuildConfig in places where it's awkward to reference. */
private object BuildConfigSafe {
    fun versionName(context: Context): String = runCatching {
        val pm = context.packageManager
        val info = pm.getPackageInfo(context.packageName, 0)
        info.versionName ?: "?"
    }.getOrDefault("?")
}
