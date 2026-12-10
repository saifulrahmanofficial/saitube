package com.videodownloader.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import com.videodownloader.app.Prefs.nightMode

/**
 * Universal search: All / YouTube / SoundCloud tabs, a Video/Music toggle,
 * and multi-select batch download.
 */
class SearchActivity : Activity() {

    private var tab = TAB_ALL
    private var musicMode = false
    private var soundCloudOnly = false
    private lateinit var resultsBox: LinearLayout
    private lateinit var queryInput: EditText
    private lateinit var tabRow: LinearLayout
    private lateinit var toggleRow: LinearLayout
    private val results = ArrayList<VideoItem>()
    private val selected = HashSet<String>()
    private var selectMode = false
    private lateinit var batchBar: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        musicMode = intent.getBooleanExtra(EXTRA_MUSIC, false)
        soundCloudOnly = intent.getBooleanExtra(EXTRA_SC_ONLY, false)
        if (soundCloudOnly) tab = TAB_SOUNDCLOUD
        buildUi()
        CrashLog.showPendingCrash(this)
        intent.getStringExtra(EXTRA_QUERY)?.let {
            queryInput.setText(it)
            doSearch(it)
        }
    }

    private fun buildUi() {
        val root = Ui.vertical(this)
        root.setBackgroundColor(Ui.bg(this))
        Ui.pad(root, this, 14, 12, 14, 0)

        val header = Ui.horizontal(this)
        val back = Ui.icon(this, R.drawable.ic_back, 26)
        back.setOnClickListener { finish() }
        header.addView(back)
        val title = Ui.text(this, "Search & Download", 19f, bold = true)
        title.setPadding(Ui.dp(this, 10), 0, 0, 0)
        header.addView(title)
        root.addView(header)

        // Search field row
        val fieldRow = Ui.horizontal(this)
        fieldRow.background = Ui.roundedRect(
            this, Color.WHITE, 26,
            if (nightMode) 0xFF3A3A3A.toInt() else 0xFFDDDDD5.toInt()
        )
        Ui.pad(fieldRow, this, 14, 0, 6, 0)
        val frLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 52)
        )
        frLp.topMargin = Ui.dp(this, 12)
        fieldRow.layoutParams = frLp
        queryInput = EditText(this).apply {
            hint = "Search to download"
            setSingleLine(true)
            setTextColor(Ui.textColor(this@SearchActivity))
            setHintTextColor(Ui.subtextColor(this@SearchActivity))
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    doSearch(text.toString().trim())
                    true
                } else false
            }
        }
        fieldRow.addView(
            queryInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        )
        val go = Ui.accentButton(this, "Search") { doSearch(queryInput.text.toString().trim()) }
        go.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)
        )
        fieldRow.addView(go)
        root.addView(fieldRow)

        // Video / Music toggle
        toggleRow = Ui.horizontal(this)
        root.addView(toggleRow)
        rebuildToggle()

        // Service tabs
        tabRow = Ui.horizontal(this)
        root.addView(tabRow)
        rebuildTabs()

        batchBar = Ui.horizontal(this)
        batchBar.setBackgroundColor(Ui.ACCENT)
        Ui.pad(batchBar, this, 14, 10, 14, 10)
        batchBar.visibility = View.GONE
        val batchText = Ui.text(this, "", 14f, bold = true, color = Color.BLACK)
        batchBar.addView(
            batchText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        batchBar.tag = batchText
        val batchBtn = Ui.ghostButton(this, "Download selected") { askBatchFormat() }
        batchBar.addView(batchBtn)
        root.addView(batchBar)

        val scroll = ScrollView(this)
        resultsBox = Ui.vertical(this)
        Ui.pad(resultsBox, this, 2, 10, 2, 20)
        scroll.addView(resultsBox)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
        showHint()
    }

    private fun rebuildToggle() {
        toggleRow.removeAllViews()
        fun toggle(label: String, active: Boolean, action: () -> Unit): View {
            val tv = Ui.text(
                this, label, 14f, bold = active,
                color = if (active) Color.BLACK else Ui.subtextColor(this)
            )
            tv.background = Ui.roundedRect(
                this, if (active) Ui.ACCENT else Ui.cardBg(this), 16,
                Ui.dividerColor(this)
            )
            Ui.pad(tv, this, 16, 8, 16, 8)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.marginEnd = Ui.dp(this, 8)
            lp.topMargin = Ui.dp(this, 12)
            tv.layoutParams = lp
            tv.setOnClickListener { action() }
            return tv
        }
        toggleRow.addView(toggle("Video", !musicMode) {
            musicMode = false
            rebuildToggle()
            rerun()
        })
        toggleRow.addView(toggle("Music", musicMode) {
            musicMode = true
            rebuildToggle()
            rerun()
        })
        val selectBtn = Ui.ghostButton(this, if (selectMode) "Done selecting" else "Select") {
            selectMode = !selectMode
            if (!selectMode) selected.clear()
            rebuildToggle()
            renderResults()
            updateBatchBar()
        }
        val slp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        slp.topMargin = Ui.dp(this, 12)
        selectBtn.layoutParams = slp
        toggleRow.addView(selectBtn)
    }

    private fun rebuildTabs() {
        tabRow.removeAllViews()
        val tabs = listOf("All", "YouTube", "SoundCloud")
        tabs.forEachIndexed { index, label ->
            val cell = Ui.vertical(this)
            cell.gravity = Gravity.CENTER_HORIZONTAL
            Ui.pad(cell, this, 14, 8, 14, 0)
            val active = tab == index
            cell.addView(
                Ui.text(
                    this, label, if (active) 16f else 14.5f, bold = active,
                    color = if (active) Ui.textColor(this) else Ui.subtextColor(this)
                )
            )
            val underline = View(this)
            underline.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 4))
            underline.background = Ui.roundedRect(
                this, if (active) Ui.ACCENT else Color.TRANSPARENT, 2
            )
            cell.addView(underline)
            cell.setOnClickListener {
                tab = index
                rebuildTabs()
                rerun()
            }
            tabRow.addView(cell)
        }
    }

    private fun showHint() {
        resultsBox.removeAllViews()
        resultsBox.addView(
            Ui.text(
                this,
                "Type a song or video name and tap Search.\n" +
                    "All = YouTube + SoundCloud together.",
                13.5f, color = Ui.subtextColor(this)
            )
        )
    }

    private fun rerun() {
        val q = queryInput.text.toString().trim()
        if (q.isNotEmpty()) doSearch(q)
    }

    private fun doSearch(query: String) {
        if (query.isEmpty()) {
            Ui.toast(this, "Type something to search")
            return
        }
        resultsBox.removeAllViews()
        resultsBox.addView(Ui.text(this, "Searching…", 14f, color = Ui.subtextColor(this)))
        val wantYouTube = tab == TAB_ALL || tab == TAB_YOUTUBE
        val wantSoundCloud = tab == TAB_ALL || tab == TAB_SOUNDCLOUD
        Bg.run({
            val out = ArrayList<VideoItem>()
            if (wantYouTube) {
                runCatching { ExtractorHelper.searchYouTube(query, musicMode) }
                    .onSuccess { out += it }
                    .onFailure { AppLog.log("search", "youtube failed: ${it.message}") }
            }
            if (wantSoundCloud) {
                runCatching { ExtractorHelper.searchSoundCloud(query) }
                    .onSuccess { out += it }
                    .onFailure { AppLog.log("search", "soundcloud failed: ${it.message}") }
            }
            out
        }) { result ->
            results.clear()
            result.onSuccess { results += it }
                .onFailure { Ui.toast(this, "Search failed: ${it.message}") }
            renderResults()
        }
    }

    private fun renderResults() {
        resultsBox.removeAllViews()
        if (results.isEmpty()) {
            resultsBox.addView(
                Ui.text(this, "No results. Try another search.", 14f, color = Ui.subtextColor(this))
            )
            return
        }
        for (item in results) {
            if (selectMode && item.kind == VideoItem.Kind.VIDEO || selectMode && item.kind == VideoItem.Kind.AUDIO) {
                resultsBox.addView(selectableRow(item))
            } else {
                resultsBox.addView(
                    Rows.videoRow(this, item,
                        onClick = { Rows.openItem(this, it) },
                        onDownload = { Rows.downloadItem(this, it) })
                )
            }
        }
    }

    private fun selectableRow(item: VideoItem): View {
        val row = Ui.horizontal(this)
        val check = CheckBox(this).apply {
            isChecked = item.url in selected
            setOnCheckedChangeListener { _, checked ->
                if (checked) selected += item.url else selected -= item.url
                updateBatchBar()
            }
        }
        row.addView(check)
        val inner = Rows.videoRow(this, item, showDownload = false,
            onClick = {
                check.isChecked = !check.isChecked
            })
        row.addView(
            inner,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        return row
    }

    private fun updateBatchBar() {
        val text = batchBar.tag as? android.widget.TextView
        text?.text = "${selected.size} selected"
        batchBar.visibility = if (selectMode && selected.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun askBatchFormat() {
        val chosen = results.filter { it.url in selected }
        if (chosen.isEmpty()) return
        val labels = arrayOf("720p MP4 (or best under it)", "Best quality MP4", "Audio only (best)")
        AlertDialog.Builder(this)
            .setTitle("Batch download ${chosen.size} items")
            .setItems(labels) { _, which ->
                batchDownload(chosen, which)
            }
            .show()
    }

    private fun batchDownload(items: List<VideoItem>, mode: Int) {
        Ui.toast(this, "Queueing ${items.size} downloads…")
        for (item in items) {
            Bg.run({ ExtractorHelper.streamInfo(item.url) }) { result ->
                result.onSuccess { info ->
                    val options = ExtractorHelper.streamOptions(info)
                    val pick = when (mode) {
                        2 -> options.firstOrNull { it.kind == StreamOption.Kind.AUDIO }
                        0 -> options.filter {
                            it.kind == StreamOption.Kind.VIDEO && !it.videoOnly
                        }.minByOrNull { kotlin.math.abs(it.height - 720) }
                            ?: options.firstOrNull { it.kind == StreamOption.Kind.VIDEO }
                        else -> options.firstOrNull {
                            it.kind == StreamOption.Kind.VIDEO && !it.videoOnly
                        } ?: options.firstOrNull()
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
                    AppLog.log("search", "batch item failed ${item.url}: ${it.message}")
                }
            }
        }
        startActivity(Intent(this, DownloadsActivity::class.java))
    }

    companion object {
        private const val TAB_ALL = 0
        private const val TAB_YOUTUBE = 1
        private const val TAB_SOUNDCLOUD = 2
        private const val EXTRA_MUSIC = "music"
        private const val EXTRA_SC_ONLY = "soundcloud_only"
        private const val EXTRA_QUERY = "query"

        fun start(context: Context, music: Boolean, soundCloudOnly: Boolean = false,
                  initialQuery: String? = null) {
            val intent = Intent(context, SearchActivity::class.java).apply {
                putExtra(EXTRA_MUSIC, music)
                putExtra(EXTRA_SC_ONLY, soundCloudOnly)
                if (initialQuery != null) putExtra(EXTRA_QUERY, initialQuery)
            }
            context.startActivity(intent)
        }
    }
}
