package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DownloadFolderHelperTest {

    @Test
    fun sanitizeSubfolderName_removesInvalidChars() {
        assertEquals("My_Playlist_2026", DownloadFolderHelper.sanitizeSubfolderName(" My:Playlist/2026* "))
        assertEquals("", DownloadFolderHelper.sanitizeSubfolderName("   "))
        assertEquals("", DownloadFolderHelper.sanitizeSubfolderName(null))
    }

    @Test
    fun primaryTreeSubpath_mapsPrimaryVolumeOnly() {
        assertEquals("Download/FlowSave", DownloadFolderHelper.primaryTreeSubpath("primary:Download/FlowSave"))
        assertEquals("Movies/Saved", DownloadFolderHelper.primaryTreeSubpath("PRIMARY:Movies/Saved/"))
        assertNull(DownloadFolderHelper.primaryTreeSubpath("1234-5678:Movies"))
        assertNull(DownloadFolderHelper.primaryTreeSubpath("com.google.android.apps.docs:root"))
        assertNull(DownloadFolderHelper.primaryTreeSubpath("primary:"))
        assertNull(DownloadFolderHelper.primaryTreeSubpath(null))
    }

    @Test
    fun resolveTargetDir_flatAndPlatformAndCustom() {
        val base = File("/storage/emulated/0/Download/YouTubeDownloader")

        val flat = DownloadFolderHelper.resolveTargetDir(
            defaultBaseDir = base,
            isPlaylist = false,
            playlistTitle = "Test",
            sampleUrl = "https://www.tiktok.com/@user/video/123",
            mode = AppSettings.FOLDER_MODE_FLAT
        )
        assertEquals(base.path, flat.path)

        val byPlatform = DownloadFolderHelper.resolveTargetDir(
            defaultBaseDir = base,
            isPlaylist = false,
            playlistTitle = "Test",
            sampleUrl = "https://www.tiktok.com/@user/video/123",
            mode = AppSettings.FOLDER_MODE_PLATFORM
        )
        assertEquals(File(base, "TikTok").path, byPlatform.path)

        val byPlatformPlaylist = DownloadFolderHelper.resolveTargetDir(
            defaultBaseDir = base,
            isPlaylist = true,
            playlistTitle = "My Mix",
            sampleUrl = "https://x.com/user/status/12345",
            mode = AppSettings.FOLDER_MODE_PLATFORM
        )
        assertEquals(File(File(base, "X"), "My Mix").path, byPlatformPlaylist.path)

        val customPath = File(System.getProperty("user.dir"), "Movies/FlowSave")
        val custom = DownloadFolderHelper.resolveTargetDir(
            defaultBaseDir = base,
            isPlaylist = false,
            playlistTitle = "Ignored",
            sampleUrl = "https://www.instagram.com/reel/abc/",
            mode = AppSettings.FOLDER_MODE_CUSTOM,
            customFolderPath = customPath.path
        )
        assertEquals(customPath.path, custom.path)
    }
}
