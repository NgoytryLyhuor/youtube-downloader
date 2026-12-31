package com.ytdl.app

import android.content.Context
import android.os.Build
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
 * Sensitive values (URLs/query params, tokens/cookies/auth/passwords) are centrally redacted
 * before storage, Logcat, or export.
 */
object DownloadLog {
    private const val MAX_LINES = 2000
    private const val LOG_FILE_NAME = "download-log.txt"

    private val lock = Any()
    private val lines = ArrayDeque<String>(MAX_LINES)
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    private val URL_REGEX = Regex("""(?i)\bhttps?://[^\s"'<>]+""")
    private val COOKIE_HEADER_REGEX = Regex("""(?i)(cookie\s*:\s*)([^\r\n]+)""")
    private val AUTH_HEADER_REGEX = Regex("""(?i)(authorization\s*:\s*)(bearer\s+)?([^\r\n]+)""")
    private val KV_SECRET_REGEX = Regex("""(?i)\b(password|passwd|pass|token|access_token|refresh_token|id_token|api_key|apikey|client_secret|secret|session|sessionid|csrf|xsrf|cookie|authorization|set-cookie)\b\s*[:=]\s*([^\s,;]+)""")
    private val PATH_REGEX = Regex("""(?i)([A-Z]:\\[^\s"'<>]+|/(?:storage|sdcard|data|proc|system|vendor|mnt|emulated|private)[^\s"'<>]*)""")

    fun log(message: String) {
        val safe = sanitize(message)
        val ts = timeFormat.get().format(Date())
        val line = "[$ts] $safe"
        synchronized(lock) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        // Mirror to Logcat too so adb users still see it.
        android.util.Log.d("YtdlDownload", safe)
    }

    fun log(tag: String, message: String) = log("$tag: $message")

    fun logError(tag: String, message: String, throwable: Throwable? = null) {
        log("$tag: $message")
        if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = timeFormat.get().format(Date())
            synchronized(lock) {
                sw.toString().lineSequence().forEach { rawLine ->
                    val line = sanitize(rawLine)
                    if (line.isNotBlank()) {
                        lines.addLast("[$ts] $tag:   $line")
                        while (lines.size > MAX_LINES) lines.removeFirst()
                    }
                }
            }
            android.util.Log.e("YtdlDownload", sanitize(message), sanitizeThrowable(throwable))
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

    /** Private export location (app-specific, not public Downloads). */
    fun privateExportFile(context: Context): File {
        val dir = File(context.cacheDir, "log-exports").apply { mkdirs() }
        return File(dir, LOG_FILE_NAME)
    }

    /**
     * Writes the current log to app-private cache storage for explicit user share/save.
     * Returns null only if writing fails.
     */
    fun export(context: Context): File? {
        val text = buildString {
            appendLine("FlowSave - download log")
            appendLine("Exported: ${timeFormat.get().format(Date())}")
            appendLine()
            appendLine(snapshot())
        }

        return runCatching {
            val dir = File(context.cacheDir, "log-exports").apply { mkdirs() }
            // Best-effort cleanup of stale exports to avoid leaving unnecessary temp files.
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.name != LOG_FILE_NAME && f.lastModified() < System.currentTimeMillis() - 24L * 60L * 60L * 1000L) {
                    runCatching { f.delete() }
                }
            }
            val out = File(dir, LOG_FILE_NAME)
            out.writeText(text)
            out
        }.getOrNull()
    }

    fun sanitize(message: String): String {
        if (message.isEmpty()) return message
        var out = message
        out = URL_REGEX.replace(out) { match -> redactUrl(match.value) }
        out = COOKIE_HEADER_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = AUTH_HEADER_REGEX.replace(out) { m ->
            val prefix = m.groupValues[1]
            val bearer = m.groupValues[2]
            if (bearer.isNotBlank()) "${prefix}Bearer [REDACTED]" else "${prefix}[REDACTED]"
        }
        out = KV_SECRET_REGEX.replace(out) { m -> "${m.groupValues[1]}=[REDACTED]" }
        out = PATH_REGEX.replace(out) { m -> redactPath(m.value) }
        return out
    }

    fun redactUrl(raw: String): String {
        val trimmed = raw.trimEnd('.', ',', ';', ')', ']', '}')
        return runCatching {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme ?: "url"
            val host = uri.host ?: return@runCatching "[$scheme url redacted]"
            val platform = platformForHost(host)
            "$platform source_url=[REDACTED]"
        }.getOrElse { "url=[REDACTED]" }
    }

    private fun platformForHost(host: String): String {
        val h = host.lowercase(Locale.US)
        return when {
            "youtube" in h || h == "youtu.be" -> "YouTube"
            "facebook" in h || h == "fb.watch" -> "Facebook"
            "tiktok" in h -> "TikTok"
            "instagram" in h -> "Instagram"
            h == "x.com" || "twitter" in h -> "X"
            else -> h.substringBefore(':')
        }
    }

    private fun redactPath(path: String): String {
        val normalized = path.replace('\\', '/')
        val name = normalized.substringAfterLast('/').ifBlank { "file" }
        val ext = name.substringAfterLast('.', "")
        val safeName = if (ext.isNotBlank() && ext.length <= 8) "*.${ext.lowercase(Locale.US)}" else "*"
        return "[path-redacted]/$safeName"
    }

    private fun sanitizeThrowable(throwable: Throwable): Throwable {
        val sanitized = Throwable(sanitize(throwable.message ?: throwable::class.java.simpleName))
        sanitized.stackTrace = throwable.stackTrace.map { el ->
            StackTraceElement(
                el.className,
                el.methodName,
                sanitize(el.fileName ?: "SourceFile"),
                el.lineNumber
            )
        }.toTypedArray()
        val cause = throwable.cause
        if (cause != null && cause !== throwable) {
            sanitized.initCause(sanitizeThrowable(cause))
        }
        return sanitized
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
