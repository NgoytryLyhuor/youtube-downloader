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
        assertEquals("id-1", parsed[0].id)
        assertEquals("My Video", parsed[0].title)
        assertEquals("12:34", parsed[0].durationText)
        assertEquals(SavedPreviewState.READY, parsed[0].previewState)
        assertEquals("Facebook", parsed[1].platform)
        assertTrue(parsed[1].isPlaylist)
        assertEquals(8, parsed[1].itemCount)
        assertNull(parsed[1].thumbnailUrl)
        assertEquals(SavedPreviewState.FAILED, parsed[1].previewState)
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
}
