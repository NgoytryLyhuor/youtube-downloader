package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class StorageInspectorTest {

    @Test
    fun scan_andClean_handlesCompletedVideosAndStaleArtifactsSafely() {
        val root = createTempDirectory("flowsave-storage-test").toFile()
        try {
            val mp4 = File(root, "cool_video.mp4").apply { writeBytes(ByteArray(1024)) }
            val subDir = File(root, "Playlist").apply { mkdirs() }
            val playlistMp4 = File(subDir, "01 - Ep1.mp4").apply { writeBytes(ByteArray(2048)) }
            val trashed = File(root, ".trashed-123-old.mp4").apply { writeBytes(ByteArray(512)) }
            val part = File(root, "broken.mp4.part").apply { writeBytes(ByteArray(400)) }
            val aria2 = File(subDir, "02 - Ep2.mp4.aria2").apply { writeBytes(ByteArray(100)) }
            val stream = File(subDir, "02 - Ep2.f299.mp4").apply { writeBytes(ByteArray(300)) }

            val before = StorageInspector.scan(root, includeFreeSpace = false)
            assertEquals(2, before.videoCount)
            assertEquals(3072L, before.downloadBytes)
            assertEquals(3, before.staleCount)
            assertEquals(800L, before.staleBytes)

            val (removed, freed) = StorageInspector.cleanStaleArtifacts(root)
            assertEquals(3, removed)
            assertEquals(800L, freed)

            assertTrue(mp4.exists())
            assertTrue(playlistMp4.exists())
            assertTrue(trashed.exists())
            assertFalse(part.exists())
            assertFalse(aria2.exists())
            assertFalse(stream.exists())

            val after = StorageInspector.scan(root, includeFreeSpace = false)
            assertEquals(2, after.videoCount)
            assertEquals(0, after.staleCount)
            assertEquals(0L, after.staleBytes)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun scan_missingDirectory_returnsZeros() {
        val missing = File("non-existent-flowsave-dir-xyz")
        val summary = StorageInspector.scan(missing, includeFreeSpace = false)
        assertEquals(StorageSummary(), summary)
        assertEquals(0 to 0L, StorageInspector.cleanStaleArtifacts(missing))
    }
}
