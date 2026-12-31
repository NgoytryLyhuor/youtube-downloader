package com.ytdl.app

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Rational
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_TITLE = "extra_title"
        private const val SEEK_MS = 10_000L
        private const val PREFS_NAME = "ytdl_playback_positions"
        private const val BG_AUDIO_CHANNEL_ID = "flowsave_bg_audio"
        private const val BG_AUDIO_NOTIF_ID = 2002
    }

    private data class TrackOption(
        val group: Tracks.Group,
        val index: Int,
        val label: String,
        val selected: Boolean = false
    )

    private lateinit var playerView: PlayerView
    private lateinit var playerTopBar: LinearLayout
    private lateinit var playerCenterControls: LinearLayout
    private lateinit var btnCenterRewind: ImageButton
    private lateinit var btnCenterPlayPause: ImageButton
    private lateinit var btnCenterForward: ImageButton
    private lateinit var playerBottomDock: LinearLayout
    private lateinit var playerTopScrim: View
    private lateinit var playerBottomScrim: View
    private lateinit var playerPlaylistRow: LinearLayout
    private lateinit var playerTitle: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnFullscreen: ImageButton
    private lateinit var btnMore: ImageButton
    private lateinit var btnQueue: Button
    private lateinit var btnSleep: Button
    private lateinit var btnBgAudio: Button
    private lateinit var btnPrevVideo: ImageButton
    private lateinit var btnNextVideo: ImageButton
    private lateinit var btnSpeed: Button
    private lateinit var btnSubtitles: Button
    private lateinit var btnAudio: Button
    private lateinit var btnBookmarks: Button
    private lateinit var btnPip: ImageButton
    private lateinit var speed2xBadge: TextView
    private lateinit var seekBadge: TextView

    private lateinit var audioManager: AudioManager
    private var maxVolume = 15
    private var currentFilePath: String = ""
    private var siblingMp4Files: List<File> = emptyList()
    private var prevVideoFile: File? = null
    private var nextVideoFile: File? = null
    private var isFullscreen = false
    private var sleepDeadlineMs: Long = 0L
    private var sleepAtEndOfVideo: Boolean = false
    private var bgAudioEnabled: Boolean = false

    private var player: ExoPlayer? = null
    private var isHolding2x = false
    private var normalSpeed = 1.0f
    private var trackGroups: List<Tracks.Group> = emptyList()
    private var selectedAudioOverride: TrackSelectionOverride? = null
    private var selectedTextOverride: TrackSelectionOverride? = null
    private var swipeMode: Int = 0 // 0=none, 1=brightness, 2=volume
    private var swipeStartY = 0f
    private var startBrightness = 0.5f
    private var startVolume = 0

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideBadgeRunnable = Runnable { seekBadge.visibility = View.GONE }
    private val sleepTickRunnable: Runnable = object : Runnable {
        override fun run() {
            val remainingMs = sleepDeadlineMs - System.currentTimeMillis()
            if (sleepDeadlineMs <= 0L) return
            if (remainingMs <= 0L) {
                cancelSleepTimer()
                cancelBgAudioNotification()
                player?.pause()
                savePosition()
                showOverlayBadge(getString(R.string.player_sleep_paused))
            } else {
                val mins = ((remainingMs + 59_999L) / 60_000L).coerceAtLeast(1L)
                btnSleep.text = "${mins}m"
                uiHandler.postDelayed(this, 30_000L)
            }
        }
    }

    private val externalSubtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        loadExternalSubtitle(uri)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_player)

        val filePath = intent.getStringExtra(EXTRA_FILE_PATH) ?: run {
            finish()
            return
        }
        currentFilePath = filePath
        val title = intent.getStringExtra(EXTRA_TITLE) ?: File(filePath).nameWithoutExtension

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        playerView = findViewById(R.id.playerView)
        playerTopBar = findViewById(R.id.playerTopBar)
        playerCenterControls = findViewById(R.id.playerCenterControls)
        btnCenterRewind = findViewById(R.id.btnCenterRewind)
        btnCenterPlayPause = findViewById(R.id.btnCenterPlayPause)
        btnCenterForward = findViewById(R.id.btnCenterForward)
        playerBottomDock = findViewById(R.id.playerBottomDock)

        btnCenterRewind.setOnClickListener {
            player?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) }
        }
        btnCenterForward.setOnClickListener {
            player?.let {
                val target = if (it.duration > 0) (it.currentPosition + 10_000L).coerceAtMost(it.duration) else it.currentPosition + 10_000L
                it.seekTo(target)
            }
        }
        btnCenterPlayPause.setOnClickListener {
            player?.let {
                if (it.playbackState == Player.STATE_ENDED) {
                    it.seekTo(0L)
                    it.play()
                } else if (it.playWhenReady) {
                    it.pause()
                } else {
                    it.play()
                }
                updateCenterPlayPauseIcon(it)
            }
        }
        playerTopScrim = findViewById(R.id.playerTopScrim)
        playerBottomScrim = findViewById(R.id.playerBottomScrim)
        playerPlaylistRow = findViewById(R.id.playerPlaylistRow)
        playerTitle = findViewById(R.id.playerTitle)
        btnBack = findViewById(R.id.btnBack)
        btnFullscreen = findViewById(R.id.btnFullscreen)
        btnMore = findViewById(R.id.btnMore)
        btnQueue = findViewById(R.id.btnQueue)
        btnSleep = findViewById(R.id.btnSleep)
        btnBgAudio = findViewById(R.id.btnBgAudio)
        btnPrevVideo = findViewById(R.id.btnPrevVideo)
        btnNextVideo = findViewById(R.id.btnNextVideo)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnSubtitles = findViewById(R.id.btnSubtitles)
        btnAudio = findViewById(R.id.btnAudio)
        btnBookmarks = findViewById(R.id.btnBookmarks)
        btnPip = findViewById(R.id.btnPip)
        speed2xBadge = findViewById(R.id.speed2xBadge)
        seekBadge = findViewById(R.id.seekBadge)

        bgAudioEnabled = AppSettings.bgAudioEnabled(this)
        updateBgAudioUi()

        playerTitle.text = title
        btnBack.setOnClickListener { handleBackAction() }
        btnFullscreen.setOnClickListener { toggleFullscreen() }
        btnMore.setOnClickListener { showMoreMenu() }
        btnQueue.setOnClickListener { showQueueDialog() }
        btnSleep.setOnClickListener { showSleepTimerDialog() }
        btnBgAudio.setOnClickListener { toggleBgAudio() }
        btnPrevVideo.setOnClickListener { playPreviousVideoIfAvailable() }
        btnNextVideo.setOnClickListener { playNextVideoIfAvailable() }
        btnSpeed.setOnClickListener { showSpeedMenu() }
        btnSubtitles.setOnClickListener { showSubtitleMenu() }
        btnAudio.setOnClickListener { showAudioMenu() }
        btnBookmarks.setOnClickListener { showBookmarksMenu() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackAction()
            }
        })

        val pipAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val pipEnabled = pipAvailable && AppSettings.pipEnabled(this)
        btnPip.visibility = if (pipEnabled) View.VISIBLE else View.GONE
        btnPip.setOnClickListener { enterPipMode() }

        ViewCompat.setOnApplyWindowInsetsListener(playerTopBar) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val density = resources.displayMetrics.density
            val padH = (8 * density).toInt()
            val padV = (6 * density).toInt()
            view.setPadding(bars.left + padH, bars.top + padV, bars.right + padH, padV)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(playerBottomDock) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val density = resources.displayMetrics.density
            val padH = (8 * density).toInt()
            val padV = (8 * density).toInt()
            view.setPadding(bars.left + padH, padV, bars.right + padH, bars.bottom + padV)
            insets
        }

        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                playerTopBar.visibility = visibility
                playerCenterControls.visibility = visibility
                playerBottomDock.visibility = visibility
                playerTopScrim.visibility = visibility
                playerBottomScrim.visibility = visibility
            }
        )

        playerView.setFullscreenButtonClickListener { enterFullscreen ->
            setFullscreenState(enterFullscreen)
        }

        val gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean {
                    swipeMode = 0
                    swipeStartY = e.y
                    val lp = window.attributes
                    startBrightness = if (lp.screenBrightness >= 0f) lp.screenBrightness else 0.5f
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (playerView.isControllerFullyVisible) {
                        playerView.hideController()
                    } else {
                        playerView.showController()
                    }
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val exo = player ?: return false
                    val isLeft = e.x < playerView.width / 2f
                    val newPos = if (isLeft) {
                        (exo.currentPosition - SEEK_MS).coerceAtLeast(0L)
                    } else {
                        val dur = exo.duration.coerceAtLeast(0L)
                        if (dur > 0) (exo.currentPosition + SEEK_MS).coerceAtMost(dur)
                        else exo.currentPosition + SEEK_MS
                    }
                    exo.seekTo(newPos)
                    showOverlayBadge(if (isLeft) "<< -10s" else "+10s >>")
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (swipeMode != 0 || isHolding2x) return
                    val exo = player ?: return
                    // Capture the saved/normal speed; temporary 2x must never overwrite it.
                    normalSpeed = exo.playbackParameters.speed
                    isHolding2x = true
                    exo.setPlaybackSpeed(2.0f)
                    speed2xBadge.visibility = View.VISIBLE
                }

                override fun onScroll(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    distanceX: Float,
                    distanceY: Float
                ): Boolean {
                    if (isHolding2x || e1 == null) return false
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    if (swipeMode == 0 && abs(dy) > 24 && abs(dy) > abs(dx)) {
                        swipeMode = if (e1.x < playerView.width / 2f) 1 else 2
                    }
                    if (swipeMode == 1) {
                        val delta = (swipeStartY - e2.y) / (playerView.height * 0.6f)
                        val newBright = (startBrightness + delta).coerceIn(0.05f, 1.0f)
                        val lp = window.attributes
                        lp.screenBrightness = newBright
                        window.attributes = lp
                        showOverlayBadge(getString(R.string.player_brightness, (newBright * 100).toInt()))
                        return true
                    } else if (swipeMode == 2) {
                        val delta = (swipeStartY - e2.y) / (playerView.height * 0.6f)
                        val newVol = (startVolume + (delta * maxVolume).toInt()).coerceIn(0, maxVolume)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                        val pct = (newVol * 100) / maxVolume
                        showOverlayBadge(getString(R.string.player_volume, pct))
                        return true
                    }
                    return false
                }
            }
        )

        playerView.setOnTouchListener { _, event ->
            if ((event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL)) {
                if (isHolding2x) {
                    isHolding2x = false
                    player?.setPlaybackSpeed(normalSpeed)
                    speed2xBadge.visibility = View.GONE
                    return@setOnTouchListener true
                }
                swipeMode = 0
            }
            gestureDetector.onTouchEvent(event)
        }

        initPlayer()
        loadMedia(File(filePath))
    }

    private fun initPlayer() {
        val exo = ExoPlayer.Builder(this).build().also { player = it }
        playerView.player = exo
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateCenterPlayPauseIcon(exo)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                updateCenterPlayPauseIcon(exo)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateCenterPlayPauseIcon(exo)
                if (playbackState == Player.STATE_ENDED) {
                    clearSavedPosition(currentFilePath)
                    if (sleepAtEndOfVideo) {
                        cancelSleepTimer()
                        cancelBgAudioNotification()
                        showOverlayBadge(getString(R.string.player_sleep_paused))
                    } else {
                        playNextVideoIfAvailable()
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                trackGroups = tracks.groups.filter { it.length > 0 }
                updateTrackButtons()
            }

            override fun onPlayerError(error: PlaybackException) {
                showOverlayBadge(getString(R.string.player_error_title))
                Toast.makeText(this@PlayerActivity, R.string.player_error_message, Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun loadMedia(
        file: File,
        savedOverrides: Pair<TrackSelectionOverride?, TrackSelectionOverride?>? = null,
        resumePositionMs: Long? = null,
        shouldPlay: Boolean = true
    ) {
        if (!file.exists() || !file.isFile) {
            Toast.makeText(this, getString(R.string.player_file_missing), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        savePosition()
        currentFilePath = file.absolutePath
        playerTitle.text = file.nameWithoutExtension
        normalSpeed = PlayerPreferences.loadSpeed(this, currentFilePath)
        btnSpeed.text = PlayerPreferences.speedLabel(normalSpeed)
        updateBookmarkButton()

        val parent = file.parentFile
        val sortedMp4s = parent?.listFiles { f ->
            f.isFile && !f.name.startsWith(".") && f.extension.equals("mp4", true)
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
        siblingMp4Files = sortedMp4s
        val currentIdx = sortedMp4s.indexOfFirst { it.absolutePath == file.absolutePath }
        prevVideoFile = if (currentIdx > 0) sortedMp4s[currentIdx - 1] else null
        val siblings = sortedMp4s.map { it.name }
        val nextName = PlaylistParser.findNextVideoName(file.name, siblings)
        nextVideoFile = if (nextName != null && parent != null) File(parent, nextName) else null
        btnQueue.visibility = if (sortedMp4s.size > 1) View.VISIBLE else View.GONE
        btnPrevVideo.visibility = if (prevVideoFile != null) View.VISIBLE else View.GONE
        btnNextVideo.visibility = if (nextVideoFile != null) View.VISIBLE else View.GONE
        playerPlaylistRow.visibility = View.VISIBLE

        val exo = player ?: return
        val mediaItem = buildMediaItem(file)
        exo.setMediaItem(mediaItem)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        selectedAudioOverride = null
        selectedTextOverride = null
        if (savedOverrides != null) {
            val params = exo.trackSelectionParameters.buildUpon()
            savedOverrides.first?.let { params.setOverrideForType(it) }
            savedOverrides.second?.let { params.setOverrideForType(it) }
            exo.trackSelectionParameters = params.build()
            selectedAudioOverride = savedOverrides.first
            selectedTextOverride = savedOverrides.second
        }
        exo.setPlaybackSpeed(normalSpeed)
        exo.prepare()
        val resumePos = resumePositionMs ?: getSavedPosition(currentFilePath).takeIf { it > 3_000L }
        if (resumePos != null && resumePos > 0L) {
            exo.seekTo(resumePos)
            if (resumePositionMs == null) showOverlayBadge(getString(R.string.player_resumed))
        }
        exo.playWhenReady = shouldPlay
        if (bgAudioEnabled && !hasWindowFocus()) {
            showBgAudioNotification()
        }
    }

    private fun buildMediaItem(file: File): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.fromFile(file))
        val externalPath = PlayerPreferences.loadExternalSubtitlePath(this, currentFilePath)
        val subtitleFile = externalPath?.let { File(it) }?.takeIf {
            it.isFile && it.length() <= PlayerPreferences.MAX_EXTERNAL_SUBTITLE_BYTES &&
                PlayerPreferences.isSupportedSubtitleFileName(it.name)
        }
        if (subtitleFile != null) {
            val config = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subtitleFile))
                .setMimeType(PlayerPreferences.subtitleMimeType(subtitleFile.name))
                .setLabel(getString(R.string.player_subtitles_external_loaded))
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(config))
        }
        return builder.build()
    }

    private fun captureTrackOverrides(): Pair<TrackSelectionOverride?, TrackSelectionOverride?> =
        selectedAudioOverride to selectedTextOverride

    private fun reloadCurrentMedia() {
        val file = File(currentFilePath)
        if (!file.isFile) return
        val exo = player
        val wasPlaying = exo?.isPlaying == true || exo?.playWhenReady == true
        val pos = exo?.currentPosition?.takeIf { it > 0L }
        loadMedia(
            file,
            savedOverrides = captureTrackOverrides(),
            resumePositionMs = pos,
            shouldPlay = wasPlaying
        )
    }

    private fun playPreviousVideoIfAvailable() {
        val prev = prevVideoFile ?: return
        if (prev.exists()) {
            loadMedia(prev)
        }
    }

    private fun playNextVideoIfAvailable() {
        val next = nextVideoFile ?: return
        if (next.exists()) {
            loadMedia(next)
        }
    }

    private fun showSpeedMenu() {
        val labels = PlayerPreferences.SPEEDS.map { PlayerPreferences.speedLabel(it) }.toTypedArray()
        val idx = PlayerPreferences.SPEEDS.indexOfFirst { abs(it - normalSpeed) < 0.01f }
        val checked = if (idx >= 0) idx else 2
        AlertDialog.Builder(this)
            .setTitle(R.string.player_speed_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                normalSpeed = PlayerPreferences.SPEEDS[which]
                player?.setPlaybackSpeed(normalSpeed)
                PlayerPreferences.saveSpeed(this, currentFilePath, normalSpeed)
                btnSpeed.text = labels[which]
                showOverlayBadge(labels[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun collectTracks(type: Int): List<TrackOption> {
        val result = ArrayList<TrackOption>()
        for (group in trackGroups) {
            if (group.type != type) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                result += TrackOption(
                    group = group,
                    index = i,
                    label = PlayerPreferences.formatTrackLabel(format.label, format.language, i),
                    selected = group.isTrackSelected(i)
                )
            }
        }
        // Disambiguate identical labels (e.g. two "English" tracks in the same MP4).
        val duplicates = result.groupingBy { it.label }.eachCount()
        return result.mapIndexed { idx, opt ->
            if ((duplicates[opt.label] ?: 0) > 1) opt.copy(label = "${opt.label} (${idx + 1})") else opt
        }
    }

    private fun updateTrackButtons() {
        val textTracks = collectTracks(C.TRACK_TYPE_TEXT)
        val audioTracks = collectTracks(C.TRACK_TYPE_AUDIO)
        val selectedText = textTracks.firstOrNull { it.selected }
        val selectedAudio = audioTracks.firstOrNull { it.selected }

        btnSubtitles.visibility = if (textTracks.isEmpty()) View.GONE else View.VISIBLE
        btnSubtitles.text = selectedText?.label ?: getString(R.string.player_subtitles_off)
        btnSubtitles.setBackgroundResource(
            if (selectedText == null) R.drawable.bg_player_chip else R.drawable.bg_player_chip_active
        )

        btnAudio.visibility = if (audioTracks.size <= 1) View.GONE else View.VISIBLE
        btnAudio.text = if (selectedAudio == null) {
            getString(R.string.player_audio_auto)
        } else {
            selectedAudio.label
        }
        btnAudio.setBackgroundResource(
            if (selectedAudio == null) R.drawable.bg_player_chip else R.drawable.bg_player_chip_active
        )
    }

    private fun setSubtitlesDisabled() {
        selectedTextOverride = null
        val exo = player ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    private fun setTextTrackOverride(option: TrackOption?) {
        selectedTextOverride = option?.let { TrackSelectionOverride(it.group.mediaTrackGroup, listOf(it.index)) }
        val exo = player ?: return
        val params = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        selectedTextOverride?.let { params.setOverrideForType(it) }
        exo.trackSelectionParameters = params.build()
    }

    private fun setAudioTrackOverride(option: TrackOption?) {
        selectedAudioOverride = option?.let { TrackSelectionOverride(it.group.mediaTrackGroup, listOf(it.index)) }
        val exo = player ?: return
        val params = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        selectedAudioOverride?.let { params.setOverrideForType(it) }
        exo.trackSelectionParameters = params.build()
    }

    private fun showSubtitleMenu() {
        val textTracks = collectTracks(C.TRACK_TYPE_TEXT)
        val options = ArrayList<String>()
        options += getString(R.string.player_subtitles_off)
        options += getString(R.string.player_subtitles_auto)
        options += textTracks.map { it.label }
        val externalPath = PlayerPreferences.loadExternalSubtitlePath(this, currentFilePath)
        val hasExternal = externalPath != null
        options += getString(R.string.player_subtitles_load_external)
        if (hasExternal) options += getString(R.string.player_subtitles_remove_external)

        AlertDialog.Builder(this)
            .setTitle(R.string.player_subtitles_title)
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> setSubtitlesDisabled()
                    1 -> setTextTrackOverride(null)
                    in 2 until (2 + textTracks.size) -> setTextTrackOverride(textTracks[which - 2])
                    else -> {
                        if (hasExternal && which == options.size - 1) removeExternalSubtitles()
                        else externalSubtitleLauncher.launch(arrayOf("*/*"))
                    }
                }
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun showAudioMenu() {
        val audioTracks = collectTracks(C.TRACK_TYPE_AUDIO)
        if (audioTracks.size <= 1) return
        val options = arrayOf(getString(R.string.player_audio_auto)) + audioTracks.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.player_audio_tracks)
            .setItems(options) { _, which ->
                setAudioTrackOverride(if (which == 0) null else audioTracks[which - 1])
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun loadExternalSubtitle(uri: Uri) {
        val displayName = queryDisplayName(uri) ?: uri.lastPathSegment
        if (displayName == null || !PlayerPreferences.isSupportedSubtitleFileName(displayName)) {
            Toast.makeText(this, R.string.player_subtitles_invalid, Toast.LENGTH_LONG).show()
            return
        }
        val targetPath = currentFilePath
        Thread {
            val ok = runCatching {
                if (isDestroyed || isFinishing) error("Activity is closing")
                val input = contentResolver.openInputStream(uri) ?: error("Unable to read subtitle")
                val bytes = input.use { stream ->
                    val buffer = ByteArray(8 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > PlayerPreferences.MAX_EXTERNAL_SUBTITLE_BYTES) error("Subtitle too large")
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
                if (bytes.isEmpty()) error("Empty subtitle")
                val dir = File(filesDir, "player-subtitles").apply { mkdirs() }
                // Remove any previous external subtitle copies for this video.
                val key = PlayerPreferences.subtitleCacheKey(targetPath)
                dir.listFiles { f -> f.name.startsWith("$key.") }?.forEach { f ->
                    runCatching { f.delete() }
                }
                val ext = displayName.substringAfterLast('.').lowercase()
                val dest = File(dir, "$key.$ext")
                FileOutputStream(dest).use { it.write(bytes) }
                PlayerPreferences.saveExternalSubtitlePath(this, targetPath, dest.absolutePath)
                true
            }.getOrDefault(false)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                Toast.makeText(
                    this,
                    if (ok) R.string.player_subtitles_external_loaded else R.string.player_subtitles_error,
                    Toast.LENGTH_LONG
                ).show()
                if (ok && currentFilePath == targetPath) reloadCurrentMedia()
            }
        }.start()
    }

    private fun removeExternalSubtitles() {
        PlayerPreferences.loadExternalSubtitlePath(this, currentFilePath)?.let { path ->
            runCatching { File(path).delete() }
        }
        PlayerPreferences.saveExternalSubtitlePath(this, currentFilePath, null)
        Toast.makeText(this, R.string.player_subtitles_external_removed, Toast.LENGTH_LONG).show()
        reloadCurrentMedia()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun updateBookmarkButton() {
        val count = PlayerPreferences.loadBookmarks(this, currentFilePath).size
        btnBookmarks.text = if (count > 0) {
            "${getString(R.string.player_bookmarks)} ($count)"
        } else {
            getString(R.string.player_bookmarks)
        }
    }

    private fun showBookmarksMenu() {
        val bookmarks = PlayerPreferences.loadBookmarks(this, currentFilePath)
        val labels = bookmarks.map { "${it.title} · ${PlayerPreferences.formatTimestamp(it.positionMs)}" }
        AlertDialog.Builder(this)
            .setTitle(R.string.player_bookmarks_title)
            .setItems(labels.toTypedArray()) { _, which ->
                val target = bookmarks[which]
                player?.seekTo(target.positionMs)
                showOverlayBadge(target.title)
            }
            .setPositiveButton(R.string.player_bookmarks_add) { _, _ -> promptAddBookmark() }
            .setNeutralButton(R.string.player_bookmarks_remove) { _, _ -> showDeleteBookmarkMenu(bookmarks) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun promptAddBookmark() {
        val input = EditText(this).apply {
            hint = getString(R.string.player_bookmarks_add_hint)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.player_bookmarks_add)
            .setView(container)
            .setPositiveButton(R.string.player_bookmarks_add) { _, _ ->
                val pos = player?.currentPosition ?: 0L
                val updated = PlayerPreferences.addBookmark(
                    PlayerPreferences.loadBookmarks(this, currentFilePath),
                    pos,
                    input.text?.toString().orEmpty()
                )
                PlayerPreferences.saveBookmarks(this, currentFilePath, updated)
                updateBookmarkButton()
                showOverlayBadge(getString(R.string.player_bookmarks_added, PlayerPreferences.formatTimestamp(pos)))
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun showDeleteBookmarkMenu(bookmarks: List<PlaybackBookmark>) {
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, R.string.player_bookmarks_empty, Toast.LENGTH_LONG).show()
            return
        }
        val labels = bookmarks.map { "${it.title} · ${PlayerPreferences.formatTimestamp(it.positionMs)}" }
        AlertDialog.Builder(this)
            .setTitle(R.string.player_bookmarks_remove)
            .setItems(labels.toTypedArray()) { _, which ->
                val updated = bookmarks.filterNot { it.id == bookmarks[which].id }
                PlayerPreferences.saveBookmarks(this, currentFilePath, updated)
                updateBookmarkButton()
                Toast.makeText(this, R.string.player_bookmarks_removed, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun showMoreMenu() {
        val bgLabel = getString(if (bgAudioEnabled) R.string.player_bg_audio_on else R.string.player_bg_audio_off)
        val options = ArrayList<String>()
        options += getString(R.string.player_sleep_title)
        options += bgLabel
        options += getString(R.string.player_subtitles_load_external)
        if (siblingMp4Files.size > 1) options += getString(R.string.player_queue)
        AlertDialog.Builder(this)
            .setTitle(R.string.player_more_options)
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> showSleepTimerDialog()
                    1 -> toggleBgAudio()
                    2 -> externalSubtitleLauncher.launch(arrayOf("*/*"))
                    else -> showQueueDialog()
                }
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun showQueueDialog() {
        if (siblingMp4Files.isEmpty()) return
        val labels = siblingMp4Files.mapIndexed { i, f -> "${i + 1}. ${f.nameWithoutExtension}" }.toTypedArray()
        val currentIdx = siblingMp4Files.indexOfFirst { it.absolutePath == currentFilePath }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.player_queue_title)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val chosen = siblingMp4Files[which]
                if (chosen.absolutePath != currentFilePath && chosen.exists()) {
                    loadMedia(chosen)
                }
                dialog.dismiss()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun showSleepTimerDialog() {
        val options = arrayOf(
            getString(R.string.player_sleep_off),
            getString(R.string.player_sleep_minutes, 15),
            getString(R.string.player_sleep_minutes, 30),
            getString(R.string.player_sleep_minutes, 45),
            getString(R.string.player_sleep_minutes, 60),
            getString(R.string.player_sleep_end_of_video)
        )
        val minutes = intArrayOf(0, 15, 30, 45, 60, -1)
        AlertDialog.Builder(this)
            .setTitle(R.string.player_sleep_title)
            .setItems(options) { _, which ->
                when (val mins = minutes[which]) {
                    0 -> cancelSleepTimer()
                    -1 -> {
                        uiHandler.removeCallbacks(sleepTickRunnable)
                        sleepDeadlineMs = 0L
                        sleepAtEndOfVideo = true
                        btnSleep.text = getString(R.string.player_sleep_end_short)
                        btnSleep.setBackgroundResource(R.drawable.bg_pill_selected)
                    }
                    else -> {
                        sleepAtEndOfVideo = false
                        sleepDeadlineMs = System.currentTimeMillis() + mins * 60_000L
                        btnSleep.text = "${mins}m"
                        btnSleep.setBackgroundResource(R.drawable.bg_pill_selected)
                        uiHandler.removeCallbacks(sleepTickRunnable)
                        uiHandler.postDelayed(sleepTickRunnable, 30_000L)
                    }
                }
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun cancelSleepTimer() {
        uiHandler.removeCallbacks(sleepTickRunnable)
        sleepDeadlineMs = 0L
        sleepAtEndOfVideo = false
        btnSleep.setText(R.string.player_sleep)
        btnSleep.setBackgroundResource(R.drawable.bg_player_chip)
    }

    private fun toggleBgAudio() {
        bgAudioEnabled = !bgAudioEnabled
        AppSettings.setBgAudioEnabled(this, bgAudioEnabled)
        updateBgAudioUi()
        showOverlayBadge(
            getString(if (bgAudioEnabled) R.string.player_bg_audio_on else R.string.player_bg_audio_off)
        )
    }

    private fun updateBgAudioUi() {
        btnBgAudio.setBackgroundResource(
            if (bgAudioEnabled) R.drawable.bg_pill_selected else R.drawable.bg_player_chip
        )
    }

    private fun showBgAudioNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                BG_AUDIO_CHANNEL_ID,
                getString(R.string.player_bg_notif_title),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val returnIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FILE_PATH, currentFilePath)
            putExtra(EXTRA_TITLE, playerTitle.text?.toString().orEmpty())
        }
        val pending = PendingIntent.getActivity(
            this, 2002, returnIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, BG_AUDIO_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(playerTitle.text?.toString().orEmpty().ifBlank { getString(R.string.player_bg_notif_title) })
            .setContentText(getString(R.string.player_bg_notif_text))
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
        runCatching { manager.notify(BG_AUDIO_NOTIF_ID, notif) }
    }

    private fun cancelBgAudioNotification() {
        getSystemService(NotificationManager::class.java)?.cancel(BG_AUDIO_NOTIF_ID)
    }

    private fun handleBackAction() {
        if (isFullscreen) {
            setFullscreenState(false)
        } else {
            finish()
        }
    }

    private fun toggleFullscreen() {
        val media3FullscreenButton = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_fullscreen)
            ?: playerView.findViewById<View>(androidx.media3.ui.R.id.exo_minimal_fullscreen)
        if (media3FullscreenButton != null) {
            media3FullscreenButton.performClick()
        } else {
            setFullscreenState(!isFullscreen)
        }
    }

    private fun setFullscreenState(enter: Boolean) {
        isFullscreen = enter
        requestedOrientation = if (enter) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (enter) hideSystemBars() else showSystemBars()
        val icon = if (enter) R.drawable.ic_player_fullscreen_exit else R.drawable.ic_player_fullscreen
        val desc = if (enter) R.string.player_exit_fullscreen else R.string.player_fullscreen
        btnFullscreen.setImageResource(icon)
        btnFullscreen.contentDescription = getString(desc)
        runCatching {
            playerView.findViewById<ImageButton>(androidx.media3.ui.R.id.exo_fullscreen)?.setImageResource(icon)
            playerView.findViewById<ImageButton>(androidx.media3.ui.R.id.exo_minimal_fullscreen)?.setImageResource(icon)
        }
    }

    private fun savePosition() {
        val exo = player ?: return
        if (currentFilePath.isBlank()) return
        val pos = exo.currentPosition
        val dur = exo.duration
        if (pos > 3_000L && (dur <= 0L || pos < dur - 5_000L)) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putLong(currentFilePath, pos)
                .apply()
        }
    }

    private fun getSavedPosition(path: String): Long {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getLong(path, 0L)
    }

    private fun clearSavedPosition(path: String) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().remove(path).apply()
    }

    private fun showOverlayBadge(label: String) {
        uiHandler.removeCallbacks(hideBadgeRunnable)
        seekBadge.text = label
        seekBadge.visibility = View.VISIBLE
        uiHandler.postDelayed(hideBadgeRunnable, 800L)
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun showSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun canUsePip(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AppSettings.pipEnabled(this)

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val exo = player ?: return
        val videoWidth = exo.videoSize.width
        val videoHeight = exo.videoSize.height
        val aspect = if (videoWidth > 0 && videoHeight > 0) {
            val raw = videoWidth.toFloat() / videoHeight.toFloat()
            val clamped = raw.coerceIn(1f / 2.39f, 2.39f)
            Rational((clamped * 1000).toInt(), 1000)
        } else {
            Rational(16, 9)
        }
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(aspect)
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Auto-enter PiP when the user presses Home while a video is playing.
        if (canUsePip() && player?.isPlaying == true) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playerTopBar.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        playerCenterControls.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        playerBottomDock.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        playerTopScrim.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        playerBottomScrim.visibility = if (isInPictureInPictureMode) View.GONE else View.VISIBLE
        speed2xBadge.visibility = View.GONE
        seekBadge.visibility = View.GONE
        playerView.useController = !isInPictureInPictureMode
    }

    private fun updateCenterPlayPauseIcon(exo: ExoPlayer) {
        val showPause = exo.playWhenReady && exo.playbackState != Player.STATE_ENDED
        btnCenterPlayPause.setImageResource(
            if (showPause) android.R.drawable.ic_media_pause
            else android.R.drawable.ic_media_play
        )
    }

    override fun onStart() {
        super.onStart()
        cancelBgAudioNotification()
    }

    override fun onPause() {
        super.onPause()
        savePosition()
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing) {
            player?.pause()
            return
        }
        // Keep playing inside the floating PiP window instead of pausing it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) return
        // Keep audio playing in background when user enabled BG Audio mode.
        if (bgAudioEnabled && player?.isPlaying == true) {
            showBgAudioNotification()
            return
        }
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelBgAudioNotification()
        uiHandler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }
}
