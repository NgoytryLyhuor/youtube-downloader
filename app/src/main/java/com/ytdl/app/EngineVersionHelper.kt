package com.ytdl.app

import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Parses yt-dlp date-based version strings (e.g. "2026.12.12") and determines whether
 * the bundled/installed engine should show an update recommendation badge.
 */
object EngineVersionHelper {

    private val VERSION_REGEX = Regex("""^(\d{4})\.(\d{2})\.(\d{2})""")
    const val DEFAULT_MAX_AGE_DAYS = 60

    fun daysOld(version: String?, nowEpochMillis: Long = System.currentTimeMillis()): Int? {
        if (version.isNullOrBlank()) return null
        val match = VERSION_REGEX.find(version.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        val targetMillis = runCatching { cal.timeInMillis }.getOrNull() ?: return null
        val diffMillis = nowEpochMillis - targetMillis
        return TimeUnit.MILLISECONDS.toDays(diffMillis).toInt().coerceAtLeast(0)
    }

    fun isOutdated(
        version: String?,
        nowEpochMillis: Long = System.currentTimeMillis(),
        maxAgeDays: Int = DEFAULT_MAX_AGE_DAYS
    ): Boolean {
        val age = daysOld(version, nowEpochMillis) ?: return false
        return age >= maxAgeDays
    }
}
