package com.ytdl.app

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var fetchButton: Button
    private lateinit var updateButton: Button
    private lateinit var playlistControls: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var selectAllButton: Button
    private lateinit var clearAllButton: Button
    private lateinit var recyclerView: RecyclerView
    private lateinit var downloadButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private lateinit var adapter: PlaylistAdapter
    private var currentResult: InspectResult? = null
    private var activeJob: Job? = null

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDownload()
        } else {
            Toast.makeText(this, "Storage permission is required to save videos", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        fetchButton = findViewById(R.id.fetchButton)
        updateButton = findViewById(R.id.updateButton)
        playlistControls = findViewById(R.id.playlistControls)
        headerTitle = findViewById(R.id.headerTitle)
        selectAllButton = findViewById(R.id.selectAllButton)
        clearAllButton = findViewById(R.id.clearAllButton)
        recyclerView = findViewById(R.id.videoRecyclerView)
        downloadButton = findViewById(R.id.downloadButton)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        adapter = PlaylistAdapter { selectedCount ->
            downloadButton.isEnabled = selectedCount > 0
            downloadButton.text = if (selectedCount > 0) {
                "Download $selectedCount Video(s) in 1080p MP4"
            } else {
                "Select at least 1 video"
            }
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        fetchButton.setOnClickListener { inspectUrl() }
        updateButton.setOnClickListener { updateYtDlp() }
        selectAllButton.setOnClickListener { adapter.selectAll(true) }
        clearAllButton.setOnClickListener { adapter.selectAll(false) }
        downloadButton.setOnClickListener { checkPermissionAndDownload() }
    }

    private fun inspectUrl() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Please paste a YouTube video or playlist URL", Toast.LENGTH_SHORT).show()
            return
        }

        setBusy(true, "Fetching video/playlist info...")
        playlistControls.visibility = View.GONE
        downloadButton.visibility = View.GONE

        activeJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val request = YoutubeDLRequest(url).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                }
                val response = YoutubeDL.getInstance().execute(request, null, null)
                val result = PlaylistParser.parseInspectJson(response.out, url)

                withContext(Dispatchers.Main) {
                    currentResult = result
                    adapter.submitList(result.items)
                    headerTitle.text = if (result.isPlaylist) {
                        "Playlist: ${result.title} (${result.items.size} videos)"
                    } else {
                        "Video: ${result.title}"
                    }
                    playlistControls.visibility = View.VISIBLE
                    downloadButton.visibility = View.VISIBLE
                    setBusy(false, "Ready. Tap Download to save to Downloads/YouTubeDownloader.")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setBusy(false, "Error: ${e.message ?: "Failed to inspect URL"}")
                }
            }
        }
    }

    private fun checkPermissionAndDownload() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val perm = Manifest.permission.WRITE_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                storagePermissionLauncher.launch(perm)
                return
            }
        }
        startDownload()
    }

    private fun startDownload() {
        val result = currentResult ?: return
        val selected = adapter.selectedItems()
        if (selected.isEmpty()) return

        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YouTubeDownloader"
        )
        val targetDir = if (result.isPlaylist) {
            File(baseDir, PlaylistParser.sanitizeFilename(result.title))
        } else {
            baseDir
        }
        targetDir.mkdirs()

        setBusy(true, "Starting 1080p download...")
        progressBar.isIndeterminate = false
        progressBar.progress = 0

        activeJob = CoroutineScope(Dispatchers.IO).launch {
            val failed = mutableListOf<String>()
            val total = selected.size

            selected.forEachIndexed { idx, item ->
                val step = idx + 1
                withContext(Dispatchers.Main) {
                    progressBar.progress = 0
                    statusText.text = "[$step/$total] Downloading (1080p): ${item.title}"
                }

                val template = if (result.isPlaylist) {
                    "%02d - %%(title)s.%%(ext)s".format(item.index)
                } else {
                    "%(title)s.%(ext)s"
                }

                val request = YoutubeDLRequest(item.url).apply {
                    addOption("-f", PlaylistParser.FORMAT_1080P)
                    addOption("--merge-output-format", "mp4")
                    addOption("--no-playlist")
                    addOption("-o", File(targetDir, template).absolutePath)
                }

                try {
                    YoutubeDL.getInstance().execute(request, null) { progress, etaInSeconds, line ->
                        runOnUiThread {
                            if (progress >= 0f) {
                                progressBar.progress = progress.toInt().coerceIn(0, 100)
                                statusText.text = "[$step/$total] ${item.title}\n${progress.toInt()}% (ETA ${etaInSeconds}s)"
                            } else if (line.isNotBlank()) {
                                statusText.text = "[$step/$total] $line"
                            }
                        }
                    }
                } catch (e: Exception) {
                    failed.add(item.title)
                }
            }

            // Scan folder so downloaded MP4s appear in Gallery / Files immediately
            targetDir.listFiles()?.forEach { file ->
                MediaScannerConnection.scanFile(this@MainActivity, arrayOf(file.absolutePath), null, null)
            }

            withContext(Dispatchers.Main) {
                setBusy(
                    false,
                    if (failed.isEmpty()) {
                        "Done! Saved ${selected.size} video(s) to:\n${targetDir.absolutePath}"
                    } else {
                        "Finished with ${failed.size} error(s). Saved to:\n${targetDir.absolutePath}"
                    }
                )
            }
        }
    }

    private fun updateYtDlp() {
        setBusy(true, "Updating yt-dlp engine...")
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(this@MainActivity)
                withContext(Dispatchers.Main) {
                    setBusy(false, "yt-dlp update status: $status")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setBusy(false, "Update failed: ${e.message}")
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        fetchButton.isEnabled = !busy
        updateButton.isEnabled = !busy
        downloadButton.isEnabled = !busy && adapter.selectedItems().isNotEmpty()
        progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        statusText.text = message
    }
}
