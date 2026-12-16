package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class EngineVersionHelperTest {

    private fun utcMillis(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }.timeInMillis

    @Test
    fun daysOld_andIsOutdated_detectsFreshAndStaleVersions() {
        val now = utcMillis(2026, 12, 16)
        assertEquals(4, EngineVersionHelper.daysOld("2026.12.12", now))
        assertFalse(EngineVersionHelper.isOutdated("2026.12.12", now))

        assertEquals(60, EngineVersionHelper.daysOld("2026.10.17", now))
        assertTrue(EngineVersionHelper.isOutdated("2026.10.17", now))

        assertTrue(EngineVersionHelper.isOutdated("2025.11.12", now))
    }

    @Test
    fun daysOld_returnsNullOnMalformedOrEmptyVersion() {
        val now = utcMillis(2026, 12, 16)
        assertNull(EngineVersionHelper.daysOld(null, now))
        assertNull(EngineVersionHelper.daysOld("", now))
        assertNull(EngineVersionHelper.daysOld("dev-build", now))
        assertFalse(EngineVersionHelper.isOutdated("dev-build", now))
    }

    @Test
    fun daysOld_handlesNightlySuffix() {
        val now = utcMillis(2026, 12, 16)
        assertEquals(6, EngineVersionHelper.daysOld("2026.12.10.234512", now))
    }
}
