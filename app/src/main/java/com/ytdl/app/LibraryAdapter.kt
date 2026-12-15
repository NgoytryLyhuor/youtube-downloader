package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LibraryAdapter(
    private val onItemClick: (File) -> Unit,
    private val onMoreClick: (View, File) -> Unit
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    private var entries: List<File> = emptyList()

    fun submitFiles(files: List<File>) {
        val oldList = entries
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldList.size
            override fun getNewListSize(): Int = files.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldList[oldPos].absolutePath == files[newPos].absolutePath
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = oldList[oldPos]
                val b = files[newPos]
                return a.name == b.name && a.length() == b.length() && a.lastModified() == b.lastModified()
            }
        })
        entries = files.toList()
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_library, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 8f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = entries[position]
        val dateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        val dateText = runCatching { dateFormat.format(Date(file.lastModified())) }.getOrDefault("")
        ThumbnailLoader.loadLocalVideo(holder.thumbnail, file)
        if (file.isDirectory) {
            val count = file.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }?.size ?: 0
            holder.folderBadge.visibility = View.VISIBLE
            holder.titleText.text = file.name
            holder.subtitleText.text = buildList {
                add("$count MP4")
                if (dateText.isNotEmpty()) add(dateText)
            }.joinToString(" · ")
        } else {
            holder.folderBadge.visibility = View.GONE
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
        val folderBadge: ImageView = view.findViewById(R.id.libFolderBadge)
        val titleText: TextView = view.findViewById(R.id.libTitle)
        val subtitleText: TextView = view.findViewById(R.id.libSubtitle)
        val moreButton: Button = view.findViewById(R.id.libMoreBtn)
    }
}
