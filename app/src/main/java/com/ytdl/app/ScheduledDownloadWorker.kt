package com.ytdl.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed background download scheduler. Survives app closure and device
 * reboot while honoring optional Wi-Fi-only (unmetered) and charging constraints.
 * When constraints and delay are satisfied, it starts [DownloadService] with the
 * saved task items.
 */
class ScheduledDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemsJson = inputData.getString(KEY_ITEMS_JSON) ?: return Result.failure()
        val targetPath = inputData.getString(KEY_TARGET_DIR) ?: return Result.failure()
        val isPlaylist = inputData.getBoolean(KEY_IS_PLAYLIST, false)
        val quality = inputData.getString(KEY_QUALITY) ?: "1080p"

        val items = parseItems(itemsJson)
        if (items.isEmpty()) return Result.failure()

        val targetDir = File(targetPath).apply { mkdirs() }
        return try {
            DownloadService.start(
                context = applicationContext,
                items = ArrayList(items),
                targetDir = targetDir,
                isPlaylist = isPlaylist,
                quality = quality,
                savedSourceUrl = items.firstNotNullOfOrNull { it.savedSourceUrl }
            )
            Result.success()
        } catch (e: Exception) {
            DownloadLog.logError("SCHEDULE start failed", e.message ?: "Could not start scheduled download", e)
            postReadyNotification(items.size)
            Result.success()
        }
    }

    private fun postReadyNotification(count: Int) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    DownloadService.CHANNEL_ID,
                    "Video Downloads",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            3001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(applicationContext, DownloadService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(applicationContext.getString(R.string.schedule_ready_title))
            .setContentText(applicationContext.getString(R.string.schedule_ready_body, count))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { manager.notify(3001, notif) }
    }

    companion object {
        const val TAG = "flowsave_scheduled_download"
        const val KEY_ITEMS_JSON = "items_json"
        const val KEY_TARGET_DIR = "target_dir"
        const val KEY_IS_PLAYLIST = "is_playlist"
        const val KEY_QUALITY = "quality"
        const val KEY_LABEL = "label"

        fun serializeItems(items: List<DownloadTaskItem>): String {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject().apply {
                        put("index", item.index)
                        put("title", item.title)
                        put("url", item.url)
                        put("thumbnailUrl", item.thumbnailUrl.orEmpty())
                        put("savedSourceUrl", item.savedSourceUrl.orEmpty())
                        put("isPlaylist", item.isPlaylist)
                    }
                )
            }
            return arr.toString()
        }

        fun parseItems(raw: String?): List<DownloadTaskItem> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<DownloadTaskItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url").trim()
                    if (url.isEmpty()) continue
                    out += DownloadTaskItem(
                        index = obj.optInt("index", i + 1),
                        title = obj.optString("title"),
                        url = url,
                        thumbnailUrl = obj.optString("thumbnailUrl").ifBlank { null },
                        savedSourceUrl = obj.optString("savedSourceUrl").ifBlank { null },
                        isPlaylist = obj.optBoolean("isPlaylist", false)
                    )
                }
                out
            }.getOrDefault(emptyList())
        }

        fun enqueue(
            context: Context,
            items: List<DownloadTaskItem>,
            targetDir: File,
            isPlaylist: Boolean,
            quality: String,
            delayMinutes: Long,
            wifiOnly: Boolean,
            requiresCharging: Boolean,
            label: String
        ): UUID {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(requiresCharging)
                .build()

            val data = Data.Builder()
                .putString(KEY_ITEMS_JSON, serializeItems(items))
                .putString(KEY_TARGET_DIR, targetDir.absolutePath)
                .putBoolean(KEY_IS_PLAYLIST, isPlaylist)
                .putString(KEY_QUALITY, quality)
                .putString(KEY_LABEL, label)
                .build()

            val builder = OneTimeWorkRequestBuilder<ScheduledDownloadWorker>()
                .setConstraints(constraints)
                .setInputData(data)
                .addTag(TAG)
            if (delayMinutes > 0L) {
                builder.setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            }

            val request = builder.build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "scheduled_${request.id}",
                ExistingWorkPolicy.KEEP,
                request
            )
            return request.id
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        fun cancel(context: Context, id: UUID) {
            WorkManager.getInstance(context).cancelWorkById(id)
        }

        fun pendingCount(context: Context): Int = runCatching {
            WorkManager.getInstance(context)
                .getWorkInfosByTag(TAG)
                .get()
                .count { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        }.getOrDefault(0)
    }
}
