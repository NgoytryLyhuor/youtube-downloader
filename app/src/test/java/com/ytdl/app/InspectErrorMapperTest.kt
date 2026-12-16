package com.ytdl.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectErrorMapperTest {

    @Test
    fun tiktok_403OrExtractorFailure_doesNotBlamePrivacy() {
        val msg = InspectErrorMapper.map(
            "https://vt.tiktok.com/ZM123456/",
            "ERROR: [TikTok] 123: Unable to extract webpage video data; please report this issue"
        )
        assertTrue(msg.contains("TikTok"))
        assertTrue(msg.contains("Update"))
        assertFalse(msg.lowercase().contains("private"))
    }

    @Test
    fun facebook_timeout_reportsNetworkError() {
        val msg = InspectErrorMapper.map(
            "https://fb.watch/abc123/",
            "ERROR: HTTPSConnectionPool: Read timed out."
        )
        assertTrue(msg.contains("Network error"))
        assertTrue(msg.contains("Facebook"))
        assertFalse(msg.lowercase().contains("private"))
    }

    @Test
    fun jsonException_reportsUnexpectedResponseInsteadOfPrivacy() {
        val msg = InspectErrorMapper.map(
            "https://www.facebook.com/share/v/abc/",
            "org.json.JSONException: Value null at entries cannot be converted to JSONArray"
        )
        assertTrue(msg.contains("unexpected response"))
        assertFalse(msg.lowercase().contains("private"))
    }

    @Test
    fun facebook_groupAndLoginAndExpired_areAccurate() {
        assertTrue(
            InspectErrorMapper.map("https://www.facebook.com/groups/1/posts/2/", "ERROR: group video")
                .contains("Group videos")
        )
        assertTrue(
            InspectErrorMapper.map("https://www.facebook.com/watch/?v=1", "ERROR: Link expired token")
                .contains("expired")
        )
        assertTrue(
            InspectErrorMapper.map("https://www.facebook.com/watch/?v=1", "ERROR: You must log in to continue")
                .contains("login")
        )
    }

    @Test
    fun instagramAndX_noVideoFormats_reportsPhotoOrSlideshow() {
        val ig = InspectErrorMapper.map(
            "https://www.instagram.com/p/abc/",
            "ERROR: No video formats found!"
        )
        assertTrue(ig.contains("Instagram"))
        assertTrue(ig.contains("photo") || ig.contains("slideshow"))

        val x = InspectErrorMapper.map(
            "https://x.com/user/status/123",
            "ERROR: [twitter] 123: No video formats found"
        )
        assertTrue(x.contains("X"))
        assertTrue(x.contains("No downloadable video"))
    }

    @Test
    fun instagram_loginOrRateLimit_explainsAnonymousBlockHonestly() {
        val msg = InspectErrorMapper.map(
            "https://www.instagram.com/reel/DdcgJZATSq6/",
            "ERROR: [Instagram] DdcgJZATSq6: Requested content is not available, rate-limit reached or login required. Use --cookies"
        )
        assertTrue(msg.contains("Instagram"))
        assertTrue(msg.contains("anonymous") || msg.contains("rate-limited"))
    }

    @Test
    fun unknownError_includesSanitizedReason() {
        val msg = InspectErrorMapper.map(
            "https://www.tiktok.com/@user/video/1",
            "WARNING: something\nERROR: Custom extractor message here"
        )
        assertTrue(msg.contains("TikTok error:"))
        assertTrue(msg.contains("Custom extractor message here"))
    }
}
