package com.ytdl.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadArtifactsTest {

    @Test
    fun staleArtifacts_matchYtDlpAndAria2Leftovers() {
        listOf(
            "22 - Title.f299.mp4",
            "22 - Title.f140.m4a",
            "22 - Title.f137.webm",
            "22 - Title.f299.mp4.part",
            "22 - Title.f299.mp4.part.aria2",
            "22 - Title.f299.mp4.ytdl",
            "22 - Title.f299.mp4.part-Frag12",
            "22 - Title.mp4.temp.mp4",
            "22 - Title.mp4.part"
        ).forEach { name ->
            assertTrue("$name should be treated as a stale artifact", DownloadArtifacts.isStaleArtifact(name))
        }
    }

    @Test
    fun finishedFilesAreNotStale() {
        listOf(
            "22 - Title.mp4",
            "22 - Title.mkv",
            "22 - Title.webm",
            "21 - Other.mp4",
            "Title.mp4"
        ).forEach { name ->
            assertFalse("$name must be kept", DownloadArtifacts.isStaleArtifact(name))
        }
    }

    @Test
    fun playlistPrefixScopesCleanupToOneItem() {
        assertTrue(DownloadArtifacts.belongsToItem("22 - Title.f299.mp4", "22 - ", "Title"))
        assertFalse(DownloadArtifacts.belongsToItem("21 - Title.f299.mp4", "22 - ", "Title"))
        assertFalse(DownloadArtifacts.belongsToItem("23 - Title.f299.mp4", "22 - ", "Title"))
        assertFalse(DownloadArtifacts.belongsToItem("22 - Title.mp4", "21 - ", "Title"))
    }

    @Test
    fun singleVideoUsesTitleHint() {
        assertTrue(DownloadArtifacts.belongsToItem("My Holiday Clip.f299.mp4", null, "My Holiday Clip"))
        assertFalse(DownloadArtifacts.belongsToItem("Different Video.f299.mp4", null, "My Holiday Clip"))
        // Too-short titles are never matched, so unrelated files cannot be deleted by accident.
        assertFalse(DownloadArtifacts.belongsToItem("abc.f299.mp4", null, "abc"))
    }

    @Test
    fun completedFileOfOneItemStaysWhileItsPartialIsStale() {
        assertFalse(DownloadArtifacts.isStaleArtifact("22 - Title.mp4"))
        assertTrue(
            DownloadArtifacts.isStaleArtifact("22 - Title.mp4.part") &&
                DownloadArtifacts.belongsToItem("22 - Title.mp4.part", "22 - ", "Title")
        )
    }
}
