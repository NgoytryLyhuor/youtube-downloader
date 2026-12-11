package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class PlaylistAdapter(
    private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<PlaylistAdapter.ViewHolder>() {

    private val items = mutableListOf<VideoItem>()

    fun submitList(newItems: List<VideoItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
        onSelectionChanged(selectedItems().size)
    }

    fun selectAll(selected: Boolean) {
        items.forEach { it.isSelected = selected }
        notifyDataSetChanged()
        onSelectionChanged(selectedItems().size)
    }

    fun selectedItems(): List<VideoItem> = items.filter { it.isSelected }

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

    override fun getItemCount(): Int = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val checkBox: CheckBox = view.findViewById(R.id.itemCheckBox)
        val thumbnail: ImageView = view.findViewById(R.id.itemThumbnail)
        val titleText: TextView = view.findViewById(R.id.itemTitle)
        val durationText: TextView = view.findViewById(R.id.itemDuration)
    }
}
