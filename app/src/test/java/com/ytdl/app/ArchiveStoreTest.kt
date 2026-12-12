package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertNull(ArchiveStore.parseId("vimeo 12345"))
        assertNull(ArchiveStore.parseId("youtube"))
    }

    @Test
    fun readIds_readsExistingArchive() {
        val dir = tempFolder.newFolder("playlist")
        File(dir, ArchiveStore.ARCHIVE_FILE_NAME).writeText(
            "youtube aaaaaaaaaaa\n# a comment\nyoutube bbbbbbbbbbb\n"
        )

        val ids = ArchiveStore.readIds(dir)

        assertEquals(setOf("aaaaaaaaaaa", "bbbbbbbbbbb"), ids)
        assertTrue(ArchiveStore.isArchived(dir, "aaaaaaaaaaa"))
        assertFalse(ArchiveStore.isArchived(dir, "ccccccccccc"))
        assertFalse(ArchiveStore.isArchived(dir, null))
    }

    @Test
    fun readIds_missingArchiveIsEmpty() {
        val dir = tempFolder.newFolder("empty")
        assertTrue(ArchiveStore.readIds(dir).isEmpty())
    }

    @Test
    fun clearAll_removesEveryArchiveRecursively() {
        val base = tempFolder.newFolder("base")
        val playlist = File(base, "Playlist").apply { mkdirs() }
        val single = File(base, "Single").apply { mkdirs() }
        File(base, ArchiveStore.ARCHIVE_FILE_NAME).writeText("youtube aaaaaaaaaaa\n")
        File(playlist, ArchiveStore.ARCHIVE_FILE_NAME).writeText("youtube bbbbbbbbbbb\n")
        File(single, ArchiveStore.ARCHIVE_FILE_NAME).writeText("youtube ccccccccccc\n")
        File(single, "video.mp4").writeText("keep me")

        val removed = ArchiveStore.clearAll(base)

        assertEquals(3, removed)
        assertFalse(File(base, ArchiveStore.ARCHIVE_FILE_NAME).exists())
        assertFalse(File(playlist, ArchiveStore.ARCHIVE_FILE_NAME).exists())
        assertFalse(File(single, ArchiveStore.ARCHIVE_FILE_NAME).exists())
        assertTrue(File(single, "video.mp4").exists())
    }
}
