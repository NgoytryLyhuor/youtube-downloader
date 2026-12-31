package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecentDownloadsAdapter(
    private val onPlayClick: (File) -> Unit
) : RecyclerView.Adapter<RecentDownloadsAdapter.ViewHolder>() {

    private var items: List<RecentDownloadItem> = emptyList()

    fun submitItems(newItems: List<RecentDownloadItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recent_download, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumb, 6f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        ThumbnailLoader.loadLocalVideo(holder.thumb, item.file)
        holder.title.text = item.file.nameWithoutExtension
        val dateText = runCatching {
            SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(item.file.lastModified()))
        }.getOrDefault("")
        holder.meta.text = buildList {
            add(PlaylistParser.formatFileSize(item.sizeBytes))
            if (dateText.isNotEmpty()) add(dateText)
        }.joinToString(" · ")
        holder.itemView.setOnClickListener { onPlayClick(item.file) }
        holder.playBtn.setOnClickListener { onPlayClick(item.file) }
    }

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumb: ImageView = view.findViewById(R.id.recentThumb)
        val title: TextView = view.findViewById(R.id.recentTitle)
        val meta: TextView = view.findViewById(R.id.recentMeta)
        val playBtn: Button = view.findViewById(R.id.recentPlayBtn)
    }
}
