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
import android.os.StatFs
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
import java.util.concurrent.ConcurrentSkipListSet
import org.json.JSONArray
import org.json.JSONObject

data class DownloadTaskItem(
    val index: Int,
    val title: String,
    val url: String,
    val thumbnailUrl: String? = null,
    val targetDir: String? = null,
    val quality: String? = null,
    val savedSourceUrl: String? = null,
    val isPlaylist: Boolean = false
) : Serializable

enum class ItemStatus { QUEUED, DOWNLOADING, PAUSED, RETRYING, DONE, FAILED, SKIPPED, CANCELLED }

data class ItemState(
    val status: ItemStatus = ItemStatus.QUEUED,
    val percent: Int = 0,
    val message: String = "",
    val title: String = "",
    val speed: String = "",
    val etaSeconds: Long = 0L,
    val thumbnailUrl: String? = null
)

data class DownloadProgressState(
    val isRunning: Boolean = false,
    val progress: Int = 0,
    val statusText: String = "",
    val isPaused: Boolean = false
)

object DownloadStateHolder {
    private val _state = MutableStateFlow(DownloadProgressState())
    val state: StateFlow<DownloadProgressState> = _state

    private val _itemStates = MutableStateFlow<Map<Int, ItemState>>(emptyMap())
    val itemStates: StateFlow<Map<Int, ItemState>> = _itemStates

