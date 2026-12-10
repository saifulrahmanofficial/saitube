package com.videodownloader.app

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView

/** Downloads manager: live progress, speed, ETA, pause/resume/cancel/retry. */
class DownloadsActivity : Activity() {

    private lateinit var box: LinearLayout
    private val listener: (List<DownloadTask>) -> Unit = { tasks -> render(tasks) }
    private val rows = HashMap<String, RowViews>()

    private class RowViews(
        val root: LinearLayout,
        val progress: ProgressBar,
        val status: android.widget.TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.bg(this))
        box = Ui.vertical(this)
        Ui.pad(box, this, 16, 14, 16, 24)
        box.addView(Ui.text(this, "Downloads — ডাউনলোড", 20f, bold = true))
        scroll.addView(box)
        setContentView(scroll)
        CrashLog.showPendingCrash(this)
    }

    override fun onResume() {
        super.onResume()
        DownloadEngine.addListener(listener)
    }

    override fun onPause() {
        DownloadEngine.removeListener(listener)
        super.onPause()
    }

    private fun render(tasks: List<DownloadTask>) {
        // Keep the header (first child), rebuild task rows.
        while (box.childCount > 1) box.removeViewAt(1)
        rows.clear()
        val visible = tasks.filter { it.state != TaskState.CANCELLED }
        if (visible.isEmpty()) {
            box.addView(
                Ui.text(
                    this, "No downloads yet.\nডাউনলোড শুরু করলে এখানে দেখা যাবে।",
                    14f, color = Ui.subtextColor(this)
                )
            )
            return
        }
        for (task in visible) {
            box.addView(taskRow(task))
        }
    }

    private fun taskRow(task: DownloadTask): View {
        val card = Ui.vertical(this)
        card.background = Ui.card(this)
        Ui.pad(card, this, 14, 12, 14, 12)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(this, 10)
        card.layoutParams = lp

        card.addView(Ui.text(this, task.fileName, 14.5f, bold = true, maxLines = 2))
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.progress = task.progressPercent
        // Signature yellow progress bars.
        progress.progressTintList =
            android.content.res.ColorStateList.valueOf(Ui.ACCENT)
        progress.progressBackgroundTintList =
            android.content.res.ColorStateList.valueOf(Ui.dividerColor(this))
        card.addView(progress)
        val status = Ui.text(this, statusText(task), 12.5f, color = Ui.subtextColor(this))
        card.addView(status)

        val actions = Ui.horizontal(this)
        when (task.state) {
            TaskState.RUNNING, TaskState.QUEUED -> {
                actions.addView(Ui.ghostButton(this, "Pause") { DownloadEngine.pause(task.id) })
                actions.addView(Ui.ghostButton(this, "Cancel") { DownloadEngine.cancel(task.id) })
            }
            TaskState.PAUSED -> {
                actions.addView(Ui.accentButton(this, "Resume") { DownloadEngine.resume(task.id) })
                actions.addView(Ui.ghostButton(this, "Cancel") { DownloadEngine.cancel(task.id) })
            }
            TaskState.FAILED -> {
                actions.addView(Ui.accentButton(this, "Retry") { DownloadEngine.retry(task.id) })
                actions.addView(Ui.ghostButton(this, "Remove") { DownloadEngine.remove(task.id) })
            }
            TaskState.COMPLETED -> {
                actions.addView(Ui.ghostButton(this, "Play") {
                    val items = DownloadEngine.libraryItems()
                    val item = items.find { it.taskId == task.id }
                    if (item != null) {
                        if (item.isAudio) MusicPlayerActivity.start(this, items.filter { it.isAudio }, items.filter { it.isAudio }.indexOf(item))
                        else PlayerActivity.start(this, items.filter { !it.isAudio }, items.filter { !it.isAudio }.indexOf(item))
                    }
                })
                actions.addView(Ui.ghostButton(this, "Remove from list") {
                    DownloadEngine.remove(task.id)
                })
            }
            TaskState.CANCELLED -> {}
        }
        if (actions.childCount > 0) card.addView(actions)
        rows[task.id] = RowViews(card, progress, status)
        return card
    }

    private fun statusText(task: DownloadTask): String = when (task.state) {
        TaskState.QUEUED -> "Queued…"
        TaskState.RUNNING -> buildString {
            append("${task.progressPercent}% • ")
            append(FormatUtils.size(task.downloadedBytes))
            append(" / ").append(FormatUtils.size(task.totalBytes))
            val speed = FormatUtils.speed(task.speedBps)
            if (speed.isNotEmpty()) append(" • ").append(speed)
            if (task.totalBytes > 0 && task.speedBps > 0) {
                val remaining = (task.totalBytes - task.downloadedBytes) / task.speedBps
                append(" • ").append(FormatUtils.eta(remaining.toLong()))
            }
        }
        TaskState.PAUSED -> "Paused • ${FormatUtils.size(task.downloadedBytes)} downloaded"
        TaskState.COMPLETED -> "Done • ${FormatUtils.size(task.totalBytes)} • saved to Downloads/Saitube"
        TaskState.FAILED -> "Failed: ${task.error ?: "unknown error"}"
        TaskState.CANCELLED -> "Cancelled"
    }
}
