package com.ytdl.app

import android.content.Context

/**
 * Thin wrapper around SharedPreferences for the app's toggles.
 * Every getter reads the saved value immediately so a change made in the
 * Settings tab is picked up by the next download or player screen.
 */
object AppSettings {
    private const val PREFS_NAME = "ytdl_settings"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_PIP_ENABLED = "pip_enabled"
    private const val KEY_BATTERY_SAVER = "battery_saver"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun wifiOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_WIFI_ONLY, false)

    fun setWifiOnly(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY, value).apply()
    }

    fun pipEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_PIP_ENABLED, true)

    fun setPipEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_PIP_ENABLED, value).apply()
    }

    fun batterySaver(context: Context): Boolean = prefs(context).getBoolean(KEY_BATTERY_SAVER, false)

    fun setBatterySaver(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_BATTERY_SAVER, value).apply()
    }
}