    fun update(isRunning: Boolean, progress: Int, statusText: String, isPaused: Boolean = false) {
        _state.value = DownloadProgressState(isRunning, progress, statusText, isPaused)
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
        const val ACTION_PAUSE = "com.ytdl.app.action.PAUSE"
        const val ACTION_RESUME = "com.ytdl.app.action.RESUME"
        const val ACTION_CANCEL = "com.ytdl.app.action.CANCEL"
        const val ACTION_RETRY_ALL = "com.ytdl.app.action.RETRY_ALL"
        const val ACTION_PAUSE_ITEM = "com.ytdl.app.action.PAUSE_ITEM"
        const val ACTION_RESUME_ITEM = "com.ytdl.app.action.RESUME_ITEM"
        const val ACTION_CANCEL_ITEM = "com.ytdl.app.action.CANCEL_ITEM"
        const val ACTION_RETRY_ITEM = "com.ytdl.app.action.RETRY_ITEM"
        const val ACTION_DISMISS_ITEM = "com.ytdl.app.action.DISMISS_ITEM"
        const val ACTION_CLEAR_FINISHED = "com.ytdl.app.action.CLEAR_FINISHED"
        const val EXTRA_ITEM_INDEX = "extra_item_index"
        const val EXTRA_SAVED_SOURCE_URL = "extra_saved_source_url"
        private const val PREFS = "download_queue"
        private const val KEY_RUN = "run"

        // yt-dlp's built-in aria2c wrapper already uses -x16 -s16 --min-split-size 1M
        // --file-allocation=none, so no custom aria2 args are needed.
        private const val FRAGMENT_CONCURRENCY = "8"

        // Parallel videos for playlists. Each worker runs its own yt-dlp/aria2 process, so
        // 2 workers roughly doubles throughput without starving the phone.
        private const val MAX_PARALLEL_PLAYLIST_DOWNLOADS = 2
        private const val NOTIFICATION_INTERVAL_MS = 800L
        private const val MEBIBYTE = 1024L * 1024L
        private const val MIN_FREE_BYTES = 500L * MEBIBYTE

        fun start(
            context: Context,
            items: ArrayList<DownloadTaskItem>,
            targetDir: File,
            isPlaylist: Boolean,
            quality: String,
            savedSourceUrl: String? = null
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                putExtra(EXTRA_ITEMS, ArrayList(items.map { it.copy(targetDir = it.targetDir ?: targetDir.absolutePath, quality = it.quality ?: quality, savedSourceUrl = it.savedSourceUrl ?: savedSourceUrl, isPlaylist = isPlaylist) }))
                putExtra(EXTRA_TARGET_DIR, targetDir.absolutePath)
                putExtra(EXTRA_IS_PLAYLIST, isPlaylist)
                putExtra(EXTRA_QUALITY, quality)
                putExtra(EXTRA_SAVED_SOURCE_URL, savedSourceUrl)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private class ItemCancelledException : RuntimeException("Item cancelled by user")

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var paused = false
    @Volatile private var cancelled = false
    @Volatile private var lastItems: List<DownloadTaskItem> = emptyList()
    @Volatile private var lastTargetDir: File? = null
    @Volatile private var lastPlaylist = false
    @Volatile private var lastQuality = "1080p"
    private val pausedItems = ConcurrentSkipListSet<Int>()
    private val cancelledItems = ConcurrentSkipListSet<Int>()
    private val activeProcessIds = ConcurrentHashMap<Int, String>()
    private val persistLock = Any()
    private val pendingQueue: MutableList<DownloadTaskItem> = Collections.synchronizedList(mutableListOf<DownloadTaskItem>())
    private val masterItems = LinkedHashMap<Int, DownloadTaskItem>()
    @Volatile private var totalItemsCount: Int = 0
    @Volatile private var runActive: Boolean = false
    @Volatile private var workersRunning: Boolean = false
    @Volatile private var lastEnqueueAtMs: Long = System.currentTimeMillis()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        restorePersistedRun()
    }

    @Suppress("UNCHECKED_CAST")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            val dir = lastTargetDir
            if (lastItems.isNotEmpty() && dir != null && dir.isDirectory) {
                val states = DownloadStateHolder.itemStates.value
                val skipRestore = states
                    .filterValues {
                        it.status == ItemStatus.DONE ||
                            it.status == ItemStatus.SKIPPED ||
                            it.status == ItemStatus.PAUSED
                    }
                    .keys
                pausedItems.clear()
                states.forEach { (idx, st) ->
                    if (st.status == ItemStatus.PAUSED) pausedItems.add(idx)
                }
                val pending = lastItems.filterNot { it.index in skipRestore }
                if (pending.isNotEmpty()) {
                    startRun(pending, dir, lastPlaylist, lastQuality, preserveControlSets = true)
                    return START_STICKY
                }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_PAUSE -> {
                paused = true
                publishPaused()
                return START_STICKY
            }
            ACTION_RESUME -> {
                paused = false
                pausedItems.clear()
                val updated = DownloadStateHolder.itemStates.value.toMutableMap()
                var changed = false
                updated.entries.forEach { (idx, st) ->
                    if (st.status == ItemStatus.PAUSED) {
                        updated[idx] = st.copy(status = ItemStatus.QUEUED, message = "")
                        changed = true
                    }
                }
                if (changed) {
                    DownloadStateHolder.updateItems(updated)
                    persistStates(updated)
                }
                val progress = DownloadStateHolder.state.value.progress
                val msg = "Resuming download..."
                if (activeJob?.isActive == true) {
                    DownloadStateHolder.update(true, progress, msg, isPaused = false)
                    updateNotification(msg, progress, false, ongoing = true)
                } else {
                    val dir = lastTargetDir
                    val pending = lastItems.filter { item ->
                        updated[item.index]?.status == ItemStatus.QUEUED
                    }
                    if (dir != null && pending.isNotEmpty()) {
                        startRun(pending, dir, lastPlaylist, lastQuality, preserveControlSets = true)
                    } else {
                        DownloadStateHolder.update(false, progress, msg, isPaused = false)
                    }
                }
                return START_STICKY
            }
            ACTION_CANCEL -> {
                cancelled = true
                activeProcessIds.values.forEach { pid ->
                    runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                }
                activeProcessIds.clear()
                activeJob?.cancel()
                val updated = DownloadStateHolder.itemStates.value.toMutableMap()
                updated.entries.forEach { (idx, st) ->
                    if (st.status == ItemStatus.QUEUED ||
                        st.status == ItemStatus.DOWNLOADING ||
                        st.status == ItemStatus.PAUSED ||
                        st.status == ItemStatus.RETRYING
                    ) {
                        updated[idx] = st.copy(
                            status = ItemStatus.CANCELLED,
                            message = "Cancelled",
                            speed = "",
                            etaSeconds = 0L
                        )
                    }
                }
                DownloadStateHolder.updateItems(updated)
                persistStates(updated)
                DownloadStateHolder.update(false, 0, "Download cancelled.", isPaused = false)
                updateNotification("Download cancelled.", 0, false, ongoing = false)
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
                clearPersistedRun()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_ITEM -> {
                intent.getIntExtra(EXTRA_ITEM_INDEX, -1).takeIf { it >= 0 }?.let { index ->
                    val current = DownloadStateHolder.itemStates.value[index] ?: return@let
                    if (current.status == ItemStatus.DOWNLOADING ||
                        current.status == ItemStatus.QUEUED ||
                        current.status == ItemStatus.RETRYING
                    ) {
                        pausedItems.add(index)
                        updateItemState(index) {
                            it.copy(status = ItemStatus.PAUSED, speed = "", etaSeconds = 0L, message = "Paused")
                        }
                        refreshNotificationForQueueState()
                    }
                }
                return START_STICKY
            }
            ACTION_RESUME_ITEM -> {
                intent.getIntExtra(EXTRA_ITEM_INDEX, -1).takeIf { it >= 0 }?.let { index ->
                    val current = DownloadStateHolder.itemStates.value[index] ?: return@let
                    if (current.status == ItemStatus.PAUSED) {
                        pausedItems.remove(index)
                        updateItemState(index) {
                            it.copy(status = ItemStatus.QUEUED, message = "")
                        }
                        if (activeJob?.isActive != true) {
                            val dir = lastTargetDir
                            val item = lastItems.firstOrNull { it.index == index }
                            if (dir != null && item != null) {
                                startRun(listOf(item), dir, lastPlaylist, lastQuality, preserveControlSets = true)
                            }
                        } else {
                            refreshNotificationForQueueState()
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_CANCEL_ITEM -> {
                intent.getIntExtra(EXTRA_ITEM_INDEX, -1).takeIf { it >= 0 }?.let { index ->
                    val current = DownloadStateHolder.itemStates.value[index] ?: return@let
                    if (current.status == ItemStatus.DONE || current.status == ItemStatus.SKIPPED || current.status == ItemStatus.CANCELLED) {
                        return@let
                    }
                    cancelledItems.add(index)
                    pausedItems.remove(index)
                    activeProcessIds.remove(index)?.let { pid ->
                        serviceScope.launch {
                            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                        }
                    }
                    // Immediately reflect cancellation for items that are not actively executing.
                    // Actively downloading items also throw ItemCancelledException in onProgress.
                    updateItemState(index) {
                        it.copy(
                            status = ItemStatus.CANCELLED,
                            message = "Cancelled",
                            speed = "",
                            etaSeconds = 0L
                        )
                    }
                    refreshNotificationForQueueState()
                }
                return START_STICKY
            }
            ACTION_RETRY_ITEM -> {
                val index = intent.getIntExtra(EXTRA_ITEM_INDEX, -1)
                val item = lastItems.firstOrNull { it.index == index }
                val dir = lastTargetDir
                if (item != null && dir != null) {
                    cancelledItems.remove(index)
                    pausedItems.remove(index)
                    val itemDir = File(item.targetDir ?: dir.absolutePath)
                    val itemQuality = item.quality ?: lastQuality
                    if (runActive && workersRunning && activeJob?.isActive == true) {
                        enqueueItems(listOf(item.copy(targetDir = itemDir.absolutePath, quality = itemQuality)), itemDir, lastPlaylist, itemQuality, item.savedSourceUrl, allowReuseExisting = true)
                    } else {
                        startRun(listOf(item), dir, lastPlaylist, lastQuality, preserveControlSets = true)
                    }
                }
                return START_STICKY
            }
            ACTION_DISMISS_ITEM -> {
                intent.getIntExtra(EXTRA_ITEM_INDEX, -1).takeIf { it >= 0 }?.let { index ->
                    val current = DownloadStateHolder.itemStates.value[index] ?: return@let
                    if (current.status == ItemStatus.DONE ||
                        current.status == ItemStatus.SKIPPED ||
                        current.status == ItemStatus.FAILED
                    ) {
                        val updated = DownloadStateHolder.itemStates.value.toMutableMap()
                        updated.remove(index)
                        lastItems = lastItems.filterNot { it.index == index }
                        DownloadStateHolder.updateItems(updated)
                        persistStates(updated)
                    }
                }
                return START_STICKY
            }
            ACTION_CLEAR_FINISHED -> {
                val updated = DownloadStateHolder.itemStates.value
                    .filterValues { it.status != ItemStatus.DONE && it.status != ItemStatus.SKIPPED && it.status != ItemStatus.CANCELLED }
                DownloadStateHolder.updateItems(updated)
                persistStates(updated)
                return START_STICKY
            }
            ACTION_RETRY_ALL -> {
                if (activeJob?.isActive == true) return START_STICKY
                val retryItems = lastItems.filter { item ->
                    DownloadStateHolder.itemStates.value[item.index]?.status == ItemStatus.FAILED
                }
                val dir = lastTargetDir
                if (retryItems.isNotEmpty() && dir != null) {
                    startRun(retryItems, dir, lastPlaylist, lastQuality)
                }
                return START_STICKY
            }
        }
        val items = intent?.getSerializableExtra(EXTRA_ITEMS) as? ArrayList<DownloadTaskItem>
        val targetPath = intent?.getStringExtra(EXTRA_TARGET_DIR)
        val isPlaylist = intent?.getBooleanExtra(EXTRA_IS_PLAYLIST, false) ?: false
        val quality = intent?.getStringExtra(EXTRA_QUALITY) ?: "1080p"
        val savedSourceUrl = intent?.getStringExtra(EXTRA_SAVED_SOURCE_URL)

        if (items.isNullOrEmpty() || targetPath.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val targetDir = File(targetPath)
        if ((!targetDir.exists() && !targetDir.mkdirs()) || !targetDir.isDirectory) {
            DownloadStateHolder.update(false, 0, "Cannot create the download folder.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasEnoughStorage(targetDir)) {
            DownloadStateHolder.update(false, 0, "Not enough free storage. Free at least 500 MB and try again.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (runActive && workersRunning && activeJob?.isActive == true) {
            enqueueItems(items, targetDir, isPlaylist, quality, savedSourceUrl)
            return START_STICKY
        }
        startRun(items, targetDir, isPlaylist, quality)
        return START_STICKY
    }

    private fun updateItemState(index: Int, transform: (ItemState) -> ItemState) {
        val current = DownloadStateHolder.itemStates.value[index] ?: return
        val next = transform(current)
        if (next == current) return
        val updated = DownloadStateHolder.itemStates.value.toMutableMap()
        updated[index] = next
        DownloadStateHolder.updateItems(updated)
        persistStates(updated)
        FlowSaveWidgetProvider.updateAll(this)
    }

    private fun refreshNotificationForQueueState() {
        val states = DownloadStateHolder.itemStates.value.values
        val downloadingCount = states.count { it.status == ItemStatus.DOWNLOADING || it.status == ItemStatus.RETRYING }
        val pausedCount = states.count { it.status == ItemStatus.PAUSED }
        val queuedCount = states.count { it.status == ItemStatus.QUEUED }
        val progress = DownloadStateHolder.state.value.progress
        val isRunning = activeJob?.isActive == true
        when {
            downloadingCount == 0 && pausedCount > 0 && queuedCount == 0 -> {
                val msg = "$pausedCount paused"
                DownloadStateHolder.update(isRunning, progress, msg, isPaused = true)
                if (isRunning) updateNotification(msg, progress, false, ongoing = true)
            }
            isRunning -> {
                val parts = buildList {
                    if (downloadingCount > 0) add("$downloadingCount downloading")
                    if (pausedCount > 0) add("$pausedCount paused")
                    if (queuedCount > 0) add("$queuedCount waiting")
                }
                val msg = if (parts.isNotEmpty()) parts.joinToString(" · ") else DownloadStateHolder.state.value.statusText
                updateNotification(msg, progress, false, ongoing = true)
            }
        }
    }

    private fun startRun(
        items: List<DownloadTaskItem>,
        targetDir: File,
        isPlaylist: Boolean,
        quality: String,
        preserveControlSets: Boolean = false,
        bootstrapFromExisting: Boolean = false
    ) {
        cancelled = false
        paused = false
        if (!preserveControlSets) {
            pausedItems.clear()
            cancelledItems.clear()
        }
        if (bootstrapFromExisting) {
            if (lastItems.isEmpty()) lastItems = items.toList()
        } else {
            // Keep previously known items when retrying a subset so subsequent Retry All works.
            if (items.size < lastItems.size && lastTargetDir?.absolutePath == targetDir.absolutePath) {
                val byIndex = LinkedHashMap<Int, DownloadTaskItem>()
                lastItems.forEach { byIndex[it.index] = it }
                items.forEach { byIndex[it.index] = it }
                lastItems = byIndex.values.toList()
            } else {
                lastItems = items.toList()
            }
        }
        lastTargetDir = targetDir
        lastPlaylist = isPlaylist
        lastQuality = quality
        synchronized(persistLock) {
            masterItems.clear()
            lastItems.forEach { masterItems[it.index] = it }
            pendingQueue.clear()
            pendingQueue.addAll(items)
            totalItemsCount = lastItems.size
        }
        lastEnqueueAtMs = System.currentTimeMillis()
        persistRun(lastItems)
        startForeground(NOTIFICATION_ID, buildNotification("Starting $quality download...", 0, true))
        acquireWakeLock()
        runActive = true
        activeJob?.cancel()
        activeJob = serviceScope.launch { runDownloads(targetDir, isPlaylist, quality) }
    }

    private suspend fun runDownloads(
        targetDir: File,
        isPlaylist: Boolean,
        quality: String
    ) {
        runActive = true
        val failed: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val activeProgress = ConcurrentHashMap<Int, Int>()
        val finishedCount = AtomicInteger(0)
        val lastNotificationAt = AtomicLong(0L)
        val processedCount = AtomicInteger(0)
        val skippedCount = AtomicInteger(0)
        val workerCount = if (
            !isLowRamDevice() &&
            !AppSettings.batterySaver(this@DownloadService)
        ) {
            minOf(MAX_PARALLEL_PLAYLIST_DOWNLOADS, 2)
        } else 1
        val ytdlpVersion = runCatching { YoutubeDL.getInstance().version(this@DownloadService) }.getOrNull()
        DownloadLog.logDeviceInfo(this@DownloadService, ytdlpVersion)
        DownloadLog.log("Run start: playlist=$isPlaylist quality=$quality target=${targetDir.absolutePath} workers=$workerCount")

        val itemStates = ConcurrentHashMap<Int, ItemState>()
        itemStates.putAll(DownloadStateHolder.itemStates.value)

        fun totalCount(): Int = synchronized(persistLock) { maxOf(totalItemsCount, masterItems.size, itemStates.size, processedCount.get()) }
        fun overallProgress(): Int {
            val total = totalCount().coerceAtLeast(1)
            val activeSum = activeProgress.values.sum()
            return ((finishedCount.get() * 100 + activeSum) / total).coerceIn(0, 100)
        }
        fun setItemState(index: Int, status: ItemStatus, percent: Int = 0, message: String = "", speed: String = "", etaSeconds: Long = 0L, thumbnailUrl: String? = null) {
            val previous = itemStates[index]
            if (previous?.status == status && previous.percent == percent && previous.message == message && previous.speed == speed && previous.etaSeconds == etaSeconds) return
            itemStates[index] = ItemState(status, percent, message, previous?.title.orEmpty(), speed, etaSeconds, thumbnailUrl ?: previous?.thumbnailUrl)
            DownloadStateHolder.updateItems(itemStates.toMap())
            persistStates(itemStates)
            FlowSaveWidgetProvider.updateAll(this@DownloadService)
        }
        fun publish(status: String, progress: Int, indeterminate: Boolean) {
            DownloadStateHolder.update(true, progress, status, isPaused = paused)
            val now = System.currentTimeMillis()
            if (indeterminate || now - lastNotificationAt.get() >= NOTIFICATION_INTERVAL_MS) {
                lastNotificationAt.set(now)
                updateNotification(status, progress, indeterminate, ongoing = true)
            }
        }
        fun maybeRemoveSavedSource(sourceUrl: String?) {
            val src = sourceUrl?.trim().orEmpty()
            if (src.isBlank()) return
            val allDoneForSource = synchronized(persistLock) {
                masterItems.values.filter { (it.savedSourceUrl ?: "") == src }.all { item ->
                    val st = itemStates[item.index]?.status
                    st == ItemStatus.DONE || st == ItemStatus.SKIPPED || st == ItemStatus.CANCELLED
                }
            }
            if (allDoneForSource) {
                runCatching { SavedLinkStore.deleteByUrl(this@DownloadService, src) }
            }
        }

        publish("Starting $quality download...", overallProgress(), true)

        val activeTasks = AtomicInteger(0)
        workersRunning = true
        coroutineScope {
            repeat(workerCount) {
                launch {
                    while (true) {
                        waitIfPaused()
                        if (cancelled) return@launch
                        val item = synchronized(pendingQueue) {
                            if (pendingQueue.isEmpty()) null else pendingQueue.removeAt(0)
                        }
                        if (item == null) {
                            // Stay alive briefly so items added while a download is running
                            // are picked up without cancelling/restarting the active job.
                            if (activeTasks.get() == 0 && System.currentTimeMillis() - lastEnqueueAtMs > 1500L) {
                                break
                            }
                            kotlinx.coroutines.delay(200L)
                            continue
                        }
                        activeTasks.incrementAndGet()
                        try {
                            processedCount.incrementAndGet()
                            val total = totalCount()
                            val itemTargetDir = File(item.targetDir ?: targetDir.absolutePath).apply { mkdirs() }
                            val itemQuality = item.quality ?: quality
                            val formatSelector = PlaylistParser.formatForQuality(itemQuality)
                            val archiveDir = ArchiveStore.archiveDir(this@DownloadService)
                            val archiveFile = ArchiveStore.archiveFile(archiveDir, itemTargetDir)
                            val archiveWritable = runCatching {
                                archiveFile.parentFile?.mkdirs()
                                if (!archiveFile.exists()) archiveFile.writeText("")
                                archiveFile.appendText("")
                            }.isSuccess
                            val archivePath = if (archiveWritable) archiveFile.absolutePath else ""

                            // Skip already-downloaded items (by archive+file existence) before running yt-dlp.
                            val archivedIds = ArchiveStore.readIds(archiveDir, itemTargetDir)
                            val existingMp4Names = itemTargetDir.listFiles()
                                ?.filter { f -> f.isFile && f.extension.equals("mp4", true) }
                                ?.map { f -> f.name }
                                .orEmpty()
                            val id = YouTubeUrl.videoId(item.url)
                            val archivedById = id != null && id in archivedIds
                            val hasMatchingFile = id != null && existingMp4Names.any { name -> name.contains(id) }
                            if (archivedById && hasMatchingFile) {
                                skippedCount.incrementAndGet()
                                activeProgress.remove(item.index)
                                finishedCount.incrementAndGet()
                                setItemState(item.index, ItemStatus.SKIPPED, 0, "Already downloaded", speed = "", etaSeconds = 0L, thumbnailUrl = item.thumbnailUrl)
                                DownloadLog.log("SKIP [${item.index}/$total] ${item.title} ($id) already in archive")
                                maybeRemoveSavedSource(item.savedSourceUrl ?: item.url)
                                publish("Skipped: ${item.title}\n${finishedCount.get()} of $total done (${overallProgress()}%)", overallProgress(), false)
                                continue
                            } else if (archivedById && !hasMatchingFile && id != null) {
                                ArchiveStore.removeId(archiveDir, itemTargetDir, id)
                                DownloadLog.log("ARCHIVE [${item.index}/$total] removed stale archive entry for missing file: $id")
                            }

                            while ((item.index in pausedItems || paused) && !cancelled && item.index !in cancelledItems) {
                                kotlinx.coroutines.delay(250L)
                            }
                            if (cancelled || item.index in cancelledItems) {
                                setItemState(item.index, ItemStatus.SKIPPED, 0, "Cancelled", speed = "", etaSeconds = 0L, thumbnailUrl = item.thumbnailUrl)
                                finishedCount.incrementAndGet()
                                activeProgress.remove(item.index)
                                continue
                            }
                            activeProgress[item.index] = 0
                            setItemState(item.index, ItemStatus.DOWNLOADING, 0, "Downloading...", thumbnailUrl = item.thumbnailUrl)

                            val onProgress: (Int, Long, String) -> Unit = { pct, eta, line ->
                                if (cancelled || item.index in cancelledItems) throw ItemCancelledException()
                                while ((paused || item.index in pausedItems) && !cancelled && item.index !in cancelledItems) {
                                    try {
                                        Thread.sleep(250L)
                                    } catch (_: InterruptedException) {
                                        if (cancelled || item.index in cancelledItems) throw ItemCancelledException()
                                    }
                                }
                                if (cancelled || item.index in cancelledItems) throw ItemCancelledException()
                                val percent = pct.coerceIn(0, 100)
                                activeProgress[item.index] = percent
                                val parsedSpeed = QueueFormatters.parseSpeed(line)
                                val speedText = parsedSpeed.ifBlank { itemStates[item.index]?.speed.orEmpty() }
                                setItemState(item.index, ItemStatus.DOWNLOADING, percent, speed = speedText, etaSeconds = eta)
                                val overall = overallProgress()
                                val formattedEta = QueueFormatters.formatEta(eta)
                                val etaText = if (formattedEta.isNotEmpty()) " - ETA $formattedEta" else ""
                                publish("[${finishedCount.get() + 1}/$total] ${item.title}\n$percent%$etaText - Overall $overall%", overall, false)
                            }
                            val onMessage: (String) -> Unit = { message ->
                                DownloadLog.log("MSG [${item.index}/$total] $message")
                                val speed = QueueFormatters.parseSpeed(message)
                                if (speed.isNotBlank()) {
                                    val current = itemStates[item.index]
                                    if (current != null) {
                                        setItemState(item.index, current.status, current.percent, current.message, speed, current.etaSeconds, current.thumbnailUrl)
                                    }
                                }
                                publish(message, overallProgress(), false)
                            }
                            val onRetry: () -> Unit = {
                                setItemState(item.index, ItemStatus.RETRYING, 0, "Retrying with native downloader...")
                            }

                            DownloadLog.log("START [${item.index}/$total] title=${item.title}")
                            DownloadLog.log("START [${item.index}/$total] url=${item.url} target=${itemTargetDir.absolutePath} quality=$itemQuality")

                            if (cancelled) return@launch
                            if (!hasEnoughStorage(itemTargetDir)) {
                                setItemState(item.index, ItemStatus.FAILED, 0, "Not enough free storage")
                                failed.add(item.title)
                                activeProgress.remove(item.index)
                                finishedCount.incrementAndGet()
                                continue
                            }
                            val result = downloadItem(
                                item = item,
                                formatSelector = formatSelector,
                                targetDir = itemTargetDir,
                                isPlaylist = isPlaylist || item.isPlaylist,
                                total = total,
                                archivePath = archivePath,
                                onProgress = onProgress,
                                onMessage = onMessage,
                                onRetry = onRetry
                            )

                            if (cancelled) return@launch
                            activeProgress.remove(item.index)
                            finishedCount.incrementAndGet()
                            val finalStatus = when {
                                result.cancelled || item.index in cancelledItems -> ItemStatus.CANCELLED
                                result.success -> ItemStatus.DONE
                                else -> ItemStatus.FAILED
                            }
                            val finalMessage = when (finalStatus) {
                                ItemStatus.CANCELLED -> "Cancelled"
                                ItemStatus.SKIPPED -> "Skipped"
                                ItemStatus.DONE -> "Saved"
                                else -> result.error.ifBlank { "Download failed" }
                            }
                            setItemState(item.index, finalStatus, if (finalStatus == ItemStatus.DONE) 100 else 0, finalMessage, speed = "", etaSeconds = 0L, thumbnailUrl = item.thumbnailUrl)
                            when (finalStatus) {
                                ItemStatus.DONE -> {
                                    DownloadLog.log("DONE  [${item.index}/$total] ${item.title}")
                                    DownloadHistoryStore.record(
                                        this@DownloadService,
                                        HistoryEntry(
                                            url = item.url,
                                            title = item.title,
                                            platform = YouTubeUrl.platformLabel(item.url),
                                            targetPath = itemTargetDir.absolutePath,
                                            thumbnailUrl = item.thumbnailUrl,
                                            quality = itemQuality
                                        )
                                    )
                                    runCatching { SavedLinkStore.deleteByUrl(this@DownloadService, item.url) }
                                    maybeRemoveSavedSource(item.savedSourceUrl)
                                }
                                ItemStatus.CANCELLED -> DownloadLog.log("CANCEL[${item.index}/$total] ${item.title}")
                                ItemStatus.SKIPPED -> DownloadLog.log("SKIP[${item.index}/$total] ${item.title}")
                                else -> {
                                    DownloadLog.log("FAIL  [${item.index}/$total] ${item.title} :: ${result.error}")
                                    failed.add(item.title)
                                }
                            }

                            val overall = overallProgress()
                            val done = finishedCount.get()
                            val message = when (finalStatus) {
                                ItemStatus.DONE -> "Finished: ${item.title}\n$done of $total done ($overall%)"
                                ItemStatus.CANCELLED -> "Cancelled: ${item.title}\n$done of $total done ($overall%)"
                                ItemStatus.SKIPPED -> "Skipped: ${item.title}\n$done of $total done ($overall%)"
                                else -> "Failed: ${item.title}\n$done of $total done ($overall%)"
                            }
                            publish(message, overall, false)
                        } finally {
                            activeTasks.decrementAndGet()
                        }
                    }
                }
            }
        }

        workersRunning = false
        runActive = false
        if (cancelled) {
            releaseWakeLock()
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return
        }

        // Scan common output dirs touched by this run.
        val dirsToScan = synchronized(persistLock) {
            masterItems.values.mapNotNull { it.targetDir }.toSet() + targetDir.absolutePath
        }
        dirsToScan.forEach { path ->
            File(path).listFiles()?.forEach { file ->
                MediaScannerConnection.scanFile(this@DownloadService, arrayOf(file.absolutePath), null, null)
            }
        }

        val total = totalCount()
        val cancelledCount = cancelledItems.size
        val doneMsg = when {
            failed.isNotEmpty() -> "Finished with ${failed.size} error(s). Open Settings -> Save download log and share it."
            cancelledCount > 0 -> "Done! (${cancelledCount} cancelled, ${skippedCount.get()} skipped)."
            skippedCount.get() > 0 -> "Done! $total video(s) ready (${skippedCount.get()} already downloaded)."
            else -> "Done! Open 'Library' tab to watch your ${finishedCount.get()} video(s)."
        }
        DownloadLog.log("Run finished: ${(finishedCount.get() - failed.size - skippedCount.get() - cancelledCount).coerceAtLeast(0)} ok, ${failed.size} failed, ${skippedCount.get()} skipped, $cancelledCount cancelled")
        DownloadLog.export(this@DownloadService)

        DownloadStateHolder.update(false, 100, doneMsg)
        updateNotification(doneMsg, 100, false, ongoing = false)

        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
        if (failed.isEmpty() && pausedItems.isEmpty()) {
            clearPersistedRun()
        }
    }

    private suspend fun waitIfPaused() {
        var notified = false
        while (paused && !cancelled) {
            if (!notified) {
                publishPaused()
                notified = true
            }
            kotlinx.coroutines.delay(500L)
        }
    }

    private fun publishPaused() {
        DownloadStateHolder.update(true, DownloadStateHolder.state.value.progress, "Paused", true)
        updateNotification("Paused", DownloadStateHolder.state.value.progress, false)
    }

    private fun hasEnoughStorage(targetDir: File): Boolean =
        runCatching {
            val stat = StatFs(targetDir.absolutePath)
            stat.availableBytes >= MIN_FREE_BYTES
        }.getOrDefault(false)

    private fun nextItemIndex(): Int {
        val maxExisting = synchronized(persistLock) { masterItems.keys.maxOrNull() ?: 0 }
        val maxState = (DownloadStateHolder.itemStates.value.keys.maxOrNull() ?: 0)
        return maxOf(maxExisting, maxState) + 1
    }

    private fun normalizeIncomingItems(items: List<DownloadTaskItem>, fallbackDir: File, fallbackQuality: String, isPlaylist: Boolean, savedSourceUrl: String?, allowReuseExisting: Boolean = false): List<DownloadTaskItem> {
        var next = nextItemIndex()
        val used = synchronized(persistLock) { HashSet(masterItems.keys) }
        return items.map { item ->
            var idx = if (item.index > 0) item.index else next++
            if (allowReuseExisting && idx in used) {
                // Retry keeps the existing row identity so the failed row turns into a queued row.
                used.remove(idx)
            } else {
                while (!used.add(idx)) idx = ++next
            }
            item.copy(
                index = idx,
                targetDir = item.targetDir ?: fallbackDir.absolutePath,
                quality = item.quality ?: fallbackQuality,
                savedSourceUrl = item.savedSourceUrl ?: savedSourceUrl,
                isPlaylist = isPlaylist
            )
        }
    }

    private fun enqueueItems(items: List<DownloadTaskItem>, targetDir: File, isPlaylist: Boolean, quality: String, savedSourceUrl: String? = null, allowReuseExisting: Boolean = false) {
        if (items.isEmpty()) return
        val normalized = normalizeIncomingItems(items, targetDir, quality, isPlaylist, savedSourceUrl, allowReuseExisting)
        synchronized(persistLock) {
            normalized.forEach { item ->
                masterItems[item.index] = item
                pendingQueue.add(item)
            }
            lastItems = masterItems.values.toList()
            lastTargetDir = targetDir
            lastPlaylist = isPlaylist
            lastQuality = quality
            totalItemsCount = (totalItemsCount.coerceAtLeast(lastItems.size))
            lastEnqueueAtMs = System.currentTimeMillis()
        }
        val mergedStates = DownloadStateHolder.itemStates.value.toMutableMap()
        normalized.forEach { item ->
            mergedStates[item.index] = ItemState(ItemStatus.QUEUED, 0, "Queued", item.title, "", 0L, item.thumbnailUrl)
        }
        DownloadStateHolder.updateItems(mergedStates)
        persistRun(lastItems)
        persistStates(mergedStates)
        val msg = if (normalized.size == 1) "Added to queue: ${normalized.first().title}" else "Added ${normalized.size} videos to queue"
        DownloadStateHolder.update(true, DownloadStateHolder.state.value.progress, msg, isPaused = paused)
        updateNotification(msg, DownloadStateHolder.state.value.progress, false, ongoing = true)
        FlowSaveWidgetProvider.updateAll(this)
        DownloadLog.log("QUEUE +${normalized.size} (running=${activeJob?.isActive == true})")

        if (!workersRunning || activeJob?.isActive != true) {
            // Rebuild queue from persisted/master queued states.
            val queued = synchronized(persistLock) {
                val states = DownloadStateHolder.itemStates.value
                pendingQueue.clear()
                val q = masterItems.values.filter { (states[it.index]?.status ?: ItemStatus.QUEUED) == ItemStatus.QUEUED }
                pendingQueue.addAll(q)
                q.toList()
            }
            startRun(queued, targetDir, isPlaylist, quality, preserveControlSets = true, bootstrapFromExisting = false)
        }
    }

    private fun preferences() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun persistRun(items: List<DownloadTaskItem>) {
        synchronized(persistLock) {
            val json = JSONObject().apply {
                put(EXTRA_TARGET_DIR, lastTargetDir?.absolutePath)
                put(EXTRA_IS_PLAYLIST, lastPlaylist)
                put(EXTRA_QUALITY, lastQuality)
                put(EXTRA_ITEMS, JSONArray().apply {
                    items.forEach {
                        put(JSONObject().apply {
                            put("index", it.index)
                            put("title", it.title)
                            put("url", it.url)
                            put("thumbnailUrl", it.thumbnailUrl ?: "")
                            put("targetDir", it.targetDir ?: "")
                            put("quality", it.quality ?: "")
                            put("savedSourceUrl", it.savedSourceUrl ?: "")
                            put("isPlaylist", it.isPlaylist)
                        })
                    }
                })
            }
            preferences().edit().putString(KEY_RUN, json.toString()).apply()
        }
    }

    private fun persistStates(states: Map<Int, ItemState>) {
        synchronized(persistLock) {
            val run = preferences().getString(KEY_RUN, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
            run.put("states", JSONArray().apply {
                states.forEach { (index, state) ->
                    put(JSONObject().apply {
                        put("index", index); put("status", state.status.name)
                        put("percent", state.percent); put("message", state.message); put("title", state.title)
                        put("speed", state.speed); put("etaSeconds", state.etaSeconds); put("thumbnailUrl", state.thumbnailUrl ?: "")
                    })
                }
            })
            preferences().edit().putString(KEY_RUN, run.toString()).apply()
        }
    }

    private fun clearPersistedRun() {
        synchronized(persistLock) {
            preferences().edit().remove(KEY_RUN).apply()
        }
    }

    private fun restorePersistedRun() {
        val run = preferences().getString(KEY_RUN, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        val jsonItems = run.optJSONArray(EXTRA_ITEMS) ?: return
        val items = ArrayList<DownloadTaskItem>(jsonItems.length())
        for (i in 0 until jsonItems.length()) {
            val item = jsonItems.optJSONObject(i) ?: continue
            items += DownloadTaskItem(
                index = item.optInt("index"),
                title = item.optString("title"),
                url = item.optString("url"),
                thumbnailUrl = item.optString("thumbnailUrl").ifBlank { null },
                targetDir = item.optString("targetDir").ifBlank { null },
                quality = item.optString("quality").ifBlank { null },
                savedSourceUrl = item.optString("savedSourceUrl").ifBlank { null },
                isPlaylist = item.optBoolean("isPlaylist", false)
            )
        }
        if (items.isEmpty()) return
        lastItems = items
        lastTargetDir = run.optString(EXTRA_TARGET_DIR).takeIf { it.isNotBlank() }?.let(::File)
        lastPlaylist = run.optBoolean(EXTRA_IS_PLAYLIST)
        lastQuality = run.optString(EXTRA_QUALITY, "1080p")
        val states = mutableMapOf<Int, ItemState>()
        run.optJSONArray("states")?.let { array ->
            for (i in 0 until array.length()) {
                val state = array.optJSONObject(i) ?: continue
                val status = runCatching { ItemStatus.valueOf(state.optString("status")) }.getOrNull() ?: continue
                states[state.optInt("index")] = ItemState(status, state.optInt("percent"), state.optString("message"), state.optString("title"), state.optString("speed"), state.optLong("etaSeconds", 0L), state.optString("thumbnailUrl").ifBlank { null })
            }
        }
        DownloadStateHolder.updateItems(states)
        // START_STICKY causes Android to call onStartCommand(null) after process death.
    }

    private data class DownloadAttemptResult(val success: Boolean, val error: String = "", val cancelled: Boolean = false)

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
        onProgress: (Int, Long, String) -> Unit,
        onMessage: (String) -> Unit,
        onRetry: () -> Unit
    ): DownloadAttemptResult {
        // Android ext4/f2fs enforces a 255-byte filename limit (NOT characters). Multi-byte
        // UTF-8 scripts like Khmer use 3 bytes/char, so .110B/.120B keeps both final files
        // and intermediate .fNNN.mp4.part files safely under the limit.
        val template = if (isPlaylist) {
            "%02d - %%(title).110B.%%(ext)s".format(item.index)
        } else {
            "%(title).120B.%(ext)s"
        }

        val directWritable = DownloadFolderHelper.ensureWritableDir(targetDir)
        val useStaging = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || !directWritable
        val stagingDir = if (useStaging) {
            File(filesDir, "ytdl-staging/${System.currentTimeMillis()}_${item.index}").apply { mkdirs() }
        } else {
            null
        }
        val workDir = stagingDir ?: targetDir
        DownloadLog.log(
            "DEST_PROBE[${item.index}/$total] sdk=${android.os.Build.VERSION.SDK_INT} " +
                "directWritable=$directWritable staging=${stagingDir != null}"
        )

        clearStalePartials(workDir, item, isPlaylist, total)

        val isShortFormSocial = run {
            val host = runCatching { java.net.URI(item.url).host }.getOrNull()
            YouTubeUrl.isTikTokHost(host) || YouTubeUrl.isInstagramHost(host) || YouTubeUrl.isXHost(host)
        }
        val firstUseAria2 = !isShortFormSocial

        return try {
            executeDownload(
                item = item,
                formatSelector = formatSelector,
                targetDir = workDir,
                template = template,
                useAria2 = firstUseAria2,
                total = total,
                archivePath = archivePath,
                onProgress = onProgress,
                onMessage = onMessage
            )
            if (stagingDir != null) {
                publishStagedOutputs(stagingDir, targetDir)
            }
            DownloadAttemptResult(true)
        } catch (e: ItemCancelledException) {
            clearStalePartials(targetDir, item, isPlaylist, total)
            DownloadAttemptResult(false, "Cancelled", cancelled = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val firstError = rootCauseMessage(e)
            DownloadLog.logError(if (firstUseAria2) "FAIL-ARIA2 [${item.index}/$total]" else "FAIL-TRY1 [${item.index}/$total]", firstError, e)
            // aria2 can leave a corrupt .part/.aria2 control file. If the native retry resumes
            // from it, the same video fails again on every retry. Remove this item's leftovers
            // first so the second attempt starts clean.
            clearStalePartials(targetDir, item, isPlaylist, total)
            if (cancelled || item.index in cancelledItems) {
                return DownloadAttemptResult(false, "Cancelled", cancelled = true)
            }
            if (!firstUseAria2) {
                // TikTok intermittently rejects back-to-back requests without impersonation.
                runCatching { Thread.sleep(1200L) }
            }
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
            } catch (e2: ItemCancelledException) {
                clearStalePartials(targetDir, item, isPlaylist, total)
                DownloadAttemptResult(false, "Cancelled", cancelled = true)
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
    private fun publishStagedOutputs(stagingDir: File, targetDir: File) {
        val outputs = stagingDir.listFiles { f ->
            f.isFile && !f.name.startsWith(".") && f.extension.equals("mp4", ignoreCase = true)
        } ?: emptyArray()
        for (src in outputs) {
            val directDest = File(targetDir, src.name)
            val copiedDirect = runCatching {
                targetDir.mkdirs()
                src.copyTo(directDest, overwrite = true)
                directDest.exists() && directDest.length() == src.length()
            }.getOrDefault(false)
            if (!copiedDirect && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                publishToMediaStoreDownloads(src, targetDir.name)
            }
        }
        runCatching { stagingDir.deleteRecursively() }
    }

    private fun publishToMediaStoreDownloads(src: File, subfolder: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val relPath = if (subfolder.isNotBlank() && subfolder != "YouTubeDownloader") {
            "${android.os.Environment.DIRECTORY_DOWNLOADS}/YouTubeDownloader/$subfolder"
        } else {
            "${android.os.Environment.DIRECTORY_DOWNLOADS}/YouTubeDownloader"
        }
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, src.name)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            runCatching { contentResolver.delete(uri, null, null) }
            throw t
        }
    }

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
        onProgress: (Int, Long, String) -> Unit,
        onMessage: (String) -> Unit
    ) {
        val request = YoutubeDLRequest(item.url).apply {
            addOption("-f", formatSelector)
            addOption("--merge-output-format", "mp4")
            addOption("--no-playlist")
            addOption("--no-update")
            CookiesStore.activeFile(this@DownloadService)?.let { cookieFile ->
                addOption("--cookies", cookieFile.absolutePath)
            }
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

        val processId = "flowsave-item-${item.index}"
        activeProcessIds[item.index] = processId
        try {
            YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                if (progress >= 0f) {
                    onProgress(progress.toInt().coerceIn(0, 100), etaInSeconds, line)
                } else if (line.isNotBlank()) {
                    onMessage("[${item.index}/$total] $line")
                }
            }
        } finally {
            activeProcessIds.remove(item.index, processId)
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
        .setContentTitle("FlowSave")
        .setContentText(text)
        .setOngoing(ongoing)
        .setOnlyAlertOnce(true)
        .setProgress(100, progress, indeterminate)
        .apply {
            if (ongoing) {
                val isPaused = DownloadStateHolder.state.value.isPaused
                addAction(
                    if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                    if (isPaused) "Resume" else "Pause",
                    PendingIntent.getService(
                        this@DownloadService, 1,
                        Intent(this@DownloadService, DownloadService::class.java).setAction(
                            if (isPaused) ACTION_RESUME else ACTION_PAUSE
                        ), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                addAction(
                    android.R.drawable.ic_menu_close_clear_cancel, "Cancel",
                    PendingIntent.getService(
                        this@DownloadService, 2,
                        Intent(this@DownloadService, DownloadService::class.java).setAction(ACTION_CANCEL),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            } else if (DownloadStateHolder.itemStates.value.values.any { it.status == ItemStatus.FAILED }) {
                addAction(
                    android.R.drawable.ic_popup_sync, "Retry all",
                    PendingIntent.getService(
                        this@DownloadService, 3,
                        Intent(this@DownloadService, DownloadService::class.java).setAction(ACTION_RETRY_ALL),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
        }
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
        FlowSaveWidgetProvider.updateAll(this)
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
