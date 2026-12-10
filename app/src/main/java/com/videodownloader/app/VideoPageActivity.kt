package com.videodownloader.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * The video page: thumbnail header, title/channel/views/likes, expandable
 * description, in-app streaming (Media3), the big DOWNLOAD button opening
 * the format sheet, subtitle shortcuts, and related videos.
 */
class VideoPageActivity : Activity() {

    private var pageUrl: String = ""
    private var info: StreamInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        pageUrl = intent.getStringExtra(EXTRA_URL) ?: ""
        buildLoading()
        CrashLog.showPendingCrash(this)
        load()
    }

    private fun buildLoading() {
        val col = Ui.vertical(this)
        col.setBackgroundColor(Ui.bg(this))
        Ui.pad(col, this, 16, 16, 16, 16)
        col.addView(Ui.text(this, "Loading video…", 16f, color = Ui.subtextColor(this)))
        setContentView(col)
    }

    private fun load() {
        Bg.run({ ExtractorHelper.streamInfo(pageUrl) }) { result ->
            result.onSuccess {
                info = it
                buildPage(it)
            }.onFailure {
                val col = Ui.vertical(this)
                col.setBackgroundColor(Ui.bg(this))
                Ui.pad(col, this, 16, 16, 16, 16)
                col.addView(Ui.text(this, "Could not load this video", 17f, bold = true))
                col.addView(
                    Ui.text(
                        this, it.message ?: "Unknown error",
                        13f, color = Ui.subtextColor(this)
                    )
                )
                col.addView(Ui.ghostButton(this, "Open in browser instead") {
                    BrowserActivity.open(this, pageUrl)
                    finish()
                })
                setContentView(col)
            }
        }
    }

    private fun buildPage(info: StreamInfo) {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.bg(this))
        val col = Ui.vertical(this)

        // Thumbnail header (tap = play) with the signature yellow play circle.
        val thumbWrap = android.widget.FrameLayout(this)
        val thumb = ImageView(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this@VideoPageActivity, 210)
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF000000.toInt())
        }
        ThumbLoader.load(thumb, info.thumbnails.maxByOrNull { it.width }?.url)
        thumbWrap.addView(thumb)
        val playCircle = android.widget.FrameLayout(this)
        val circleSize = Ui.dp(this, 62)
        playCircle.layoutParams = android.widget.FrameLayout.LayoutParams(
            circleSize, circleSize, android.view.Gravity.CENTER
        )
        playCircle.background = Ui.roundedRect(this, Ui.ACCENT, 31)
        val playIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(android.graphics.Color.BLACK)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                Ui.dp(this@VideoPageActivity, 28), Ui.dp(this@VideoPageActivity, 28),
                android.view.Gravity.CENTER
            )
        }
        playCircle.addView(playIcon)
        thumbWrap.addView(playCircle)
        thumbWrap.setOnClickListener { playInApp(info) }
        col.addView(thumbWrap)

        val body = Ui.vertical(this)
        Ui.pad(body, this, 16, 12, 16, 24)
        body.addView(Ui.text(this, info.name ?: "", 18f, bold = true))
        val meta = buildString {
            if (!info.uploaderName.isNullOrEmpty()) append(info.uploaderName)
            if (info.viewCount >= 0) append(" • ").append(FormatUtils.count(info.viewCount)).append(" views")
            if (info.likeCount >= 0) append(" • ").append(FormatUtils.count(info.likeCount)).append(" likes")
            if (info.duration > 0) append(" • ").append(FormatUtils.duration(info.duration))
        }
        body.addView(Ui.text(this, meta, 13f, color = Ui.subtextColor(this)))

        val actions = Ui.horizontal(this)
        val playBtn = Ui.accentButton(this, "Play") { playInApp(info) }
        val dlBtn = Ui.accentButton(this, "Download") {
            DownloadSheet.show(this, ExtractorHelper.streamOptions(info), pageUrl)
        }
        val alp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        alp.marginEnd = Ui.dp(this, 8)
        val lpTop = Ui.dp(this, 12)
        actions.setPadding(0, lpTop, 0, 0)
        actions.addView(playBtn, alp)
        actions.addView(
            dlBtn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        body.addView(actions)

        // Description (expandable)
        val description = try {
            info.description?.content ?: ""
        } catch (t: Throwable) {
            ""
        }
        if (description.isNotBlank()) {
            body.addView(Ui.sectionTitle(this, "Description"))
            val descView = Ui.text(this, description, 13.5f, maxLines = 4)
            var expanded = false
            descView.setOnClickListener {
                expanded = !expanded
                descView.maxLines = if (expanded) Int.MAX_VALUE else 4
            }
            body.addView(descView)
        }

        // Subtitles quick list
        val subtitles = info.subtitles.orEmpty()
        if (subtitles.isNotEmpty()) {
            body.addView(Ui.sectionTitle(this, "Subtitles"))
            body.addView(
                Ui.text(
                    this,
                    subtitles.joinToString(", ") { it.displayLanguageName ?: "?" } +
                        " — available inside the Download sheet.",
                    12.5f, color = Ui.subtextColor(this)
                )
            )
        }

        // Related
        val related = ExtractorHelper.relatedOf(info)
        if (related.isNotEmpty()) {
            body.addView(Ui.sectionTitle(this, "Related — সম্পর্কিত"))
            related.take(15).forEach { item ->
                body.addView(
                    Rows.videoRow(this, item,
                        onClick = { Rows.openItem(this, it) },
                        onDownload = { Rows.downloadItem(this, it) })
                )
            }
        }
        col.addView(body)
        scroll.addView(col)
        setContentView(scroll)
    }

    private fun playInApp(info: StreamInfo) {
        val playable = ExtractorHelper.playableUrl(info)
        if (playable == null) {
            Ui.toast(this, "No playable stream found")
            return
        }
        val queueItem = LibraryItem(
            taskId = "stream",
            name = info.name ?: "Video",
            uriString = playable,
            sizeBytes = 0,
            dateAdded = System.currentTimeMillis(),
            isAudio = false,
            sourceUrl = pageUrl
        )
        // Queue = this video + related videos (resolved lazily by URL page).
        PlayerActivity.startStreaming(this, queueItem, info.name ?: "Video")
    }

    companion object {
        private const val EXTRA_URL = "url"

        fun start(context: Context, url: String) {
            val intent = Intent(context, VideoPageActivity::class.java)
                .putExtra(EXTRA_URL, url)
            context.startActivity(intent)
        }
    }
}
