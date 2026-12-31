package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlayerPreferencesTest {

    @Test
    fun speeds_includeAllRequiredValuesAndLabels() {
        assertEquals(
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f),
            PlayerPreferences.SPEEDS
        )
        assertEquals("0.5x", PlayerPreferences.speedLabel(0.5f))
        assertEquals("0.75x", PlayerPreferences.speedLabel(0.75f))
        assertEquals("1x", PlayerPreferences.speedLabel(1.0f))
        assertEquals("1.25x", PlayerPreferences.speedLabel(1.25f))
        assertEquals("1.5x", PlayerPreferences.speedLabel(1.5f))
        assertEquals("2x", PlayerPreferences.speedLabel(2.0f))
    }

    @Test
    fun formatTimestamp_handlesMinutesAndHours() {
        assertEquals("0:00", PlayerPreferences.formatTimestamp(0L))
        assertEquals("1:05", PlayerPreferences.formatTimestamp(65_000L))
        assertEquals("12:34", PlayerPreferences.formatTimestamp(754_000L))
        assertEquals("1:01:01", PlayerPreferences.formatTimestamp(3_661_000L))
    }

    @Test
    fun formatTrackLabel_prefersLabelThenLanguageThenIndex() {
        assertEquals("English CC", PlayerPreferences.formatTrackLabel("English CC", "en", 0, Locale.US))
        assertEquals("French", PlayerPreferences.formatTrackLabel("und", "fr", 1, Locale.US))
        assertEquals(
            Locale("km").getDisplayLanguage(Locale.US),
            PlayerPreferences.formatTrackLabel("", "km", 2, Locale.US)
        )
        assertEquals("Track 3", PlayerPreferences.formatTrackLabel(null, null, 2, Locale.US))
        assertEquals("Track 1", PlayerPreferences.formatTrackLabel("und", "und", 0, Locale.US))
    }

    @Test
    fun subtitleCacheKey_isStableAndPathSpecific() {
        val key = PlayerPreferences.subtitleCacheKey("/storage/emulated/0/Download/YouTubeDownloader/a.mp4")
        assertEquals(key, PlayerPreferences.subtitleCacheKey("/storage/emulated/0/Download/YouTubeDownloader/a.mp4"))
        assertFalse(key == PlayerPreferences.subtitleCacheKey("/storage/emulated/0/Download/YouTubeDownloader/b.mp4"))
        assertTrue(key.matches(Regex("[0-9a-f]{32}")))
    }

    @Test
    fun subtitleFileValidation_andMimeType() {
        assertTrue(PlayerPreferences.isSupportedSubtitleFileName("movie.SRT"))
        assertTrue(PlayerPreferences.isSupportedSubtitleFileName("movie.vtt"))
        assertTrue(PlayerPreferences.isSupportedSubtitleFileName("ភាសាខ្មែរ.VTT"))
        assertFalse(PlayerPreferences.isSupportedSubtitleFileName("movie.mp4"))
        assertFalse(PlayerPreferences.isSupportedSubtitleFileName("movie.txt"))
        assertFalse(PlayerPreferences.isSupportedSubtitleFileName("movie.srt.exe"))
        assertFalse(PlayerPreferences.isSupportedSubtitleFileName("movie"))
        assertFalse(PlayerPreferences.isSupportedSubtitleFileName(""))
        assertEquals("application/x-subrip", PlayerPreferences.subtitleMimeType("movie.srt"))
        assertEquals("text/vtt", PlayerPreferences.subtitleMimeType("movie.VTT"))
        assertEquals(10 * 1024 * 1024, PlayerPreferences.MAX_EXTERNAL_SUBTITLE_BYTES)
    }

    @Test
    fun bookmarksJson_roundTrip_preservesFields() {
        val bookmarks = listOf(
            PlaybackBookmark(id = "b1", positionMs = 12_000L, title = "Intro", createdAtMs = 100L),
            PlaybackBookmark(id = "b2", positionMs = 65_000L, title = "Chorus", createdAtMs = 200L)
        )
        val json = PlayerPreferences.bookmarkJson(bookmarks)
        val parsed = PlayerPreferences.parseBookmarks(json)
        assertEquals(2, parsed.size)
        assertEquals("b1", parsed[0].id)
        assertEquals("Intro", parsed[0].title)
        assertEquals(12_000L, parsed[0].positionMs)
        assertEquals("b2", parsed[1].id)
        assertEquals("Chorus", parsed[1].title)
        assertEquals(65_000L, parsed[1].positionMs)
    }

    @Test
    fun parseBookmarks_rejectsCorruptedAndInvalidEntries() {
        assertTrue(PlayerPreferences.parseBookmarks(null).isEmpty())
        assertTrue(PlayerPreferences.parseBookmarks("{bad json").isEmpty())
        assertTrue(PlayerPreferences.parseBookmarks("[{\"title\":\"no position\"}]").isEmpty())
        val partial = PlayerPreferences.parseBookmarks(
            "[{\"positionMs\":5000,\"title\":\"ok\"},{\"positionMs\":-1,\"title\":\"bad\"}]"
        )
        assertEquals(1, partial.size)
        assertEquals(5_000L, partial[0].positionMs)
    }

    @Test
    fun addBookmark_dedupesNearbyPositionsAndSorts() {
        val existing = listOf(
            PlaybackBookmark(id = "b1", positionMs = 60_000L, title = "Section A", createdAtMs = 100L)
        )
        val merged = PlayerPreferences.addBookmark(existing, 60_500L, "Renamed", 200L)
        assertEquals(1, merged.size)
        assertEquals("Renamed", merged[0].title)

        val added = PlayerPreferences.addBookmark(merged, 10_000L, "", 300L)
        assertEquals(2, added.size)
        assertEquals(10_000L, added[0].positionMs)
        assertEquals("0:10", added[0].title)
    }

    @Test
    fun addBookmark_respectsCapacityLimit() {
        var bookmarks = emptyList<PlaybackBookmark>()
        for (i in 1..(PlayerPreferences.MAX_BOOKMARKS + 10)) {
            bookmarks = PlayerPreferences.addBookmark(bookmarks, i * 5_000L, "Point $i", i.toLong())
        }
        assertEquals(PlayerPreferences.MAX_BOOKMARKS, bookmarks.size)
        assertEquals(5_000L, bookmarks.first().positionMs)
    }
}
