package com.ytdl.app

import java.net.URI

/**
 * Maps raw yt-dlp/network/parser exceptions during URL inspection into accurate,
 * user-friendly messages without falsely claiming a public video is private.
 */
object InspectErrorMapper {

    fun map(url: String, rawError: String?): String {
        val host = runCatching { URI(url.trim()).host }.getOrNull()
        val platform = YouTubeUrl.platformLabel(url).ifEmpty { "This site" }
        val detail = rawError.orEmpty().lowercase()

        // 1. Network / timeout / DNS / TLS issues (never blame privacy)
        if ("timed out" in detail || "timeout" in detail || "unable to resolve host" in detail ||
            "connection reset" in detail || "connection refused" in detail || "network is unreachable" in detail ||
            "ssl" in detail || "certificate" in detail || "eof occurred" in detail
        ) {
            return "Network error while contacting $platform. Check your connection and try again."
        }

        // 2. Extractor outdated / bot-check / HTTP 403 / impersonation issues
        if ("unable to extract" in detail || "impersonat" in detail || "403" in detail ||
            "forbidden" in detail || "429" in detail || "too many requests" in detail ||
            "rate limit" in detail || "captcha" in detail || "blocked" in detail ||
            "please update" in detail || "report this issue" in detail || "signature" in detail ||
            "n challenge" in detail
        ) {
            return "$platform blocked or changed its format. Tap Update to refresh yt-dlp, then try again."
        }

        // 3. Parser / unexpected empty response
        if ("jsonexception" in detail || "end of input" in detail || "value null" in detail ||
            "cannot be converted" in detail || "no json" in detail
        ) {
            return "Received an unexpected response from $platform. Tap Update to refresh yt-dlp and try again."
        }

        // 4. Platform-specific content states
        if (YouTubeUrl.isFacebookHost(host)) {
            return when {
                "group" in detail -> "Group videos are not supported. Use a public Facebook video link."
                "expired" in detail || "token" in detail -> "This Facebook link has expired. Copy a fresh public link."
                "deleted" in detail || "not found" in detail || "404" in detail ->
                    "This Facebook video was deleted or could not be found."
                "country" in detail || "region" in detail || "geo" in detail ->
                    "This Facebook video is restricted in your region."
                "login" in detail || "sign in" in detail || "members-only" in detail ||
                    "requires authentication" in detail || "you must log in" in detail || "cookies" in detail ->
                    "Facebook asked for login to view this link. Try copying a direct public watch/reel URL."
                "private" in detail ->
                    "This Facebook video appears to be private or restricted."
                "no video formats" in detail || "no video" in detail ->
                    "No downloadable video found in this Facebook post (it may be a photo or text post)."
                "unsupported url" in detail ->
                    "This Facebook link type is not supported. Use a direct public watch or video link."
                else -> "Facebook error: ${shortReason(rawError)}"
            }
        }

        if (YouTubeUrl.isTikTokHost(host) || YouTubeUrl.isInstagramHost(host) || YouTubeUrl.isXHost(host)) {
            return when {
                "deleted" in detail || "removed" in detail || "not found" in detail || "404" in detail ->
                    "This $platform video was deleted or could not be found."
                "country" in detail || "region" in detail || "geo" in detail ->
                    "This $platform video is restricted in your region."
                "login" in detail || "sign in" in detail || "requires authentication" in detail || "cookies" in detail ->
                    if (YouTubeUrl.isInstagramHost(host)) {
                        "Instagram blocked anonymous access or rate-limited this IP (even for public Reels). Try again later on another network (Wi-Fi/4G)."
                    } else {
                        "$platform asked for login for this link. Try updating yt-dlp or use a direct public video link."
                    }
                "private" in detail ->
                    "This $platform post appears to be private or restricted."
                "no video formats" in detail || "no video" in detail ->
                    "No downloadable video found in this $platform post (it may be a photo or slideshow)."
                "unsupported url" in detail ->
                    "This $platform link type is not supported. Use a direct public video/reel link."
                else -> "$platform error: ${shortReason(rawError)}"
            }
        }

        return when {
            "private" in detail || "members-only" in detail || "sign in" in detail ->
                "This video is private or requires sign-in."
            "not available" in detail || "geo" in detail || "country" in detail ->
                "This video is not available in your region."
            "removed" in detail || "deleted" in detail || "unavailable" in detail ->
                "This video was deleted or is no longer available."
            "no video formats" in detail ->
                "No downloadable video found at this link."
            else -> "Could not read link: ${shortReason(rawError)}"
        }
    }

    /** Picks the most informative single line (preferring ERROR: lines from yt-dlp). */
    fun shortReason(rawError: String?): String {
        val lines = rawError.orEmpty()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val errorLine = lines.lastOrNull {
            it.contains("error", ignoreCase = true) || it.contains("exception", ignoreCase = true)
        }
        val picked = (errorLine ?: lines.lastOrNull() ?: "Unknown error")
            .replace(Regex("""^ERROR:\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
        return picked.take(140)
    }
}
