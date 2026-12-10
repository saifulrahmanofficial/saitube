package com.videodownloader.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.videodownloader.app.Prefs.continuousPlay

/**
 * Music player over downloaded audio: queue playback through the background
 * [PlaybackService], repeat/shuffle, ±10s, sleep timer, own playlists, and
 * synced lyrics (LRCLIB .lrc, cached next to the track in app storage).
 */
class MusicPlayerActivity : Activity() {

    private var service: PlaybackService? = null
    private var items: List<LibraryItem> = emptyList()
    private var startIndex: Int = 0
    private lateinit var titleView: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var posView: TextView
    private lateinit var playButton: TextView
    private lateinit var repeatButton: TextView
    private lateinit var shuffleButton: TextView
    private lateinit var lyricsBox: LinearLayout
    private lateinit var lyricsScroll: ScrollView
    private var lyricLines: List<LrcLine> = emptyList()
    private var lastLyricIndex = -2
    private val handler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null
    private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as PlaybackService.LocalBinder).service
            bound = true
            setupQueue()
            tick()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateTitle()
            loadLyricsForCurrent()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playButton.text = if (isPlaying) "Pause" else "Play"
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                // ExoPlayer advances within its own queue automatically; when
                // the queue is exhausted playback simply stops.
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        val ids = intent.getStringArrayListExtra(EXTRA_IDS) ?: arrayListOf()
        val all = DownloadEngine.libraryItems()
        items = ids.mapNotNull { id -> all.find { it.taskId == id } }
        startIndex = intent.getIntExtra(EXTRA_INDEX, 0)
            .coerceIn(0, (items.size - 1).coerceAtLeast(0))
        buildUi()
        CrashLog.showPendingCrash(this)
        bindService(
            Intent(this, PlaybackService::class.java), connection,
            Context.BIND_AUTO_CREATE
        )
    }

    override fun onDestroy() {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        handler.removeCallbacksAndMessages(null)
        service?.player?.removeListener(playerListener)
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    private fun buildUi() {
        val root = Ui.vertical(this)
        root.setBackgroundColor(Ui.bg(this))
        Ui.pad(root, this, 18, 16, 18, 12)

        root.addView(Ui.text(this, "Now playing — এখন বাজছে", 13f, color = Ui.subtextColor(this)))
        titleView = Ui.text(this, "", 20f, bold = true, maxLines = 2)
        root.addView(titleView)

        seekBar = SeekBar(this)
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val player = service?.player ?: return
                    val duration = player.duration
                    if (duration > 0) player.seekTo(duration * progress / 1000)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        root.addView(seekBar)
        posView = Ui.text(this, "0:00 / 0:00", 12f, color = Ui.subtextColor(this))
        root.addView(posView)

        val controls = Ui.horizontal(this)
        controls.gravity = android.view.Gravity.CENTER
        fun control(label: String, action: () -> Unit): TextView {
            val tv = Ui.text(this, label, 15f, bold = true)
            Ui.pad(tv, this, 12, 10, 12, 10)
            tv.setOnClickListener { action() }
            controls.addView(tv)
            return tv
        }
        control("Prev") { service?.player?.seekToPrevious() }
        control("−10s") {
            service?.player?.let {
                it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0))
            }
        }
        playButton = control("Pause") {
            service?.player?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        control("+10s") {
            service?.player?.let { it.seekTo(it.currentPosition + 10_000) }
        }
        control("Next") { service?.player?.seekToNext() }
        root.addView(controls)

        val toggles = Ui.horizontal(this)
        toggles.gravity = android.view.Gravity.CENTER
        shuffleButton = Ui.text(this, "Shuffle: off", 13.5f)
        Ui.pad(shuffleButton, this, 10, 8, 10, 8)
        shuffleButton.setOnClickListener {
            val player = service?.player ?: return@setOnClickListener
            player.shuffleModeEnabled = !player.shuffleModeEnabled
            shuffleButton.text =
                "Shuffle: ${if (player.shuffleModeEnabled) "on" else "off"}"
        }
        toggles.addView(shuffleButton)
        repeatButton = Ui.text(this, "Repeat: off", 13.5f)
        Ui.pad(repeatButton, this, 10, 8, 10, 8)
        repeatButton.setOnClickListener { cycleRepeat() }
        toggles.addView(repeatButton)
        val sleep = Ui.text(this, "Sleep timer", 13.5f)
        Ui.pad(sleep, this, 10, 8, 10, 8)
        sleep.setOnClickListener { pickSleepTimer() }
        toggles.addView(sleep)
        val addTo = Ui.text(this, "Add to playlist", 13.5f)
        Ui.pad(addTo, this, 10, 8, 10, 8)
        addTo.setOnClickListener { addCurrentToPlaylist() }
        toggles.addView(addTo)
        root.addView(toggles)

        root.addView(Ui.sectionTitle(this, "Lyrics — লিরিক্স"))
        lyricsScroll = ScrollView(this)
        lyricsBox = Ui.vertical(this)
        lyricsBox.addView(
            Ui.text(this, "Looking for lyrics…", 13f, color = Ui.subtextColor(this))
        )
        lyricsScroll.addView(lyricsBox)
        root.addView(
            lyricsScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
    }

    private fun setupQueue() {
        val svc = service ?: return
        val player = svc.player
        player.removeListener(playerListener)
        player.addListener(playerListener)
        val mediaItems = items.map { item ->
            MediaItem.Builder()
                .setUri(LibraryHelper.playUri(this, item))
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(item.name)
                        .build()
                )
                .build()
        }
        val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val queueSame = mediaItems.isNotEmpty() &&
            currentUri == mediaItems.getOrNull(startIndex)?.localConfiguration?.uri?.toString() &&
            player.mediaItemCount == mediaItems.size
        if (!queueSame) {
            player.setMediaItems(mediaItems, startIndex, 0)
            player.prepare()
            player.playWhenReady = true
        }
        if (!continuousPlay) {
            // One-shot queue: repeat stays off; ExoPlayer stops at the end.
        }
        updateTitle()
        updateRepeatShuffleLabels()
        loadLyricsForCurrent()
    }

    private fun updateTitle() {
        val player = service?.player ?: return
        val idx = player.currentMediaItemIndex
        val item = items.getOrNull(idx)
        titleView.text = item?.name ?: player.mediaMetadata.title?.toString() ?: ""
    }

    private fun updateRepeatShuffleLabels() {
        val player = service?.player ?: return
        repeatButton.text = "Repeat: " + when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> "one"
            Player.REPEAT_MODE_ALL -> "all"
            else -> "off"
        }
        shuffleButton.text =
            "Shuffle: ${if (player.shuffleModeEnabled) "on" else "off"}"
    }

    private fun cycleRepeat() {
        val player = service?.player ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        updateRepeatShuffleLabels()
    }

    private fun pickSleepTimer() {
        val labels = arrayOf("Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "60 minutes")
        val minutes = intArrayOf(0, 5, 10, 15, 30, 60)
        AlertDialog.Builder(this)
            .setTitle("Sleep timer — ঘুমের টাইমার")
            .setItems(labels) { _, which ->
                sleepRunnable?.let { handler.removeCallbacks(it) }
                sleepRunnable = null
                if (minutes[which] > 0) {
                    val runnable = Runnable {
                        service?.player?.pause()
                        Ui.toast(this, "Sleep timer: playback paused")
                    }
                    sleepRunnable = runnable
                    handler.postDelayed(runnable, minutes[which] * 60_000L)
                    Ui.toast(this, "Sleep timer set: ${labels[which]}")
                } else {
                    Ui.toast(this, "Sleep timer off")
                }
            }
            .show()
    }

    private fun addCurrentToPlaylist() {
        val player = service?.player ?: return
        val item = items.getOrNull(player.currentMediaItemIndex) ?: return
        val playlists = PlaylistStore.all(this)
        if (playlists.isEmpty()) {
            val input = android.widget.EditText(this).apply { hint = "Playlist name" }
            AlertDialog.Builder(this)
                .setTitle("Create playlist")
                .setView(input)
                .setPositiveButton("Create & add") { _, _ ->
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        val created = PlaylistStore.create(this, name)
                        PlaylistStore.addTrack(this, created.id, item.taskId)
                        Ui.toast(this, "Added to $name")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add to playlist")
            .setItems(playlists.map { it.name }.toTypedArray()) { _, i ->
                PlaylistStore.addTrack(this, playlists[i].id, item.taskId)
                Ui.toast(this, "Added to ${playlists[i].name}")
            }
            .show()
    }

    // ------------------------------------------------------------- lyrics

    private fun loadLyricsForCurrent() {
        val player = service?.player ?: return
        val item = items.getOrNull(player.currentMediaItemIndex) ?: return
        lyricLines = emptyList()
        lastLyricIndex = -2
        lyricsBox.removeAllViews()
        lyricsBox.addView(
            Ui.text(this, "Looking for lyrics…", 13f, color = Ui.subtextColor(this))
        )
        val cached = LyricsHelper.loadCachedLrc(filesDir, item.name)
        if (cached != null) {
            showLyrics(cached)
            return
        }
        val (track, artist) = LyricsHelper.guessTrackArtist(item.name, "")
        Bg.run({ LyricsHelper.fetch(track, artist) }) { result ->
            val lyrics = result.getOrNull()
            if (lyrics == null) {
                lyricsBox.removeAllViews()
                lyricsBox.addView(
                    Ui.text(
                        this, "No lyrics found for this song.",
                        13f, color = Ui.subtextColor(this)
                    )
                )
            } else {
                LyricsHelper.saveLrc(filesDir, item.name, lyrics)
                showLyrics(lyrics)
            }
        }
    }

    private fun showLyrics(lyrics: LyricsHelper.Lyrics) {
        lyricLines = lyrics.lines()
        lyricsBox.removeAllViews()
        if (lyricLines.isEmpty()) {
            lyricsBox.addView(
                Ui.text(this, "No lyrics text available.", 13f, color = Ui.subtextColor(this))
            )
            return
        }
        for (line in lyricLines) {
            val tv = Ui.text(this, line.text.ifEmpty { "…" }, 15f, color = Ui.subtextColor(this))
            Ui.pad(tv, this, 2, 5, 2, 5)
            lyricsBox.addView(tv)
        }
    }

    private fun syncLyrics(positionMs: Long) {
        if (lyricLines.isEmpty() || lyricLines.first().timeMs < 0) return
        var idx = -1
        for (i in lyricLines.indices) {
            if (lyricLines[i].timeMs <= positionMs) idx = i else break
        }
        if (idx == lastLyricIndex) return
        lastLyricIndex = idx
        for (i in 0 until lyricsBox.childCount) {
            val tv = lyricsBox.getChildAt(i) as? TextView ?: continue
            val active = i == idx
            tv.setTextColor(if (active) Ui.ACCENT else Ui.subtextColor(this))
            tv.setTypeface(
                tv.typeface,
                if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
            tv.textSize = if (active) 16.5f else 15f
        }
        if (idx >= 0) {
            val child = lyricsBox.getChildAt(idx) ?: return
            lyricsScroll.smoothScrollTo(0, (child.top - lyricsScroll.height / 3).coerceAtLeast(0))
        }
    }

    // ------------------------------------------------------------- progress ticker

    private fun tick() {
        val player = service?.player
        if (player != null) {
            val duration = player.duration
            val position = player.currentPosition
            if (duration > 0) {
                seekBar.max = 1000
                seekBar.progress = (position * 1000 / duration).toInt()
                posView.text =
                    "${FormatUtils.duration(position / 1000)} / ${FormatUtils.duration(duration / 1000)}"
            }
            playButton.text = if (player.isPlaying) "Pause" else "Play"
            syncLyrics(position)
        }
        handler.postDelayed({ tick() }, 500)
    }

    companion object {
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_INDEX = "index"

        fun start(context: Context, items: List<LibraryItem>, index: Int) {
            val intent = Intent(context, MusicPlayerActivity::class.java).apply {
                putStringArrayListExtra(
                    EXTRA_IDS, ArrayList(items.map { it.taskId })
                )
                putExtra(EXTRA_INDEX, index)
            }
            context.startActivity(intent)
        }
    }
}
