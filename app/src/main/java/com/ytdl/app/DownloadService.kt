package com.ytdl.app

import android.app.ActivityManager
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.Serializable
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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

        // yt-dlp's built-in aria2c wrapper already uses -x16 -s16 --min-split-size 1M
        // --file-allocation=none, so no custom aria2 args are needed.
        private const val FRAGMENT_CONCURRENCY = "8"

        // Parallel videos for playlists. Each worker runs its own yt-dlp/aria2 process, so
        // 2 workers roughly doubles throughput without starving the phone.
        private const val MAX_PARALLEL_PLAYLIST_DOWNLOADS = 2
        private const val NOTIFICATION_INTERVAL_MS = 800L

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

    private suspend fun runDownloads(
        items: List<DownloadTaskItem>,
        targetDir: File,
        isPlaylist: Boolean,
        quality: String
    ) {
        val formatSelector = PlaylistParser.formatForQuality(quality)
        val failed: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val activeProgress = ConcurrentHashMap<Int, Int>()
        val finishedCount = AtomicInteger(0)
        val lastNotificationAt = AtomicLong(0L)
        val total = items.size

        fun overallProgress(): Int {
            val activeSum = activeProgress.values.sum()
            return ((finishedCount.get() * 100 + activeSum) / total).coerceIn(0, 100)
        }

        fun publish(status: String, progress: Int, indeterminate: Boolean) {
            DownloadStateHolder.update(true, progress, status)
            val now = System.currentTimeMillis()
            if (indeterminate || now - lastNotificationAt.get() >= NOTIFICATION_INTERVAL_MS) {
                lastNotificationAt.set(now)
                updateNotification(status, progress, indeterminate)
            }
        }

        val workerCount = if (isPlaylist && total > 1 && !isLowRamDevice()) {
            minOf(MAX_PARALLEL_PLAYLIST_DOWNLOADS, total)
        } else {
            1
        }
        val startMsg = if (workerCount > 1) {
            "Starting $quality download ($workerCount videos at a time)..."
        } else {
            "Starting $quality download..."
        }
        publish(startMsg, 0, true)

        coroutineScope {
            val nextIndex = AtomicInteger(0)
            repeat(workerCount) {
                launch {
                    while (true) {
                        val position = nextIndex.getAndIncrement()
                        if (position >= total) break

                        val item = items[position]
                        activeProgress[item.index] = 0

                        val onProgress: (Int, Long) -> Unit = { pct, eta ->
                            activeProgress[item.index] = pct.coerceIn(0, 100)
                            val overall = overallProgress()
                            val etaText = if (eta > 0) " • ETA ${eta}s" else ""
                            publish(
                                "[${item.index}/$total] ${item.title}\n$pct%$etaText • Overall $overall%",
                                overall,
                                false
                            )
                        }
                        val onMessage: (String) -> Unit = { message ->
                            publish(message, overallProgress(), false)
                        }

                        val succeeded = downloadItem(
                            item = item,
                            formatSelector = formatSelector,
                            targetDir = targetDir,
                            isPlaylist = isPlaylist,
                            total = total,
                            onProgress = onProgress,
                            onMessage = onMessage
                        )

                        activeProgress.remove(item.index)
                        finishedCount.incrementAndGet()
                        if (!succeeded) failed.add(item.title)

                        val overall = overallProgress()
                        val done = finishedCount.get()
                        val message = if (succeeded) {
                            "✅ Finished: ${item.title}\n$done of $total done ($overall%)"
                        } else {
                            "⚠️ Failed: ${item.title}\n$done of $total done ($overall%)"
                        }
                        publish(message, overall, false)
                    }
                }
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

    /**
     * Downloads one item. aria2c is the fast path; if YouTube rejects it (403/429, TLS, aria2
     * startup failure), the same item is retried once with yt-dlp's native downloader instead of
     * failing the video outright.
     */
    private fun downloadItem(
        item: DownloadTaskItem,
        formatSelector: String,
        targetDir: File,
        isPlaylist: Boolean,
        total: Int,
        onProgress: (Int, Long) -> Unit,
        onMessage: (String) -> Unit
    ): Boolean {
        val template = if (isPlaylist) {
            "%02d - %%(title)s.%%(ext)s".format(item.index)
        } else {
            "%(title)s.%(ext)s"
        }

        return try {
            executeDownload(
                item = item,
                formatSelector = formatSelector,
                targetDir = targetDir,
                template = template,
                useAria2 = true,
                total = total,
                onProgress = onProgress,
                onMessage = onMessage
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onMessage("Retrying with the native downloader: ${item.title}")
            try {
                executeDownload(
                    item = item,
                    formatSelector = formatSelector,
                    targetDir = targetDir,
                    template = template,
                    useAria2 = false,
                    total = total,
                    onProgress = onProgress,
                    onMessage = onMessage
                )
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun executeDownload(
        item: DownloadTaskItem,
        formatSelector: String,
        targetDir: File,
        template: String,
        useAria2: Boolean,
        total: Int,
        onProgress: (Int, Long) -> Unit,
        onMessage: (String) -> Unit
    ) {
        val request = YoutubeDLRequest(item.url).apply {
            addOption("-f", formatSelector)
            addOption("--merge-output-format", "mp4")
            addOption("--no-playlist")
            addOption("--concurrent-fragments", FRAGMENT_CONCURRENCY)
            addOption("--retries", "10")
            addOption("--fragment-retries", "20")
            addOption("--socket-timeout", "20")
            if (useAria2) {
                // No --external-downloader-args here: youtubedl-android appends its own
                // aria2c args (--ca-certificate) after ours, and yt-dlp keeps only the last
                // value for the aria2c key, so custom args would be silently dropped.
                addOption("--downloader", "libaria2c.so")
            } else {
                addOption("--http-chunk-size", "10M")
            }
            addOption("-o", File(targetDir, template).absolutePath)
        }

        YoutubeDL.getInstance().execute(request, null) { progress, etaInSeconds, line ->
            if (progress >= 0f) {
                onProgress(progress.toInt().coerceIn(0, 100), etaInSeconds)
            } else if (line.isNotBlank()) {
                onMessage("[${item.index}/$total] $line")
            }
        }
    }

    private fun isLowRamDevice(): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice == true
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
