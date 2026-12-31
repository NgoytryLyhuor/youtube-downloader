package com.ytdl.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLogSanitizerTest {

    @Test
    fun sanitize_redactsUrlQueryAndTokens() {
        val raw = "FETCH url=https://example.com/video?id=123&token=secret&sig=abc"
        val sanitized = DownloadLog.sanitize(raw)
        assertFalse(sanitized.contains("token=secret"))
        assertFalse(sanitized.contains("id=123"))
        assertFalse(sanitized.contains("https://example.com/video"))
        assertTrue(sanitized.contains("source_url=[REDACTED]"))
    }

    @Test
    fun sanitize_redactsCookieAndAuthorizationHeaders() {
        val raw = "Cookie: sessionid=abc123; csrftoken=xyz Authorization: Bearer topsecret"
        val sanitized = DownloadLog.sanitize(raw)
        assertFalse(sanitized.contains("abc123"))
        assertFalse(sanitized.contains("xyz"))
        assertFalse(sanitized.contains("topsecret"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun sanitize_redactsSensitiveKeyValuePairsAndPaths() {
        val raw = "password=hunter2 api_key=abc token=xyz path=C:\\Users\\me\\secret\\cookies.txt"
        val sanitized = DownloadLog.sanitize(raw)
        assertFalse(sanitized.contains("hunter2"))
        assertFalse(sanitized.contains("api_key=abc"))
        assertFalse(sanitized.contains("token=xyz"))
        assertFalse(sanitized.contains("C:\\Users\\me\\secret\\cookies.txt"))
        assertTrue(sanitized.contains("[REDACTED]") || sanitized.contains("[path-redacted]"))
    }

    @Test
    fun sanitize_keepsUsefulNonSensitiveInfo() {
        val raw = "START [1/2] title=My Video quality=1080p"
        val sanitized = DownloadLog.sanitize(raw)
        assertTrue(sanitized.contains("START [1/2]"))
        assertTrue(sanitized.contains("quality=1080p"))
    }
}
