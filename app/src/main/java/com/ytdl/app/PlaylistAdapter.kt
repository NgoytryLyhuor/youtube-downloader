package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class PlaylistAdapter(
    private val onSelectionChanged: (Int) -> Unit,
    private val onRetry: (VideoItem) -> Unit
) : RecyclerView.Adapter<PlaylistAdapter.ViewHolder>() {

    private val items = mutableListOf<VideoItem>()
    private var itemStates: Map<Int, ItemState> = emptyMap()

    fun submitList(newItems: List<VideoItem>) {
        items.clear()
        items.addAll(newItems)
        itemStates = emptyMap()
        notifyDataSetChanged()
        onSelectionChanged(selectedItems().size)
    }

    fun selectAll(selected: Boolean) {
        items.forEach { it.isSelected = selected }
        notifyDataSetChanged()
        onSelectionChanged(selectedItems().size)
    }

    fun selectedItems(): List<VideoItem> = items.filter { it.isSelected }

    /** Applies the live download status map, rebinding only the rows that changed. */
    fun submitStates(newStates: Map<Int, ItemState>) {
        val previous = itemStates
        itemStates = newStates
        for (position in items.indices) {
            val index = items[position].index
            if (previous[index] != newStates[index]) {
                notifyItemChanged(position)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_video, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 8f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.checkBox.setOnCheckedChangeListener(null)
        holder.checkBox.isChecked = item.isSelected
        holder.titleText.text = "[${item.index}] ${item.title}"
        holder.durationText.text = item.duration
        ThumbnailLoader.loadRemote(holder.thumbnail, item.thumbnailUrl)

        bindStatus(holder, item)
        bindSelection(holder, item)
    }

    private fun bindSelection(holder: ViewHolder, item: VideoItem) {
        holder.itemView.setOnClickListener {
            item.isSelected = !item.isSelected
            holder.checkBox.isChecked = item.isSelected
            onSelectionChanged(selectedItems().size)
        }
        holder.checkBox.setOnCheckedChangeListener { _, isChecked ->
            item.isSelected = isChecked
            onSelectionChanged(selectedItems().size)
        }
    }

    private fun bindStatus(holder: ViewHolder, item: VideoItem) {
        val context = holder.itemView.context
        val state = itemStates[item.index]

        holder.statusText.visibility = View.GONE
        holder.progress.visibility = View.GONE
        holder.retryButton.visibility = View.GONE
        holder.retryButton.setOnClickListener(null)

        when (state?.status) {
            ItemStatus.QUEUED -> {
                showStatus(holder, context.getString(R.string.queue_status_queued), context.getColor(R.color.flow_text_muted))
            }
            ItemStatus.CANCELLED -> {
                showStatus(holder, context.getString(R.string.queue_status_cancelled), context.getColor(R.color.flow_text_muted))
            }
            ItemStatus.DOWNLOADING -> {
                showStatus(holder, "${state.percent}%", context.getColor(R.color.flow_accent_warm))
                holder.progress.visibility = View.VISIBLE
                holder.progress.progress = state.percent
            }
            ItemStatus.PAUSED -> {
                showStatus(holder, "${context.getString(R.string.queue_status_paused)} · ${state.percent}%", context.getColor(R.color.flow_text_muted))
                holder.progress.visibility = View.VISIBLE
                holder.progress.progress = state.percent
            }
            ItemStatus.RETRYING -> {
                val msg = state.message.ifBlank { context.getString(R.string.queue_status_retrying) }
                showStatus(holder, msg, context.getColor(R.color.flow_accent_warm))
            }
            ItemStatus.DONE -> {
                showStatus(holder, "✓ ${context.getString(R.string.queue_status_done)}", context.getColor(R.color.flow_secondary))
            }
            ItemStatus.FAILED -> {
                val short = state.message.ifBlank { context.getString(R.string.queue_status_failed) }
                val label = if (short.length > 70) short.take(67) + "..." else short
                showStatus(holder, "${context.getString(R.string.queue_status_failed)}: $label", context.getColor(R.color.flow_danger))
                holder.retryButton.visibility = View.VISIBLE
                holder.retryButton.setOnClickListener { onRetry(item) }
            }
            ItemStatus.SKIPPED -> {
                showStatus(holder, context.getString(R.string.playlist_status_already_saved), context.getColor(R.color.flow_text_secondary))
            }
            null -> Unit
        }
    }

    private fun showStatus(holder: ViewHolder, text: String, color: Int) {
        holder.statusText.text = text
        holder.statusText.setTextColor(color)
        holder.statusText.visibility = View.VISIBLE
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val checkBox: CheckBox = view.findViewById(R.id.itemCheckBox)
        val thumbnail: ImageView = view.findViewById(R.id.itemThumbnail)
        val titleText: TextView = view.findViewById(R.id.itemTitle)
        val durationText: TextView = view.findViewById(R.id.itemDuration)
        val statusText: TextView = view.findViewById(R.id.itemStatus)
        val progress: ProgressBar = view.findViewById(R.id.itemProgress)
        val retryButton: Button = view.findViewById(R.id.itemRetry)
    }
}
