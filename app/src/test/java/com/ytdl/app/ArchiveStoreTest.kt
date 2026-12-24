package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchiveStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatLine_usesYtDlpFormat() {
        assertEquals("youtube dQw4w9WgXcQ", ArchiveStore.formatLine("dQw4w9WgXcQ"))
    }

    @Test
    fun parseId_handlesValidAndInvalidLines() {
        assertEquals("dQw4w9WgXcQ", ArchiveStore.parseId("youtube dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", ArchiveStore.parseId("  youtube   dQw4w9WgXcQ  "))
        assertNull(ArchiveStore.parseId(""))
        assertNull(ArchiveStore.parseId("   "))
        assertNull(ArchiveStore.parseId("# comment"))
        assertEquals("12345", ArchiveStore.parseId("vimeo 12345"))
        assertEquals("987654", ArchiveStore.parseId("tiktok 987654"))
        assertNull(ArchiveStore.parseId("youtube"))
    }

    @Test
    fun removeId_removesSingleEntryAndDeletesEmptyArchive() {
        val root = tempFolder.newFolder("archives")
        val dir = tempFolder.newFolder("downloads")
        ArchiveStore.archiveFile(root, dir).writeText("youtube aaa111\nyoutube bbb222\n")

        assertTrue(ArchiveStore.removeId(root, dir, "aaa111"))
        assertEquals(setOf("bbb222"), ArchiveStore.readIds(root, dir))

        assertTrue(ArchiveStore.removeId(root, dir, "bbb222"))
        assertFalse(ArchiveStore.archiveFile(root, dir).exists())
        assertFalse(ArchiveStore.removeId(root, dir, "missing"))
    }

    @Test
    fun archiveFile_isOutsideDownloadFolderAndUniquePerFolder() {
        val root = tempFolder.newFolder("archives")
        val playlists = tempFolder.newFolder("base")
        val first = File(playlists, "Stranded Deep")
        val second = File(playlists, "Another Playlist")

        val firstArchive = ArchiveStore.archiveFile(root, first)
        val secondArchive = ArchiveStore.archiveFile(root, second)

        assertEquals(root, firstArchive.parentFile)
        assertTrue(firstArchive.name.endsWith(".txt"))
        assertNotEquals(firstArchive.name, secondArchive.name)
        // The public download folder must never contain the archive: Android hides dot-files
        // and yt-dlp would fail with PermissionError on Android 11+.
        assertFalse(File(first, ".downloaded.txt").exists())
    }

    @Test
    fun readIds_readsExistingArchive() {
        val root = tempFolder.newFolder("archives")
        val dir = tempFolder.newFolder("playlist")
        ArchiveStore.archiveFile(root, dir).writeText(
            "youtube aaaaaaaaaaa\n# a comment\nyoutube bbbbbbbbbbb\n"
        )

        val ids = ArchiveStore.readIds(root, dir)

        assertEquals(setOf("aaaaaaaaaaa", "bbbbbbbbbbb"), ids)
        assertTrue(ArchiveStore.isArchived(root, dir, "aaaaaaaaaaa"))
        assertFalse(ArchiveStore.isArchived(root, dir, "ccccccccccc"))
        assertFalse(ArchiveStore.isArchived(root, dir, null))
    }

    @Test
    fun readIds_missingArchiveIsEmpty() {
        val root = tempFolder.newFolder("archives")
        val dir = tempFolder.newFolder("empty")
        assertTrue(ArchiveStore.readIds(root, dir).isEmpty())
    }

    @Test
    fun clearAll_removesEveryArchiveAndKeepsOtherFiles() {
        val root = tempFolder.newFolder("archives")
        val base = tempFolder.newFolder("base")
        val playlist = File(base, "Playlist")
        val single = File(base, "Single")
        ArchiveStore.archiveFile(root, base).writeText("youtube aaaaaaaaaaa\n")
        ArchiveStore.archiveFile(root, playlist).writeText("youtube bbbbbbbbbbb\n")
        ArchiveStore.archiveFile(root, single).writeText("youtube ccccccccccc\n")
        File(root, "notes.txt").writeText("also an archive candidate")
        File(root, "keep.bin").writeText("keep me")

        val removed = ArchiveStore.clearAll(root)

        assertEquals(4, removed)
        assertFalse(ArchiveStore.archiveFile(root, base).exists())
        assertFalse(ArchiveStore.archiveFile(root, playlist).exists())
        assertFalse(ArchiveStore.archiveFile(root, single).exists())
        assertFalse(File(root, "notes.txt").exists())
        assertTrue(File(root, "keep.bin").exists())
    }
}
