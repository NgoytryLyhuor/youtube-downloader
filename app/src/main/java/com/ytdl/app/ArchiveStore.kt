package com.ytdl.app

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * Helpers for yt-dlp's download archive. The archive holds one `youtube <video-id>` line per
 * finished video, exactly like yt-dlp writes it. One archive per download folder means
 * re-downloading a playlist skips the videos that are already there, without touching other
 * folders.
 *
 * The archives live in the app's private storage (`files/download-archives/`), NOT inside
 * `Download/YouTubeDownloader/`. Android 11+ hides dot-files such as `.downloaded.txt` from
 * apps in shared storage, so keeping the archive there made yt-dlp fail with
 * `PermissionError: [Errno 13] Permission denied` before downloading anything.
 */
object ArchiveStore {
    private const val EXTRACTOR = "youtube"
    private const val ARCHIVE_DIR_NAME = "download-archives"
    private const val MAX_NAME_LENGTH = 40

    /** Per-app directory that stores all folder archives. Always writable by the app. */
    fun archiveDir(context: Context): File =
        File(context.filesDir, ARCHIVE_DIR_NAME).apply { if (!exists()) mkdirs() }

    /** Archive file for one download folder; the name stays readable and unique per path. */
    fun archiveFile(archiveRoot: File, targetDir: File): File {
        if (!archiveRoot.exists()) archiveRoot.mkdirs()
        return File(archiveRoot, archiveKey(targetDir) + ".txt")
    }

    fun archiveKey(targetDir: File): String {
        val readable = targetDir.name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('_', '.')
            .take(MAX_NAME_LENGTH)
            .ifBlank { "videos" }
        val hash = targetDir.absolutePath
            .lowercase(Locale.US)
            .hashCode()
            .toUInt()
            .toString(16)
        return "$readable-$hash"
    }

    fun formatLine(videoId: String): String = "$EXTRACTOR $videoId"

    /** Parses one archive line, returning the video id (or null for blank/comment lines). */
    fun parseId(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return null
        val space = trimmed.indexOf(' ')
        if (space <= 0) return null
        val id = trimmed.substring(space + 1).trim()
        if (id.isEmpty()) return null
        // Accept any extractor (youtube, facebook, tiktok, etc.). yt-dlp records the
        // extractor name; we key by ID for cross-platform skip/remove behavior.
        return id
    }

    fun readIds(archiveRoot: File, targetDir: File): Set<String> {
        val file = archiveFile(archiveRoot, targetDir)
        if (!file.isFile) return emptySet()
        return runCatching {
            file.readLines().mapNotNull { parseId(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun isArchived(archiveRoot: File, targetDir: File, videoId: String?): Boolean =
        videoId != null && videoId in readIds(archiveRoot, targetDir)

    /** Removes a single video ID from a folder archive. Returns true when a line was removed. */
    fun removeId(archiveRoot: File, targetDir: File, videoId: String?): Boolean {
        if (videoId.isNullOrBlank()) return false
        val file = archiveFile(archiveRoot, targetDir)
        if (!file.isFile) return false
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        val kept = lines.filterNot { parseId(it) == videoId }
        if (kept.size == lines.size) return false
        return runCatching {
            if (kept.isEmpty()) file.delete() else file.writeText(kept.joinToString("\n", postfix = "\n"))
            true
        }.getOrDefault(false)
    }

    /** Removes a video ID from all archives (used when target folder is unknown). */
    fun removeIdFromAll(archiveRoot: File, videoId: String?): Int {
        if (videoId.isNullOrBlank()) return 0
        val files = archiveRoot.listFiles() ?: return 0
        var removed = 0
        files.forEach { file ->
            if (!file.isFile || !file.extension.equals("txt", ignoreCase = true)) return@forEach
            val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
            val kept = lines.filterNot { parseId(it) == videoId }
            if (kept.size != lines.size) {
                runCatching {
                    if (kept.isEmpty()) file.delete() else file.writeText(kept.joinToString("\n", postfix = "\n"))
                }.onSuccess { removed++ }
            }
        }
        return removed
    }

    /** Deletes every download archive; returns how many files were removed. */
    fun clearAll(archiveRoot: File): Int {
        val files = archiveRoot.listFiles() ?: return 0
        var removed = 0
        files.forEach { file ->
            if (file.isFile && file.extension.equals("txt", ignoreCase = true) && file.delete()) {
                removed++
            }
        }
        return removed
    }
}
