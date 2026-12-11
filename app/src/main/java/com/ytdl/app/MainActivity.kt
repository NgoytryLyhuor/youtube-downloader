package com.ytdl.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: LinearLayout
    private lateinit var downloadTab: LinearLayout
    private lateinit var libraryTab: LinearLayout
    private lateinit var bottomNav: BottomNavigationView

    // Download tab views
    private lateinit var urlInput: EditText
    private lateinit var fetchButton: Button
    private lateinit var updateButton: Button
    private lateinit var playlistControls: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var selectAllButton: Button
    private lateinit var clearAllButton: Button
    private lateinit var recyclerView: RecyclerView
    private lateinit var qualityRow: LinearLayout
    private lateinit var qualitySpinner: Spinner
    private lateinit var downloadButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    // Library tab views
    private lateinit var libBackButton: Button
    private lateinit var libHeaderTitle: TextView
    private lateinit var libRefreshButton: Button
    private lateinit var libEmptyText: TextView
    private lateinit var libraryRecyclerView: RecyclerView

    private lateinit var adapter: PlaylistAdapter
    private lateinit var libraryAdapter: LibraryAdapter
    private var currentResult: InspectResult? = null
    private var activeJob: Job? = null
    private var currentLibraryDir: File? = null

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDownload()
        } else {
            Toast.makeText(this, "Storage permission is required to save videos", Toast.LENGTH_LONG).show()
        }
    }

    private fun getBaseDownloadDir(): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "YouTubeDownloader"
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        rootContainer = findViewById(R.id.rootContainer)
        downloadTab = findViewById(R.id.downloadTab)
        libraryTab = findViewById(R.id.libraryTab)
        bottomNav = findViewById(R.id.bottomNav)

        // Responsive edge-to-edge padding for OPPO Find X6 (punch-hole status bar & gesture bar)
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left, bars.top, bars.right, 0)
            bottomNav.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        // Download tab bindings
        urlInput = findViewById(R.id.urlInput)
        fetchButton = findViewById(R.id.fetchButton)
        updateButton = findViewById(R.id.updateButton)
        playlistControls = findViewById(R.id.playlistControls)
        headerTitle = findViewById(R.id.headerTitle)
        selectAllButton = findViewById(R.id.selectAllButton)
        clearAllButton = findViewById(R.id.clearAllButton)
        recyclerView = findViewById(R.id.videoRecyclerView)
        qualityRow = findViewById(R.id.qualityRow)
        qualitySpinner = findViewById(R.id.qualitySpinner)
        downloadButton = findViewById(R.id.downloadButton)

        qualitySpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            PlaylistParser.QUALITY_OPTIONS
        )
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        // Library tab bindings
        libBackButton = findViewById(R.id.libBackButton)
        libHeaderTitle = findViewById(R.id.libHeaderTitle)
        libRefreshButton = findViewById(R.id.libRefreshButton)
        libEmptyText = findViewById(R.id.libEmptyText)
        libraryRecyclerView = findViewById(R.id.libraryRecyclerView)

        adapter = PlaylistAdapter { selectedCount ->
            downloadButton.isEnabled = selectedCount > 0
            downloadButton.text = if (selectedCount > 0) {
                "Download $selectedCount Video(s)"
            } else {
                "Select at least 1 video"
            }
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        libraryAdapter = LibraryAdapter(
            onItemClick = { file ->
                if (file.isDirectory) {
                    loadLibraryDir(file)
                } else {
                    playVideo(file)
                }
            },
            onDeleteClick = { file -> confirmDelete(file) }
        )
        libraryRecyclerView.layoutManager = LinearLayoutManager(this)
        libraryRecyclerView.adapter = libraryAdapter

        fetchButton.setOnClickListener { inspectUrl() }
        updateButton.setOnClickListener { updateYtDlp() }
        selectAllButton.setOnClickListener { adapter.selectAll(true) }
        clearAllButton.setOnClickListener { adapter.selectAll(false) }
        downloadButton.setOnClickListener { checkPermissionAndDownload() }

        libBackButton.setOnClickListener { loadLibraryDir(getBaseDownloadDir()) }
        libRefreshButton.setOnClickListener { loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir()) }

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_download -> {
                    downloadTab.visibility = View.VISIBLE
                    libraryTab.visibility = View.GONE
                    true
                }
                R.id.nav_library -> {
                    downloadTab.visibility = View.GONE
                    libraryTab.visibility = View.VISIBLE
                    loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
                    true
                }
                else -> false
            }
        }
    }

    private fun loadLibraryDir(dir: File) {
        val baseDir = getBaseDownloadDir()
        currentLibraryDir = dir
        val isRoot = dir.absolutePath == baseDir.absolutePath

        libBackButton.visibility = if (isRoot) View.GONE else View.VISIBLE
        libHeaderTitle.text = if (isRoot) "My Downloaded Folders" else dir.name

        val children = dir.listFiles()
            ?.filter { it.isDirectory || it.extension.equals("mp4", true) }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            ?: emptyList()

        libraryAdapter.submitFiles(children)
        libEmptyText.visibility = if (children.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun playVideo(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Watch Video"))
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open video: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${if (file.isDirectory) "Folder" else "Video"}?")
            .setMessage("Remove '${file.name}' from your phone?")
            .setPositiveButton("Delete") { _, _ ->
                if (file.isDirectory) file.deleteRecursively() else file.delete()
                loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun inspectUrl() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Please paste a YouTube video or playlist URL", Toast.LENGTH_SHORT).show()
            return
        }

        setBusy(true, "Fetching video/playlist info...")
        playlistControls.visibility = View.GONE
        qualityRow.visibility = View.GONE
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
                    qualityRow.visibility = View.VISIBLE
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

        val baseDir = getBaseDownloadDir()
        val targetDir = if (result.isPlaylist) {
            File(baseDir, PlaylistParser.sanitizeFilename(result.title))
        } else {
            baseDir
        }
        targetDir.mkdirs()

        val selectedQuality = qualitySpinner.selectedItem?.toString() ?: "1080p"
        val formatSelector = PlaylistParser.formatForQuality(selectedQuality)

        setBusy(true, "Starting $selectedQuality download...")
        progressBar.isIndeterminate = false
        progressBar.progress = 0

        activeJob = CoroutineScope(Dispatchers.IO).launch {
            val failed = mutableListOf<String>()
            val total = selected.size

            selected.forEachIndexed { idx, item ->
                val step = idx + 1
                withContext(Dispatchers.Main) {
                    progressBar.progress = 0
                    statusText.text = "[$step/$total] Downloading ($selectedQuality): ${item.title}"
                }

                val template = if (result.isPlaylist) {
                    "%02d - %%(title)s.%%(ext)s".format(item.index)
                } else {
                    "%(title)s.%(ext)s"
                }

                val request = YoutubeDLRequest(item.url).apply {
                    addOption("-f", formatSelector)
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

            targetDir.listFiles()?.forEach { file ->
                MediaScannerConnection.scanFile(this@MainActivity, arrayOf(file.absolutePath), null, null)
            }

            withContext(Dispatchers.Main) {
                setBusy(
                    false,
                    if (failed.isEmpty()) {
                        "Done! Open 'My Folders' tab to watch your ${selected.size} video(s)."
                    } else {
                        "Finished with ${failed.size} error(s). Check 'My Folders' tab."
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
