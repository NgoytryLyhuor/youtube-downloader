package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedLinkStoreTest {

    @Test
    fun roundTripJson_preservesFields() {
        val entries = listOf(
            SavedLink(
                id = "id-1",
                url = "https://www.youtube.com/watch?v=abc123def45",
                title = "My Video",
                thumbnailUrl = "https://i.ytimg.com/vi/abc123def45/mqdefault.jpg",
                durationText = "12:34",
                isPlaylist = false,
                itemCount = 0,
                platform = "YouTube",
                createdAtMs = 1700000000000L,
                previewState = SavedPreviewState.READY
            ),
            SavedLink(
                id = "id-2",
                url = "https://www.facebook.com/reel/123",
                title = "FB Reel",
                thumbnailUrl = null,
                durationText = "",
                isPlaylist = true,
                itemCount = 8,
                platform = "Facebook",
                createdAtMs = 1700000001000L,
                previewState = SavedPreviewState.FAILED
            )
        )

        val json = SavedLinkStore.toJson(entries)
        val parsed = SavedLinkStore.fromJson(json)

        assertEquals(2, parsed.size)
        // SavedLinkStore returns newest entries first (sorted descending by createdAtMs).
        val byId = parsed.associateBy { it.id }
        assertEquals("My Video", byId["id-1"]?.title)
        assertEquals("12:34", byId["id-1"]?.durationText)
        assertEquals(SavedPreviewState.READY, byId["id-1"]?.previewState)
        assertEquals("Facebook", byId["id-2"]?.platform)
        assertTrue(byId["id-2"]?.isPlaylist == true)
        assertEquals(8, byId["id-2"]?.itemCount)
        assertNull(byId["id-2"]?.thumbnailUrl)
        assertEquals(SavedPreviewState.FAILED, byId["id-2"]?.previewState)
    }

    @Test
    fun fromJson_handlesEmptyAndCorruptInput() {
        assertTrue(SavedLinkStore.fromJson(null).isEmpty())
        assertTrue(SavedLinkStore.fromJson("").isEmpty())
        assertTrue(SavedLinkStore.fromJson("{broken").isEmpty())
    }

    @Test
    fun normalizeUrl_canonicalizesYouTubeUrls() {
        val a = SavedLinkStore.normalizeUrl("https://www.youtube.com/watch?v=abc123def45&list=PL1")
        val b = SavedLinkStore.normalizeUrl("https://youtu.be/abc123def45")
        assertEquals("https://www.youtube.com/watch?v=abc123def45", a)
        assertEquals("https://www.youtube.com/watch?v=abc123def45", b)
        assertTrue(SavedLinkStore.sameLink(a, b))
    }

    @Test
    fun normalizeUrl_keepsNonYouTubeUrls() {
        val url = "https://www.facebook.com/reel/123/"
        assertEquals("https://www.facebook.com/reel/123", SavedLinkStore.normalizeUrl(url))
        assertFalse(SavedLinkStore.sameLink(url, "https://www.facebook.com/reel/456"))
    }

    @Test
    fun parseBatch_extractsMultipleSupportedLinks() {
        val input = "https://youtu.be/abc123def45 and also https://www.facebook.com/reel/123 and https://youtu.be/abc123def45"
        val parsed = YouTubeUrl.parseBatch(input)
        assertEquals(listOf("https://youtu.be/abc123def45", "https://www.facebook.com/reel/123"), parsed.validUrls)
        assertEquals(1, parsed.duplicateCount)
    }

    @Test
    fun fromJsonStrict_rejectsCorruptedEntries() {
        assertNull(SavedLinkStore.fromJsonStrict("{broken"))
        assertNull(SavedLinkStore.fromJsonStrict("[{\"title\":\"missing url\"}]"))
    }

    @Test
    fun mergeEntries_dedupesAndPreservesMetadata() {
        val existing = listOf(
            SavedLink(id = "1", url = "https://youtu.be/abc123def45", title = "Old", createdAtMs = 10, previewState = SavedPreviewState.PENDING)
        )
        val incoming = listOf(
            SavedLink(id = "2", url = "https://www.youtube.com/watch?v=abc123def45&list=PL1", title = "New", thumbnailUrl = "t", durationText = "1:00", platform = "YouTube", createdAtMs = 20, previewState = SavedPreviewState.READY)
        )
        val merged = SavedLinkStore.mergeEntries(existing, incoming)
        assertEquals(1, merged.size)
        assertEquals("New", merged[0].title)
        assertEquals("t", merged[0].thumbnailUrl)
        assertEquals("1:00", merged[0].durationText)
        assertEquals("YouTube", merged[0].platform)
        assertEquals(SavedPreviewState.READY, merged[0].previewState)
    }
}
