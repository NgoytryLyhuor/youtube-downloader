package com.ytdl.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: FrameLayout
    private lateinit var flowAmbientBg: View
    private lateinit var mainContentColumn: LinearLayout
    private lateinit var downloadTab: LinearLayout
    private lateinit var libraryTab: LinearLayout
    private lateinit var settingsTab: ScrollView
    private lateinit var queueTab: LinearLayout
    private lateinit var savedTab: LinearLayout
    private lateinit var savedInput: EditText
    private lateinit var savedPasteButton: Button
    private lateinit var savedSaveButton: Button
    private lateinit var savedEmptyContainer: LinearLayout
    private lateinit var savedEmptyText: TextView
    private lateinit var savedRecyclerView: RecyclerView
    private lateinit var savedLinksAdapter: SavedLinksAdapter
    private lateinit var queueBulkStrip: HorizontalScrollView
    private lateinit var queueRecyclerView: RecyclerView
    private lateinit var queueEmptyContainer: LinearLayout
    private lateinit var queueEmptyText: TextView
    private lateinit var queueSummary: TextView
    private lateinit var queuePauseButton: Button
    private lateinit var queueResumeButton: Button
    private lateinit var queueCancelButton: Button
    private lateinit var queueRetryButton: Button
    private lateinit var queueHistoryButton: Button
    private lateinit var queueClearFinishedButton: Button
    private lateinit var queueAdapter: QueueAdapter
    private lateinit var bottomNav: BottomNavigationView

    // Download tab views
    private lateinit var urlInput: EditText
    private lateinit var urlBatchSummary: TextView
    private lateinit var clipboardChipRow: LinearLayout
    private lateinit var clipboardChipText: TextView
    private lateinit var clipboardPasteAnalyzeBtn: Button
    private lateinit var clipboardDismissBtn: Button
    private lateinit var pasteButton: Button
    private lateinit var fetchButton: Button
    private lateinit var dashCountDownloading: TextView
    private lateinit var dashCountWaiting: TextView
    private lateinit var dashCountPaused: TextView
    private lateinit var dashCountCompleted: TextView
    private lateinit var dashCountFailed: TextView
    private lateinit var dashRecentSummary: TextView
    private lateinit var dashStorageText: TextView
    private lateinit var dashStorageBar: ProgressBar
    private lateinit var dashActiveHeader: TextView
    private lateinit var dashRecentHeader: TextView
    private lateinit var dashEmptyState: LinearLayout
    private lateinit var dashViewLibraryBtn: Button
    private lateinit var dashOpenSavedBtn: Button
    private lateinit var dashActiveRecyclerView: RecyclerView
    private lateinit var dashRecentRecyclerView: RecyclerView
    private lateinit var dashActiveAdapter: QueueAdapter
    private lateinit var dashRecentAdapter: RecentDownloadsAdapter
    private lateinit var updateButton: Button
    private lateinit var playlistControls: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var selectAllButton: Button
    private lateinit var clearAllButton: Button
    private lateinit var downloadEmptyContainer: LinearLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var qualityRow: LinearLayout
    private lateinit var qualityBtn: Button
    private lateinit var downloadButton: Button
    private lateinit var scheduleButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    // Library tab views
    private lateinit var libBackButton: Button
    private lateinit var libHeaderTitle: TextView
    private lateinit var libViewModeBtn: Button
    private lateinit var libRefreshButton: Button
    private lateinit var libStatsText: TextView
    private lateinit var libSelectionBar: LinearLayout
    private lateinit var libSelectionCount: TextView
    private lateinit var libSelectAllBtn: Button
    private lateinit var libBulkShareBtn: Button
    private lateinit var libBulkDeleteBtn: Button
    private lateinit var libCancelSelectBtn: Button
    private lateinit var libSearchInput: EditText
    private lateinit var libSearchClearBtn: Button
    private lateinit var libFilterAllBtn: Button
    private lateinit var libFilterVideosBtn: Button
    private lateinit var libFilterFoldersBtn: Button
    private lateinit var libFilterRecentBtn: Button
    private lateinit var libSortBtn: Button
    private lateinit var libEmptyContainer: LinearLayout
    private lateinit var libEmptyText: TextView
    private lateinit var libEmptyActionBtn: Button
    private lateinit var libraryRecyclerView: RecyclerView

    // Settings tab views
    private lateinit var themeSystemBtn: Button
    private lateinit var themeLightBtn: Button
    private lateinit var themeDarkBtn: Button
    private lateinit var langEnBtn: Button
    private lateinit var langKmBtn: Button
    private lateinit var wifiOnlyRow: LinearLayout
    private lateinit var pipRow: LinearLayout
    private lateinit var batterySaverRow: LinearLayout
    private lateinit var wifiOnlySwitch: SwitchCompat
    private lateinit var pipSwitch: SwitchCompat
    private lateinit var batterySaverSwitch: SwitchCompat
    private lateinit var exportLogButton: Button
    private lateinit var viewLogButton: Button
    private lateinit var clearHistoryButton: Button
    private lateinit var exportBackupButton: Button
    private lateinit var importBackupButton: Button
    private lateinit var manageLegacyBackupButton: Button
    private lateinit var storageSummaryText: TextView
    private lateinit var storageUsageBar: ProgressBar
    private lateinit var cleanTempButton: Button
    private lateinit var engineVersionText: TextView
    private lateinit var aboutVersionText: TextView
    private lateinit var whatsNewButton: Button
    private lateinit var folderFlatBtn: Button
    private lateinit var folderPlatformBtn: Button
    private lateinit var folderCustomBtn: Button
    private lateinit var folderPathText: TextView
    private lateinit var chooseFolderButton: Button
    private lateinit var cookiesStatusText: TextView
    private lateinit var importCookiesButton: Button
    private lateinit var clearCookiesButton: Button
    private lateinit var lanShareStatusText: TextView
    private lateinit var lanShareAuthText: TextView
    private lateinit var lanShareWarningText: TextView
    private lateinit var lanShareToggleButton: Button
    private lateinit var lanShareCopyButton: Button
    private var lanShareServer: LanShareServer? = null
    private var lanShareUrl: String? = null

    private lateinit var adapter: PlaylistAdapter
    private lateinit var libraryAdapter: LibraryAdapter
    private var currentResult: InspectResult? = null
    private var activeJob: Job? = null
    private var pendingSavedSourceUrl: String? = null
    private var isFetchingPreview = false
    private var currentLibraryDir: File? = null
    private var currentLibraryFiles: List<File> = emptyList()
    companion object {
        private const val KEY_SELECTED_TAB = "selected_tab"
        private const val KEY_DISMISSED_CLIPBOARD = "dismissed_clipboard"
    }

    private var currentTabId: Int = R.id.nav_download
    private var currentLibFilter: LibraryFilter = LibraryFilter.ALL
    private var currentLibSort: LibrarySort = LibrarySort.NEWEST
    private var currentLibViewMode: LibraryViewMode = LibraryViewMode.LIST
    private var libraryScanJob: kotlinx.coroutines.Job? = null
    private var durationSortJob: kotlinx.coroutines.Job? = null
    private var recentRefreshJob: kotlinx.coroutines.Job? = null
    private var currentQueueFilter: QueueStatusFilter = QueueStatusFilter.ALL
    private var lastQueueStates: Map<Int, ItemState> = emptyMap()
    private var lastCompletedCount: Int = -1
    private var whatsNewDialog: android.app.Dialog? = null
    private var pendingWhatsNewAfterDownload: Boolean = false
    private var selectedQuality: String = PlaylistParser.QUALITY_OPTIONS.first()
    private var lastDismissedClipboardUrl: String? = null
    private var pendingClipboardUrl: String? = null
    private var lastStorageSummary: StorageSummary = StorageSummary()
    private var engineVersionRefreshedThisSession: Boolean = false
    private var pendingDeleteVideoId: String? = null
    private var pendingDeleteTargetDir: File? = null

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val videoId = pendingDeleteVideoId
        val targetDir = pendingDeleteTargetDir
        pendingDeleteVideoId = null
        pendingDeleteTargetDir = null
        if (result.resultCode == RESULT_OK && videoId != null) {
            ArchiveStore.removeId(ArchiveStore.archiveDir(this), targetDir ?: getBaseDownloadDir(), videoId)
            clearSkippedArchivePreviewIfNeeded()
        }
        loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
    }

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        val relPath = DownloadFolderHelper.primaryTreeSubpath(docId)
        if (relPath == null) {
            Toast.makeText(this, getString(R.string.settings_folder_unsupported), Toast.LENGTH_LONG).show()
            return@registerForActivityResult
        }
        val resolved = File(Environment.getExternalStorageDirectory(), relPath)
        AppSettings.setCustomFolderPath(this, resolved.absolutePath)
        AppSettings.setFolderMode(this, AppSettings.FOLDER_MODE_CUSTOM)
        refreshFolderSettingsUi()
        Toast.makeText(this, getString(R.string.settings_folder_updated, resolved.absolutePath), Toast.LENGTH_SHORT).show()
    }

    private var pendingBackupExportPassword: CharArray? = null

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingBackupExportPassword
        pendingBackupExportPassword = null
        if (uri == null) {
            password?.fill('\u0000')
            return@registerForActivityResult
        }
        if (password == null) return@registerForActivityResult
        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                PrivacyBackupManager.exportToUri(this@MainActivity, uri, password)
            }
            password.fill('\u0000')
            result.onSuccess { info ->
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.backup_export_success, info.savedLinksCount, info.historyCount),
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { e ->
                val msg = when (e.message) {
                    "PASSWORD_TOO_SHORT" -> getString(R.string.backup_password_short)
                    else -> getString(R.string.backup_export_failed, e.message ?: getString(R.string.backup_error_unknown))
                }
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        promptImportBackupPassword(uri)
    }

    private val cookiesPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    }.orEmpty()
                    if (!CookiesStore.looksLikeNetscapeCookies(content)) {
                        -1
                    } else {
                        CookiesStore.save(this@MainActivity, content)
                    }
                }.getOrDefault(-2)
            }
            when {
                result > 0 -> Toast.makeText(
                    this@MainActivity,
                    getString(R.string.settings_cookies_imported, result),
                    Toast.LENGTH_SHORT
                ).show()
                result == -1 -> Toast.makeText(
                    this@MainActivity,
                    getString(R.string.settings_cookies_invalid),
                    Toast.LENGTH_LONG
                ).show()
                else -> Toast.makeText(
                    this@MainActivity,
                    getString(R.string.settings_cookies_error),
                    Toast.LENGTH_SHORT
                ).show()
            }
            refreshCookiesUi()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startDownload()
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDownload()
        } else {
            Toast.makeText(this, getString(R.string.storage_permission_save), Toast.LENGTH_LONG).show()
        }
    }

    // Files created in shared Downloads lose their app ownership after an uninstall.
    // Requesting read access lets the Library open videos downloaded by a previous install.
    private val libraryPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                this,
                getString(R.string.storage_permission_old),
                Toast.LENGTH_LONG
            ).show()
        }
        loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
    }

    private var libraryPermissionRequested = false

    private fun libraryReadPermission(): String = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Manifest.permission.READ_MEDIA_VIDEO
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Manifest.permission.READ_EXTERNAL_STORAGE
        else -> Manifest.permission.WRITE_EXTERNAL_STORAGE
    }

    private fun openLibrary() {
        val permission = libraryReadPermission()
        val granted = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        if (!granted && !libraryPermissionRequested) {
            libraryPermissionRequested = true
            libraryPermissionLauncher.launch(permission)
        } else {
            loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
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

    private fun targetDirFor(result: InspectResult): File {
        val sampleUrl = result.items.firstOrNull()?.url
        return DownloadFolderHelper.resolveTargetDir(
            defaultBaseDir = getBaseDownloadDir(),
            isPlaylist = result.isPlaylist,
            playlistTitle = result.title,
            sampleUrl = sampleUrl,
            mode = AppSettings.folderMode(this),
            customFolderPath = AppSettings.customFolderPath(this),
            customSubfolder = AppSettings.customSubfolder(this)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AppSettings.onboardingCompleted(this) &&
            intent?.action != Intent.ACTION_SEND &&
            intent?.action != Intent.ACTION_VIEW
        ) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        rootContainer = findViewById(R.id.rootContainer)
        flowAmbientBg = findViewById(R.id.flowAmbientBg)
        mainContentColumn = findViewById(R.id.mainContentColumn)
        downloadTab = findViewById(R.id.downloadTab)
        libraryTab = findViewById(R.id.libraryTab)
        settingsTab = findViewById(R.id.settingsTab)
        queueTab = findViewById(R.id.queueTab)
        savedTab = findViewById(R.id.savedTab)
        savedInput = findViewById(R.id.savedInput)
        savedPasteButton = findViewById(R.id.savedPasteButton)
        savedSaveButton = findViewById(R.id.savedSaveButton)
        savedEmptyContainer = findViewById(R.id.savedEmptyContainer)
        savedEmptyText = findViewById(R.id.savedEmptyText)
        savedRecyclerView = findViewById(R.id.savedRecyclerView)
        queueBulkStrip = findViewById(R.id.queueBulkStrip)
        queueRecyclerView = findViewById(R.id.queueRecyclerView)
        queueEmptyContainer = findViewById(R.id.queueEmptyContainer)
        queueEmptyText = findViewById(R.id.queueEmptyText)
        queueSummary = findViewById(R.id.queueSummary)
        queuePauseButton = findViewById(R.id.queuePauseButton)
        queueResumeButton = findViewById(R.id.queueResumeButton)
        queueCancelButton = findViewById(R.id.queueCancelButton)
        queueRetryButton = findViewById(R.id.queueRetryButton)
        queueHistoryButton = findViewById(R.id.queueHistoryButton)
        queueClearFinishedButton = findViewById(R.id.queueClearFinishedButton)
        bottomNav = findViewById(R.id.bottomNav)

        val isNight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight
            isAppearanceLightNavigationBars = !isNight
        }

        // Responsive edge-to-edge + cutout + IME padding (BottomNavigationView handles its own bottom system inset)
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val imeExtraBottom = (ime.bottom - bars.bottom).coerceAtLeast(0)
            mainContentColumn.setPadding(bars.left, bars.top, bars.right, imeExtraBottom)
            bottomNav.visibility = if (ime.bottom > bars.bottom) View.GONE else View.VISIBLE
            insets
        }

        // Download tab bindings
        urlInput = findViewById(R.id.urlInput)
        urlBatchSummary = findViewById(R.id.urlBatchSummary)
        clipboardChipRow = findViewById(R.id.clipboardChipRow)
        clipboardChipText = findViewById(R.id.clipboardChipText)
        clipboardPasteAnalyzeBtn = findViewById(R.id.clipboardPasteAnalyzeBtn)
        clipboardDismissBtn = findViewById(R.id.clipboardDismissBtn)
        pasteButton = findViewById(R.id.pasteButton)
        fetchButton = findViewById(R.id.fetchButton)
        dashCountDownloading = findViewById(R.id.dashCountDownloading)
        dashCountWaiting = findViewById(R.id.dashCountWaiting)
        dashCountPaused = findViewById(R.id.dashCountPaused)
        dashCountCompleted = findViewById(R.id.dashCountCompleted)
        dashCountFailed = findViewById(R.id.dashCountFailed)
        dashRecentSummary = findViewById(R.id.dashRecentSummary)
        dashStorageText = findViewById(R.id.dashStorageText)
        dashStorageBar = findViewById(R.id.dashStorageBar)
        dashActiveHeader = findViewById(R.id.dashActiveHeader)
        dashRecentHeader = findViewById(R.id.dashRecentHeader)
        dashEmptyState = findViewById(R.id.dashEmptyState)
        dashViewLibraryBtn = findViewById(R.id.dashViewLibraryBtn)
        dashOpenSavedBtn = findViewById(R.id.dashOpenSavedBtn)
        dashActiveRecyclerView = findViewById(R.id.dashActiveRecyclerView)
        dashRecentRecyclerView = findViewById(R.id.dashRecentRecyclerView)
        dashActiveAdapter = QueueAdapter(
            onPause = { index -> sendQueueItemAction(DownloadService.ACTION_PAUSE_ITEM, index) },
            onResume = { index -> sendQueueItemAction(DownloadService.ACTION_RESUME_ITEM, index) },
            onCancel = { index, state -> confirmCancelItem(index, state) },
            onRetry = { index -> sendQueueItemAction(DownloadService.ACTION_RETRY_ITEM, index) },
            onDismiss = { index -> sendQueueItemAction(DownloadService.ACTION_DISMISS_ITEM, index) }
        )
        dashActiveRecyclerView.layoutManager = LinearLayoutManager(this)
        (dashActiveRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        dashActiveRecyclerView.adapter = dashActiveAdapter

        dashRecentAdapter = RecentDownloadsAdapter { file ->
            if (file.exists()) playVideo(file) else refreshDashboardRecentDownloads()
        }
        dashRecentRecyclerView.layoutManager = LinearLayoutManager(this)
        dashRecentRecyclerView.adapter = dashRecentAdapter

        findViewById<View>(R.id.dashCardDownloading).setOnClickListener { openQueueWithFilter(QueueStatusFilter.DOWNLOADING) }
        findViewById<View>(R.id.dashCardWaiting).setOnClickListener { openQueueWithFilter(QueueStatusFilter.WAITING) }
        findViewById<View>(R.id.dashCardPaused).setOnClickListener { openQueueWithFilter(QueueStatusFilter.PAUSED) }
        findViewById<View>(R.id.dashCardCompleted).setOnClickListener { openQueueWithFilter(QueueStatusFilter.COMPLETED) }
        findViewById<View>(R.id.dashCardFailed).setOnClickListener { openQueueWithFilter(QueueStatusFilter.FAILED) }
        dashViewLibraryBtn.setOnClickListener { bottomNav.selectedItemId = R.id.nav_library }
        dashOpenSavedBtn.setOnClickListener { bottomNav.selectedItemId = R.id.nav_saved }
        refreshDashboardRecentDownloads()
        updateButton = findViewById(R.id.updateButton)
        playlistControls = findViewById(R.id.playlistControls)
        headerTitle = findViewById(R.id.headerTitle)
        selectAllButton = findViewById(R.id.selectAllButton)
        clearAllButton = findViewById(R.id.clearAllButton)
        downloadEmptyContainer = findViewById(R.id.downloadEmptyContainer)
        recyclerView = findViewById(R.id.videoRecyclerView)
        qualityRow = findViewById(R.id.qualityRow)
        qualityBtn = findViewById(R.id.qualityBtn)
        downloadButton = findViewById(R.id.downloadButton)
        scheduleButton = findViewById(R.id.scheduleButton)
        qualityBtn.text = getString(R.string.quality_btn_format, selectedQuality)
        qualityBtn.setOnClickListener { showQualityDialog() }
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        // Library tab bindings
        libBackButton = findViewById(R.id.libBackButton)
        libHeaderTitle = findViewById(R.id.libHeaderTitle)
        libViewModeBtn = findViewById(R.id.libViewModeBtn)
        libRefreshButton = findViewById(R.id.libRefreshButton)
        libStatsText = findViewById(R.id.libStatsText)
        libSelectionBar = findViewById(R.id.libSelectionBar)
        libSelectionCount = findViewById(R.id.libSelectionCount)
        libSelectAllBtn = findViewById(R.id.libSelectAllBtn)
        libBulkShareBtn = findViewById(R.id.libBulkShareBtn)
        libBulkDeleteBtn = findViewById(R.id.libBulkDeleteBtn)
        libCancelSelectBtn = findViewById(R.id.libCancelSelectBtn)
        libSearchInput = findViewById(R.id.libSearchInput)
        libSearchClearBtn = findViewById(R.id.libSearchClearBtn)
        libFilterAllBtn = findViewById(R.id.libFilterAllBtn)
        libFilterVideosBtn = findViewById(R.id.libFilterVideosBtn)
        libFilterFoldersBtn = findViewById(R.id.libFilterFoldersBtn)
        libFilterRecentBtn = findViewById(R.id.libFilterRecentBtn)
        libSortBtn = findViewById(R.id.libSortBtn)
        libEmptyContainer = findViewById(R.id.libEmptyContainer)
        libEmptyText = findViewById(R.id.libEmptyText)
        libEmptyActionBtn = findViewById(R.id.libEmptyActionBtn)
        libraryRecyclerView = findViewById(R.id.libraryRecyclerView)

        currentLibViewMode = AppSettings.libraryViewMode(this)
        libViewModeBtn.setOnClickListener { toggleLibraryViewMode() }
        libFilterAllBtn.setOnClickListener { setLibraryFilter(LibraryFilter.ALL) }
        libFilterVideosBtn.setOnClickListener { setLibraryFilter(LibraryFilter.VIDEOS) }
        libFilterFoldersBtn.setOnClickListener { setLibraryFilter(LibraryFilter.FOLDERS) }
        libFilterRecentBtn.setOnClickListener { setLibraryFilter(LibraryFilter.RECENTLY_ADDED) }
        libSortBtn.setOnClickListener { showLibrarySortDialog() }
        libSelectAllBtn.setOnClickListener {
            libraryAdapter.selectAllVideos()
            updateSelectionBar()
        }
        libCancelSelectBtn.setOnClickListener {
            libraryAdapter.clearSelection()
            updateSelectionBar()
        }
        libBulkShareBtn.setOnClickListener { bulkShareSelected() }
        libBulkDeleteBtn.setOnClickListener { confirmBulkDeleteSelected() }
        libSearchClearBtn.setOnClickListener {
            libSearchInput.setText("")
        }
        libEmptyActionBtn.setOnClickListener {
            if (!libSearchInput.text.isNullOrBlank()) {
                libSearchInput.setText("")
            } else {
                loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
            }
        }
        refreshLibraryFilterUi()
        refreshLibraryViewModeUi()

        libSearchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                libSearchClearBtn.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                applyLibraryFilterAndSort()
            }
        })

        // Settings tab bindings
        themeSystemBtn = findViewById(R.id.themeSystemBtn)
        themeLightBtn = findViewById(R.id.themeLightBtn)
        themeDarkBtn = findViewById(R.id.themeDarkBtn)
        langEnBtn = findViewById(R.id.langEnBtn)
        langKmBtn = findViewById(R.id.langKmBtn)
        wifiOnlyRow = findViewById(R.id.wifiOnlyRow)
        pipRow = findViewById(R.id.pipRow)
        batterySaverRow = findViewById(R.id.batterySaverRow)
        wifiOnlySwitch = findViewById(R.id.wifiOnlySwitch)
        pipSwitch = findViewById(R.id.pipSwitch)
        batterySaverSwitch = findViewById(R.id.batterySaverSwitch)
        exportLogButton = findViewById(R.id.exportLogButton)
        viewLogButton = findViewById(R.id.viewLogButton)
        clearHistoryButton = findViewById(R.id.clearHistoryButton)
        exportBackupButton = findViewById(R.id.exportBackupButton)
        importBackupButton = findViewById(R.id.importBackupButton)
        manageLegacyBackupButton = findViewById(R.id.manageLegacyBackupButton)
        storageSummaryText = findViewById(R.id.storageSummaryText)
        storageUsageBar = findViewById(R.id.storageUsageBar)
        cleanTempButton = findViewById(R.id.cleanTempButton)
        engineVersionText = findViewById(R.id.engineVersionText)
        aboutVersionText = findViewById(R.id.aboutVersionText)
        whatsNewButton = findViewById(R.id.whatsNewButton)
        folderFlatBtn = findViewById(R.id.folderFlatBtn)
        folderPlatformBtn = findViewById(R.id.folderPlatformBtn)
        folderCustomBtn = findViewById(R.id.folderCustomBtn)
        folderPathText = findViewById(R.id.folderPathText)
        chooseFolderButton = findViewById(R.id.chooseFolderButton)
        cookiesStatusText = findViewById(R.id.cookiesStatusText)
        importCookiesButton = findViewById(R.id.importCookiesButton)
        clearCookiesButton = findViewById(R.id.clearCookiesButton)
        lanShareStatusText = findViewById(R.id.lanShareStatusText)
        lanShareAuthText = findViewById(R.id.lanShareAuthText)
        lanShareWarningText = findViewById(R.id.lanShareWarningText)
        lanShareToggleButton = findViewById(R.id.lanShareToggleButton)
        lanShareCopyButton = findViewById(R.id.lanShareCopyButton)

        adapter = PlaylistAdapter(
            onSelectionChanged = { selectedCount ->
                downloadButton.isEnabled = selectedCount > 0
                scheduleButton.isEnabled = selectedCount > 0
                downloadButton.text = if (selectedCount > 0) {
                    getString(R.string.download_count_videos, selectedCount)
                } else {
                    getString(R.string.download_select_prompt)
                }
            },
            onRetry = { item -> retryItem(item) }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        (recyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        recyclerView.adapter = adapter

        libraryAdapter = LibraryAdapter(
            onItemClick = { file ->
                if (libraryAdapter.isSelectionMode) {
                    libraryAdapter.toggleSelection(file)
                    updateSelectionBar()
                } else if (!file.exists()) {
                    Toast.makeText(this, getString(R.string.file_unavailable), Toast.LENGTH_SHORT).show()
                    loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
                } else if (file.isDirectory) {
                    loadLibraryDir(file)
                } else {
                    playVideo(file)
                }
            },
            onItemLongClick = { file ->
                libraryAdapter.enterSelectionMode(file)
                updateSelectionBar()
            },
            onMoreClick = { anchor, file -> showLibraryActions(anchor, file) },
            playbackPositionProvider = { file ->
                val prefs = getSharedPreferences("ytdl_player_resume", MODE_PRIVATE)
                prefs.getLong(PlayerPreferences.videoKey(file.absolutePath), 0L)
            }
        )
        applyLibraryLayoutManager()
        libraryRecyclerView.adapter = libraryAdapter

        savedLinksAdapter = SavedLinksAdapter(
            onDownload = { entry -> openSavedLinkForDownload(entry) },
            onCopy = { entry -> copySavedLink(entry) },
            onDelete = { entry -> confirmDeleteSavedLink(entry) },
            onRefresh = { entry -> fetchSavedLinkPreview(entry) }
        )
        savedRecyclerView.layoutManager = LinearLayoutManager(this)
        (savedRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        savedRecyclerView.adapter = savedLinksAdapter

        savedPasteButton.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (clip.isEmpty()) {
                Toast.makeText(this, getString(R.string.clipboard_empty), Toast.LENGTH_SHORT).show()
            } else {
                savedInput.setText(clip)
                savedInput.setSelection(savedInput.text?.length ?: 0)
                // One-tap convenience: paste + save immediately.
                saveLinksFromInput()
            }
        }
        savedSaveButton.setOnClickListener { saveLinksFromInput() }

        urlInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                pendingSavedSourceUrl = null
                updateBatchSummary(s?.toString().orEmpty())
            }
        })

        clipboardPasteAnalyzeBtn.setOnClickListener {
            val url = pendingClipboardUrl ?: return@setOnClickListener
            urlInput.setText(url)
            urlInput.setSelection(url.length)
            clipboardChipRow.visibility = View.GONE
            pendingSavedSourceUrl = null
            inspectUrl()
        }
        clipboardDismissBtn.setOnClickListener {
            lastDismissedClipboardUrl = pendingClipboardUrl
            pendingClipboardUrl = null
            clipboardChipRow.visibility = View.GONE
        }

        pasteButton.setOnClickListener { pasteFromClipboard() }
        fetchButton.setOnClickListener { inspectUrl() }
        updateButton.setOnClickListener { updateYtDlp() }
        selectAllButton.setOnClickListener { adapter.selectAll(true) }
        clearAllButton.setOnClickListener { adapter.selectAll(false) }
        downloadButton.setOnClickListener { checkPermissionAndDownload() }
        scheduleButton.setOnClickListener { showScheduleDialog() }
        queueAdapter = QueueAdapter(
            onPause = { index -> sendQueueItemAction(DownloadService.ACTION_PAUSE_ITEM, index) },
            onResume = { index -> sendQueueItemAction(DownloadService.ACTION_RESUME_ITEM, index) },
            onCancel = { index, state -> confirmCancelItem(index, state) },
            onRetry = { index -> sendQueueItemAction(DownloadService.ACTION_RETRY_ITEM, index) },
            onDismiss = { index -> sendQueueItemAction(DownloadService.ACTION_DISMISS_ITEM, index) }
        )
        queueRecyclerView.layoutManager = LinearLayoutManager(this)
        (queueRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        queueRecyclerView.adapter = queueAdapter

        queuePauseButton.setOnClickListener { sendQueueAction(DownloadService.ACTION_PAUSE) }
        queueResumeButton.setOnClickListener { sendQueueAction(DownloadService.ACTION_RESUME) }
        queueCancelButton.setOnClickListener { confirmCancelAll() }
        queueRetryButton.setOnClickListener { sendQueueAction(DownloadService.ACTION_RETRY_ALL) }
        queueHistoryButton.setOnClickListener { showHistoryDialog() }
        queueClearFinishedButton.setOnClickListener { sendQueueAction(DownloadService.ACTION_CLEAR_FINISHED) }

        libBackButton.setOnClickListener { loadLibraryDir(getBaseDownloadDir()) }
        libRefreshButton.setOnClickListener { loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir()) }

        bindSettings()

        bottomNav.setOnItemSelectedListener { item ->
            currentTabId = item.itemId
            when (item.itemId) {
                R.id.nav_download -> {
                    downloadTab.visibility = View.VISIBLE
                    libraryTab.visibility = View.GONE
                    savedTab.visibility = View.GONE
                    queueTab.visibility = View.GONE
                    settingsTab.visibility = View.GONE
                    true
                }
                R.id.nav_library -> {
                    downloadTab.visibility = View.GONE
                    libraryTab.visibility = View.VISIBLE
                    savedTab.visibility = View.GONE
                    queueTab.visibility = View.GONE
                    settingsTab.visibility = View.GONE
                    openLibrary()
                    true
                }
                R.id.nav_saved -> {
                    downloadTab.visibility = View.GONE
                    libraryTab.visibility = View.GONE
                    savedTab.visibility = View.VISIBLE
                    queueTab.visibility = View.GONE
                    settingsTab.visibility = View.GONE
                    loadSavedLinks()
                    true
                }
                R.id.nav_queue -> {
                    downloadTab.visibility = View.GONE
                    libraryTab.visibility = View.GONE
                    savedTab.visibility = View.GONE
                    queueTab.visibility = View.VISIBLE
                    settingsTab.visibility = View.GONE
                    renderQueue(DownloadStateHolder.itemStates.value)
                    true
                }
                R.id.nav_settings -> {
                    downloadTab.visibility = View.GONE
                    libraryTab.visibility = View.GONE
                    savedTab.visibility = View.GONE
                    queueTab.visibility = View.GONE
                    settingsTab.visibility = View.VISIBLE
                    refreshStorageSummary()
                    refreshEngineVersion(force = false)
                    true
                }
                else -> false
            }
        }

        observeDownloadState()
        currentTabId = savedInstanceState?.getInt(KEY_SELECTED_TAB, R.id.nav_download) ?: R.id.nav_download
        lastDismissedClipboardUrl = savedInstanceState?.getString(KEY_DISMISSED_CLIPBOARD)
        if (bottomNav.selectedItemId != currentTabId) {
            bottomNav.selectedItemId = currentTabId
        }
        syncTabVisibility(currentTabId)

        if (savedInstanceState == null) {
            val handled = handleSharedLink(intent) || handleWidgetAction(intent)
            val isShareLaunch = intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_VIEW
            val isWidgetLaunch = intent?.action == FlowSaveWidgetProvider.ACTION_OPEN_TAB || intent?.action == FlowSaveWidgetProvider.ACTION_PASTE_FETCH
            if (!isShareLaunch && !isWidgetLaunch && !handled) {
                maybeShowWhatsNew()
            }
        }
        refreshEngineVersion(force = false)
        if (currentTabId == R.id.nav_settings) {
            refreshStorageSummary()
        }
        if (currentTabId == R.id.nav_saved) {
            loadSavedLinks()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && currentTabId == R.id.nav_download) {
            checkClipboardForLink()
        }
    }

    private fun checkClipboardForLink() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clipText = runCatching {
            clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        }.getOrNull()
        val url = YouTubeUrl.extractFirst(clipText)
        val currentInput = urlInput.text?.toString().orEmpty()
        if (url == null || url == lastDismissedClipboardUrl || currentInput.contains(url)) {
            pendingClipboardUrl = null
            clipboardChipRow.visibility = View.GONE
            return
        }
        pendingClipboardUrl = url
        val platform = YouTubeUrl.platformLabel(url).ifEmpty { "Video" }
        clipboardChipText.text = getString(R.string.clipboard_detected_format, platform)
        clipboardChipRow.visibility = View.VISIBLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SELECTED_TAB, currentTabId)
        outState.putString(KEY_DISMISSED_CLIPBOARD, lastDismissedClipboardUrl)
    }

    private fun syncTabVisibility(itemId: Int) {
        downloadTab.visibility = if (itemId == R.id.nav_download) View.VISIBLE else View.GONE
        libraryTab.visibility = if (itemId == R.id.nav_library) View.VISIBLE else View.GONE
        savedTab.visibility = if (itemId == R.id.nav_saved) View.VISIBLE else View.GONE
        queueTab.visibility = if (itemId == R.id.nav_queue) View.VISIBLE else View.GONE
        settingsTab.visibility = if (itemId == R.id.nav_settings) View.VISIBLE else View.GONE
        if (itemId == R.id.nav_saved) {
            loadSavedLinks()
        }
    }

    private fun styleSegmentButton(button: Button, selected: Boolean) {
        button.isSelected = selected
        if (selected) {
            button.setBackgroundResource(R.drawable.bg_pill_selected)
            button.setTextColor(android.graphics.Color.WHITE)
        } else {
            button.setBackgroundResource(R.drawable.bg_frosted_pill)
            button.setTextColor(getColor(R.color.flow_text_primary))
        }
    }

    private fun showQualityDialog() {
        val options = PlaylistParser.QUALITY_OPTIONS
        val currentIdx = options.indexOf(selectedQuality).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.quality_select_title)
            .setSingleChoiceItems(options.toTypedArray<CharSequence>(), currentIdx) { dialog, which ->
                selectedQuality = options[which]
                qualityBtn.text = getString(R.string.quality_btn_format, selectedQuality)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun refreshSegmentHighlights() {
        val currentTheme = AppSettings.themeMode(this)
        styleSegmentButton(themeSystemBtn, currentTheme == AppSettings.THEME_SYSTEM)
        styleSegmentButton(themeLightBtn, currentTheme == AppSettings.THEME_LIGHT)
        styleSegmentButton(themeDarkBtn, currentTheme == AppSettings.THEME_DARK)

        val currentLang = AppSettings.language(this)
        styleSegmentButton(langEnBtn, currentLang == AppSettings.LANG_EN)
        styleSegmentButton(langKmBtn, currentLang == AppSettings.LANG_KM)
    }

    private fun bindSettings() {
        refreshSegmentHighlights()

        themeSystemBtn.setOnClickListener {
            if (AppSettings.themeMode(this) != AppSettings.THEME_SYSTEM) {
                AppSettings.setThemeMode(this, AppSettings.THEME_SYSTEM)
                refreshSegmentHighlights()
            }
        }
        themeLightBtn.setOnClickListener {
            if (AppSettings.themeMode(this) != AppSettings.THEME_LIGHT) {
                AppSettings.setThemeMode(this, AppSettings.THEME_LIGHT)
                refreshSegmentHighlights()
            }
        }
        themeDarkBtn.setOnClickListener {
            if (AppSettings.themeMode(this) != AppSettings.THEME_DARK) {
                AppSettings.setThemeMode(this, AppSettings.THEME_DARK)
                refreshSegmentHighlights()
            }
        }

        langEnBtn.setOnClickListener {
            if (AppSettings.language(this) != AppSettings.LANG_EN) {
                AppSettings.setLanguage(this, AppSettings.LANG_EN)
                refreshSegmentHighlights()
                recreate()
            }
        }
        langKmBtn.setOnClickListener {
            if (AppSettings.language(this) != AppSettings.LANG_KM) {
                AppSettings.setLanguage(this, AppSettings.LANG_KM)
                refreshSegmentHighlights()
                recreate()
            }
        }

        wifiOnlySwitch.isChecked = AppSettings.wifiOnly(this)
        wifiOnlySwitch.setOnCheckedChangeListener { _, checked ->
            AppSettings.setWifiOnly(this, checked)
        }
        wifiOnlyRow.setOnClickListener { wifiOnlySwitch.toggle() }

        val pipSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        pipSwitch.isEnabled = pipSupported
        pipRow.isEnabled = pipSupported
        pipSwitch.isChecked = pipSupported && AppSettings.pipEnabled(this)
        pipSwitch.setOnCheckedChangeListener { _, checked ->
            AppSettings.setPipEnabled(this, checked)
        }
        pipRow.setOnClickListener {
            if (pipSupported) pipSwitch.toggle()
        }

        batterySaverSwitch.isChecked = AppSettings.batterySaver(this)
        batterySaverSwitch.setOnCheckedChangeListener { _, checked ->
            AppSettings.setBatterySaver(this, checked)
        }
        batterySaverRow.setOnClickListener { batterySaverSwitch.toggle() }

        exportLogButton.setOnClickListener { exportDownloadLog() }
        viewLogButton.setOnClickListener { showDownloadLog() }
        clearHistoryButton.setOnClickListener { confirmClearHistory() }
        exportBackupButton.setOnClickListener { startEncryptedBackupExport() }
        importBackupButton.setOnClickListener { startEncryptedBackupImport() }
        manageLegacyBackupButton.setOnClickListener { showLegacyBackupManager() }
        cleanTempButton.setOnClickListener { confirmCleanTempFiles() }
        whatsNewButton.setOnClickListener { showWhatsNewDialog() }

        folderFlatBtn.setOnClickListener {
            AppSettings.setFolderMode(this, AppSettings.FOLDER_MODE_FLAT)
            refreshFolderSettingsUi()
        }
        folderPlatformBtn.setOnClickListener {
            AppSettings.setFolderMode(this, AppSettings.FOLDER_MODE_PLATFORM)
            refreshFolderSettingsUi()
        }
        folderCustomBtn.setOnClickListener {
            AppSettings.setFolderMode(this, AppSettings.FOLDER_MODE_CUSTOM)
            refreshFolderSettingsUi()
            if (AppSettings.customFolderPath(this).isBlank()) {
                folderPickerLauncher.launch(null)
            }
        }
        chooseFolderButton.setOnClickListener {
            folderPickerLauncher.launch(null)
        }
        refreshFolderSettingsUi()

        importCookiesButton.setOnClickListener {
            cookiesPickerLauncher.launch(arrayOf("text/plain", "*/*"))
        }
        clearCookiesButton.setOnClickListener {
            CookiesStore.clear(this)
            refreshCookiesUi()
            Toast.makeText(this, getString(R.string.settings_cookies_removed), Toast.LENGTH_SHORT).show()
        }
        refreshCookiesUi()

        lanShareToggleButton.setOnClickListener { toggleLanShare() }
        lanShareCopyButton.setOnClickListener {
            val url = lanShareUrl ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("FlowSave LAN URL", url))
            Toast.makeText(this, getString(R.string.settings_lan_copied), Toast.LENGTH_SHORT).show()
        }
        refreshLanShareUi()

        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")
        aboutVersionText.text = getString(R.string.settings_about_version, versionName, Build.VERSION.RELEASE)
    }

    private fun refreshStorageSummary() {
        uiScope.launch {
            val summary = withContext(Dispatchers.IO) {
                StorageInspector.scan(getBaseDownloadDir(), includeFreeSpace = true)
            }
            lastStorageSummary = summary
            val used = PlaylistParser.formatFileSize(summary.downloadBytes)
            val temp = PlaylistParser.formatFileSize(summary.staleBytes)
            val free = PlaylistParser.formatFileSize(summary.freeBytes)
            storageSummaryText.text = getString(
                R.string.settings_storage_summary,
                used,
                summary.videoCount,
                temp,
                free
            )
            dashStorageText.text = getString(
                R.string.dash_storage_compact,
                summary.videoCount,
                used,
                free
            )
            val total = (summary.downloadBytes + summary.staleBytes + summary.freeBytes).coerceAtLeast(1L)
            val pct = (((summary.downloadBytes + summary.staleBytes) * 100L) / total).toInt().coerceIn(0, 100)
            storageUsageBar.progress = pct
            dashStorageBar.progress = pct

            val canClean = summary.staleCount > 0 && !DownloadStateHolder.state.value.isRunning
            cleanTempButton.isEnabled = canClean
            cleanTempButton.alpha = if (canClean) 1f else 0.45f
        }
    }

    private fun openQueueWithFilter(filter: QueueStatusFilter) {
        currentQueueFilter = filter
        bottomNav.selectedItemId = R.id.nav_queue
        queueAdapter.submitStates(DownloadDashboardHelper.filterQueueStates(lastQueueStates, currentQueueFilter))
    }

    private fun updateDashboardEmptyState() {
        val noActive = dashActiveRecyclerView.visibility != View.VISIBLE
        val noRecent = dashRecentRecyclerView.visibility != View.VISIBLE
        val noResult = downloadButton.visibility != View.VISIBLE
        dashEmptyState.visibility = if (noActive && noRecent && noResult) View.VISIBLE else View.GONE
    }

    private fun updateDashboardCounts(states: Collection<ItemState>) {
        val counts = DownloadDashboardHelper.computeCounts(states)
        dashCountDownloading.text = counts.downloading.toString()
        dashCountWaiting.text = counts.waiting.toString()
        dashCountPaused.text = counts.paused.toString()
        dashCountCompleted.text = counts.completed.toString()
        dashCountFailed.text = counts.failed.toString()
        if (lastCompletedCount >= 0 && counts.completed > lastCompletedCount) {
            refreshDashboardRecentDownloads()
            refreshStorageSummary()
        }
        lastCompletedCount = counts.completed
    }

    private fun refreshDashboardRecentDownloads() {
        recentRefreshJob?.cancel()
        recentRefreshJob = uiScope.launch {
            val recent = withContext(Dispatchers.IO) {
                DownloadDashboardHelper.filterRecentDownloads(DownloadHistoryStore.load(this@MainActivity), maxItems = 3)
            }
            if (recent.isEmpty()) {
                dashRecentSummary.text = getString(R.string.dash_no_recent_downloads)
                dashRecentSummary.setOnClickListener(null)
                dashRecentHeader.visibility = View.GONE
                dashRecentRecyclerView.visibility = View.GONE
            } else {
                val latest = recent.first()
                dashRecentSummary.text = getString(
                    R.string.dash_recent_latest,
                    latest.file.nameWithoutExtension,
                    PlaylistParser.formatFileSize(latest.sizeBytes)
                )
                dashRecentSummary.setOnClickListener {
                    if (latest.file.exists()) {
                        playVideo(latest.file)
                    } else {
                        refreshDashboardRecentDownloads()
                    }
                }
                dashRecentAdapter.submitItems(recent)
                dashRecentHeader.visibility = View.VISIBLE
                dashRecentRecyclerView.visibility = View.VISIBLE
            }
            updateDashboardEmptyState()
        }
    }

    private fun confirmCleanTempFiles() {
        if (DownloadStateHolder.state.value.isRunning) {
            Toast.makeText(this, getString(R.string.settings_clean_temp_busy), Toast.LENGTH_SHORT).show()
            return
        }
        val summary = lastStorageSummary
        if (summary.staleCount <= 0) return
        val tempText = PlaylistParser.formatFileSize(summary.staleBytes)
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_clean_temp_confirm_title)
            .setMessage(getString(R.string.settings_clean_temp_confirm_msg, summary.staleCount, tempText))
            .setPositiveButton(R.string.settings_clean_temp) { _, _ ->
                if (DownloadStateHolder.state.value.isRunning) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.settings_clean_temp_busy),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setPositiveButton
                }
                uiScope.launch {
                    val (removed, freed) = withContext(Dispatchers.IO) {
                        StorageInspector.cleanStaleArtifacts(getBaseDownloadDir())
                    }
                    Toast.makeText(
                        this@MainActivity,
                        getString(
                            R.string.settings_clean_temp_done,
                            removed,
                            PlaylistParser.formatFileSize(freed)
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshStorageSummary()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun refreshEngineVersion(force: Boolean) {
        val cached = AppSettings.cachedEngineVersion(this)
        if (cached != null) {
            applyEngineVersionUi(cached)
        }
        if (!force && engineVersionRefreshedThisSession && cached != null) {
            return
        }
        engineVersionRefreshedThisSession = true
        uiScope.launch {
            val version = withContext(Dispatchers.IO) {
                runCatching { YoutubeDL.getInstance().version(this@MainActivity) }.getOrNull()
            }
            if (!version.isNullOrBlank()) {
                AppSettings.setCachedEngineVersion(this@MainActivity, version)
                applyEngineVersionUi(version)
            }
        }
    }

    private fun applyEngineVersionUi(version: String) {
        val outdated = EngineVersionHelper.isOutdated(version)
        val status = getString(
            if (outdated) R.string.settings_engine_outdated else R.string.settings_engine_up_to_date
        )
        engineVersionText.text = "${getString(R.string.settings_engine_label, version)} 쨌 $status"
        engineVersionText.setTextColor(
            getColor(if (outdated) R.color.flow_accent_warm else R.color.flow_text_muted)
        )
        updateButton.text = getString(
            if (outdated) R.string.update_engine_badge else R.string.update_engine
        )
    }

    private fun currentVersionCode(): Int = runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    }.getOrDefault(1)

    private fun loadSavedLinks() {
        val items = SavedLinkStore.load(this)
        savedLinksAdapter.submitList(items)
        savedEmptyContainer.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        savedRecyclerView.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        FlowSaveWidgetProvider.updateAll(this)
    }

    private fun saveLinksFromInput() {
        val raw = savedInput.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) {
            Toast.makeText(this, getString(R.string.paste_supported_link), Toast.LENGTH_SHORT).show()
            return
        }

        val parsed = YouTubeUrl.parseBatch(raw)
        val urls = parsed.validUrls
        if (urls.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_supported_links), Toast.LENGTH_SHORT).show()
            return
        }

        val newEntries = ArrayList<SavedLink>()
        var existingCount = 0
        for (url in urls) {
            if (SavedLinkStore.findByUrl(this, url) != null) {
                existingCount++
                continue
            }
            val normalized = SavedLinkStore.normalizeUrl(url)
            val entry = SavedLink(
                url = normalized,
                title = "",
                thumbnailUrl = null,
                durationText = "",
                isPlaylist = false,
                itemCount = 0,
                platform = YouTubeUrl.platformLabel(normalized),
                previewState = SavedPreviewState.PENDING
            )
            SavedLinkStore.add(this, entry)
            newEntries += entry
        }

        savedInput.setText("")
        loadSavedLinks()

        when {
            newEntries.isEmpty() && existingCount > 0 -> {
                Toast.makeText(this, getString(R.string.saved_already_exists), Toast.LENGTH_SHORT).show()
            }
            newEntries.size == 1 && existingCount == 0 -> {
                Toast.makeText(this, getString(R.string.saved_added), Toast.LENGTH_SHORT).show()
            }
            newEntries.isNotEmpty() -> {
                val msg = if (existingCount > 0) {
                    getString(R.string.saved_added_batch_partial, newEntries.size, existingCount)
                } else {
                    getString(R.string.saved_added_batch, newEntries.size)
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            else -> {
                Toast.makeText(this, getString(R.string.no_supported_links), Toast.LENGTH_SHORT).show()
            }
        }

        // Fetch previews in background (sequential per item to avoid heavy parallel yt-dlp inspect).
        for (entry in newEntries) {
            fetchSavedLinkPreview(entry)
        }
    }

    private fun fetchSavedLinkPreview(entry: SavedLink) {
        uiScope.launch(Dispatchers.IO) {
            try {
                val result = executeInspectWithFallback(entry.url)
                val first = result.items.firstOrNull()
                val title = result.title.ifBlank { first?.title.orEmpty() }
                val thumbnail = first?.thumbnailUrl
                val duration = when {
                    result.isPlaylist -> ""
                    else -> first?.duration.orEmpty()
                }
                SavedLinkStore.updatePreview(
                    context = this@MainActivity,
                    id = entry.id,
                    title = title,
                    thumbnailUrl = thumbnail,
                    durationText = duration,
                    isPlaylist = result.isPlaylist,
                    itemCount = result.items.size,
                    platform = YouTubeUrl.platformLabel(entry.url),
                    previewState = SavedPreviewState.READY
                )
            } catch (e: Exception) {
                DownloadLog.logError("SAVED preview failed", e.message ?: "preview failed", e)
                SavedLinkStore.updatePreview(
                    context = this@MainActivity,
                    id = entry.id,
                    platform = YouTubeUrl.platformLabel(entry.url),
                    previewState = SavedPreviewState.FAILED
                )
            }
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) {
                    loadSavedLinks()
                }
            }
        }
    }

    private fun openSavedLinkForDownload(entry: SavedLink) {
        urlInput.setText(entry.url)
        urlInput.setSelection(urlInput.text?.length ?: 0)
        pendingSavedSourceUrl = entry.url
        bottomNav.selectedItemId = R.id.nav_download
        inspectUrl()
    }

    private fun copySavedLink(entry: SavedLink) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) return
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Saved link", entry.url))
        Toast.makeText(this, getString(R.string.saved_copied), Toast.LENGTH_SHORT).show()
    }

    private fun confirmDeleteSavedLink(entry: SavedLink) {
        val label = entry.title.ifBlank { entry.url }
        AlertDialog.Builder(this)
            .setTitle(R.string.saved_delete_title)
            .setMessage(getString(R.string.saved_delete_message, label))
            .setPositiveButton(R.string.delete) { _, _ ->
                SavedLinkStore.delete(this, entry.id)
                loadSavedLinks()
                Toast.makeText(this, getString(R.string.saved_deleted), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun maybeShowWhatsNew() {
        val code = currentVersionCode()
        val lastSeen = AppSettings.lastSeenVersionCode(this)
        val isRunning = DownloadStateHolder.state.value.isRunning
        val isExistingUser = runCatching {
            val info = packageManager.getPackageInfo(packageName, 0)
            info.lastUpdateTime > info.firstInstallTime
        }.getOrDefault(false)

        if (ReleaseNotesRepository.shouldShowAutomatically(lastSeen, code, isRunning, isExistingUser)) {
            pendingWhatsNewAfterDownload = false
            showWhatsNewDialog()
        } else if (isRunning && ReleaseNotesRepository.shouldShowAutomatically(lastSeen, code, false, isExistingUser)) {
            pendingWhatsNewAfterDownload = true
        } else if (lastSeen == 0 && !isExistingUser) {
            AppSettings.setLastSeenVersionCode(this, code)
        }
    }

    private fun showWhatsNewDialog() {
        if (whatsNewDialog?.isShowing == true) return
        val code = currentVersionCode()
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty()
        val release = ReleaseNotesRepository.releaseForVersion(code)

        val dialogView = layoutInflater.inflate(R.layout.dialog_whats_new, null)
        val versionText = dialogView.findViewById<TextView>(R.id.whatsNewVersionText)
        val mainTitle = dialogView.findViewById<TextView>(R.id.whatsNewMainTitle)
        val subtitle = dialogView.findViewById<TextView>(R.id.whatsNewSubtitle)
        val container = dialogView.findViewById<LinearLayout>(R.id.whatsNewHighlightsContainer)
        val exploreBtn = dialogView.findViewById<Button>(R.id.whatsNewExploreBtn)
        val gotItBtn = dialogView.findViewById<Button>(R.id.whatsNewGotItBtn)

        versionText.text = if (versionName.isNotBlank()) "v$versionName" else "v${release.versionName}"
        mainTitle.setText(release.titleRes)
        subtitle.setText(release.summaryRes)

        for (highlight in release.highlights) {
            val itemView = layoutInflater.inflate(R.layout.item_whats_new_highlight, container, false)
            itemView.findViewById<ImageView>(R.id.whatsNewItemIcon).setImageResource(highlight.iconRes)
            itemView.findViewById<TextView>(R.id.whatsNewItemTitle).setText(highlight.titleRes)
            itemView.findViewById<TextView>(R.id.whatsNewItemDesc).setText(highlight.descriptionRes)
            itemView.findViewById<View>(R.id.whatsNewItemBadge).visibility =
                if (highlight.isNew) View.VISIBLE else View.GONE
            container.addView(itemView)
        }

        val dialog = android.app.Dialog(this).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(dialogView)
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.92).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnDismissListener {
                AppSettings.setLastSeenVersionCode(this@MainActivity, code)
                whatsNewDialog = null
            }
        }
        gotItBtn.setOnClickListener { dialog.dismiss() }
        exploreBtn.setOnClickListener {
            dialog.dismiss()
            bottomNav.selectedItemId = R.id.nav_download
        }
        whatsNewDialog = dialog
        dialog.show()
    }

    private fun observeDownloadState() {
        uiScope.launch {
            DownloadStateHolder.state.collect { state ->
                if (pendingWhatsNewAfterDownload && !state.isRunning && !isFinishing && !isDestroyed) {
                    pendingWhatsNewAfterDownload = false
                    showWhatsNewDialog()
                }
                if (state.statusText.isNotBlank()) {
                    progressBar.isIndeterminate = false
                    progressBar.progress = state.progress
                    statusText.text = state.statusText
                }
                progressBar.visibility = if (state.isRunning || isFetchingPreview) View.VISIBLE else View.GONE
                fetchButton.isEnabled = !isFetchingPreview
                updateButton.isEnabled = !isFetchingPreview
                val canStartDownload = !isFetchingPreview && adapter.selectedItems().isNotEmpty()
                downloadButton.isEnabled = canStartDownload
                scheduleButton.isEnabled = canStartDownload
            }
        }
        uiScope.launch {
            DownloadStateHolder.itemStates.collect { states ->
                // Defer rebinds to the next frame so notifyItemChanged never runs
                // while the RecyclerView is computing a layout.
                recyclerView.post { adapter.submitStates(states) }
                runOnUiThread { renderQueue(states) }
            }
        }
    }

    private fun renderQueue(states: Map<Int, ItemState>) {
        val values = states.values
        val downloadingCount = values.count { it.status == ItemStatus.DOWNLOADING || it.status == ItemStatus.RETRYING }
        val pausedCount = values.count { it.status == ItemStatus.PAUSED }
        val waitingCount = values.count { it.status == ItemStatus.QUEUED }
        val failedCount = values.count { it.status == ItemStatus.FAILED }
        val finishedCount = values.count { it.status == ItemStatus.DONE || it.status == ItemStatus.SKIPPED }
        val activeCount = downloadingCount + pausedCount + waitingCount

        lastQueueStates = states
        queueAdapter.submitStates(DownloadDashboardHelper.filterQueueStates(states, currentQueueFilter))
        val activeStates = states.filterValues {
            it.status == ItemStatus.DOWNLOADING || it.status == ItemStatus.PAUSED ||
                it.status == ItemStatus.RETRYING || it.status == ItemStatus.QUEUED
        }
        dashActiveAdapter.submitStates(activeStates)
        val hasActive = activeStates.isNotEmpty()
        dashActiveHeader.text = if (hasActive) {
            "${getString(R.string.dash_section_active)} (${activeStates.size})"
        } else {
            getString(R.string.dash_section_active)
        }
        dashActiveHeader.visibility = if (hasActive) View.VISIBLE else View.GONE
        dashActiveRecyclerView.visibility = if (hasActive) View.VISIBLE else View.GONE
        updateDashboardEmptyState()
        updateDashboardCounts(states.values)
        queueBulkStrip.visibility = if (states.isEmpty()) View.GONE else View.VISIBLE
        queueEmptyContainer.visibility = if (states.isEmpty()) View.VISIBLE else View.GONE
        queueRecyclerView.visibility = if (states.isEmpty()) View.GONE else View.VISIBLE
        queueClearFinishedButton.visibility = if (finishedCount > 0) View.VISIBLE else View.GONE

        val summaryParts = buildList {
            if (downloadingCount > 0) add(getString(R.string.queue_count_downloading, downloadingCount))
            if (pausedCount > 0) add(getString(R.string.queue_count_paused, pausedCount))
            if (waitingCount > 0) add(getString(R.string.queue_count_waiting, waitingCount))
            if (failedCount > 0) add(getString(R.string.queue_count_failed, failedCount))
            if (finishedCount > 0 && activeCount == 0 && failedCount == 0) {
                add(getString(R.string.queue_count_finished, finishedCount))
            }
        }
        queueSummary.text = if (summaryParts.isEmpty()) {
            getString(R.string.queue_summary_empty)
        } else {
            summaryParts.joinToString(" 쨌 ")
        }

        queuePauseButton.isEnabled = (downloadingCount + waitingCount) > 0
        queuePauseButton.alpha = if (queuePauseButton.isEnabled) 1f else 0.45f
        queueResumeButton.isEnabled = pausedCount > 0 || DownloadStateHolder.state.value.isPaused
        queueResumeButton.alpha = if (queueResumeButton.isEnabled) 1f else 0.45f
        queueCancelButton.isEnabled = activeCount > 0
        queueCancelButton.alpha = if (queueCancelButton.isEnabled) 1f else 0.45f
        queueRetryButton.isEnabled = failedCount > 0 && !DownloadStateHolder.state.value.isRunning
        queueRetryButton.alpha = if (queueRetryButton.isEnabled) 1f else 0.45f
    }

    private fun confirmCancelItem(index: Int, state: ItemState) {
        if (state.status == ItemStatus.DOWNLOADING || state.status == ItemStatus.RETRYING) {
            val label = state.title.ifBlank { getString(R.string.queue_video_fallback, index) }
            AlertDialog.Builder(this)
                .setTitle(R.string.cancel_download_title)
                .setMessage(getString(R.string.stop_downloading, label))
                .setPositiveButton(R.string.cancel_download) { _, _ ->
                    sendQueueItemAction(DownloadService.ACTION_CANCEL_ITEM, index)
                }
                .setNegativeButton(R.string.keep, null)
                .show()
        } else {
            sendQueueItemAction(DownloadService.ACTION_CANCEL_ITEM, index)
        }
    }

    private fun confirmCancelAll() {
        AlertDialog.Builder(this)
            .setTitle(R.string.cancel_all_downloads_title)
            .setMessage(R.string.stop_all_downloads)
            .setPositiveButton(R.string.cancel_all) { _, _ ->
                sendQueueAction(DownloadService.ACTION_CANCEL)
            }
            .setNegativeButton(R.string.keep, null)
            .show()
    }

    private fun sendQueueAction(action: String) {
        startService(Intent(this, DownloadService::class.java).setAction(action))
    }

    private fun sendQueueItemAction(action: String, index: Int) {
        startService(Intent(this, DownloadService::class.java).apply {
            setAction(action)
            putExtra(DownloadService.EXTRA_ITEM_INDEX, index)
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleSharedLink(intent)) return
        handleWidgetAction(intent)
    }

    /** Handles "Share ??FlowSave" and supported links opened with the app. */
    private fun handleSharedLink(intent: Intent?): Boolean {
        val rawText = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return false

        val url = YouTubeUrl.extractFirst(rawText) ?: return false
        urlInput.setText(url)
        urlInput.setSelection(url.length)
        bottomNav.selectedItemId = R.id.nav_download

        pendingSavedSourceUrl = null
        inspectUrl()
        return true
    }

    private fun handleWidgetAction(intent: Intent?): Boolean {
        when (intent?.action) {
            FlowSaveWidgetProvider.ACTION_OPEN_TAB -> {
                when (intent.getStringExtra(FlowSaveWidgetProvider.EXTRA_TAB)) {
                    FlowSaveWidgetProvider.TAB_SAVED -> bottomNav.selectedItemId = R.id.nav_saved
                    FlowSaveWidgetProvider.TAB_QUEUE -> bottomNav.selectedItemId = R.id.nav_queue
                    else -> bottomNav.selectedItemId = R.id.nav_download
                }
                return true
            }
            FlowSaveWidgetProvider.ACTION_PASTE_FETCH -> {
                bottomNav.selectedItemId = R.id.nav_download
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
                if (clip.isEmpty()) {
                    Toast.makeText(this, getString(R.string.clipboard_empty), Toast.LENGTH_SHORT).show()
                    return true
                }
                urlInput.setText(clip)
                urlInput.setSelection(urlInput.text?.length ?: 0)
                pendingSavedSourceUrl = null
                inspectUrl()
                return true
            }
            else -> return false
        }
    }

    private fun loadLibraryDir(dir: File) {
        val baseDir = getBaseDownloadDir()
        currentLibraryDir = dir
        val isRoot = dir.absolutePath == baseDir.absolutePath

        libBackButton.visibility = if (isRoot) View.GONE else View.VISIBLE
        libHeaderTitle.text = if (isRoot) getString(R.string.library_title) else dir.name
        libraryAdapter.clearSelection()
        updateSelectionBar()

        libraryScanJob?.cancel()
        libraryScanJob = uiScope.launch {
            val files = withContext(Dispatchers.IO) {
                dir.listFiles()
                    ?.filter {
                        !it.name.startsWith(".") &&
                            (it.isDirectory || it.extension.equals("mp4", true))
                    }
                    ?: emptyList()
            }
            currentLibraryFiles = files
            val stats = LibraryHelper.computeStats(files)
            if (stats.videoCount > 0 || stats.folderCount > 0) {
                libStatsText.text = getString(
                    R.string.library_stats_format,
                    stats.videoCount,
                    stats.folderCount,
                    PlaylistParser.formatFileSize(stats.totalBytes)
                )
                libStatsText.visibility = View.VISIBLE
            } else {
                libStatsText.visibility = View.GONE
            }
            applyLibraryFilterAndSort()
        }
    }

    private fun toggleLibraryViewMode() {
        currentLibViewMode = if (currentLibViewMode == LibraryViewMode.LIST) {
            LibraryViewMode.GRID
        } else {
            LibraryViewMode.LIST
        }
        AppSettings.setLibraryViewMode(this, currentLibViewMode)
        applyLibraryLayoutManager()
        refreshLibraryViewModeUi()
    }

    private fun applyLibraryLayoutManager() {
        libraryAdapter.setViewMode(currentLibViewMode)
        libraryRecyclerView.layoutManager = if (currentLibViewMode == LibraryViewMode.GRID) {
            androidx.recyclerview.widget.GridLayoutManager(this, 2)
        } else {
            LinearLayoutManager(this)
        }
    }

    private fun refreshLibraryViewModeUi() {
        libViewModeBtn.text = getString(
            if (currentLibViewMode == LibraryViewMode.GRID) R.string.library_view_list
            else R.string.library_view_grid
        )
    }

    private fun setLibraryFilter(filter: LibraryFilter) {
        if (currentLibFilter == filter) return
        currentLibFilter = filter
        refreshLibraryFilterUi()
        applyLibraryFilterAndSort()
    }

    private fun refreshLibraryFilterUi() {
        styleSegmentButton(libFilterAllBtn, currentLibFilter == LibraryFilter.ALL)
        styleSegmentButton(libFilterVideosBtn, currentLibFilter == LibraryFilter.VIDEOS)
        styleSegmentButton(libFilterFoldersBtn, currentLibFilter == LibraryFilter.FOLDERS)
        styleSegmentButton(libFilterRecentBtn, currentLibFilter == LibraryFilter.RECENTLY_ADDED)
        val sortLabels = listOf(
            getString(R.string.library_sort_newest),
            getString(R.string.library_sort_oldest),
            getString(R.string.library_sort_name_asc),
            getString(R.string.library_sort_name_desc),
            getString(R.string.library_sort_size_desc),
            getString(R.string.library_sort_size_asc),
            getString(R.string.library_sort_duration_desc),
            getString(R.string.library_sort_duration_asc)
        )
        libSortBtn.text = getString(
            R.string.library_sort_prefix,
            sortLabels.getOrElse(currentLibSort.ordinal) { sortLabels.first() }
        )
    }

    private fun showLibrarySortDialog() {
        val sortLabels = arrayOf(
            getString(R.string.library_sort_newest),
            getString(R.string.library_sort_oldest),
            getString(R.string.library_sort_name_asc),
            getString(R.string.library_sort_name_desc),
            getString(R.string.library_sort_size_desc),
            getString(R.string.library_sort_size_asc),
            getString(R.string.library_sort_duration_desc),
            getString(R.string.library_sort_duration_asc)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.library_sort_title)
            .setSingleChoiceItems(sortLabels, currentLibSort.ordinal) { dialog, which ->
                currentLibSort = LibrarySort.values().getOrElse(which) { LibrarySort.NEWEST }
                refreshLibraryFilterUi()
                applyLibraryFilterAndSort()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun applyLibraryFilterAndSort() {
        val query = libSearchInput.text?.toString().orEmpty()
        val needsDuration = currentLibSort == LibrarySort.DURATION_DESC || currentLibSort == LibrarySort.DURATION_ASC

        val filtered = LibraryHelper.filterAndSort(
            files = currentLibraryFiles,
            filter = currentLibFilter,
            sort = currentLibSort,
            query = query,
            durationProvider = { file -> VideoMetadataCache.getCached(file)?.durationMs ?: 0L }
        )

        libraryAdapter.submitFiles(filtered)
        updateEmptyState(filtered, query)

        if (needsDuration && filtered.any { it.isFile && VideoMetadataCache.getCached(it) == null }) {
            durationSortJob?.cancel()
            durationSortJob = uiScope.launch {
                for (file in filtered) {
                    if (file.isFile && VideoMetadataCache.getCached(file) == null) {
                        VideoMetadataCache.getOrExtract(file)
                    }
                }
                val resorted = LibraryHelper.filterAndSort(
                    files = currentLibraryFiles,
                    filter = currentLibFilter,
                    sort = currentLibSort,
                    query = libSearchInput.text?.toString().orEmpty(),
                    durationProvider = { file -> VideoMetadataCache.getCached(file)?.durationMs ?: 0L }
                )
                libraryAdapter.submitFiles(resorted)
            }
        }
    }

    private fun updateEmptyState(filtered: List<File>, query: String) {
        if (filtered.isNotEmpty()) {
            libEmptyContainer.visibility = View.GONE
            libraryRecyclerView.visibility = View.VISIBLE
            return
        }
        libEmptyContainer.visibility = View.VISIBLE
        libraryRecyclerView.visibility = View.GONE
        when {
            query.isNotBlank() -> {
                libEmptyText.text = getString(R.string.library_no_matches)
                libEmptyActionBtn.text = getString(R.string.library_clear_search)
            }
            currentLibraryFiles.isEmpty() -> {
                val isRoot = currentLibraryDir?.absolutePath == getBaseDownloadDir().absolutePath
                libEmptyText.text = getString(
                    if (isRoot) R.string.library_empty else R.string.library_empty_folder
                )
                libEmptyActionBtn.text = getString(R.string.refresh)
            }
            else -> {
                libEmptyText.text = getString(R.string.library_no_filter_matches)
                libEmptyActionBtn.text = getString(R.string.refresh)
            }
        }
    }

    private fun updateSelectionBar() {
        if (!libraryAdapter.isSelectionMode) {
            libSelectionBar.visibility = View.GONE
            return
        }
        val count = libraryAdapter.selectedCount()
        libSelectionBar.visibility = View.VISIBLE
        libSelectionCount.text = getString(R.string.library_selected_count, count)
        libBulkShareBtn.isEnabled = count > 0
        libBulkDeleteBtn.isEnabled = count > 0
    }

    private fun bulkShareSelected() {
        val files = libraryAdapter.getSelectedFiles().filter { it.exists() && it.isFile }
        if (files.isEmpty()) return
        try {
            val uris = ArrayList<android.net.Uri>()
            for (file in files) {
                uris.add(
                    androidx.core.content.FileProvider.getUriForFile(
                        this,
                        "${applicationContext.packageName}.fileprovider",
                        file
                    )
                )
            }
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "video/mp4"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            startActivity(Intent.createChooser(intent, getString(R.string.action_share)))
        } catch (e: Exception) {
            Toast.makeText(this, e.message ?: getString(R.string.file_unavailable), Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmBulkDeleteSelected() {
        val files = libraryAdapter.getSelectedFiles().filter { it.isFile }
        if (files.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.library_bulk_delete_title)
            .setMessage(getString(R.string.library_bulk_delete_message, files.size))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                var deleted = 0
                var failed = 0
                for (file in files) {
                    if (file.isFile && file.delete()) {
                        deleted++
                    } else {
                        failed++
                    }
                }
                libraryAdapter.clearSelection()
                updateSelectionBar()
                loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
                refreshStorageSummary()
                refreshDashboardRecentDownloads()
                val msg = if (failed == 0) {
                    getString(R.string.library_bulk_delete_success, deleted)
                } else {
                    getString(R.string.library_bulk_delete_partial, deleted, failed)
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showLibraryActions(anchor: View, file: File) {
        if (!file.exists()) {
            Toast.makeText(this, getString(R.string.file_unavailable), Toast.LENGTH_SHORT).show()
            loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
            return
        }
        val popup = android.widget.PopupMenu(this, anchor)
        if (file.isDirectory) {
            popup.menu.add(0, 1, 0, getString(R.string.action_open_folder))
            popup.menu.add(0, 3, 1, getString(R.string.action_rename))
            popup.menu.add(0, 5, 2, getString(R.string.action_delete))
        } else {
            popup.menu.add(0, 1, 0, getString(R.string.action_play))
            popup.menu.add(0, 2, 1, getString(R.string.action_share))
            popup.menu.add(0, 3, 2, getString(R.string.action_rename))
            popup.menu.add(0, 4, 3, getString(R.string.action_open_folder))
            popup.menu.add(0, 5, 4, getString(R.string.action_delete))
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> if (file.isDirectory) loadLibraryDir(file) else playVideo(file)
                2 -> shareVideo(file)
                3 -> showRenameDialog(file)
                4 -> openContainingFolder(file)
                5 -> confirmDelete(file)
            }
            true
        }
        popup.show()
    }

    private fun shareVideo(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.fileprovider",
                file
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, getString(R.string.share_video)))
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.share_error, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    private fun showRenameDialog(file: File) {
        val currentName = if (file.isDirectory) file.name else file.nameWithoutExtension
        val input = EditText(this).apply {
            setText(currentName)
            setSelection(currentName.length)
            hint = getString(R.string.new_name)
        }
        val pad = (16 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.rename_title, getString(if (file.isDirectory) R.string.rename_folder else R.string.rename_video)))
            .setView(container)
            .setPositiveButton(R.string.rename) { _, _ ->
                val sanitized = PlaylistParser.sanitizeFilename(input.text?.toString().orEmpty()).trim()
                if (sanitized.isEmpty()) {
                    Toast.makeText(this, getString(R.string.name_empty), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val newName = if (file.isDirectory) sanitized else "$sanitized.${file.extension.ifEmpty { "mp4" }}"
                val target = File(file.parentFile, newName)
                if (target.exists() && target.absolutePath != file.absolutePath) {
                    Toast.makeText(this, getString(R.string.duplicate_name), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (file.renameTo(target)) {
                    loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
                } else {
                    Toast.makeText(this, getString(R.string.rename_error), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun openContainingFolder(file: File) {
        val folder = if (file.isDirectory) file else file.parentFile ?: getBaseDownloadDir()
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.fileprovider",
                folder
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "resource/folder")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, getString(R.string.saved_in, folder.absolutePath), Toast.LENGTH_LONG).show()
        }
    }

    private fun playVideo(file: File) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_FILE_PATH, file.absolutePath)
            putExtra(PlayerActivity.EXTRA_TITLE, file.nameWithoutExtension)
        }
        startActivity(intent)
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, getString(if (file.isDirectory) R.string.delete_folder_title else R.string.delete_video_title)))
            .setMessage(getString(R.string.delete_message, file.name))
            .setPositiveButton(R.string.delete) { _, _ -> deleteLibraryItem(file) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteLibraryItem(file: File) {
        val videoId = if (file.isDirectory) null else extractVideoIdFromFile(file)
        val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
        if (deleted || !file.exists()) {
            if (videoId != null) {
                // Allow re-download after the local file was deleted.
                ArchiveStore.removeId(ArchiveStore.archiveDir(this), file.parentFile ?: getBaseDownloadDir(), videoId)
            }
            clearSkippedArchivePreviewIfNeeded()
            loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
            refreshStorageSummary()
            refreshDashboardRecentDownloads()
            return
        }
        // Scoped Storage (Android 11+) can block direct deletion of media files; ask the system.
        if (!file.isDirectory && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uri = findMediaStoreUri(file)
            if (uri != null) {
                runCatching {
                    val request = android.provider.MediaStore.createDeleteRequest(contentResolver, listOf(uri))
                    pendingDeleteVideoId = videoId
                    pendingDeleteTargetDir = file.parentFile ?: getBaseDownloadDir()
                    deleteRequestLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
                }.onSuccess {
                    // Archive is cleared in launcher callback on success.
                    return
                }.onFailure {
                    pendingDeleteVideoId = null
                    pendingDeleteTargetDir = null
                }
            }
        }
        Toast.makeText(this, getString(R.string.delete_error, file.name), Toast.LENGTH_LONG).show()
        loadLibraryDir(currentLibraryDir ?: getBaseDownloadDir())
    }

    private fun extractVideoIdFromFile(file: File): String? {
        val name = file.nameWithoutExtension
        // yt-dlp default template usually ends with [<id>].mp4 (id can be non-YouTube too).
        val bracketed = Regex("""\[([^\[\]]{3,})\]""").findAll(name).lastOrNull()?.groupValues?.getOrNull(1)
        if (!bracketed.isNullOrBlank()) return bracketed
        // Fallback: YouTube-style 11-char token.
        return Regex("""(?<![A-Za-z0-9_-])([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
            .find(name)?.groupValues?.getOrNull(1)
    }

    private fun clearSkippedArchivePreviewIfNeeded() {
        val states = DownloadStateHolder.itemStates.value
        if (states.isNotEmpty() && states.values.all { it.status == ItemStatus.SKIPPED }) {
            // The "Already downloaded" preview came from archive state; clear it so a re-fetch
            // doesn't keep showing stale skipped chips after the file/archive entry was removed.
            DownloadStateHolder.updateItems(emptyMap())
        }
    }

    @Suppress("DEPRECATION")
    private fun findMediaStoreUri(file: File): android.net.Uri? {
        val collections = listOf(
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Files.getContentUri("external")
        )
        for (collection in collections) {
            val uri = runCatching {
                contentResolver.query(
                    collection,
                    arrayOf(android.provider.MediaStore.MediaColumns._ID),
                    "${android.provider.MediaStore.MediaColumns.DATA}=?",
                    arrayOf(file.absolutePath),
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        android.content.ContentUris.withAppendedId(collection, cursor.getLong(0))
                    } else null
                }
            }.getOrNull()
            if (uri != null) return uri
        }
        return null
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (clipText.isNullOrEmpty()) {
            Toast.makeText(this, getString(R.string.clipboard_empty), Toast.LENGTH_SHORT).show()
        } else {
            urlInput.setText(clipText)
            urlInput.setSelection(clipText.length)
            pendingClipboardUrl = null
            clipboardChipRow.visibility = View.GONE
        }
    }

    private fun updateBatchSummary(raw: String) {
        if (raw.isBlank()) {
            urlBatchSummary.visibility = View.GONE
            return
        }
        val batch = YouTubeUrl.parseBatch(raw)
        val platforms = batch.validUrls
            .map { YouTubeUrl.platformLabel(it) }
            .filter { it.isNotEmpty() }
            .distinct()
        val parts = buildList {
            if (batch.validUrls.isNotEmpty()) {
                val label = if (batch.validUrls.size == 1) "1 valid link" else "${batch.validUrls.size} valid links"
                add(if (platforms.isNotEmpty()) "$label (${platforms.joinToString(", ")})" else label)
            }
            if (batch.duplicateCount > 0) {
                add("${batch.duplicateCount} duplicate(s) ignored")
            }
            if (batch.invalidLines.isNotEmpty()) {
                add("${batch.invalidLines.size} unsupported line(s)")
            }
        }
        if (parts.isEmpty()) {
            urlBatchSummary.visibility = View.GONE
        } else {
            urlBatchSummary.text = parts.joinToString(" 쨌 ")
            urlBatchSummary.setTextColor(
                getColor(if (batch.validUrls.isEmpty()) R.color.flow_accent_warm else R.color.flow_text_muted)
            )
            urlBatchSummary.visibility = View.VISIBLE
        }
    }

    private fun inspectUrl() {
        if (isFetchingPreview) return
        val rawInput = urlInput.text.toString().trim()
        if (rawInput.isEmpty()) {
            Toast.makeText(this, getString(R.string.paste_supported_link), Toast.LENGTH_SHORT).show()
            return
        }
        val batch = YouTubeUrl.parseBatch(rawInput)
        val urls = batch.validUrls
        if (urls.isEmpty()) {
            setBusy(false, "No supported YouTube, Facebook, TikTok, Instagram, or X links found. Check your URL and try again.")
            return
        }

        setBusy(
            true,
            if (urls.size > 1) "Analyzing ${urls.size} links..." else "Analyzing link..."
        )
        playlistControls.visibility = View.GONE
        recyclerView.visibility = View.GONE
        downloadEmptyContainer.visibility = View.VISIBLE
        qualityRow.visibility = View.GONE
        downloadButton.visibility = View.GONE
        scheduleButton.visibility = View.GONE

        activeJob = uiScope.launch(Dispatchers.IO) {
            if (urls.size == 1) {
                val url = urls.first()
                DownloadLog.log("FETCH url=$url")
                try {
                    val result = executeInspectWithFallback(url)
                    DownloadLog.log("FETCH ok playlist=${result.isPlaylist} items=${result.items.size} title=${result.title}")

                    withContext(Dispatchers.Main) {
                        currentResult = result
                        adapter.submitList(result.items)
                        val platform = YouTubeUrl.platformLabel(url)
                        val prefix = if (platform.isNotEmpty()) "$platform 쨌 " else ""
                        headerTitle.text = if (result.isPlaylist) {
                            "${prefix}Playlist: ${result.title} (${result.items.size} videos)"
                        } else {
                            "$prefix${result.title}"
                        }
                        downloadEmptyContainer.visibility = View.GONE
                        playlistControls.visibility = View.VISIBLE
                        recyclerView.visibility = View.VISIBLE
                        qualityRow.visibility = View.VISIBLE
                        downloadButton.visibility = View.VISIBLE
                        scheduleButton.visibility = View.VISIBLE
                        previewArchivedItems(result)
                        val invalidNote = if (batch.invalidLines.isNotEmpty()) {
                            " (${batch.invalidLines.size} unsupported line(s) skipped)"
                        } else {
                            ""
                        }
                        setBusy(false, "Ready. Tap Download to save MP4.$invalidNote")
                    }
                } catch (e: Exception) {
                    DownloadLog.logError("FETCH failed", e.message ?: "Failed to inspect URL", e)
                    withContext(Dispatchers.Main) {
                        setBusy(false, friendlyInspectError(url, e))
                    }
                }
            } else {
                val collected = ArrayList<VideoItem>()
                val failedNotes = ArrayList<String>()
                var nextIdx = 1
                urls.forEachIndexed { pos, url ->
                    DownloadLog.log("FETCH-BATCH [${pos + 1}/${urls.size}] url=$url")
                    try {
                        val parsed = executeInspectWithFallback(url)
                        for (item in parsed.items) {
                            collected += item.copy(index = nextIdx++)
                        }
                    } catch (e: Exception) {
                        DownloadLog.logError("FETCH-BATCH failed", e.message ?: "Failed to inspect URL", e)
                        failedNotes += friendlyInspectError(url, e)
                    }
                }

                withContext(Dispatchers.Main) {
                    if (collected.isEmpty()) {
                        val msg = failedNotes.firstOrNull()
                            ?: "Could not read any of the provided links."
                        setBusy(false, msg)
                        return@withContext
                    }
                    val batchResult = InspectResult(
                        title = "Batch (${collected.size} videos)",
                        isPlaylist = false,
                        items = collected
                    )
                    currentResult = batchResult
                    adapter.submitList(collected)
                    headerTitle.text = "Batch 쨌 ${collected.size} video(s) ready"
                    downloadEmptyContainer.visibility = View.GONE
                    playlistControls.visibility = View.VISIBLE
                    recyclerView.visibility = View.VISIBLE
                    qualityRow.visibility = View.VISIBLE
                    downloadButton.visibility = View.VISIBLE
                    scheduleButton.visibility = View.VISIBLE
                    previewArchivedItems(batchResult)
                    val notes = buildList {
                        add("${collected.size} video(s) ready")
                        if (failedNotes.isNotEmpty()) add("${failedNotes.size} failed")
                        if (batch.invalidLines.isNotEmpty()) add("${batch.invalidLines.size} unsupported skipped")
                    }
                    setBusy(false, notes.joinToString(" 쨌 "))
                }
            }
        }
    }

    private fun executeInspectWithFallback(url: String): InspectResult {
        val host = runCatching { java.net.URI(url).host }.getOrNull()
        val isYouTube = YouTubeUrl.isYouTubeHost(host)

        val primaryRequest = YoutubeDLRequest(url).apply {
            if (isYouTube) {
                addOption("--flat-playlist")
            } else {
                addOption("--no-playlist")
            }
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-update")
            addOption("--socket-timeout", "25")
            CookiesStore.activeFile(this@MainActivity)?.let { cookieFile ->
                addOption("--cookies", cookieFile.absolutePath)
            }
        }

        return try {
            val response = YoutubeDL.getInstance().execute(primaryRequest, null, null)
            PlaylistParser.parseInspectJson(response.out, url)
        } catch (firstError: Exception) {
            if (isYouTube) throw firstError
            DownloadLog.log("FETCH retry with browser UA url=$url prev=${firstError.message?.take(120)}")
            val fallbackRequest = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--no-update")
                addOption("--socket-timeout", "30")
                CookiesStore.activeFile(this@MainActivity)?.let { cookieFile ->
                    addOption("--cookies", cookieFile.absolutePath)
                }
                addOption(
                    "--user-agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
            }
            val response = YoutubeDL.getInstance().execute(fallbackRequest, null, null)
            PlaylistParser.parseInspectJson(response.out, url)
        }
    }

    private fun friendlyInspectError(url: String, error: Exception): String =
        InspectErrorMapper.map(url, error.message)

    /** Marks videos that are already in the folder's download archive with a status chip. */
    private fun previewArchivedItems(result: InspectResult) {
        val targetDir = targetDirFor(result)
        val archived = ArchiveStore.readIds(ArchiveStore.archiveDir(this), targetDir)
        val existingMp4Names = targetDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("mp4", true) }
            ?.map { it.name }
            .orEmpty()
        val states = HashMap<Int, ItemState>()
        for (item in result.items) {
            val id = YouTubeUrl.videoId(item.url)
            val archivedById = id != null && id in archived
            val hasMatchingFile = id != null && existingMp4Names.any { name -> name.contains(id) }
            // If file was deleted but archive still has ID, don't block re-download.
            val shouldSkip = archivedById && hasMatchingFile
            if (shouldSkip) {
                states[item.index] = ItemState(ItemStatus.SKIPPED, 0, getString(R.string.queue_status_done), item.title)
            } else if (archivedById && !hasMatchingFile && id != null) {
                // Heal stale archive marker so UI/download state stays accurate.
                ArchiveStore.removeId(ArchiveStore.archiveDir(this), targetDir, id)
            }
        }
        DownloadStateHolder.updateItems(states)
        // Apply directly too: StateFlow does not emit when the new map equals the old one
        // (for example re-fetching the same playlist), but the freshly rebuilt list has
        // no chips yet.
        recyclerView.post { adapter.submitStates(states) }
    }

    private fun checkPermissionAndDownload() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val perm = Manifest.permission.WRITE_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
                storagePermissionLauncher.launch(perm)
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifPerm = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, notifPerm) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(notifPerm)
                return
            }
        }
        startDownload()
    }

    private fun isOnWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun startDownload() {
        if (AppSettings.wifiOnly(this) && !isOnWifi()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.wifi_only_title)
                .setMessage(R.string.wifi_only_message)
                .setPositiveButton(R.string.download_anyway) { _, _ -> startDownloadConfirmed() }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        startDownloadConfirmed()
    }

    private fun startDownloadConfirmed() {
        val result = currentResult ?: return
        val selected = adapter.selectedItems()
        if (selected.isEmpty()) return

        val targetDir = targetDirFor(result).apply { mkdirs() }
        val sourceUrl = pendingSavedSourceUrl ?: if (result.isPlaylist) {
            SavedLinkStore.findByUrl(this, urlInput.text?.toString().orEmpty())?.takeIf { it.isPlaylist }?.url
        } else null
        val taskItems = ArrayList(selected.map { DownloadTaskItem(it.index, it.title, it.url, it.thumbnailUrl, savedSourceUrl = sourceUrl, isPlaylist = result.isPlaylist) })
        DownloadService.start(this, taskItems, targetDir, result.isPlaylist, selectedQuality, savedSourceUrl = sourceUrl)
        pendingSavedSourceUrl = null
        val msg = if (DownloadStateHolder.state.value.isRunning) getString(R.string.download_added_to_queue, taskItems.size) else "Starting $selectedQuality download..."
        progressBar.progress = DownloadStateHolder.state.value.progress
        statusText.text = msg
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun retryItem(item: VideoItem) {
        val result = currentResult ?: return
        val targetDir = targetDirFor(result).apply { mkdirs() }
        DownloadService.start(
            this,
            arrayListOf(DownloadTaskItem(item.index, item.title, item.url, item.thumbnailUrl, isPlaylist = result.isPlaylist)),
            targetDir,
            result.isPlaylist,
            selectedQuality
        )
        progressBar.progress = DownloadStateHolder.state.value.progress
        val msg = if (DownloadStateHolder.state.value.isRunning) getString(R.string.download_added_to_queue, 1) else "Retrying ${item.title}..."
        statusText.text = msg
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun startEncryptedBackupExport() {
        val pw = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.backup_password_hint)
        }
        val pw2 = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.backup_password_confirm_hint)
        }
        val show = android.widget.CheckBox(this).apply { text = getString(R.string.backup_password_show) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(pw)
            addView(pw2)
            addView(show)
        }
        show.setOnCheckedChangeListener { _, checked ->
            val type = if (checked) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            pw.inputType = type; pw2.inputType = type
            pw.setSelection(pw.text?.length ?: 0); pw2.setSelection(pw2.text?.length ?: 0)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_backup_export)
            .setView(container)
            .setPositiveButton(R.string.settings_backup_export) { _, _ ->
                val a = pw.text?.toString().orEmpty()
                val b = pw2.text?.toString().orEmpty()
                when {
                    a.length < 6 -> Toast.makeText(this, R.string.backup_password_short, Toast.LENGTH_LONG).show()
                    a != b -> Toast.makeText(this, R.string.backup_password_mismatch, Toast.LENGTH_LONG).show()
                    else -> {
                        pendingBackupExportPassword = a.toCharArray()
                        exportBackupLauncher.launch(PrivacyBackupManager.suggestedFileName())
                    }
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> }
            .show()
    }

    private fun startEncryptedBackupImport() {
        importBackupLauncher.launch(arrayOf("*/*"))
    }

    private fun promptImportBackupPassword(uri: android.net.Uri) {
        val pw = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.backup_password_hint)
        }
        val show = android.widget.CheckBox(this).apply { text = getString(R.string.backup_password_show) }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(pw); addView(show)
        }
        show.setOnCheckedChangeListener { _, checked ->
            pw.inputType = if (checked) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            pw.setSelection(pw.text?.length ?: 0)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.backup_import_title)
            .setView(container)
            .setPositiveButton(R.string.settings_backup_import) { _, _ ->
                val pass = pw.text?.toString().orEmpty()
                if (pass.isEmpty()) {
                    Toast.makeText(this, R.string.backup_password_required, Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val password = pass.toCharArray()
                uiScope.launch {
                    val inspect = withContext(Dispatchers.IO) { PrivacyBackupManager.inspectUri(this@MainActivity, uri, password.copyOf()) }
                    if (inspect.isFailure) {
                        password.fill('\u0000')
                        showBackupImportError(inspect.exceptionOrNull())
                        return@launch
                    }
                    val info = inspect.getOrNull() ?: run { password.fill('\u0000'); return@launch }
                    val whenText = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(info.createdAtMs))
                    val summary = getString(R.string.backup_inspect_summary, info.version, whenText, info.savedLinksCount, info.historyCount)
                    val options = arrayOf(getString(R.string.backup_import_merge), getString(R.string.backup_import_replace))
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(R.string.backup_import_title)
                        .setMessage(summary + "\n\n" + getString(R.string.backup_import_choose_mode))
                        .setItems(options) { _, which ->
                            val replace = which == 1
                            if (replace) {
                                AlertDialog.Builder(this@MainActivity)
                                    .setTitle(R.string.backup_import_title)
                                    .setMessage(R.string.backup_import_replace_confirm)
                                    .setPositiveButton(R.string.backup_import_replace) { _, _ -> runBackupImport(uri, password, true) }
                                    .setNegativeButton(R.string.cancel) { _, _ -> password.fill('\u0000') }
                                    .show()
                            } else {
                                runBackupImport(uri, password, false)
                            }
                        }
                        .setNegativeButton(R.string.cancel) { _, _ -> password.fill('\u0000') }
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun runBackupImport(uri: android.net.Uri, password: CharArray, replaceExisting: Boolean) {
        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                PrivacyBackupManager.importFromUri(this@MainActivity, uri, password, replaceExisting)
            }
            password.fill('\u0000')
            when (result) {
                is PrivacyBackupManager.ImportResult.Success -> {
                    val whenText = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(result.createdAtMs))
                    loadSavedLinks()
                    refreshFolderSettingsUi()
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.backup_import_success, result.version, whenText, result.restoredSavedLinks, result.restoredHistory),
                        Toast.LENGTH_LONG
                    ).show()
                }
                is PrivacyBackupManager.ImportResult.Failure -> showBackupImportErrorCode(result.error)
            }
        }
    }

    private fun showBackupImportError(e: Throwable?) {
        val msg = when ((e as? RuntimeException)?.message) {
            "WRONG_PASSWORD_OR_TAMPERED" -> R.string.backup_error_wrong_password
            "UNSUPPORTED_VERSION" -> R.string.backup_error_unsupported_version
            "CORRUPTED" -> R.string.backup_error_corrupted
            "INVALID_FORMAT" -> R.string.backup_error_invalid_format
            else -> R.string.backup_error_invalid_format
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun showBackupImportErrorCode(error: PrivacyBackupManager.Error) {
        val msg = when (error) {
            PrivacyBackupManager.Error.WRONG_PASSWORD_OR_TAMPERED -> R.string.backup_error_wrong_password
            PrivacyBackupManager.Error.INVALID_FORMAT -> R.string.backup_error_invalid_format
            PrivacyBackupManager.Error.UNSUPPORTED_VERSION -> R.string.backup_error_unsupported_version
            PrivacyBackupManager.Error.CORRUPTED -> R.string.backup_error_corrupted
            PrivacyBackupManager.Error.STORAGE -> R.string.backup_error_storage
            PrivacyBackupManager.Error.PASSWORD_TOO_SHORT -> R.string.backup_password_short
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun showLegacyBackupManager() {
        uiScope.launch {
            val migration = withContext(Dispatchers.IO) { SavedLinkStore.detectLegacyMigration(this@MainActivity) }
            if (migration.discoveredFiles.isEmpty()) {
                Toast.makeText(this@MainActivity, R.string.legacy_backup_none, Toast.LENGTH_LONG).show()
                return@launch
            }
            val message = buildString {
                append(getString(R.string.legacy_backup_found, migration.discoveredFiles.size))
                if (migration.corruptedFiles.isNotEmpty()) {
                    append("\n\n")
                    append(getString(R.string.legacy_backup_corrupt))
                }
                append("\n\n")
                append(migration.discoveredFiles.joinToString("\n") { "• ${it.name}" })
            }
            AlertDialog.Builder(this@MainActivity)
                .setTitle(R.string.legacy_backup_title)
                .setMessage(message)
                .setPositiveButton(R.string.legacy_backup_import) { _, _ -> importLegacyBackups(migration) }
                .setNeutralButton(R.string.legacy_backup_delete) { _, _ ->
                    confirmDeleteLegacyBackups(migration.discoveredFiles.size, allowDelete = migration.alreadyImported)
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }
    }

    private fun importLegacyBackups(migration: LegacySavedLinksMigration) {
        if (migration.recoveredEntries.isEmpty()) {
            Toast.makeText(this, R.string.legacy_backup_import_none, Toast.LENGTH_LONG).show()
            return
        }
        val options = arrayOf(getString(R.string.backup_import_merge), getString(R.string.backup_import_replace))
        AlertDialog.Builder(this)
            .setTitle(R.string.legacy_backup_title)
            .setItems(options) { _, which ->
                val replace = which == 1
                val doImport = {
                    uiScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { SavedLinkStore.importLegacyData(this@MainActivity, replaceExisting = replace, migration = migration) }
                        }
                        result.onSuccess { merged ->
                            loadSavedLinks()
                            Toast.makeText(this@MainActivity, getString(R.string.legacy_backup_imported, merged.size), Toast.LENGTH_LONG).show()
                            // Offer deletion only after successful migration and explicit confirmation.
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle(R.string.legacy_backup_title)
                                .setMessage(getString(R.string.legacy_backup_delete_confirm, migration.discoveredFiles.size))
                                .setPositiveButton(R.string.legacy_backup_delete) { _, _ ->
                                    uiScope.launch {
                                        val deleted = withContext(Dispatchers.IO) { SavedLinkStore.deleteLegacyBackupFiles(this@MainActivity) }
                                        Toast.makeText(this@MainActivity, getString(R.string.legacy_backup_deleted, deleted), Toast.LENGTH_LONG).show()
                                    }
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                        }.onFailure {
                            Toast.makeText(this@MainActivity, R.string.backup_error_corrupted, Toast.LENGTH_LONG).show()
                        }
                    }
                }
                if (replace) {
                    AlertDialog.Builder(this)
                        .setTitle(R.string.backup_import_replace_confirm)
                        .setMessage(R.string.backup_import_replace_confirm)
                        .setPositiveButton(R.string.backup_import_replace) { _, _ -> doImport() }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                } else {
                    doImport()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteLegacyBackups(count: Int, allowDelete: Boolean) {
        if (!allowDelete) {
            Toast.makeText(this, R.string.legacy_backup_found, Toast.LENGTH_LONG).show()
            // Do not delete before successful migration/import.
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.legacy_backup_title)
            .setMessage(getString(R.string.legacy_backup_delete_confirm, count))
            .setPositiveButton(R.string.legacy_backup_delete) { _, _ ->
                uiScope.launch {
                    val deleted = withContext(Dispatchers.IO) { SavedLinkStore.deleteLegacyBackupFiles(this@MainActivity) }
                    val msg = if (deleted > 0) getString(R.string.legacy_backup_deleted, deleted) else getString(R.string.legacy_backup_delete_none)
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_history_title)
            .setMessage(
                getString(R.string.clear_history_message)
            )
            .setPositiveButton(R.string.clear) { _, _ ->
                val removed = ArchiveStore.clearAll(ArchiveStore.archiveDir(this@MainActivity))
                DownloadStateHolder.updateItems(emptyMap())
                currentResult?.let { previewArchivedItems(it) }
                Toast.makeText(this, getString(R.string.history_cleared, removed), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exportDownloadLog() {
        try {
            val file = DownloadLog.export(this)
            if (file == null) {
                Toast.makeText(this, getString(R.string.log_write_error), Toast.LENGTH_LONG).show()
                return
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.fileprovider",
                file
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "FlowSave download log")
                putExtra(Intent.EXTRA_TEXT, "FlowSave diagnostic log (sanitized).")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, getString(R.string.save_share_log)))
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.export_log_error, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    private fun showDownloadLog() {
        val padding = (16 * resources.displayMetrics.density).toInt()
        val logView = TextView(this).apply {
            text = DownloadLog.snapshot(maxLines = 500)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(padding, padding, padding, padding)
        }
        val scroll = ScrollView(this).apply { addView(logView) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.download_log_title))
            .setView(scroll)
            .setPositiveButton(R.string.save_share_log) { _, _ -> exportDownloadLog() }
            .setNeutralButton(R.string.clear) { _, _ ->
                DownloadLog.clear()
                Toast.makeText(this, getString(R.string.download_log_cleared), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun updateYtDlp() {
        setBusy(true, "Updating yt-dlp engine...")
        uiScope.launch(Dispatchers.IO) {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(this@MainActivity)
                DownloadLog.log("UPDATE yt-dlp status=$status")
                val updatedVer = runCatching { YoutubeDL.getInstance().version(this@MainActivity) }.getOrNull()
                if (!updatedVer.isNullOrBlank()) {
                    AppSettings.setCachedEngineVersion(this@MainActivity, updatedVer)
                }
                DownloadLog.log("UPDATE yt-dlp version=$updatedVer")
                withContext(Dispatchers.Main) {
                    if (!updatedVer.isNullOrBlank()) applyEngineVersionUi(updatedVer)
                    setBusy(false, getString(R.string.ytdlp_update_status, status.toString()))
                }
            } catch (e: Exception) {
                DownloadLog.logError("UPDATE failed", e.message ?: "update failed", e)
                val causeText = generateSequence<Throwable>(e) { it.cause }
                    .mapNotNull { it.message }
                    .joinToString(" ")
                    .lowercase()
                val shouldTryMirror = "api.github.com" in causeText ||
                    "releases/latest" in causeText ||
                    "filenotfound" in causeText ||
                    "403" in causeText ||
                    "429" in causeText
                if (shouldTryMirror) {
                    DownloadLog.log("UPDATE trying direct non-API mirror...")
                    val mirrorResult = YtDlpMirrorUpdater.downloadAndInstall(this@MainActivity)
                    if (mirrorResult.success) {
                        val ver = runCatching { YoutubeDL.getInstance().version(this@MainActivity) }.getOrNull()
                        if (!ver.isNullOrBlank()) {
                            AppSettings.setCachedEngineVersion(this@MainActivity, ver)
                        }
                        DownloadLog.log("UPDATE mirror ok version=$ver bytes=${mirrorResult.bytes}")
                        withContext(Dispatchers.Main) {
                            if (!ver.isNullOrBlank()) applyEngineVersionUi(ver)
                            setBusy(false, getString(R.string.ytdlp_update_mirror_ok))
                        }
                        return@launch
                    } else {
                        DownloadLog.log("UPDATE mirror failed: ${mirrorResult.message}")
                    }
                }
                val msg = if (shouldTryMirror) {
                    "Update failed (GitHub API rate limit & mirror failed). Try again later or switch to 4G."
                } else {
                    "Update failed: ${e.message}"
                }
                withContext(Dispatchers.Main) {
                    setBusy(false, msg)
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, message: String) {
        isFetchingPreview = busy
        fetchButton.isEnabled = !busy
        updateButton.isEnabled = !busy
        downloadButton.isEnabled = !busy && adapter.selectedItems().isNotEmpty()
        scheduleButton.isEnabled = !busy && adapter.selectedItems().isNotEmpty()
        progressBar.visibility = if (busy || DownloadStateHolder.state.value.isRunning) View.VISIBLE else View.GONE
        statusText.text = message
    }

    private fun refreshFolderSettingsUi() {
        val mode = AppSettings.folderMode(this)
        styleSegmentButton(folderFlatBtn, mode == AppSettings.FOLDER_MODE_FLAT)
        styleSegmentButton(folderPlatformBtn, mode == AppSettings.FOLDER_MODE_PLATFORM)
        styleSegmentButton(folderCustomBtn, mode == AppSettings.FOLDER_MODE_CUSTOM)
        chooseFolderButton.visibility = if (mode == AppSettings.FOLDER_MODE_CUSTOM) View.VISIBLE else View.GONE

        val base = getBaseDownloadDir().absolutePath
        folderPathText.text = when (mode) {
            AppSettings.FOLDER_MODE_PLATFORM -> "$base/{YouTube|Facebook|TikTok|Instagram|X}"
            AppSettings.FOLDER_MODE_CUSTOM -> {
                val custom = AppSettings.customFolderPath(this)
                if (custom.isNotBlank()) custom else getString(R.string.settings_folder_desc)
            }
            else -> base
        }
    }

    private fun showScheduleDialog() {
        val result = currentResult ?: return
        val selected = adapter.selectedItems()
        if (selected.isEmpty()) return

        val options = arrayOf(
            getString(R.string.schedule_in_30m),
            getString(R.string.schedule_in_1h),
            getString(R.string.schedule_in_3h),
            getString(R.string.schedule_in_6h),
            getString(R.string.schedule_on_wifi)
        )
        val delays = longArrayOf(30L, 60L, 180L, 360L, 0L)

        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (8 * density).toInt(), pad, 0)
        }
        val wifiCheck = android.widget.CheckBox(this).apply {
            text = getString(R.string.schedule_wifi_only)
            isChecked = AppSettings.wifiOnly(this@MainActivity)
        }
        val chargingCheck = android.widget.CheckBox(this).apply {
            text = getString(R.string.schedule_charging)
            isChecked = false
        }
        container.addView(wifiCheck)
        container.addView(chargingCheck)

        var chosenIdx = 0
        uiScope.launch {
            val pendingCount = withContext(Dispatchers.IO) {
                ScheduledDownloadWorker.pendingCount(this@MainActivity)
            }
            if (isFinishing || isDestroyed) return@launch
            val builder = AlertDialog.Builder(this@MainActivity)
                .setTitle(R.string.schedule_title)
                .setSingleChoiceItems(options, 0) { _, which -> chosenIdx = which }
                .setView(container)
                .setPositiveButton(R.string.schedule_action) { _, _ ->
                    val targetDir = targetDirFor(result).apply { mkdirs() }
                    val sourceUrl = pendingSavedSourceUrl
                    val taskItems = selected.map { DownloadTaskItem(it.index, it.title, it.url, it.thumbnailUrl, savedSourceUrl = sourceUrl, isPlaylist = result.isPlaylist) }
                    pendingSavedSourceUrl = null
                    val forceWifi = chosenIdx == 4 || wifiCheck.isChecked
                    ScheduledDownloadWorker.enqueue(
                        context = this@MainActivity,
                        items = taskItems,
                        targetDir = targetDir,
                        isPlaylist = result.isPlaylist,
                        quality = selectedQuality,
                        delayMinutes = delays[chosenIdx],
                        wifiOnly = forceWifi,
                        requiresCharging = chargingCheck.isChecked,
                        label = result.title
                    )
                    Toast.makeText(this@MainActivity, getString(R.string.schedule_saved, taskItems.size), Toast.LENGTH_LONG).show()
                }
                .setNegativeButton(R.string.cancel, null)
            if (pendingCount > 0) {
                builder.setNeutralButton(getString(R.string.schedule_cancel_all, pendingCount)) { _, _ ->
                    ScheduledDownloadWorker.cancelAll(this@MainActivity)
                    Toast.makeText(this@MainActivity, getString(R.string.schedule_cancelled), Toast.LENGTH_SHORT).show()
                }
            }
            builder.show()
        }
    }

    private fun showHistoryDialog() {
        val entries = DownloadHistoryStore.load(this)
        if (entries.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.queue_history_title)
                .setMessage(R.string.queue_history_empty)
                .setPositiveButton(R.string.close, null)
                .show()
            return
        }
        val labels = entries.map { entry ->
            val plat = if (entry.platform.isNotBlank()) "${entry.platform} 쨌 " else ""
            val title = entry.title.ifBlank { entry.url }
            "$plat$title (${entry.quality})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(R.string.queue_history_title)
            .setItems(labels) { _, which ->
                val entry = entries[which]
                AlertDialog.Builder(this)
                    .setTitle(entry.title.ifBlank { entry.platform.ifBlank { "Video" } })
                    .setMessage(entry.url)
                    .setPositiveButton(R.string.queue_history_open_lib) { _, _ ->
                        val dir = File(entry.targetPath).takeIf { it.isDirectory } ?: getBaseDownloadDir()
                        currentLibraryDir = dir
                        bottomNav.selectedItemId = R.id.nav_library
                        loadLibraryDir(dir)
                    }
                    .setNeutralButton(R.string.queue_history_redownload) { _, _ ->
                        val dir = File(entry.targetPath).takeIf { it.exists() || it.mkdirs() } ?: getBaseDownloadDir()
                        val item = DownloadTaskItem(1, entry.title.ifBlank { "Video" }, entry.url, entry.thumbnailUrl)
                        DownloadService.start(this, arrayListOf(item), dir, false, entry.quality)
                        Toast.makeText(this, "Queued: ${item.title}", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(R.string.close, null)
                    .show()
            }
            .setNeutralButton(R.string.queue_history_clear) { _, _ ->
                DownloadHistoryStore.clear(this)
                Toast.makeText(this, R.string.queue_history_empty, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun refreshCookiesUi() {
        val count = CookiesStore.activeCount(this)
        if (count > 0) {
            cookiesStatusText.text = getString(R.string.settings_cookies_active, count)
            clearCookiesButton.visibility = View.VISIBLE
        } else {
            cookiesStatusText.text = getString(R.string.settings_cookies_none)
            clearCookiesButton.visibility = View.GONE
        }
    }

    private fun toggleLanShare() {
        val current = lanShareServer
        if (current != null && current.isRunning) {
            current.stop()
            lanShareServer = null
            lanShareUrl = null
            refreshLanShareUi()
            return
        }
        val ip = LanShareServer.findLocalIpAddress()
        if (ip == null) {
            Toast.makeText(this, getString(R.string.settings_lan_no_wifi), Toast.LENGTH_LONG).show()
            return
        }
        val server = LanShareServer(getBaseDownloadDir(), LanShareServer.DEFAULT_PORT)
        if (server.start()) {
            lanShareServer = server
            lanShareUrl = server.buildShareUrl(ip)
            if (lanShareUrl == null) {
                server.stop()
                lanShareServer = null
                Toast.makeText(this, getString(R.string.settings_lan_error), Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, getString(R.string.settings_lan_error), Toast.LENGTH_SHORT).show()
        }
        refreshLanShareUi()
    }

    private fun refreshLanShareUi() {
        val server = lanShareServer
        val running = server?.isRunning == true && !lanShareUrl.isNullOrBlank()
        if (running) {
            val expiresAt = server?.sessionExpiresAt() ?: 0L
            val expiryText = if (expiresAt > 0L) {
                android.text.format.DateFormat.format("HH:mm", java.util.Date(expiresAt)).toString()
            } else {
                "--:--"
            }
            val ip = LanShareServer.findLocalIpAddress() ?: "device"
            lanShareStatusText.text = getString(R.string.settings_lan_running, "http://$ip:${server?.port ?: LanShareServer.DEFAULT_PORT}/")
            lanShareAuthText.text = getString(R.string.settings_lan_auth_status, expiryText)
            lanShareAuthText.visibility = View.VISIBLE
            lanShareWarningText.visibility = View.VISIBLE
            lanShareToggleButton.text = getString(R.string.settings_lan_stop)
            lanShareCopyButton.visibility = View.VISIBLE
        } else {
            lanShareStatusText.text = getString(R.string.settings_lan_desc)
            lanShareAuthText.text = getString(R.string.settings_lan_auth_off)
            lanShareAuthText.visibility = View.VISIBLE
            lanShareWarningText.visibility = View.GONE
            lanShareToggleButton.text = getString(R.string.settings_lan_start)
            lanShareCopyButton.visibility = View.GONE
        }
    }

    override fun onDestroy() {
        lanShareServer?.stop()
        lanShareServer = null
        uiScope.cancel()
        super.onDestroy()
    }
}


