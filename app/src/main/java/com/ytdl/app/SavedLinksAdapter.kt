package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class SavedLinksAdapter(
    private val onDownload: (SavedLink) -> Unit,
    private val onCopy: (SavedLink) -> Unit,
    private val onDelete: (SavedLink) -> Unit,
    private val onRefresh: (SavedLink) -> Unit
) : RecyclerView.Adapter<SavedLinksAdapter.ViewHolder>() {

    private var items: List<SavedLink> = emptyList()

    fun submitList(newItems: List<SavedLink>) {
        val old = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = old.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean = old[oldPos].id == newItems[newPos].id
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean = old[oldPos] == newItems[newPos]
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_saved_link, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 8f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context

        val displayTitle = when {
            item.title.isNotBlank() -> item.title
            item.previewState == SavedPreviewState.PENDING -> context.getString(R.string.saved_fetching_preview)
            else -> item.url
        }
        holder.title.text = displayTitle
        holder.urlText.text = item.url

        val metaParts = buildList {
            val platform = item.platform.ifBlank { YouTubeUrl.platformLabel(item.url) }
            if (platform.isNotBlank()) add(platform)
            when {
                item.previewState == SavedPreviewState.PENDING -> add(context.getString(R.string.saved_fetching_preview))
                item.previewState == SavedPreviewState.FAILED && item.title.isBlank() -> add(context.getString(R.string.saved_preview_unavailable))
                item.isPlaylist && item.itemCount > 0 -> add(context.getString(R.string.saved_playlist_badge, item.itemCount))
                item.durationText.isNotBlank() -> add(item.durationText)
            }
        }
        holder.meta.text = metaParts.joinToString(" · ")
        holder.meta.visibility = if (metaParts.isEmpty()) View.GONE else View.VISIBLE

        ThumbnailLoader.loadRemote(holder.thumbnail, item.thumbnailUrl)

        holder.downloadBtn.setOnClickListener { onDownload(item) }
        holder.copyBtn.setOnClickListener { onCopy(item) }
        holder.deleteBtn.setOnClickListener { onDelete(item) }
        holder.refreshBtn.visibility = if (item.previewState == SavedPreviewState.FAILED) View.VISIBLE else View.GONE
        holder.refreshBtn.setOnClickListener { onRefresh(item) }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.savedThumbnail)
        val title: TextView = view.findViewById(R.id.savedTitle)
        val meta: TextView = view.findViewById(R.id.savedMeta)
        val urlText: TextView = view.findViewById(R.id.savedUrl)
        val actions: LinearLayout = view.findViewById(R.id.savedActions)
        val downloadBtn: Button = view.findViewById(R.id.savedDownloadBtn)
        val copyBtn: Button = view.findViewById(R.id.savedCopyBtn)
        val deleteBtn: Button = view.findViewById(R.id.savedDeleteBtn)
        val refreshBtn: Button = view.findViewById(R.id.savedRefreshBtn)
    }
}
