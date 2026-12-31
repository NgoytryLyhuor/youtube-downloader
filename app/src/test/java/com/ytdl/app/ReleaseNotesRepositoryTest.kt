package com.ytdl.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesRepositoryTest {

    @Test
    fun shouldShowAutomatically_handlesFirstLaunchUpgradeAndActiveDownload() {
        // Fresh install of v6 (lastSeen == 0, isExistingUser == false) -> do not show
        assertFalse(ReleaseNotesRepository.shouldShowAutomatically(0, 6, isDownloadRunning = false, isExistingUser = false))
        // Existing v5 user upgrading to v6 without saved lastSeen -> show
        assertTrue(ReleaseNotesRepository.shouldShowAutomatically(0, 6, isDownloadRunning = false, isExistingUser = true))
        // Existing v5 user upgrading to v6 while download is active -> defer
        assertFalse(ReleaseNotesRepository.shouldShowAutomatically(0, 6, isDownloadRunning = true, isExistingUser = true))
        // Upgrade from v5 to v6 when idle -> show
        assertTrue(ReleaseNotesRepository.shouldShowAutomatically(5, 6, isDownloadRunning = false))
        // Upgrade from v6 to future v7 -> show
        assertTrue(ReleaseNotesRepository.shouldShowAutomatically(6, 7, isDownloadRunning = false))
        // Same version -> do not show
        assertFalse(ReleaseNotesRepository.shouldShowAutomatically(6, 6, isDownloadRunning = false))
    }

    @Test
    fun releaseForVersion_returnsLatestFallbackForUnknownVersion() {
        val latest = ReleaseNotesRepository.latestRelease()
        assertEquals(latest.versionCode, ReleaseNotesRepository.releaseForVersion(999).versionCode)
        assertTrue(latest.highlights.isNotEmpty())
    }

    @Test
    fun hasUnseenUpdate_detectsUpgradeOnly() {
        assertFalse(ReleaseNotesRepository.hasUnseenUpdate(0, 5))
        assertTrue(ReleaseNotesRepository.hasUnseenUpdate(3, 5))
        assertFalse(ReleaseNotesRepository.hasUnseenUpdate(5, 5))
    }
}
