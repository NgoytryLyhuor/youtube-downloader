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

enum class ItemStatus { QUEUED, DOWNLOADING, RETRYING, DONE, FAILED, SKIPPED }

data class ItemState(
    val status: ItemStatus = ItemStatus.QUEUED,
    val percent: Int = 0,
    val message: String = ""
)

data class DownloadProgressState(
    val isRunning: Boolean = false,
    val progress: Int = 0,
    val statusText: String = ""
)

object DownloadStateHolder {
    private val _state = MutableStateFlow(DownloadProgressState())
    val state: StateFlow<DownloadProgressState> = _state

    private val _itemStates = MutableStateFlow<Map<Int, ItemState>>(emptyMap())
    val itemStates: StateFlow<Map<Int, ItemState>> = _itemStates

    fun update(isRunning: Boolean, progress: Int, statusText: String) {
        _state.value = DownloadProgressState(isRunning, progress, statusText)
    }

    fun updateItems(states: Map<Int, ItemState>) {
        _itemStates.value = states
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
        private const val MEBIBYTE = 1024L * 1024L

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
        val archiveDir = ArchiveStore.archiveDir(this@DownloadService)
        val archiveFile = ArchiveStore.archiveFile(archiveDir, targetDir)
        val archiveWritable = runCatching {
            archiveFile.parentFile?.mkdirs()
            if (!archiveFile.exists()) archiveFile.writeText("")
            archiveFile.appendText("")
        }.isSuccess
        val archivePath = if (archiveWritable) archiveFile.absolutePath else ""
        val ytdlpVersion = runCatching { YoutubeDL.getInstance().version(this@DownloadService) }.getOrNull()

        DownloadLog.logDeviceInfo(this@DownloadService, ytdlpVersion)
        DownloadLog.log("Run: items=$total playlist=$isPlaylist quality=$quality target=${targetDir.absolutePath}")
        if (archiveWritable) {
            DownloadLog.log("Run: format=$formatSelector archive=$archivePath")
        } else {
            DownloadLog.log("Run: format=$formatSelector archive=DISABLED (not writable: ${archiveFile.absolutePath})")
        }

        // Per-video state for the list. Merge with the previous map so a Retry only
        // changes the retried row instead of clearing the rows that already finished.
        val itemStates = ConcurrentHashMap<Int, ItemState>()
        itemStates.putAll(DownloadStateHolder.itemStates.value)

        fun setItemState(index: Int, status: ItemStatus, percent: Int = 0, message: String = "") {
            val previous = itemStates[index]
            if (previous?.status == status && previous.percent == percent && previous.message == message) return
            itemStates[index] = ItemState(status, percent, message)
            DownloadStateHolder.updateItems(itemStates.toMap())
        }

        // Skip videos that are already recorded in this folder's yt-dlp archive.
        val archivedIds = ArchiveStore.readIds(archiveDir, targetDir)
        val pending = ArrayList<DownloadTaskItem>(total)
        val skipped = ArrayList<DownloadTaskItem>()
        for (item in items) {
            val id = YouTubeUrl.videoId(item.url)
            if (id != null && id in archivedIds) {
                skipped.add(item)
                setItemState(item.index, ItemStatus.SKIPPED, 0, "Already downloaded")
                DownloadLog.log("SKIP [${item.index}/$total] ${item.title} ($id) already in archive")
            } else {
                pending.add(item)
                setItemState(item.index, ItemStatus.QUEUED)
            }
        }
        finishedCount.set(skipped.size)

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

        if (pending.isEmpty()) {
            val message = "All $total selected video(s) are already downloaded."
            DownloadLog.log("Run finished: nothing to download (all skipped)")
            DownloadLog.export(this@DownloadService)
            DownloadStateHolder.update(false, 100, message)
            updateNotification(message, 100, false, ongoing = false)
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return
        }

        val workerCount = if (isPlaylist && pending.size > 1 && !isLowRamDevice()) {
            minOf(MAX_PARALLEL_PLAYLIST_DOWNLOADS, pending.size)
        } else {
            1
        }
        val startMsg = if (workerCount > 1) {
            "Starting $quality download ($workerCount videos at a time)..."
        } else {
            "Starting $quality download..."
        }
        publish(startMsg, overallProgress(), true)

        coroutineScope {
            val nextIndex = AtomicInteger(0)
            repeat(workerCount) {
                launch {
                    while (true) {
                        val position = nextIndex.getAndIncrement()
                        if (position >= pending.size) break

                        val item = pending[position]
                        activeProgress[item.index] = 0
                        setItemState(item.index, ItemStatus.DOWNLOADING, 0)

                        val onProgress: (Int, Long) -> Unit = { pct, eta ->
                            val percent = pct.coerceIn(0, 100)
                            activeProgress[item.index] = percent
                            setItemState(item.index, ItemStatus.DOWNLOADING, percent)
                            val overall = overallProgress()
                            val etaText = if (eta > 0) " - ETA ${eta}s" else ""
                            publish(
                                "[${item.index}/$total] ${item.title}\n$percent%$etaText - Overall $overall%",
                                overall,
                                false
                            )
                        }
                        val onMessage: (String) -> Unit = { message ->
                            DownloadLog.log("MSG [${item.index}/$total] $message")
                            publish(message, overallProgress(), false)
                        }
                        val onRetry: () -> Unit = {
                            setItemState(item.index, ItemStatus.RETRYING, 0, "Retrying with native downloader...")
                        }

                        DownloadLog.log("START [${item.index}/$total] title=${item.title}")
                        DownloadLog.log("START [${item.index}/$total] url=${item.url}")

                        val result = downloadItem(
                            item = item,
                            formatSelector = formatSelector,
                            targetDir = targetDir,
                            isPlaylist = isPlaylist,
                            total = total,
                            archivePath = archivePath,
                            onProgress = onProgress,
                            onMessage = onMessage,
                            onRetry = onRetry
                        )

                        activeProgress.remove(item.index)
                        finishedCount.incrementAndGet()
                        val finalMessage = when {
                            result.success -> "Saved"
                            else -> result.error.ifBlank { "Download failed" }
                        }
                        setItemState(
                            item.index,
                            if (result.success) ItemStatus.DONE else ItemStatus.FAILED,
                            if (result.success) 100 else 0,
                            finalMessage
                        )
                        if (result.success) {
                            DownloadLog.log("DONE  [${item.index}/$total] ${item.title}")
                        } else {
                            DownloadLog.log("FAIL  [${item.index}/$total] ${item.title} :: ${result.error}")
                            failed.add(item.title)
                        }

                        val overall = overallProgress()
                        val done = finishedCount.get()
                        val message = if (result.success) {
                            "Finished: ${item.title}\n$done of $total done ($overall%)"
                        } else {
                            "Failed: ${item.title}\n$done of $total done ($overall%)"
                        }
                        publish(message, overall, false)
                    }
                }
            }
        }

        targetDir.listFiles()?.forEach { file ->
            MediaScannerConnection.scanFile(this@DownloadService, arrayOf(file.absolutePath), null, null)
        }

        val doneMsg = when {
            failed.isNotEmpty() -> "Finished with ${failed.size} error(s). Open Settings -> Save download log and share it."
            skipped.isNotEmpty() -> "Done! $total video(s) ready (${skipped.size} already downloaded)."
            else -> "Done! Open 'My Folders' tab to watch your ${items.size} video(s)."
        }
        DownloadLog.log("Run finished: ${items.size - failed.size - skipped.size} ok, ${failed.size} failed, ${skipped.size} skipped")
        DownloadLog.export(this@DownloadService)

        DownloadStateHolder.update(false, 100, doneMsg)
        updateNotification(doneMsg, 100, false, ongoing = false)

        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private data class DownloadAttemptResult(val success: Boolean, val error: String = "")

    /**
     * Downloads one item. aria2c is the fast path; if YouTube rejects it (403/429, TLS, aria2
     * startup failure), the same item is retried once with yt-dlp's native downloader instead of
     * failing the video outright. The returned error is logged and shown in the UI.
     */
    private fun downloadItem(
        item: DownloadTaskItem,
        formatSelector: String,
        targetDir: File,
        isPlaylist: Boolean,
        total: Int,
        archivePath: String,
        onProgress: (Int, Long) -> Unit,
        onMessage: (String) -> Unit,
        onRetry: () -> Unit
    ): DownloadAttemptResult {
        val template = if (isPlaylist) {
            "%02d - %%(title)s.%%(ext)s".format(item.index)
        } else {
            "%(title)s.%(ext)s"
        }

        // A previous failed attempt can leave a preallocated .fNNN stream file that looks
        // complete to yt-dlp (HTTP 416) and a broken .aria2 control file. Start clean so a
        // retry can never get stuck in that state.
        clearStalePartials(targetDir, item, isPlaylist, total)

        return try {
            executeDownload(
                item = item,
                formatSelector = formatSelector,
                targetDir = targetDir,
                template = template,
                useAria2 = true,
                total = total,
                archivePath = archivePath,
                onProgress = onProgress,
                onMessage = onMessage
            )
            DownloadAttemptResult(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val firstError = rootCauseMessage(e)
            DownloadLog.logError("FAIL-ARIA2 [${item.index}/$total]", firstError, e)
            // aria2 can leave a corrupt .part/.aria2 control file. If the native retry resumes
            // from it, the same video fails again on every retry. Remove this item's leftovers
            // first so the second attempt starts clean.
            clearStalePartials(targetDir, item, isPlaylist, total)
            onRetry()
            onMessage("Retrying with the native downloader: ${item.title}")
            try {
                executeDownload(
                    item = item,
                    formatSelector = formatSelector,
                    targetDir = targetDir,
                    template = template,
                    useAria2 = false,
                    total = total,
                    archivePath = archivePath,
                    onProgress = onProgress,
                    onMessage = onMessage
                )
                DownloadLog.log("RECOVERED [${item.index}/$total] native downloader succeeded after aria2 failure")
                DownloadAttemptResult(true)
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                val secondError = rootCauseMessage(e2)
                DownloadLog.logError("FAIL-NATIVE [${item.index}/$total]", secondError, e2)
                // Leave no broken partial behind so the user's Retry starts from scratch.
                clearStalePartials(targetDir, item, isPlaylist, total)
                DownloadAttemptResult(false, secondError.ifBlank { firstError })
            }
        }
    }

    /** Deletes failed/partial download files belonging to one item (playlist prefix or title). */
    private fun clearStalePartials(
        targetDir: File,
        item: DownloadTaskItem,
        isPlaylist: Boolean,
        total: Int
    ) {
        val prefix = if (isPlaylist) "%02d - ".format(item.index) else null
        val titleHint = item.title.take(24)
        var removed = 0
        var bytes = 0L
        targetDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            if (!DownloadArtifacts.isStaleArtifact(file.name)) return@forEach
            if (!DownloadArtifacts.belongsToItem(file.name, prefix, titleHint)) return@forEach
            // Intermediate stream files can be huge (a preallocated 1080p file is >1.5 GB),
            // so log them individually to make the exported log useful.
            val size = file.length()
            if (file.delete()) {
                removed++
                bytes += size
                DownloadLog.log(
                    "CLEAN [${item.index}/$total] removed stale ${file.name} (${size / MEBIBYTE} MB)"
                )
            }
        }
        if (removed > 0) {
            DownloadLog.log(
                "CLEAN [${item.index}/$total] $removed stale file(s), ${bytes / MEBIBYTE} MB freed"
            )
        }
    }

    private fun rootCauseMessage(t: Throwable): String {
        val messages = generateSequence(t) { it.cause }
            .mapNotNull { it.message?.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val lines = messages
            .flatMap { it.lineSequence().map(String::trim).toList() }
            .filter { it.isNotEmpty() }
        // yt-dlp puts the real failure after the traceback, but the library also glues
        // unrelated warnings (for example "yt-dlp is older than 90 days") into the message.
        // Prefer the last line that actually names an error.
        val errorLine = lines.lastOrNull {
            it.contains("error", ignoreCase = true) || it.contains("exception", ignoreCase = true)
        }
        return (errorLine ?: lines.lastOrNull() ?: "").take(300)
    }

    private fun executeDownload(
        item: DownloadTaskItem,
        formatSelector: String,
        targetDir: File,
        template: String,
        useAria2: Boolean,
        total: Int,
        archivePath: String,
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
            // Never resume from files left by an earlier failed attempt. A preallocated
            // stream file looks complete to yt-dlp and yields HTTP 416, and a broken .aria2
            // control file makes aria2 abort immediately. This also makes aria2 drop its
            // stale control file. It implies --no-continue.
            addOption("--force-overwrites")
            // Remembers finished videos per folder so re-downloading a playlist skips them.
            // Only passed when the app-private archive file was writable; otherwise downloads
            // must not be blocked by a broken archive.
            if (archivePath.isNotBlank()) {
                addOption("--download-archive", archivePath)
            }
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
