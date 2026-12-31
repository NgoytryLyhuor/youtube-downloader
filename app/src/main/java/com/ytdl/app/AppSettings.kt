package com.ytdl.app

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Thin wrapper around SharedPreferences for the app's toggles and appearance preferences.
 * Every getter reads the saved value immediately so a change made in the
 * Settings tab is picked up by the next download or player screen.
 */
object AppSettings {
    private const val PREFS_NAME = "ytdl_settings"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_PIP_ENABLED = "pip_enabled"
    private const val KEY_BATTERY_SAVER = "battery_saver"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_LANGUAGE = "app_language"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    private const val KEY_CACHED_ENGINE_VERSION = "cached_engine_version"
    private const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
    private const val KEY_BG_AUDIO_ENABLED = "bg_audio_enabled"
    private const val KEY_FOLDER_MODE = "folder_mode"
    private const val KEY_CUSTOM_SUBFOLDER = "custom_subfolder"
    private const val KEY_CUSTOM_FOLDER_PATH = "custom_folder_path"
    private const val KEY_LIBRARY_VIEW_MODE = "library_view_mode"

    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    const val LANG_EN = "en"
    const val LANG_KM = "km"

    const val FOLDER_MODE_FLAT = "flat"
    const val FOLDER_MODE_PLATFORM = "platform"
    const val FOLDER_MODE_CUSTOM = "custom"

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

    fun themeMode(context: Context): String =
        prefs(context).getString(KEY_THEME_MODE, THEME_DARK) ?: THEME_DARK

    fun setThemeMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode).commit()
        applyTheme(mode)
    }

    fun applyTheme(mode: String) {
        val nightMode = when (mode) {
            THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }

    fun language(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, LANG_EN) ?: LANG_EN

    fun setLanguage(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_LANGUAGE, lang).commit()
        applyLanguage(lang)
    }

    fun applyLanguage(lang: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
    }

    fun onboardingCompleted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ONBOARDING_COMPLETED, false)

    fun setOnboardingCompleted(context: Context, completed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
    }

    fun cachedEngineVersion(context: Context): String? =
        prefs(context).getString(KEY_CACHED_ENGINE_VERSION, null)?.takeIf { it.isNotBlank() }

    fun setCachedEngineVersion(context: Context, version: String) {
        prefs(context).edit().putString(KEY_CACHED_ENGINE_VERSION, version).apply()
    }

    fun lastSeenVersionCode(context: Context): Int =
        prefs(context).getInt(KEY_LAST_SEEN_VERSION_CODE, 0)

    fun setLastSeenVersionCode(context: Context, code: Int) {
        prefs(context).edit().putInt(KEY_LAST_SEEN_VERSION_CODE, code).apply()
    }

    fun bgAudioEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BG_AUDIO_ENABLED, false)

    fun setBgAudioEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BG_AUDIO_ENABLED, enabled).apply()
    }

    fun folderMode(context: Context): String =
        prefs(context).getString(KEY_FOLDER_MODE, FOLDER_MODE_FLAT) ?: FOLDER_MODE_FLAT

    fun setFolderMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_FOLDER_MODE, mode).apply()
    }

    fun customSubfolder(context: Context): String =
        prefs(context).getString(KEY_CUSTOM_SUBFOLDER, "") ?: ""

    fun setCustomSubfolder(context: Context, name: String) {
        prefs(context).edit().putString(KEY_CUSTOM_SUBFOLDER, name).apply()
    }

    fun customFolderPath(context: Context): String =
        prefs(context).getString(KEY_CUSTOM_FOLDER_PATH, "") ?: ""

    fun setCustomFolderPath(context: Context, path: String) {
        prefs(context).edit().putString(KEY_CUSTOM_FOLDER_PATH, path).apply()
    }

    fun libraryViewMode(context: Context): LibraryViewMode =
        LibraryViewMode.fromPref(prefs(context).getString(KEY_LIBRARY_VIEW_MODE, LibraryViewMode.LIST.prefValue))

    fun setLibraryViewMode(context: Context, mode: LibraryViewMode) {
        prefs(context).edit().putString(KEY_LIBRARY_VIEW_MODE, mode.prefValue).apply()
    }
}
