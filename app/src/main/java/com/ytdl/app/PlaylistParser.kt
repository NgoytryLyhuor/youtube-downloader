package com.ytdl.app

import org.json.JSONObject

data class VideoItem(
    val index: Int,
    val title: String,
    val url: String,
    val duration: String,
    val thumbnailUrl: String? = null,
    var isSelected: Boolean = true
)

data class InspectResult(
    val isPlaylist: Boolean,
    val title: String,
    val items: List<VideoItem>
)

object PlaylistParser {
    val QUALITY_OPTIONS = listOf("1080p", "720p", "2K (1440p)", "Best")

    const val FORMAT_1080P =
        "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/" +
            "bestvideo[height<=1080]+bestaudio/" +
            "best[height<=1080]/best"

    fun formatForQuality(quality: String): String {
        val height = when {
            quality.contains("720") -> "720"
            quality.contains("1440") || quality.contains("2K", ignoreCase = true) -> "1440"
            quality.equals("Best", ignoreCase = true) -> null
            else -> "1080"
        }
        return if (height == null) {
            "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
        } else {
            "bestvideo[height<=$height][ext=mp4]+bestaudio[ext=m4a]/" +
                "bestvideo[height<=$height]+bestaudio/" +
                "best[height<=$height]/best"
        }
    }

    fun sanitizeFilename(name: String, fallback: String = "playlist"): String {
        val cleaned = name
            .replace(Regex("""[<>:"/\\|?*\x00-\x1f]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.')
        return cleaned.ifEmpty { fallback }
    }

    fun formatDuration(seconds: Double?): String {
        if (seconds == null || seconds < 0) return "--:--"
        val total = seconds.toLong()
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val secs = total % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, secs)
        } else {
            "%02d:%02d".format(minutes, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        if (mb < 1024) return "%.1f MB".format(mb)
        val gb = mb / 1024.0
        return "%.2f GB".format(gb)
    }

    fun findNextVideoName(currentName: String, siblingNames: List<String>): String? {
        val sorted = siblingNames
            .filter { it.endsWith(".mp4", ignoreCase = true) }
            .sortedBy { it.lowercase() }
        val idx = sorted.indexOfFirst { it == currentName }
        return if (idx >= 0 && idx + 1 < sorted.size) sorted[idx + 1] else null
    }

    fun extractJsonObject(rawText: String): String {
        val trimmed = rawText.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }

    fun parseInspectJson(jsonText: String, fallbackUrl: String): InspectResult {
        val json = JSONObject(extractJsonObject(jsonText))
        val entries = json.optJSONArray("entries")
        if (entries != null && !json.isNull("entries")) {
            val items = mutableListOf<VideoItem>()
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val url = resolveEntryUrl(entry) ?: continue
                val idx = i + 1
                val title = entry.optString("title").ifBlank { "Video $idx" }
                val durStr = entry.optString("duration_string").ifBlank {
                    val dur = if (entry.has("duration") && !entry.isNull("duration")) {
                        entry.optDouble("duration", -1.0)
                    } else {
                        null
                    }
                    formatDuration(dur)
                }
                val thumbUrl = resolveThumbnailUrl(entry, url)
                items.add(VideoItem(index = idx, title = title, url = url, duration = durStr, thumbnailUrl = thumbUrl))
            }
            val playlistTitle = json.optString("title").ifBlank { "Playlist" }
            return InspectResult(isPlaylist = true, title = playlistTitle, items = items)
        }

        val title = json.optString("title").ifBlank { "Video" }
        val url = json.optString("webpage_url").ifBlank { fallbackUrl }
        val dur = if (json.has("duration") && !json.isNull("duration")) {
            json.optDouble("duration", -1.0)
        } else {
            null
        }
        val thumbUrl = resolveThumbnailUrl(json, url)
        return InspectResult(
            isPlaylist = false,
            title = title,
            items = listOf(VideoItem(index = 1, title = title, url = url, duration = formatDuration(dur), thumbnailUrl = thumbUrl))
        )
    }

    private fun resolveEntryUrl(entry: JSONObject): String? {
        val rawUrl = entry.optString("webpage_url").ifBlank { entry.optString("url") }
        if (rawUrl.startsWith("http")) return rawUrl
        val id = entry.optString("id").ifBlank { rawUrl }
        return if (id.isNotBlank()) "https://www.youtube.com/watch?v=$id" else null
    }

    private fun resolveThumbnailUrl(json: JSONObject, videoUrl: String): String? {
        val direct = json.optString("thumbnail").trim()
        if (direct.startsWith("http")) return direct

        val thumbs = json.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            for (i in thumbs.length() - 1 downTo 0) {
                val u = thumbs.optJSONObject(i)?.optString("url")?.trim()
                if (!u.isNullOrBlank() && u.startsWith("http")) return u
            }
        }

        val idFromJson = json.optString("id").trim()
        val ytId = when {
            idFromJson.matches(Regex("[A-Za-z0-9_-]{11}")) -> idFromJson
            else -> extractYouTubeId(videoUrl)
        }
        return ytId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
    }

    private fun extractYouTubeId(url: String): String? {
        val vParam = Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.getOrNull(1)
        if (vParam != null) return vParam
        val short = Regex("youtu\\.be/([A-Za-z0-9_-]{11})").find(url)?.groupValues?.getOrNull(1)
        if (short != null) return short
        return Regex("/shorts/([A-Za-z0-9_-]{11})").find(url)?.groupValues?.getOrNull(1)
    }
}
