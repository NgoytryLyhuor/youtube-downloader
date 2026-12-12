package com.ytdl.app

import java.io.File

/**
 * Helpers for yt-dlp's download archive. The archive lives inside each download
 * folder as `.downloaded.txt` and holds one `youtube <video-id>` line per finished
 * video, exactly like yt-dlp writes it. Keeping it per folder means re-downloading a
 * playlist skips the videos that are already there, without touching other folders.
 */
object ArchiveStore {
    const val ARCHIVE_FILE_NAME = ".downloaded.txt"
    private const val EXTRACTOR = "youtube"

    fun archiveFile(targetDir: File): File = File(targetDir, ARCHIVE_FILE_NAME)

    fun formatLine(videoId: String): String = "$EXTRACTOR $videoId"

    /** Parses one archive line, returning the video id (or null for blank/comment lines). */
    fun parseId(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return null
        val space = trimmed.indexOf(' ')
        if (space <= 0) return null
        val extractor = trimmed.substring(0, space)
        val id = trimmed.substring(space + 1).trim()
        if (id.isEmpty()) return null
        return if (extractor.equals(EXTRACTOR, ignoreCase = true)) id else null
    }

    fun readIds(targetDir: File): Set<String> {
        val file = archiveFile(targetDir)
        if (!file.isFile) return emptySet()
        return runCatching {
            file.readLines().mapNotNull { parseId(it) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun isArchived(targetDir: File, videoId: String?): Boolean =
        videoId != null && videoId in readIds(targetDir)

    /** Deletes every download archive below [baseDir]; returns how many files were removed. */
    fun clearAll(baseDir: File): Int {
        if (!baseDir.isDirectory) return 0
        var removed = 0
        baseDir.walkTopDown().forEach { file ->
            if (file.isFile && file.name == ARCHIVE_FILE_NAME && file.delete()) {
                removed++
            }
        }
        return removed
    }
}
