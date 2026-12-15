package com.ytdl.app

import java.net.URI
import java.net.URLDecoder

/**
 * Helpers for the Android share flow and download archive. The extractor accepts
 * supported public YouTube and Facebook links; the archive id remains YouTube-only.
 */
object YouTubeUrl {
    private val URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,}$")
    private val PATH_PREFIXES = setOf("shorts", "live", "embed", "v", "e")

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com"
    )
    private val FACEBOOK_HOSTS = setOf("facebook.com", "www.facebook.com", "m.facebook.com", "fb.watch")

    private val TRAILING_PUNCTUATION = charArrayOf(
        ',', '.', ';', ':', '!', '?', ')', ']', '}', '>', '"', '\''
    )

    fun isYouTubeHost(host: String?): Boolean =
        host != null && YOUTUBE_HOSTS.contains(host.lowercase())

    fun isFacebookHost(host: String?): Boolean =
        host != null && FACEBOOK_HOSTS.contains(host.lowercase())

    fun isSupportedHost(host: String?): Boolean = isYouTubeHost(host) || isFacebookHost(host)

    /** Returns the first supported URL inside shared text. */
    fun extractFirst(text: String?): String? {
        if (text.isNullOrBlank()) return null
        for (match in URL_REGEX.findAll(text)) {
            val candidate = match.value.trimEnd(*TRAILING_PUNCTUATION)
            val host = runCatching { URI(candidate).host }.getOrNull()
            if (isSupportedHost(host)) return candidate
        }
        return null
    }

    fun extractAll(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return URL_REGEX.findAll(text).mapNotNull { match ->
            val candidate = match.value.trimEnd(*TRAILING_PUNCTUATION)
            val host = runCatching { URI(candidate).host }.getOrNull()
            candidate.takeIf { isSupportedHost(host) }
        }.distinct().toList()
    }

    /** Extracts the YouTube video id from watch, youtu.be, shorts, live, embed or v URLs. */
    fun videoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (!isYouTubeHost(host)) return null

        val segments = uri.path.orEmpty()
            .split('/')
            .filter { it.isNotEmpty() }

        if (host.endsWith("youtu.be")) {
            return segments.firstOrNull()?.takeIf { VIDEO_ID.matches(it) }
        }

        parseQuery(uri.query)["v"]?.takeIf { VIDEO_ID.matches(it) }?.let { return it }

        if (segments.size >= 2) {
            val prefix = segments[0].lowercase()
            if (prefix in PATH_PREFIXES) {
                return segments[1].takeIf { VIDEO_ID.matches(it) }
            }
        }
        return null
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        val values = HashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val separator = pair.indexOf('=')
            val rawKey = if (separator >= 0) pair.substring(0, separator) else pair
            val rawValue = if (separator >= 0) pair.substring(separator + 1) else ""
            val key = decode(rawKey)
            if (key.isNotEmpty() && !values.containsKey(key)) {
                values[key] = decode(rawValue)
            }
        }
        return values
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
