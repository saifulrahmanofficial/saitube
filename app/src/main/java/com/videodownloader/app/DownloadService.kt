package com.videodownloader.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Foreground service that keeps downloads alive and shows aggregate progress
 * with pause/cancel actions. Tapping the notification opens the Downloads
 * manager screen.
 */
class DownloadService : Service() {

    private val listener: (List<DownloadTask>) -> Unit = { tasks -> refresh(tasks) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification(DownloadEngine.snapshot()))
        DownloadEngine.addListener(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let { DownloadEngine.pause(it) }
            ACTION_RESUME -> intent.getStringExtra(EXTRA_ID)?.let { DownloadEngine.resume(it) }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let { DownloadEngine.cancel(it) }
        }
        refresh(DownloadEngine.snapshot())
        return START_STICKY
    }

    override fun onDestroy() {
        DownloadEngine.removeListener(listener)
        super.onDestroy()
    }

    private fun refresh(tasks: List<DownloadTask>) {
        val active = tasks.any {
            it.state == TaskState.RUNNING || it.state == TaskState.QUEUED
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (!active) {
            val doneCount = tasks.count { it.state == TaskState.COMPLETED }
            if (doneCount > 0) {
                nm.notify(
                    NOTIF_ID,
                    baseBuilder()
                        .setContentTitle("Downloads finished")
                        .setContentText("$doneCount file(s) in Downloads/Saitube")
                        .setProgress(0, 0, false)
                        .build()
                )
            }
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return
        }
        nm.notify(NOTIF_ID, buildNotification(tasks))
    }

    private fun baseBuilder(): Notification.Builder {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, DownloadsActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_download)
            .setContentIntent(openIntent)
            .setOnlyAlertOnce(true)
    }

    private fun actionIntent(action: String, id: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, DownloadService::class.java).apply {
            this.action = action
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getService(
            this, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(tasks: List<DownloadTask>): Notification {
        val running = tasks.filter { it.state == TaskState.RUNNING }
        val queued = tasks.count { it.state == TaskState.QUEUED }
        val first = running.firstOrNull()
        val builder = baseBuilder()
        if (first == null) {
            builder.setContentTitle("Saitube")
                .setContentText("$queued download(s) queued")
                .setProgress(0, 0, true)
            return builder.build()
        }
        val totalAll = running.sumOf { if (it.totalBytes > 0) it.totalBytes else 0 }
        val doneAll = running.sumOf { it.downloadedBytes }
        builder.setContentTitle(first.fileName)
        val pct = first.progressPercent
        val speed = FormatUtils.speed(first.speedBps)
        builder.setContentText(
            buildString {
                append("$pct%")
                if (speed.isNotEmpty()) append(" • ").append(speed)
                if (running.size > 1) append(" • +${running.size - 1} more")
                if (queued > 0) append(" • $queued queued")
            }
        )
        if (totalAll > 0) {
            builder.setProgress(1000, (doneAll * 1000 / totalAll).toInt(), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        builder.addAction(
            Notification.Action.Builder(
                R.drawable.ic_pause, "Pause",
                actionIntent(ACTION_PAUSE, first.id, 1)
            ).build()
        )
        builder.addAction(
            Notification.Action.Builder(
                R.drawable.ic_close, "Cancel",
                actionIntent(ACTION_CANCEL, first.id, 2)
            ).build()
        )
        return builder.build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.channel_downloads),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIF_ID = 1001
        const val ACTION_PAUSE = "com.videodownloader.app.PAUSE"
        const val ACTION_RESUME = "com.videodownloader.app.RESUME"
        const val ACTION_CANCEL = "com.videodownloader.app.CANCEL"
        const val EXTRA_ID = "task_id"

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
