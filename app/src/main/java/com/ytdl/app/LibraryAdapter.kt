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

class LibraryAdapter(
    private val onItemClick: (File) -> Unit,
    private val onMoreClick: (View, File) -> Unit
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    private val entries = mutableListOf<File>()
    private val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    fun submitFiles(files: List<File>) {
        entries.clear()
        entries.addAll(files)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_library, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 10f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = entries[position]
        val dateText = runCatching { dateFormat.format(Date(file.lastModified())) }.getOrDefault("")
        ThumbnailLoader.loadLocalVideo(holder.thumbnail, file)
        if (file.isDirectory) {
            val count = file.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }?.size ?: 0
            holder.iconText.visibility = View.VISIBLE
            holder.iconText.text = "📁"
            holder.titleText.text = file.name
            holder.subtitleText.text = buildList {
                add("$count video(s)")
                if (dateText.isNotEmpty()) add(dateText)
            }.joinToString(" · ")
        } else {
            holder.iconText.visibility = View.GONE
            holder.titleText.text = file.nameWithoutExtension
            holder.subtitleText.text = buildList {
                add("MP4")
                add(PlaylistParser.formatFileSize(file.length()))
                if (dateText.isNotEmpty()) add(dateText)
            }.joinToString(" · ")
        }

        holder.itemView.setOnClickListener { onItemClick(file) }
        holder.moreButton.setOnClickListener { onMoreClick(it, file) }
    }

    override fun getItemCount(): Int = entries.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.libThumbnail)
        val iconText: TextView = view.findViewById(R.id.libIcon)
        val titleText: TextView = view.findViewById(R.id.libTitle)
        val subtitleText: TextView = view.findViewById(R.id.libSubtitle)
        val moreButton: Button = view.findViewById(R.id.libMoreBtn)
    }
}
