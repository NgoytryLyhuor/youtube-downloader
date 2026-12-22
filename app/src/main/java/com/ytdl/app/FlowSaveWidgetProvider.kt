package com.ytdl.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class FlowSaveWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH || intent.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            updateAll(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.ytdl.app.action.WIDGET_REFRESH"
        const val ACTION_OPEN_TAB = "com.ytdl.app.action.WIDGET_OPEN_TAB"
        const val ACTION_PASTE_FETCH = "com.ytdl.app.action.WIDGET_PASTE_FETCH"
        const val EXTRA_TAB = "extra_tab"
        const val TAB_SAVED = "saved"
        const val TAB_QUEUE = "queue"
        const val TAB_DOWNLOAD = "download"

        fun updateAll(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val ids = appWidgetManager.getAppWidgetIds(
                ComponentName(context, FlowSaveWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            for (id in ids) {
                updateAppWidget(context, appWidgetManager, id)
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_flowsave)
            val state = DownloadStateHolder.state.value
            val itemStates = DownloadStateHolder.itemStates.value.values
            val running = itemStates.count { it.status == ItemStatus.DOWNLOADING || it.status == ItemStatus.RETRYING }
            val waiting = itemStates.count { it.status == ItemStatus.QUEUED }
            val savedCount = SavedLinkStore.load(context).size

            val statusText = when {
                state.isRunning && state.isPaused -> context.getString(R.string.widget_status_paused)
                state.isRunning -> context.getString(R.string.widget_status_downloading, state.progress.coerceIn(0, 100))
                else -> context.getString(R.string.widget_status_idle)
            }
            val subtitle = when {
                state.isRunning && state.statusText.isNotBlank() -> state.statusText
                waiting > 0 || running > 0 -> {
                    val parts = mutableListOf<String>()
                    if (running > 0) parts += context.getString(R.string.queue_count_downloading, running)
                    if (waiting > 0) parts += context.getString(R.string.queue_count_waiting, waiting)
                    parts.joinToString(" · ")
                }
                else -> context.getString(R.string.widget_description)
            }

            views.setTextViewText(R.id.widgetStatus, statusText)
            views.setTextViewText(R.id.widgetSubtitle, subtitle)
            views.setTextViewText(R.id.widgetSavedCount, context.getString(R.string.widget_saved_count, savedCount))
            views.setProgressBar(R.id.widgetProgress, 100, state.progress.coerceIn(0, 100), false)

            views.setOnClickPendingIntent(R.id.widgetRoot, openTabIntent(context, TAB_DOWNLOAD, 100))
            views.setOnClickPendingIntent(R.id.widgetPasteBtn, pasteIntent(context))
            views.setOnClickPendingIntent(R.id.widgetSavedBtn, openTabIntent(context, TAB_SAVED, 101))
            views.setOnClickPendingIntent(R.id.widgetQueueBtn, openTabIntent(context, TAB_QUEUE, 102))

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun openTabIntent(context: Context, tab: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_TAB
                putExtra(EXTRA_TAB, tab)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun pasteIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_PASTE_FETCH
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                103,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
