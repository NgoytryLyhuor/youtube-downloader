package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LibraryHelperTest {

    @Test
    fun filterAndSort_supportsAllFiltersAndSearch() {
        val now = 1_700_000_000_000L
        val tempDir = createTempDir("lib_test")
        try {
            val folder = File(tempDir, "MyFolder").apply { mkdirs() }
            val recentVideo = File(tempDir, "alpha.mp4").apply {
                writeBytes(ByteArray(100))
                setLastModified(now - 1_000L)
            }
            val oldVideo = File(tempDir, "beta.mp4").apply {
                writeBytes(ByteArray(300))
                setLastModified(now - LibraryHelper.RECENTLY_ADDED_WINDOW_MS - 10_000L)
            }
            val files = listOf(folder, recentVideo, oldVideo)

            assertEquals(3, LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.NEWEST, "", now).size)
            assertEquals(2, LibraryHelper.filterAndSort(files, LibraryFilter.VIDEOS, LibrarySort.NEWEST, "", now).size)
            assertEquals(listOf(folder), LibraryHelper.filterAndSort(files, LibraryFilter.FOLDERS, LibrarySort.NEWEST, "", now))
            assertEquals(listOf(recentVideo), LibraryHelper.filterAndSort(files, LibraryFilter.RECENTLY_ADDED, LibrarySort.NEWEST, "", now))
            assertEquals(listOf(oldVideo), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.NEWEST, "beta", now))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun filterAndSort_supportsAllSortModes() {
        val now = 1_700_000_000_000L
        val tempDir = createTempDir("lib_sort_test")
        try {
            val a = File(tempDir, "a.mp4").apply {
                writeBytes(ByteArray(100))
                setLastModified(now - 2_000L)
            }
            val b = File(tempDir, "b.mp4").apply {
                writeBytes(ByteArray(500))
                setLastModified(now - 1_000L)
            }
            val files = listOf(a, b)
            val durations = mapOf(a.absolutePath to 30_000L, b.absolutePath to 10_000L)

            assertEquals(listOf(b, a), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.NEWEST, "", now))
            assertEquals(listOf(a, b), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.OLDEST, "", now))
            assertEquals(listOf(a, b), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.NAME_ASC, "", now))
            assertEquals(listOf(b, a), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.NAME_DESC, "", now))
            assertEquals(listOf(b, a), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.SIZE_DESC, "", now))
            assertEquals(listOf(a, b), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.SIZE_ASC, "", now))
            assertEquals(listOf(a, b), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.DURATION_DESC, "", now) { durations[it.absolutePath] ?: 0L })
            assertEquals(listOf(b, a), LibraryHelper.filterAndSort(files, LibraryFilter.ALL, LibrarySort.DURATION_ASC, "", now) { durations[it.absolutePath] ?: 0L })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun viewMode_roundTripsFromPref() {
        assertEquals(LibraryViewMode.LIST, LibraryViewMode.fromPref("list"))
        assertEquals(LibraryViewMode.GRID, LibraryViewMode.fromPref("grid"))
        assertEquals(LibraryViewMode.LIST, LibraryViewMode.fromPref(null))
    }
}
