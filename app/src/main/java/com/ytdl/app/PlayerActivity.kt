package com.ytdl.app

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import kotlin.math.abs

class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_TITLE = "extra_title"
        private const val SEEK_MS = 10_000L
        private const val PREFS_NAME = "ytdl_playback_positions"
    }

    private lateinit var playerView: PlayerView
    private lateinit var playerTopBar: LinearLayout
    private lateinit var playerPlaylistRow: LinearLayout
    private lateinit var playerTitle: TextView
    private lateinit var btnPrevVideo: Button
    private lateinit var btnNextVideo: Button
    private lateinit var btnSpeed: Button
    private lateinit var btnPip: ImageButton
    private lateinit var speed2xBadge: TextView
    private lateinit var seekBadge: TextView

    private lateinit var audioManager: AudioManager
    private var maxVolume = 15
    private var currentFilePath: String = ""
    private var prevVideoFile: File? = null
    private var nextVideoFile: File? = null
    private var isFullscreen = false

    private var player: ExoPlayer? = null
    private var isHolding2x = false
    private var normalSpeed = 1.0f
    private var swipeMode: Int = 0 // 0=none, 1=brightness, 2=volume
    private var swipeStartY = 0f
    private var startBrightness = 0.5f
    private var startVolume = 0

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideBadgeRunnable = Runnable { seekBadge.visibility = View.GONE }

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
        playerPlaylistRow = findViewById(R.id.playerPlaylistRow)
        playerTitle = findViewById(R.id.playerTitle)
        btnPrevVideo = findViewById(R.id.btnPrevVideo)
        btnNextVideo = findViewById(R.id.btnNextVideo)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnPip = findViewById(R.id.btnPip)
        speed2xBadge = findViewById(R.id.speed2xBadge)
        seekBadge = findViewById(R.id.seekBadge)

        playerTitle.text = title
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { handleBackAction() }
        btnPrevVideo.setOnClickListener { playPreviousVideoIfAvailable() }
        btnNextVideo.setOnClickListener { playNextVideoIfAvailable() }
        btnSpeed.setOnClickListener { showSpeedMenu() }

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

        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                playerTopBar.visibility = visibility
            }
        )

        playerView.setFullscreenButtonClickListener { enterFullscreen ->
            isFullscreen = enterFullscreen
            if (enterFullscreen) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hideSystemBars()
            } else {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                showSystemBars()
            }
        }

        val gestureDetector = GestureDetectorCompat(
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
                    if (swipeMode != 0) return
                    val exo = player ?: return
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
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    clearSavedPosition(currentFilePath)
                    playNextVideoIfAvailable()
                }
            }
        })
    }

    private fun loadMedia(file: File) {
        if (!file.exists() || !file.isFile) {
            Toast.makeText(this, getString(R.string.player_file_missing), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        savePosition()
        currentFilePath = file.absolutePath
        playerTitle.text = file.nameWithoutExtension

        val parent = file.parentFile
        val sortedMp4s = parent?.listFiles { f -> f.isFile && f.extension.equals("mp4", true) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
        val currentIdx = sortedMp4s.indexOfFirst { it.absolutePath == file.absolutePath }
        prevVideoFile = if (currentIdx > 0) sortedMp4s[currentIdx - 1] else null
        val siblings = sortedMp4s.map { it.name }
        val nextName = PlaylistParser.findNextVideoName(file.name, siblings)
        nextVideoFile = if (nextName != null && parent != null) File(parent, nextName) else null
        btnPrevVideo.visibility = if (prevVideoFile != null) View.VISIBLE else View.GONE
        btnNextVideo.visibility = if (nextVideoFile != null) View.VISIBLE else View.GONE
        playerPlaylistRow.visibility =
            if (prevVideoFile != null || nextVideoFile != null) View.VISIBLE else View.GONE

        val exo = player ?: return
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exo.prepare()
        val savedPos = getSavedPosition(currentFilePath)
        if (savedPos > 3_000L) {
            exo.seekTo(savedPos)
            showOverlayBadge(getString(R.string.player_resumed))
        }
        exo.playWhenReady = true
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
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val labels = arrayOf("0.75x", "1x", "1.25x", "1.5x", "2x")
        val idx = speeds.indexOfFirst { abs(it - normalSpeed) < 0.01f }
        val checked = if (idx >= 0) idx else 1
        AlertDialog.Builder(this)
            .setTitle(R.string.player_speed_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                normalSpeed = speeds[which]
                player?.setPlaybackSpeed(normalSpeed)
                btnSpeed.text = labels[which]
                showOverlayBadge(labels[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.queue_action_cancel, null)
            .show()
    }

    private fun handleBackAction() {
        if (isFullscreen) {
            isFullscreen = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            showSystemBars()
        } else {
            finish()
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
        speed2xBadge.visibility = View.GONE
        seekBadge.visibility = View.GONE
        playerView.useController = !isInPictureInPictureMode
    }

    override fun onPause() {
        super.onPause()
        savePosition()
    }

    override fun onStop() {
        super.onStop()
        // Keep playing inside the floating PiP window instead of pausing it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) return
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }
}
