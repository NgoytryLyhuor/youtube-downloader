package com.ytdl.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LibraryAdapter(
    private val onItemClick: (File) -> Unit,
    private val onItemLongClick: (File) -> Unit,
    private val onMoreClick: (View, File) -> Unit,
    private val playbackPositionProvider: (File) -> Long = { 0L }
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_LIST = 0
        private const val VIEW_TYPE_GRID = 1
    }

    private var entries: List<File> = emptyList()
    var viewMode: LibraryViewMode = LibraryViewMode.LIST
        private set
    var isSelectionMode: Boolean = false
        private set
    private val selectedPaths = LinkedHashSet<String>()
    private val metadataScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun setViewMode(mode: LibraryViewMode) {
        if (viewMode == mode) return
        viewMode = mode
        notifyDataSetChanged()
    }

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

    fun enterSelectionMode(initialFile: File) {
        if (initialFile.isDirectory) return
        isSelectionMode = true
        selectedPaths.clear()
        selectedPaths.add(initialFile.absolutePath)
        notifyDataSetChanged()
    }

    fun toggleSelection(file: File) {
        if (file.isDirectory) return
        val path = file.absolutePath
        if (!selectedPaths.add(path)) {
            selectedPaths.remove(path)
        }
        val idx = entries.indexOfFirst { it.absolutePath == path }
        if (idx >= 0) notifyItemChanged(idx)
    }

    fun selectAllVideos() {
        isSelectionMode = true
        selectedPaths.clear()
        entries.filter { it.isFile }.forEach { selectedPaths.add(it.absolutePath) }
        notifyDataSetChanged()
    }

    fun clearSelection() {
        if (!isSelectionMode && selectedPaths.isEmpty()) return
        isSelectionMode = false
        selectedPaths.clear()
        notifyDataSetChanged()
    }

    fun selectedCount(): Int = selectedPaths.size

    fun getSelectedFiles(): List<File> =
        entries.filter { it.isFile && selectedPaths.contains(it.absolutePath) }

    override fun getItemViewType(position: Int): Int =
        if (viewMode == LibraryViewMode.GRID) VIEW_TYPE_GRID else VIEW_TYPE_LIST

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val layoutRes = if (viewType == VIEW_TYPE_GRID) R.layout.item_library_grid else R.layout.item_library
        val view = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return ViewHolder(view).also {
            ThumbnailLoader.applyRoundedCorners(it.thumbnail, 8f)
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = entries[position]
        val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
        val dateText = runCatching { dateFormat.format(Date(file.lastModified())) }.getOrDefault("")
        val path = file.absolutePath

        (holder.itemView.getTag(R.id.tag_thumb_job) as? Job)?.cancel()
        holder.itemView.setTag(R.id.tag_thumb_url, path)
        ThumbnailLoader.loadLocalVideo(holder.thumbnail, file)

        val selected = isSelectionMode && file.isFile && selectedPaths.contains(path)
        holder.selectedOverlay.visibility = if (selected) View.VISIBLE else View.GONE
        holder.checkBadge.visibility = if (selected) View.VISIBLE else View.GONE
        holder.moreButton.visibility = if (isSelectionMode) View.GONE else View.VISIBLE

        if (file.isDirectory) {
            val count = file.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }?.size ?: 0
            holder.folderBadge.visibility = View.VISIBLE
            holder.durationBadge.visibility = View.GONE
            holder.progressBar.visibility = View.GONE
            holder.titleText.text = file.name
            holder.subtitleText.text = buildList {
                add("$count MP4")
                if (dateText.isNotEmpty()) add(dateText)
            }.joinToString(" · ")
        } else {
            holder.folderBadge.visibility = View.GONE
            holder.titleText.text = file.nameWithoutExtension
            val cached = VideoMetadataCache.getCached(file)
            bindVideoMeta(holder, file, cached, dateText)

            if (cached == null) {
                val job = metadataScope.launch {
                    val meta = VideoMetadataCache.getOrExtract(file)
                    if (holder.itemView.getTag(R.id.tag_thumb_url) == path) {
                        bindVideoMeta(holder, file, meta, dateText)
                    }
                }
                holder.itemView.setTag(R.id.tag_thumb_job, job)
            }
        }

        holder.itemView.setOnClickListener {
            if (isSelectionMode) {
                if (file.isFile) onItemClick(file)
            } else {
                onItemClick(file)
            }
        }
        holder.itemView.setOnLongClickListener {
            if (file.isFile) {
                onItemLongClick(file)
                true
            } else {
                false
            }
        }
        holder.moreButton.setOnClickListener { onMoreClick(it, file) }
    }

    private fun bindVideoMeta(holder: ViewHolder, file: File, meta: VideoMetadata?, dateText: String) {
        val durationText = meta?.let { VideoMetadataCache.formatDuration(it.durationMs) }.orEmpty()
        val resText = meta?.let { VideoMetadataCache.formatResolution(it.width, it.height) }.orEmpty()

        if (durationText.isNotEmpty()) {
            holder.durationBadge.text = durationText
            holder.durationBadge.visibility = View.VISIBLE
        } else {
            holder.durationBadge.visibility = View.GONE
        }

        val posMs = playbackPositionProvider(file)
        if (meta != null && meta.durationMs > 0L && posMs > 3_000L) {
            val progress = ((posMs.toDouble() / meta.durationMs.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
            holder.progressBar.progress = progress
            holder.progressBar.visibility = View.VISIBLE
        } else {
            holder.progressBar.visibility = View.GONE
        }

        holder.subtitleText.text = buildList {
            if (resText.isNotEmpty()) add(resText)
            add(PlaylistParser.formatFileSize(file.length()))
            if (viewMode == LibraryViewMode.LIST && dateText.isNotEmpty()) add(dateText)
        }.joinToString(" · ")
    }

    override fun getItemCount(): Int = entries.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val thumbnail: ImageView = view.findViewById(R.id.libThumbnail)
        val selectedOverlay: View = view.findViewById(R.id.libSelectedOverlay)
        val checkBadge: ImageView = view.findViewById(R.id.libCheckBadge)
        val folderBadge: ImageView = view.findViewById(R.id.libFolderBadge)
        val durationBadge: TextView = view.findViewById(R.id.libDurationBadge)
        val progressBar: ProgressBar = view.findViewById(R.id.libProgressBar)
        val titleText: TextView = view.findViewById(R.id.libTitle)
        val subtitleText: TextView = view.findViewById(R.id.libSubtitle)
        val moreButton: Button = view.findViewById(R.id.libMoreBtn)
    }
}
