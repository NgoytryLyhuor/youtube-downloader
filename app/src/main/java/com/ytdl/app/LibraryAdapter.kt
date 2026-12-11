package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class LibraryAdapter(
    private val onItemClick: (File) -> Unit,
    private val onDeleteClick: (File) -> Unit
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    private val entries = mutableListOf<File>()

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
        ThumbnailLoader.loadLocalVideo(holder.thumbnail, file)
        if (file.isDirectory) {
            val count = file.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }?.size ?: 0
            holder.iconText.visibility = View.VISIBLE
            holder.iconText.text = "📁"
            holder.titleText.text = file.name
            holder.subtitleText.text = "$count video(s)"
        } else {
            holder.iconText.visibility = View.GONE
            holder.titleText.text = file.name
            holder.subtitleText.text = PlaylistParser.formatFileSize(file.length())
        }

        holder.itemView.setOnClickListener { onItemClick(file) }
        holder.deleteButton.setOnClickListener { onDeleteClick(file) }
    }

    override fun getItemCount(): Int = entries.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.libThumbnail)
        val iconText: TextView = view.findViewById(R.id.libIcon)
        val titleText: TextView = view.findViewById(R.id.libTitle)
        val subtitleText: TextView = view.findViewById(R.id.libSubtitle)
        val deleteButton: Button = view.findViewById(R.id.libDeleteBtn)
    }
}
