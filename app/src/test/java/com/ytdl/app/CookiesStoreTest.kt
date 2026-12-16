package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookiesStoreTest {

    @Test
    fun looksLikeNetscapeCookies_acceptsValidFileAndHttpOnly() {
        val sample = """
            # Netscape HTTP Cookie File
            .instagram.com	TRUE	/	TRUE	1893456000	csrftoken	abc123
            #HttpOnly_.instagram.com	TRUE	/	TRUE	1893456000	sessionid	xyz789
        """.trimIndent()
        assertTrue(CookiesStore.looksLikeNetscapeCookies(sample))
        assertEquals(2, CookiesStore.countEntries(sample))
    }

    @Test
    fun looksLikeNetscapeCookies_rejectsEmptyOrNonCookieText() {
        assertFalse(CookiesStore.looksLikeNetscapeCookies(null))
        assertFalse(CookiesStore.looksLikeNetscapeCookies(""))
        assertFalse(CookiesStore.looksLikeNetscapeCookies("hello world\njust a text file"))
        assertEquals(0, CookiesStore.countEntries("not cookies"))
    }
}
