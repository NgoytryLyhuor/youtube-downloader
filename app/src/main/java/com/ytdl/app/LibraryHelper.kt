package com.ytdl.app

import java.io.File

enum class LibraryViewMode(val prefValue: String) {
    LIST("list"),
    GRID("grid");

    companion object {
        fun fromPref(value: String?): LibraryViewMode =
            if (value == GRID.prefValue) GRID else LIST
    }
}

enum class LibraryFilter {
    ALL,
    VIDEOS,
    FOLDERS,
    RECENTLY_ADDED
}

enum class LibrarySort {
    NEWEST,
    OLDEST,
    NAME_ASC,
    NAME_DESC,
    SIZE_DESC,
    SIZE_ASC,
    DURATION_DESC,
    DURATION_ASC
}

data class LibraryStats(
    val videoCount: Int = 0,
    val folderCount: Int = 0,
    val totalBytes: Long = 0L
)

object LibraryHelper {
    const val RECENTLY_ADDED_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

    fun filterAndSort(
        files: List<File>,
        filter: LibraryFilter,
        sort: LibrarySort,
        query: String,
        nowMs: Long = System.currentTimeMillis(),
        durationProvider: (File) -> Long = { 0L }
    ): List<File> {
        val trimmedQuery = query.trim().lowercase()
        val recentCutoff = nowMs - RECENTLY_ADDED_WINDOW_MS

        val filtered = files.filter { file ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.VIDEOS -> file.isFile
                LibraryFilter.FOLDERS -> file.isDirectory
                LibraryFilter.RECENTLY_ADDED -> file.isFile && file.lastModified() >= recentCutoff
            }
            val matchesQuery = trimmedQuery.isEmpty() || file.name.lowercase().contains(trimmedQuery)
            matchesFilter && matchesQuery
        }

        return when (sort) {
            LibrarySort.NEWEST ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenByDescending { it.lastModified() })
            LibrarySort.OLDEST ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.lastModified() })
            LibrarySort.NAME_ASC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            LibrarySort.NAME_DESC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenByDescending { it.name.lowercase() })
            LibrarySort.SIZE_DESC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenByDescending { it.length() })
            LibrarySort.SIZE_ASC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.length() })
            LibrarySort.DURATION_DESC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenByDescending {
                    if (it.isDirectory) 0L else durationProvider(it)
                }.thenByDescending { it.lastModified() })
            LibrarySort.DURATION_ASC ->
                filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy {
                    if (it.isDirectory) 0L else durationProvider(it)
                }.thenBy { it.lastModified() })
        }
    }

    fun computeStats(files: List<File>): LibraryStats {
        var videos = 0
        var folders = 0
        var bytes = 0L
        for (f in files) {
            if (f.isDirectory) {
                folders++
            } else if (f.isFile) {
                videos++
                bytes += f.length().coerceAtLeast(0L)
            }
        }
        return LibraryStats(videoCount = videos, folderCount = folders, totalBytes = bytes)
    }
}
