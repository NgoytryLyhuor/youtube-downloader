package com.ytdl.app

import android.app.Application
import android.util.Log
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException

class YtdlApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.applyTheme(AppSettings.themeMode(this))
        AppSettings.applyLanguage(AppSettings.language(this))
        try {
            YoutubeDL.getInstance().init(this)
            FFmpeg.getInstance().init(this)
            Aria2c.getInstance().init(this)
        } catch (e: YoutubeDLException) {
            Log.e("YtdlApp", "Failed to initialize yt-dlp/ffmpeg/aria2c", e)
        }
    }
}
