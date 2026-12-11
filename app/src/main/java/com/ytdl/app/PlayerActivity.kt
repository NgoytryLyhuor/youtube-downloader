package com.ytdl.app

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File

class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_TITLE = "extra_title"
        private const val SEEK_MS = 10_000L
    }

    private lateinit var playerView: PlayerView
    private lateinit var playerTopBar: LinearLayout
    private lateinit var playerTitle: TextView
    private lateinit var speed2xBadge: TextView
    private lateinit var seekBadge: TextView

    private var player: ExoPlayer? = null
    private var isFullscreen = false
    private var isHolding2x = false
    private var normalSpeed = 1.0f
    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideSeekBadgeRunnable = Runnable { seekBadge.visibility = View.GONE }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_player)

        val filePath = intent.getStringExtra(EXTRA_FILE_PATH) ?: run {
            finish()
            return
        }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: File(filePath).nameWithoutExtension

        playerView = findViewById(R.id.playerView)
        playerTopBar = findViewById(R.id.playerTopBar)
        playerTitle = findViewById(R.id.playerTitle)
        speed2xBadge = findViewById(R.id.speed2xBadge)
        seekBadge = findViewById(R.id.seekBadge)

        playerTitle.text = title
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        ViewCompat.setOnApplyWindowInsetsListener(playerTopBar) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(bars.left + 12, bars.top + 10, bars.right + 12, 10)
            insets
        }

        // Sync top bar visibility with ExoPlayer's 3-second auto-hide controller
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                playerTopBar.visibility = visibility
            }
        )

        // Built-in fullscreen ("big screen") toggle button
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

        // YouTube-style gestures: single-tap toggle, double-tap -10s/+10s, hold for 2x
        val gestureDetector = GestureDetectorCompat(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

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
                    showSeekFeedback(if (isLeft) "<< -10s" else "+10s >>")
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    val exo = player ?: return
                    normalSpeed = exo.playbackParameters.speed
                    isHolding2x = true
                    exo.setPlaybackSpeed(2.0f)
                    speed2xBadge.visibility = View.VISIBLE
                }
            }
        )

        playerView.setOnTouchListener { _, event ->
            if ((event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) && isHolding2x) {
                isHolding2x = false
                player?.setPlaybackSpeed(normalSpeed)
                speed2xBadge.visibility = View.GONE
                return@setOnTouchListener true
            }
            gestureDetector.onTouchEvent(event)
        }

        initPlayer(filePath)
    }

    private fun initPlayer(filePath: String) {
        val exo = ExoPlayer.Builder(this).build().also { player = it }
        playerView.player = exo
        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(filePath))))
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun showSeekFeedback(label: String) {
        uiHandler.removeCallbacks(hideSeekBadgeRunnable)
        seekBadge.text = label
        seekBadge.visibility = View.VISIBLE
        uiHandler.postDelayed(hideSeekBadgeRunnable, 700L)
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

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }
}
