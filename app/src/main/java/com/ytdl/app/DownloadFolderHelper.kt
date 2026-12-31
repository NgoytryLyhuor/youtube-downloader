package com.ytdl.app

import java.io.File

/**
 * Pure helper for organizing downloads into subfolders (default flat, by platform,
 * or custom folder chosen by the user). Because yt-dlp executes natively on POSIX paths,
 * SAF document-tree URIs are mapped back to real filesystem paths when pointing to
 * primary external storage (e.g. `primary:Download/MyVideos`).
 */
object DownloadFolderHelper {

    private val INVALID_CHARS = Regex("""[\\/:*?"<>|]+""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun sanitizeSubfolderName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .replace(INVALID_CHARS, "_")
            .replace(MULTI_SPACE, " ")
            .trim('.', ' ', '_')
            .take(60)
    }

    /**
     * Resolves a SAF document-tree docId such as `primary:Download/FlowSave`
     * into a relative path under primary external storage, or null if it belongs
     * to a non-primary/cloud provider that yt-dlp cannot write to directly.
     */
    fun primaryTreeSubpath(treeDocumentId: String?): String? {
        if (treeDocumentId.isNullOrBlank()) return null
        val trimmed = treeDocumentId.trim()
        val sep = trimmed.indexOf(':')
        if (sep <= 0) return null
        val volume = trimmed.substring(0, sep)
        if (!volume.equals("primary", ignoreCase = true)) return null
        val rel = trimmed.substring(sep + 1).trim('/')
        return rel.ifEmpty { null }
    }

    fun resolveBaseDir(
        defaultBaseDir: File,
        mode: String,
        customFolderPath: String = "",
        customSubfolder: String = ""
    ): File {
        if (mode == AppSettings.FOLDER_MODE_CUSTOM) {
            if (customFolderPath.isNotBlank()) {
                val chosen = File(customFolderPath)
                if (chosen.isAbsolute) return chosen
            }
            val sub = sanitizeSubfolderName(customSubfolder)
            if (sub.isNotEmpty()) return File(defaultBaseDir, sub)
        }
        return defaultBaseDir
    }

    fun resolveTargetDir(
        defaultBaseDir: File,
        isPlaylist: Boolean,
        playlistTitle: String,
        sampleUrl: String?,
        mode: String,
        customFolderPath: String = "",
        customSubfolder: String = ""
    ): File {
        val base = resolveBaseDir(defaultBaseDir, mode, customFolderPath, customSubfolder)
        val platformDir = if (mode == AppSettings.FOLDER_MODE_PLATFORM) {
            val platform = YouTubeUrl.platformLabel(sampleUrl)
            if (platform.isNotEmpty()) File(base, platform) else base
        } else {
            base
        }
        return if (isPlaylist) {
            val folder = sanitizeSubfolderName(playlistTitle).ifEmpty { "Playlist" }
            File(platformDir, folder)
        } else {
            platformDir
        }
    }

    /**
     * Ensures [dir] exists, is a directory, and supports creating, writing, and deleting a file.
     * On Android 11+ / Android 16 Scoped Storage, `File.canWrite()` can return true even when
     * POSIX `open()` fails with ENOENT/EACCES, so a real probe file is required.
     */
    fun ensureWritableDir(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return false
            if (!dir.isDirectory) return false
            val probe = File(dir, ".flowsave_probe_${System.nanoTime()}.tmp")
            probe.writeBytes(byteArrayOf(1))
            val ok = probe.exists() && probe.length() == 1L
            probe.delete()
            ok
        }.getOrDefault(false)
    }
}
