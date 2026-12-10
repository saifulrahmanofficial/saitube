package com.videodownloader.app

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.videodownloader.app.Prefs.continuousPlay
import com.videodownloader.app.Prefs.defaultSpeed

/**
 * Built-in video player (Media3): gesture brightness/volume/seek,
 * double-tap ±10s, speed control, screen lock, PiP floating play,
 * background-play hand-off, and continuous play of the queue.
 */
class PlayerActivity : Activity() {

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var feedback: TextView
    private lateinit var lockButton: TextView
    private var urls: List<String> = emptyList()
    private var names: List<String> = emptyList()
    private var index: Int = 0
    private var locked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        urls = intent.getStringArrayListExtra(EXTRA_URLS) ?: emptyList()
        names = intent.getStringArrayListExtra(EXTRA_NAMES) ?: emptyList()
        index = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, (urls.size - 1).coerceAtLeast(0))
        buildUi()
        CrashLog.showPendingCrash(this)
        if (urls.isNotEmpty()) playCurrent()
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())

        player = ExoPlayer.Builder(this).build()
        playerView = PlayerView(this)
        playerView.player = player
        playerView.keepScreenOn = true
        root.addView(
            playerView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        feedback = TextView(this).apply {
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            setBackgroundColor(0x88000000.toInt())
            setPadding(28, 14, 28, 14)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        root.addView(feedback)

        // Gesture overlay (below the controller area taps still reach it
        // because PlayerView handles its own touches on the surface; the
        // overlay sits on top and forwards single taps to toggle controls).
        val overlay = GestureView(this)
        root.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // Bottom action strip
        val strip = LinearLayout(this)
        strip.orientation = LinearLayout.HORIZONTAL
        strip.gravity = Gravity.CENTER
        strip.setPadding(8, 6, 8, 6)
        strip.setBackgroundColor(0xAA000000.toInt())
        val stripLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        stripLp.bottomMargin = 64
        strip.layoutParams = stripLp
        fun stripButton(label: String, action: () -> Unit): TextView {
            val tv = TextView(this).apply {
                text = label
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 13f
                setPadding(18, 10, 18, 10)
                setOnClickListener { action() }
            }
            strip.addView(tv)
            return tv
        }
        stripButton("Speed") { pickSpeed() }
        stripButton("PiP") { enterPip() }
        stripButton("Background play") { backgroundPlay() }
        lockButton = stripButton("Lock") { toggleLock(strip) }
        root.addView(strip)

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onEnded()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                showFeedback("Playback error: ${error.message}")
                AppLog.log("player", "error: ${error.message}")
            }
        })
        setContentView(root)
    }

    private fun playCurrent() {
        if (urls.isEmpty()) return
        val item = MediaItem.fromUri(urls[index])
        player.setMediaItem(item)
        player.prepare()
        player.setPlaybackParameters(PlaybackParameters(defaultSpeed))
        player.playWhenReady = true
        title = names.getOrNull(index) ?: ""
    }

    private fun onEnded() {
        if (continuousPlay && index < urls.size - 1) {
            index++
            playCurrent()
        }
    }

    private fun pickSpeed() {
        val speeds = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val labels = speeds.map { "${it}x" }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Playback speed")
            .setItems(labels) { _, which ->
                player.setPlaybackParameters(PlaybackParameters(speeds[which]))
                showFeedback("Speed ${labels[which]}")
            }
            .show()
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (t: Throwable) {
                Ui.toast(this, "PiP not available: ${t.message}")
            }
        } else {
            Ui.toast(this, "PiP needs Android 8+")
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::player.isInitialized && player.isPlaying &&
            Build.VERSION.SDK_INT >= 26 && !locked
        ) {
            try {
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
                )
            } catch (_: Throwable) {
            }
        }
    }

    private fun backgroundPlay() {
        val url = urls.getOrNull(index) ?: return
        PlaybackService.play(this, url, names.getOrNull(index) ?: "Video", player.currentPosition)
        Ui.toast(this, "Playing in background")
        finish()
    }

    private fun toggleLock(strip: LinearLayout) {
        locked = !locked
        playerView.useController = !locked
        lockButton.text = if (locked) "Unlock" else "Lock"
        strip.alpha = if (locked) 0.55f else 1f
        showFeedback(if (locked) "Screen locked" else "Screen unlocked")
    }

    private fun showFeedback(text: String) {
        feedback.text = text
        feedback.visibility = View.VISIBLE
        feedback.removeCallbacks(hideFeedback)
        feedback.postDelayed(hideFeedback, 1100)
    }

    private val hideFeedback = Runnable { feedback.visibility = View.GONE }

    override fun onDestroy() {
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    /** Touch layer for brightness / volume / seek gestures + double-tap seek. */
    private inner class GestureView(context: Context) : View(context) {
        private var downX = 0f
        private var downY = 0f
        private var startBrightness = 0.5f
        private var startVolume = 0
        private var startPosition = 0L
        private var mode = MODE_NONE
        private val audioManager =
            context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        private val detector = GestureDetector(context, object :
            GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked) return true
                val third = width / 3
                when {
                    e.x < third -> {
                        player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                        showFeedback("−10s")
                    }
                    e.x > third * 2 -> {
                        player.seekTo(player.currentPosition + 10_000)
                        showFeedback("+10s")
                    }
                    else -> {
                        if (player.isPlaying) player.pause() else player.play()
                    }
                }
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!locked) {
                    playerView.showController()
                }
                return true
            }
        })

        override fun onTouchEvent(event: MotionEvent): Boolean {
            detector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    startBrightness = window.attributes.screenBrightness.let {
                        if (it < 0) 0.5f else it
                    }
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    startPosition = player.currentPosition
                    mode = MODE_NONE
                }
                MotionEvent.ACTION_MOVE -> {
                    if (locked) return true
                    val dx = event.x - downX
                    val dy = downY - event.y
                    if (mode == MODE_NONE) {
                        mode = when {
                            kotlin.math.abs(dy) > 24 && kotlin.math.abs(dy) > kotlin.math.abs(dx) ->
                                if (downX < width / 2) MODE_BRIGHTNESS else MODE_VOLUME
                            kotlin.math.abs(dx) > 24 -> MODE_SEEK
                            else -> MODE_NONE
                        }
                    }
                    when (mode) {
                        MODE_BRIGHTNESS -> {
                            val delta = dy / height
                            val value = (startBrightness + delta).coerceIn(0.01f, 1f)
                            val attrs = window.attributes
                            attrs.screenBrightness = value
                            window.attributes = attrs
                            showFeedback("Brightness ${(value * 100).toInt()}%")
                        }
                        MODE_VOLUME -> {
                            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val delta = (dy / height * max).toInt()
                            val value = (startVolume + delta).coerceIn(0, max)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                            showFeedback("Volume ${(value * 100 / max)}%")
                        }
                        MODE_SEEK -> {
                            val duration = player.duration.coerceAtLeast(0)
                            if (duration > 0) {
                                val shift = (dx / width * duration).toLong()
                                val target = (startPosition + shift).coerceIn(0, duration)
                                showFeedback(
                                    "Seek ${FormatUtils.duration(target / 1000)} / " +
                                        FormatUtils.duration(duration / 1000)
                                )
                                pendingSeek = target
                            }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (mode == MODE_SEEK && pendingSeek >= 0) {
                        player.seekTo(pendingSeek)
                        pendingSeek = -1
                    }
                    mode = MODE_NONE
                }
            }
            return true
        }

        private var pendingSeek: Long = -1
    }

    companion object {
        private const val MODE_NONE = 0
        private const val MODE_BRIGHTNESS = 1
        private const val MODE_VOLUME = 2
        private const val MODE_SEEK = 3
        private const val EXTRA_URLS = "urls"
        private const val EXTRA_NAMES = "names"
        private const val EXTRA_INDEX = "index"

        fun start(context: Context, items: List<LibraryItem>, index: Int) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putStringArrayListExtra(
                    EXTRA_URLS,
                    ArrayList(items.map { LibraryHelper.playUri(context, it).toString() })
                )
                putStringArrayListExtra(
                    EXTRA_NAMES,
                    ArrayList(items.map { it.name })
                )
                putExtra(EXTRA_INDEX, index)
            }
            context.startActivity(intent)
        }

        /** Streaming playback straight from an extractor page. */
        fun startStreaming(context: Context, item: LibraryItem, title: String) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putStringArrayListExtra(EXTRA_URLS, arrayListOf(item.uriString))
                putStringArrayListExtra(EXTRA_NAMES, arrayListOf(title))
                putExtra(EXTRA_INDEX, 0)
            }
            context.startActivity(intent)
        }
    }
}
