package com.ytdl.app

/**
 * Recognises files that yt-dlp and aria2 leave behind for one video while downloading or after
 * an interrupted attempt. These must be removed before a retry:
 *
 *  - A preallocated stream file like `22 - Title.f299.mp4` can have the full size of the video
 *    even though none of the bytes were written. yt-dlp then thinks the video is already
 *    downloaded, asks YouTube for bytes past the end and fails with `HTTP Error 416`.
 *  - A broken `.aria2` control file makes aria2 abort with `aria2c exited with code 1` before
 *    it downloads anything.
 *
 * The final merged file (`22 - Title.mp4`) does not match any of these rules and is never
 * touched.
 */
object DownloadArtifacts {
    private const val MIN_TITLE_HINT = 4

    // yt-dlp intermediate streams: .f299.mp4, .f140.m4a, .f137.webm ...
    private val INTERMEDIATE_STREAM = Regex("\\.f\\d+\\.[A-Za-z0-9]+$", RegexOption.IGNORE_CASE)

    /** True when the file is a partial download, control file or intermediate stream. */
    fun isStaleArtifact(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".part") ||
            lower.endsWith(".ytdl") ||
            lower.endsWith(".aria2") ||
            lower.contains(".part-frag") ||
            lower.contains(".temp.") ||
            INTERMEDIATE_STREAM.containsMatchIn(fileName)
    }

    /**
     * True when [fileName] belongs to [item]: playlist downloads use the `NN - ` prefix, single
     * videos fall back to a title hint so files of other videos are left alone.
     */
    fun belongsToItem(fileName: String, playlistPrefix: String?, titleHint: String): Boolean =
        if (playlistPrefix != null) {
            fileName.startsWith(playlistPrefix)
        } else {
            titleHint.length >= MIN_TITLE_HINT && fileName.contains(titleHint, ignoreCase = true)
        }
}
