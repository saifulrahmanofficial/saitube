package com.videodownloader.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView

/** Playlist page: videos with checkboxes + "Download all" in one format. */
class PlaylistPageActivity : Activity() {

    private var playlistUrl: String = ""
    private lateinit var box: LinearLayout
    private val items = ArrayList<VideoItem>()
    private val selected = HashSet<String>()
    private var nextPage: org.schabi.newpipe.extractor.Page? = null
    private var title: String = "Playlist"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        playlistUrl = intent.getStringExtra(EXTRA_URL) ?: ""
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.bg(this))
        box = Ui.vertical(this)
        Ui.pad(box, this, 16, 14, 16, 24)
        box.addView(Ui.text(this, "Loading playlist…", 15f, color = Ui.subtextColor(this)))
        scroll.addView(box)
        setContentView(scroll)
        load()
    }

    private fun load() {
        Bg.run({ ExtractorHelper.playlist(playlistUrl) }) { result ->
            result.onSuccess { page ->
                title = page.title
                items += page.items
                page.items.forEach { selected += it.url }
                nextPage = page.nextPage
                render(page.uploader, page.streamCount)
            }.onFailure {
                box.removeAllViews()
                box.addView(Ui.text(this, "Could not load playlist: ${it.message}", 14f))
            }
        }
    }

    private fun render(uploader: String, count: Long) {
        box.removeAllViews()
        box.addView(Ui.text(this, title, 19f, bold = true))
        box.addView(
            Ui.text(
                this,
                "$uploader • $count videos • ${selected.size} selected",
                12.5f, color = Ui.subtextColor(this)
            )
        )
        val actions = Ui.horizontal(this)
        actions.addView(Ui.accentButton(this, "Download all selected") { askFormat() })
        actions.addView(Ui.ghostButton(this, "Select none") {
            selected.clear()
            render(uploader, count)
        })
        box.addView(actions)

        items.forEach { item ->
            val row = Ui.horizontal(this)
            val check = CheckBox(this).apply {
                isChecked = item.url in selected
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected += item.url else selected -= item.url
                }
            }
            row.addView(check)
            val inner = Rows.videoRow(this, item, showDownload = false,
                onClick = { Rows.openItem(this, it) })
            row.addView(
                inner,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            box.addView(row)
        }

        if (nextPage != null) {
            box.addView(Ui.ghostButton(this, "Load more") {
                val page = nextPage ?: return@ghostButton
                Bg.run({ ExtractorHelper.playlistMore(playlistUrl, page) }) { result ->
                    result.onSuccess { (more, next) ->
                        items += more
                        more.forEach { selected += it.url }
                        nextPage = next
                        render(uploader, count)
                    }.onFailure {
                        Ui.toast(this, "Load more failed: ${it.message}")
                    }
                }
            })
        }
    }

    private fun askFormat() {
        val chosen = items.filter { it.url in selected }
        if (chosen.isEmpty()) {
            Ui.toast(this, "Select at least one video")
            return
        }
        val labels = arrayOf(
            "720p MP4 (or best under it)", "Best quality MP4", "1080p MP4 (or best under it)",
            "Audio only (best)"
        )
        AlertDialog.Builder(this)
            .setTitle("Download ${chosen.size} videos as")
            .setItems(labels) { _, which ->
                val targetHeight = when (which) {
                    0 -> 720
                    2 -> 1080
                    else -> 0
                }
                batchDownload(chosen, targetHeight, audioOnly = which == 3)
            }
            .show()
    }

    private fun batchDownload(chosen: List<VideoItem>, targetHeight: Int, audioOnly: Boolean) {
        Ui.toast(this, "Queueing ${chosen.size} downloads…")
        for (item in chosen) {
            Bg.run({ ExtractorHelper.streamInfo(item.url) }) { result ->
                result.onSuccess { info ->
                    val options = ExtractorHelper.streamOptions(info)
                    val pick = if (audioOnly) {
                        options.firstOrNull { it.kind == StreamOption.Kind.AUDIO }
                    } else {
                        val videos = options.filter {
                            it.kind == StreamOption.Kind.VIDEO && !it.videoOnly
                        }
                        if (targetHeight > 0) {
                            videos.filter { it.height <= targetHeight }
                                .maxByOrNull { it.height }
                                ?: videos.minByOrNull { it.height }
                        } else {
                            videos.maxByOrNull { it.height }
                        } ?: options.firstOrNull { it.kind == StreamOption.Kind.VIDEO }
                    }
                    if (pick != null) {
                        DownloadEngine.enqueue(
                            title = pick.fileNameBase, url = pick.url,
                            fileNameBase = pick.fileNameBase, extension = pick.extension,
                            isAudio = pick.kind == StreamOption.Kind.AUDIO,
                            sourceUrl = item.url, knownSize = pick.sizeBytes
                        )
                    }
                }.onFailure {
                    AppLog.log("playlist", "item failed ${item.url}: ${it.message}")
                }
            }
        }
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    companion object {
        private const val EXTRA_URL = "url"

        fun start(context: Context, url: String) {
            context.startActivity(
                Intent(context, PlaylistPageActivity::class.java).putExtra(EXTRA_URL, url)
            )
        }
    }
}
