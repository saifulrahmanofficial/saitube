package com.videodownloader.app

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.videodownloader.app.Prefs.defaultQuality

/**
 * The download sheet: a bottom-panel style dialog listing every stream the
 * extractor returned — progressive video first, then video-only (labelled
 * honestly), audio with real bitrates, and subtitles. Sizes are probed in
 * the background (1-byte ranged request) and filled in when known.
 */
object DownloadSheet {

    fun show(activity: Activity, options: List<StreamOption>, sourceUrl: String) {
        if (options.isEmpty()) {
            Ui.toast(activity, "No downloadable streams found for this video")
            return
        }
        val root = Ui.vertical(activity)
        Ui.pad(root, activity, 16, 12, 16, 8)
        root.addView(Ui.text(activity, "Download", 19f, bold = true))
        root.addView(
            Ui.text(
                activity,
                "সব ফরম্যাট — All formats offered by the source",
                12.5f, color = Ui.subtextColor(activity)
            )
        )

        val content = Ui.vertical(activity)
        val preferredHeight = activity.defaultQuality
        var preferredMarked = false

        fun addSection(title: String, items: List<StreamOption>) {
            if (items.isEmpty()) return
            content.addView(Ui.sectionTitle(activity, title))
            for (option in items) {
                content.addView(optionRow(activity, option, sourceUrl))
                if (option.kind == StreamOption.Kind.VIDEO && !option.videoOnly &&
                    preferredHeight > 0 && option.height == preferredHeight && !preferredMarked
                ) {
                    preferredMarked = true
                }
            }
        }

        addSection(
            "Video — with audio",
            options.filter { it.kind == StreamOption.Kind.VIDEO && !it.videoOnly }
        )
        addSection(
            "Video only — no audio track",
            options.filter { it.kind == StreamOption.Kind.VIDEO && it.videoOnly }
        )
        addSection(
            "Audio — অডিও",
            options.filter { it.kind == StreamOption.Kind.AUDIO }
        )
        addSection(
            "Subtitles — সাবটাইটেল",
            options.filter { it.kind == StreamOption.Kind.SUBTITLE }
        )

        val scroll = ScrollView(activity).apply { addView(content) }
        val container = Ui.vertical(activity)
        container.addView(root)
        container.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(activity, 460)
            )
        )
        container.setBackgroundColor(Ui.bg(activity))

        AlertDialog.Builder(activity)
            .setView(container)
            .setNegativeButton("Close", null)
            .show()
    }

    /** Shows a sheet for raw detected media URLs (built-in browser). */
    fun showDetected(activity: Activity, urls: List<String>) {
        if (urls.isEmpty()) {
            Ui.toast(activity, "No media detected on this page yet")
            return
        }
        val options = urls.map { url ->
            val ext = url.substringBefore('?').substringAfterLast('.', "mp4").lowercase()
            StreamOption(
                kind = if (FormatUtils.isAudioExtension(ext)) StreamOption.Kind.AUDIO
                else StreamOption.Kind.VIDEO,
                label = url.substringAfterLast('/').take(60),
                detail = ext.uppercase(),
                url = url,
                extension = ext,
                fileNameBase = FormatUtils.safeFileName(
                    url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.'),
                    "media"
                )
            )
        }
        show(activity, options, "")
    }

    private fun optionRow(
        activity: Activity, option: StreamOption, sourceUrl: String
    ): View {
        val row = Ui.horizontal(activity)
        Ui.pad(row, activity, 12, 10, 12, 10)
        row.background = Ui.rippleCard(activity, 14)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = Ui.dp(activity, 8)
        row.layoutParams = lp

        val iconRes = when (option.kind) {
            StreamOption.Kind.VIDEO -> R.drawable.ic_video
            StreamOption.Kind.AUDIO -> R.drawable.ic_music
            StreamOption.Kind.SUBTITLE -> R.drawable.ic_subtitle
        }
        row.addView(Ui.icon(activity, iconRes, 26))

        val texts = Ui.vertical(activity)
        val leftPad = Ui.dp(activity, 10)
        texts.setPadding(leftPad, 0, 0, 0)
        val sizeText = Ui.text(
            activity, "size …", 12f, color = Ui.subtextColor(activity)
        )
        texts.addView(Ui.text(activity, option.label, 15f, bold = true))
        val detail = option.detail
        texts.addView(
            Ui.text(
                activity,
                if (detail.isNotEmpty()) "$detail • ${option.extension.uppercase()}" else option.extension.uppercase(),
                12.5f, color = Ui.subtextColor(activity)
            )
        )
        texts.addView(sizeText)
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        // Signature element: small yellow circle button with a black arrow.
        val dlCircle = android.widget.FrameLayout(activity)
        val circleSize = Ui.dp(activity, 40)
        dlCircle.layoutParams = LinearLayout.LayoutParams(circleSize, circleSize)
        dlCircle.background = Ui.roundedRect(activity, Ui.ACCENT, 20)
        val dlIcon = android.widget.ImageView(activity).apply {
            setImageResource(R.drawable.ic_download)
            setColorFilter(android.graphics.Color.BLACK)
            layoutParams = android.widget.FrameLayout.LayoutParams(
                Ui.dp(activity, 20), Ui.dp(activity, 20),
                android.view.Gravity.CENTER
            )
        }
        dlCircle.addView(dlIcon)
        row.addView(dlCircle)

        if (option.sizeBytes > 0) {
            sizeText.text = FormatUtils.size(option.sizeBytes)
        } else {
            Bg.run({ ExtractorHelper.probeSize(option.url) }) { result ->
                val size = result.getOrDefault(-1L)
                if (size > 0) sizeText.text = FormatUtils.size(size)
                else sizeText.text = "size unknown"
            }
        }

        row.setOnClickListener {
            DownloadEngine.enqueue(
                title = option.fileNameBase,
                url = option.url,
                fileNameBase = option.fileNameBase,
                extension = option.extension,
                isAudio = option.kind == StreamOption.Kind.AUDIO,
                isSubtitle = option.kind == StreamOption.Kind.SUBTITLE,
                sourceUrl = sourceUrl,
                knownSize = option.sizeBytes
            )
            Ui.toast(activity, "Download started: ${option.fileNameBase}.${option.extension}")
            AppLog.log("sheet", "enqueued ${option.label} ${option.extension}")
            activity.startActivity(
                android.content.Intent(activity, DownloadsActivity::class.java)
            )
        }
        return row
    }
}
