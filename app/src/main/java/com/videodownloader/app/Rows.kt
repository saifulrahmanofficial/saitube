package com.videodownloader.app

import android.app.Activity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/** Shared list-row builders for video/audio items across screens. */
object Rows {

    fun videoRow(
        activity: Activity,
        item: VideoItem,
        showDownload: Boolean = true,
        onClick: (VideoItem) -> Unit,
        onDownload: ((VideoItem) -> Unit)? = null
    ): View {
        val row = Ui.horizontal(activity)
        Ui.pad(row, activity, 10, 8, 10, 8)
        row.background = Ui.rippleCard(activity, 14)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(activity, 8)
        row.layoutParams = lp

        val thumb = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(activity, 118), Ui.dp(activity, 68)
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ui.roundedRect(activity, Ui.dividerColor(activity), 10)
        }
        ThumbLoader.load(thumb, item.thumbUrl)
        row.addView(thumb)

        val texts = Ui.vertical(activity)
        texts.setPadding(Ui.dp(activity, 10), 0, 0, 0)
        texts.addView(Ui.text(activity, item.title, 14.5f, bold = true, maxLines = 2))
        val meta = buildString {
            if (item.uploader.isNotEmpty()) append(item.uploader)
            if (item.durationSec > 0) append(" • ").append(FormatUtils.duration(item.durationSec))
            if (item.viewCount >= 0) append(" • ").append(FormatUtils.count(item.viewCount)).append(" views")
            if (item.serviceName.isNotEmpty()) append(" • ").append(item.serviceName)
            if (item.kind == VideoItem.Kind.PLAYLIST) append(" • Playlist")
        }
        texts.addView(Ui.text(activity, meta, 12f, color = Ui.subtextColor(activity), maxLines = 1))
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        if (showDownload && item.kind != VideoItem.Kind.CHANNEL) {
            // Signature element: yellow circle download button, black arrow.
            val dlWrap = android.widget.FrameLayout(activity)
            val size = Ui.dp(activity, 38)
            dlWrap.layoutParams = LinearLayout.LayoutParams(size, size)
            dlWrap.background = Ui.roundedRect(activity, Ui.ACCENT, 19)
            val dl = ImageView(activity).apply {
                setImageResource(R.drawable.ic_download)
                setColorFilter(android.graphics.Color.BLACK)
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    Ui.dp(activity, 19), Ui.dp(activity, 19),
                    android.view.Gravity.CENTER
                )
            }
            dlWrap.addView(dl)
            val wrapOuter = Ui.horizontal(activity)
            Ui.pad(wrapOuter, activity, 8, 4, 2, 4)
            wrapOuter.addView(dlWrap)
            wrapOuter.setOnClickListener { onDownload?.invoke(item) }
            row.addView(wrapOuter)
        }
        row.setOnClickListener { onClick(item) }
        return row
    }

    /** Default row click behaviour shared by search / home / related lists. */
    fun openItem(activity: Activity, item: VideoItem) {
        when (item.kind) {
            VideoItem.Kind.PLAYLIST -> PlaylistPageActivity.start(activity, item.url)
            VideoItem.Kind.CHANNEL -> Ui.toast(activity, "Channels are not browsable in this version")
            else -> VideoPageActivity.start(activity, item.url)
        }
    }

    /** Fetches the stream info then shows the download sheet for an item. */
    fun downloadItem(activity: Activity, item: VideoItem) {
        if (item.kind == VideoItem.Kind.PLAYLIST) {
            PlaylistPageActivity.start(activity, item.url)
            return
        }
        Ui.toast(activity, "Loading formats…")
        Bg.run({ ExtractorHelper.streamInfo(item.url) }) { result ->
            result.onSuccess { info ->
                DownloadSheet.show(activity, ExtractorHelper.streamOptions(info), item.url)
            }.onFailure {
                Ui.toast(activity, "Could not load formats: ${it.message}")
                AppLog.log("rows", "streamInfo failed: ${it.message}")
            }
        }
    }
}
