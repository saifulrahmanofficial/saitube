package com.videodownloader.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession

/**
 * Background playback service: owns an ExoPlayer + MediaSession so music
 * keeps playing with the screen off or the app in the background, with a
 * media notification (play/pause). Activities bind to control it.
 */
class PlaybackService : Service() {

    lateinit var player: ExoPlayer
        private set
    private var session: MediaSession? = null
    var currentTitle: String = ""
        private set

    inner class LocalBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createChannel()
        player = ExoPlayer.Builder(this).build()
        session = MediaSession.Builder(this, player)
            .setId("saitube_playback")
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateNotification()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTitle = mediaItem?.mediaMetadata?.title?.toString() ?: currentTitle
                updateNotification()
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                if (player.isPlaying) player.pause() else player.play()
            }
            ACTION_STOP -> {
                player.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_PLAY -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
                playUrl(url, title, intent.getLongExtra(EXTRA_POS, 0))
            }
        }
        return START_STICKY
    }

    fun playUrl(url: String, title: String, positionMs: Long = 0) {
        currentTitle = title
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder().setTitle(title).build()
            )
            .build()
        player.setMediaItem(item)
        player.prepare()
        if (positionMs > 0) player.seekTo(positionMs)
        player.playWhenReady = true
        startForeground(NOTIF_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = PendingIntent.getService(
            this, 1,
            Intent(this, PlaybackService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2,
            Intent(this, PlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_music)
            .setContentTitle(currentTitle.ifEmpty { "Saitube" })
            .setContentText(if (player.isPlaying) "Playing in background" else "Paused")
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    if (player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    if (player.isPlaying) "Pause" else "Play", toggleIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(R.drawable.ic_close, "Stop", stopIntent).build()
            )
            .build()
    }

    private fun updateNotification() {
        if (player.playbackState != Player.STATE_IDLE) {
            startForeground(NOTIF_ID, buildNotification())
        }
    }

    override fun onDestroy() {
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.channel_playback),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 2001
        const val ACTION_PLAY = "com.videodownloader.app.PB_PLAY"
        const val ACTION_TOGGLE = "com.videodownloader.app.PB_TOGGLE"
        const val ACTION_STOP = "com.videodownloader.app.PB_STOP"
        const val EXTRA_URL = "pb_url"
        const val EXTRA_TITLE = "pb_title"
        const val EXTRA_POS = "pb_pos"

        fun play(context: Context, url: String, title: String, positionMs: Long = 0) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_POS, positionMs)
            }
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
