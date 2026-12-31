package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class QueueAdapter(
    private val onPause: (Int) -> Unit,
    private val onResume: (Int) -> Unit,
    private val onCancel: (Int, ItemState) -> Unit,
    private val onRetry: (Int) -> Unit,
    private val onDismiss: (Int) -> Unit
) : RecyclerView.Adapter<QueueAdapter.ViewHolder>() {

    private var entries: List<Pair<Int, ItemState>> = emptyList()

    fun submitStates(states: Map<Int, ItemState>) {
        val sorted = states.entries
            .sortedWith(
                compareBy<Map.Entry<Int, ItemState>> { statusRank(it.value.status) }
                    .thenBy { it.key }
            )
            .map { it.key to it.value }
        if (sorted == entries) return

        val oldList = entries
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldList.size
            override fun getNewListSize(): Int = sorted.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldList[oldPos].first == sorted[newPos].first
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldList[oldPos].second == sorted[newPos].second
        })
        entries = sorted
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_queue, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 8f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val (index, state) = entries[position]
        val context = holder.itemView.context

        holder.title.text = state.title.ifBlank { context.getString(R.string.queue_video_fallback, index) }
        ThumbnailLoader.loadRemote(holder.thumbnail, state.thumbnailUrl)

        val redundantEnglishStates = setOf("paused", "cancelled", "saved", "already downloaded", "done")
        val statusLabel = statusText(context, state.status)
        val details = buildList {
            add(statusLabel)
            if (state.status == ItemStatus.DOWNLOADING || state.status == ItemStatus.PAUSED || state.status == ItemStatus.QUEUED) {
                add("${state.percent}%")
            }
            if (state.status == ItemStatus.DOWNLOADING && state.speed.isNotBlank()) {
                add(state.speed)
            }
            if (state.status == ItemStatus.DOWNLOADING && state.etaSeconds > 0L) {
                val eta = QueueFormatters.formatEta(state.etaSeconds)
                if (eta.isNotEmpty()) {
                    add(context.getString(R.string.queue_eta_formatted, eta))
                }
            }
            val msgTrim = state.message.trim()
            if (msgTrim.isNotEmpty() &&
                !msgTrim.equals(statusLabel, ignoreCase = true) &&
                msgTrim.lowercase() !in redundantEnglishStates
            ) {
                add(msgTrim)
            }
        }
        holder.status.text = details.joinToString(" · ")

        val showProgress = state.status == ItemStatus.DOWNLOADING ||
            state.status == ItemStatus.PAUSED ||
            state.status == ItemStatus.QUEUED ||
            state.status == ItemStatus.RETRYING
        holder.progress.visibility = if (showProgress) View.VISIBLE else View.GONE
        holder.progress.progress = state.percent.coerceIn(0, 100)

        when (state.status) {
            ItemStatus.DOWNLOADING, ItemStatus.QUEUED, ItemStatus.RETRYING -> {
                holder.actions.visibility = View.VISIBLE
                holder.primaryBtn.visibility = View.VISIBLE
                holder.primaryBtn.text = context.getString(R.string.queue_action_pause)
                holder.primaryBtn.contentDescription = context.getString(R.string.queue_action_pause)
                holder.primaryBtn.setOnClickListener { onPause(index) }

                holder.secondaryBtn.visibility = View.VISIBLE
                holder.secondaryBtn.text = context.getString(R.string.queue_action_cancel)
                holder.secondaryBtn.contentDescription = context.getString(R.string.queue_action_cancel)
                holder.secondaryBtn.setOnClickListener { onCancel(index, state) }
            }
            ItemStatus.PAUSED -> {
                holder.actions.visibility = View.VISIBLE
                holder.primaryBtn.visibility = View.VISIBLE
                holder.primaryBtn.text = context.getString(R.string.queue_action_resume)
                holder.primaryBtn.contentDescription = context.getString(R.string.queue_action_resume)
                holder.primaryBtn.setOnClickListener { onResume(index) }

                holder.secondaryBtn.visibility = View.VISIBLE
                holder.secondaryBtn.text = context.getString(R.string.queue_action_cancel)
                holder.secondaryBtn.contentDescription = context.getString(R.string.queue_action_cancel)
                holder.secondaryBtn.setOnClickListener { onCancel(index, state) }
            }
            ItemStatus.FAILED -> {
                holder.actions.visibility = View.VISIBLE
                holder.primaryBtn.visibility = View.VISIBLE
                holder.primaryBtn.text = context.getString(R.string.queue_action_retry)
                holder.primaryBtn.contentDescription = context.getString(R.string.queue_action_retry)
                holder.primaryBtn.setOnClickListener { onRetry(index) }

                holder.secondaryBtn.visibility = View.VISIBLE
                holder.secondaryBtn.text = context.getString(R.string.queue_action_dismiss)
                holder.secondaryBtn.contentDescription = context.getString(R.string.queue_action_dismiss)
                holder.secondaryBtn.setOnClickListener { onDismiss(index) }
            }
            ItemStatus.DONE, ItemStatus.SKIPPED, ItemStatus.CANCELLED -> {
                holder.actions.visibility = View.VISIBLE
                holder.primaryBtn.visibility = View.GONE
                holder.secondaryBtn.visibility = View.VISIBLE
                holder.secondaryBtn.text = context.getString(R.string.queue_action_dismiss)
                holder.secondaryBtn.contentDescription = context.getString(R.string.queue_action_dismiss)
                holder.secondaryBtn.setOnClickListener { onDismiss(index) }
            }
        }
    }

    override fun getItemCount(): Int = entries.size

    private fun statusRank(status: ItemStatus): Int = when (status) {
        ItemStatus.DOWNLOADING -> 0
        ItemStatus.RETRYING -> 1
        ItemStatus.PAUSED -> 2
        ItemStatus.QUEUED -> 3
        ItemStatus.FAILED -> 4
        ItemStatus.DONE -> 5
        ItemStatus.SKIPPED, ItemStatus.CANCELLED -> 6
    }

    private fun statusText(context: android.content.Context, status: ItemStatus): String = when (status) {
        ItemStatus.QUEUED -> context.getString(R.string.queue_status_queued)
        ItemStatus.DOWNLOADING -> context.getString(R.string.queue_status_downloading)
        ItemStatus.PAUSED -> context.getString(R.string.queue_status_paused)
        ItemStatus.RETRYING -> context.getString(R.string.queue_status_retrying)
        ItemStatus.DONE -> context.getString(R.string.queue_status_done)
        ItemStatus.FAILED -> context.getString(R.string.queue_status_failed)
        ItemStatus.SKIPPED, ItemStatus.CANCELLED -> context.getString(R.string.queue_status_cancelled)
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.queueThumbnail)
        val title: TextView = view.findViewById(R.id.queueItemTitle)
        val status: TextView = view.findViewById(R.id.queueItemStatus)
        val progress: ProgressBar = view.findViewById(R.id.queueItemProgress)
        val actions: LinearLayout = view.findViewById(R.id.queueItemActions)
        val primaryBtn: Button = view.findViewById(R.id.queueItemPrimaryBtn)
        val secondaryBtn: Button = view.findViewById(R.id.queueItemSecondaryBtn)
    }
}
