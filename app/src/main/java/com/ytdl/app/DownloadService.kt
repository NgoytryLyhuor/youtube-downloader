package com.ytdl.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.Serializable

data class DownloadTaskItem(
    val index: Int,
    val title: String,
    val url: String
) : Serializable

data class DownloadProgressState(
    val isRunning: Boolean = false,
    val progress: Int = 0,
    val statusText: String = ""
)

object DownloadStateHolder {
    private val _state = MutableStateFlow(DownloadProgressState())
    val state: StateFlow<DownloadProgressState> = _state

    fun update(isRunning: Boolean, progress: Int, statusText: String) {
        _state.value = DownloadProgressState(isRunning, progress, statusText)
    }
}

class DownloadService : Service() {

    companion object {
        const val CHANNEL_ID = "ytdl_downloads"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_ITEMS = "extra_items"
        const val EXTRA_TARGET_DIR = "extra_target_dir"
        const val EXTRA_IS_PLAYLIST = "extra_is_playlist"
        const val EXTRA_QUALITY = "extra_quality"

        fun start(
            context: Context,
            items: ArrayList<DownloadTaskItem>,
            targetDir: File,
            isPlaylist: Boolean,
            quality: String
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_ITEMS, items)
                putExtra(EXTRA_TARGET_DIR, targetDir.absolutePath)
                putExtra(EXTRA_IS_PLAYLIST, isPlaylist)
                putExtra(EXTRA_QUALITY, quality)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    @Suppress("UNCHECKED_CAST")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val items = intent?.getSerializableExtra(EXTRA_ITEMS) as? ArrayList<DownloadTaskItem>
        val targetPath = intent?.getStringExtra(EXTRA_TARGET_DIR)
        val isPlaylist = intent?.getBooleanExtra(EXTRA_IS_PLAYLIST, false) ?: false
        val quality = intent?.getStringExtra(EXTRA_QUALITY) ?: "1080p"

        if (items.isNullOrEmpty() || targetPath.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val targetDir = File(targetPath).apply { mkdirs() }
        startForeground(NOTIFICATION_ID, buildNotification("Starting $quality download...", 0, true))
        acquireWakeLock()

        activeJob?.cancel()
        activeJob = serviceScope.launch {
            runDownloads(items, targetDir, isPlaylist, quality)
        }
        return START_NOT_STICKY
    }

    private fun runDownloads(
        items: List<DownloadTaskItem>,
        targetDir: File,
        isPlaylist: Boolean,
        quality: String
    ) {
        val formatSelector = PlaylistParser.formatForQuality(quality)
        val failed = mutableListOf<String>()
        val total = items.size

        items.forEachIndexed { idx, item ->
            val step = idx + 1
            val startMsg = "[$step/$total] Downloading ($quality): ${item.title}"
            DownloadStateHolder.update(true, 0, startMsg)
            updateNotification(startMsg, 0, true)

            val template = if (isPlaylist) {
                "%02d - %%(title)s.%%(ext)s".format(item.index)
            } else {
                "%(title)s.%(ext)s"
            }

            val request = YoutubeDLRequest(item.url).apply {
                addOption("-f", formatSelector)
                addOption("--merge-output-format", "mp4")
                addOption("--no-playlist")
                addOption("--downloader", "libaria2c.so")
                addOption("--external-downloader-args", "aria2c:\"-x 8 -s 8 -k 1M --summary-interval=1\"")
                addOption("--concurrent-fragments", "4")
                addOption("--http-chunk-size", "10M")
                addOption("--retries", "10")
                addOption("--fragment-retries", "10")
                addOption("-o", File(targetDir, template).absolutePath)
            }

            try {
                YoutubeDL.getInstance().execute(request, null) { progress, etaInSeconds, line ->
                    if (progress >= 0f) {
                        val pct = progress.toInt().coerceIn(0, 100)
                        val msg = "[$step/$total] ${item.title}\n$pct% (ETA ${etaInSeconds}s)"
                        DownloadStateHolder.update(true, pct, msg)
                        updateNotification("[$step/$total] ${item.title}", pct, false)
                    } else if (line.isNotBlank()) {
                        DownloadStateHolder.update(true, 0, "[$step/$total] $line")
                    }
                }
            } catch (e: Exception) {
                failed.add(item.title)
            }
        }

        targetDir.listFiles()?.forEach { file ->
            MediaScannerConnection.scanFile(this@DownloadService, arrayOf(file.absolutePath), null, null)
        }

        val doneMsg = if (failed.isEmpty()) {
            "Done! Open 'My Folders' tab to watch your ${items.size} video(s)."
        } else {
            "Finished with ${failed.size} error(s). Check 'My Folders' tab."
        }
        DownloadStateHolder.update(false, 100, doneMsg)
        updateNotification(doneMsg, 100, false, ongoing = false)

        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun buildNotification(
        text: String,
        progress: Int,
        indeterminate: Boolean,
        ongoing: Boolean = true
    ) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("YouTube 1080p Downloader")
        .setContentText(text)
        .setOngoing(ongoing)
        .setOnlyAlertOnce(true)
        .setProgress(100, progress, indeterminate)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun updateNotification(
        text: String,
        progress: Int,
        indeterminate: Boolean,
        ongoing: Boolean = true
    ) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text, progress, indeterminate, ongoing))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Video Downloads",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytdl:downloadLock").apply {
            acquire(6 * 60 * 60 * 1000L) // up to 6 hours for long livestreams
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseWakeLock()
        serviceScope.cancel()
    }
}
