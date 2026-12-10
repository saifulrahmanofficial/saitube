package com.videodownloader.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.videodownloader.app.Prefs.continuousPlay
import com.videodownloader.app.Prefs.defaultQuality
import com.videodownloader.app.Prefs.maxParallel
import com.videodownloader.app.Prefs.nightMode
import com.videodownloader.app.Prefs.wifiOnly

/**
 * The Saitube shell, matching the reference home layout: pastel collage hero,
 * top text tabs (Search | YouTube | Music | More) with a yellow underline,
 * big yellow wordmark, giant rounded search pill, and a 3-item bottom bar
 * (Download / Play / Settings).
 */
class MainActivity : Activity() {

    private enum class Section { HOME, LIBRARY, SETTINGS }

    private var section = Section.HOME
    private var topTab = 0 // 0 Search, 1 YouTube, 2 Music, 3 More
    private lateinit var contentHost: FrameLayout
    private lateinit var heroBox: LinearLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private var clipboardBanner: TextView? = null
    private var clipboardUrl: String? = null
    private var librarySort = LibraryHelper.Sort.DATE
    private var libraryAudio = false
    private val engineListener: (List<DownloadTask>) -> Unit = {
        if (section == Section.LIBRARY) showSection(Section.LIBRARY)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        buildShell()
        CrashLog.showPendingCrash(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        checkClipboard()
        DownloadEngine.addListener(engineListener)
    }

    override fun onPause() {
        DownloadEngine.removeListener(engineListener)
        super.onPause()
    }

    // ------------------------------------------------------------- shell

    private fun buildShell() {
        val root = Ui.vertical(this)
        root.setBackgroundColor(Ui.bg(this))

        // Header: collage background + tab row (+ hero on the Search tab)
        val header = FrameLayout(this)
        val collage = CollageView(this)
        header.addView(
            collage,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        heroBox = Ui.vertical(this)
        tabRow = buildTabRow()
        heroBox.addView(tabRow)
        header.addView(heroBox)
        root.addView(header)

        contentHost = FrameLayout(this)
        root.addView(
            contentHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        bottomBar = buildBottomBar()
        root.addView(bottomBar)
        setContentView(root)
        showSection(Section.HOME)
    }

    private fun buildTabRow(): LinearLayout {
        val row = Ui.horizontal(this)
        row.gravity = Gravity.CENTER
        Ui.pad(row, this, 8, 14, 8, 6)
        val labels = listOf("Search", "YouTube", "Music", "More")
        labels.forEachIndexed { index, label ->
            val cell = Ui.vertical(this)
            cell.gravity = Gravity.CENTER_HORIZONTAL
            Ui.pad(cell, this, 14, 4, 14, 0)
            val tv = Ui.text(
                this, label, if (index == topTab) 17f else 15.5f,
                bold = index == topTab,
                color = if (index == topTab) Ui.textColor(this) else Ui.subtextColor(this)
            )
            cell.addView(tv)
            val underline = View(this)
            underline.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 4))
            underline.background = Ui.roundedRect(
                this, if (index == topTab) Ui.ACCENT else Color.TRANSPARENT, 2
            )
            cell.addView(underline)
            cell.setOnClickListener {
                topTab = index
                section = Section.HOME
                refreshChrome()
                showSection(Section.HOME)
            }
            row.addView(cell)
        }
        return row
    }

    private fun buildHero(): View {
        val hero = Ui.vertical(this)
        hero.gravity = Gravity.CENTER_HORIZONTAL
        Ui.pad(hero, this, 24, 6, 24, 18)

        val wordmark = TextView(this).apply {
            text = "Saitube"
            setTextColor(Ui.ACCENT)
            textSize = 44f
            typeface = Typeface.create("sans-serif-rounded", Typeface.BOLD)
            gravity = Gravity.CENTER
            setShadowLayer(3f, 0f, 1f, 0x22000000)
        }
        hero.addView(wordmark)
        hero.addView(
            Ui.text(
                this, "যেকোনো ভিডিও ও গান ডাউনলোড করুন — Download any video & music",
                12.5f, color = Ui.subtextColor(this)
            ).apply { gravity = Gravity.CENTER }
        )

        // Giant rounded search pill
        val pill = Ui.horizontal(this)
        pill.background = Ui.roundedRect(
            this, Color.WHITE, 30,
            if (nightMode) 0xFF3A3A3A.toInt() else 0xFFDDDDD5.toInt()
        )
        Ui.pad(pill, this, 16, 0, 6, 0)
        val pillLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)
        )
        pillLp.topMargin = Ui.dp(this, 14)
        pill.layoutParams = pillLp
        pill.addView(Ui.icon(this, R.drawable.ic_download, 22, Ui.subtextColor(this)))
        val hint = Ui.text(
            this, "Search to download", 16f, color = Ui.subtextColor(this)
        )
        hint.setPadding(Ui.dp(this, 10), 0, 0, 0)
        pill.addView(
            hint,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val circle = FrameLayout(this)
        val circleSize = Ui.dp(this, 44)
        circle.layoutParams = LinearLayout.LayoutParams(circleSize, circleSize)
        circle.background = Ui.roundedRect(this, Ui.ACCENT, 22)
        val mag = ImageView(this).apply {
            setImageResource(R.drawable.ic_search)
            setColorFilter(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                Ui.dp(this@MainActivity, 22), Ui.dp(this@MainActivity, 22),
                Gravity.CENTER
            )
        }
        circle.addView(mag)
        pill.addView(circle)
        pill.setOnClickListener { SearchActivity.start(this, music = topTab == 2) }
        hero.addView(pill)
        return hero
    }

    private fun buildBottomBar(): LinearLayout {
        val bar = Ui.horizontal(this)
        bar.setBackgroundColor(if (nightMode) 0xFF1A1A1A.toInt() else Color.WHITE)
        Ui.pad(bar, this, 12, 8, 12, 10)
        bar.elevation = Ui.dp(this, 6).toFloat()
        fun cell(iconRes: Int, label: String, target: Section): LinearLayout {
            val c = Ui.vertical(this)
            c.gravity = Gravity.CENTER_HORIZONTAL
            val selected = section == target
            c.addView(
                Ui.icon(
                    this, iconRes, 24,
                    if (selected) Ui.textColor(this) else Ui.subtextColor(this)
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        Ui.dp(this@MainActivity, 24), Ui.dp(this@MainActivity, 24)
                    )
                }
            )
            c.addView(
                Ui.text(
                    this, label, 12.5f, bold = selected,
                    color = if (selected) Ui.textColor(this) else Ui.subtextColor(this)
                )
            )
            c.setOnClickListener { showSection(target) }
            return c
        }
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        bar.addView(cell(R.drawable.ic_search, "Download", Section.HOME), lp)
        bar.addView(cell(R.drawable.ic_play_screen, "Play", Section.LIBRARY), lp)
        bar.addView(cell(R.drawable.ic_settings, "Settings", Section.SETTINGS), lp)
        return bar
    }

    private fun refreshChrome() {
        // Rebuild tab row (selection state) and bottom bar.
        val parent = tabRow.parent as? LinearLayout ?: return
        val index = parent.indexOfChild(tabRow)
        val fresh = buildTabRow()
        parent.removeViewAt(index)
        parent.addView(fresh, index)
        tabRow = fresh
        val root = bottomBar.parent as? LinearLayout ?: return
        val bIndex = root.indexOfChild(bottomBar)
        val freshBar = buildBottomBar()
        root.removeViewAt(bIndex)
        root.addView(freshBar, bIndex)
        bottomBar = freshBar
    }

    private fun showSection(target: Section) {
        section = target
        // Hero only exists on the Search top tab of the home section.
        heroBox.removeAllViews()
        heroBox.addView(tabRow)
        if (target == Section.HOME && topTab == 0) {
            heroBox.addView(buildHero())
        }
        (tabRow.parent as? LinearLayout)?.let { /* tab row already placed */ }
        contentHost.removeAllViews()
        val content = when (target) {
            Section.HOME -> when (topTab) {
                0 -> homeContent()
                1 -> youtubeContent()
                2 -> musicContent()
                else -> moreContent()
            }
            Section.LIBRARY -> libraryContent()
            Section.SETTINGS -> settingsContent()
        }
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.bg(this))
        scroll.addView(content)
        contentHost.addView(scroll)
        refreshChrome()
    }

    // ------------------------------------------------------------- Search tab (hero home)

    private fun homeContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 6, 16, 20)

        clipboardBanner = Ui.text(this, "", 14f, bold = true, color = Color.BLACK).apply {
            background = Ui.roundedRect(this@MainActivity, Ui.ACCENT, 12)
            Ui.pad(this, this@MainActivity, 14, 12, 14, 12)
            visibility = View.GONE
            setOnClickListener { clipboardUrl?.let { routeLink(it) } }
        }
        col.addView(clipboardBanner)

        // Paste link card
        val pasteCard = Ui.vertical(this)
        pasteCard.background = Ui.card(this)
        Ui.pad(pasteCard, this, 14, 12, 14, 12)
        val pasteLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        pasteLp.topMargin = Ui.dp(this, 10)
        pasteCard.layoutParams = pasteLp
        pasteCard.addView(Ui.text(this, "Paste a link", 16f, bold = true))
        pasteCard.addView(
            Ui.text(
                this, "YouTube, SoundCloud, Facebook, Instagram, TikTok…",
                12.5f, color = Ui.subtextColor(this)
            )
        )
        val inputRow = Ui.horizontal(this)
        val input = EditText(this).apply {
            hint = "https://…"
            setSingleLine(true)
            setTextColor(Ui.textColor(this@MainActivity))
            setHintTextColor(Ui.subtextColor(this@MainActivity))
        }
        inputRow.addView(
            input,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val pasteBtn = Ui.accentButton(this, "Paste") {
            val cm = getSystemService(ClipboardManager::class.java)
            val clip = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            input.setText(clip)
        }
        inputRow.addView(pasteBtn)
        pasteCard.addView(inputRow)
        pasteCard.addView(
            Ui.accentButton(this, "Download from link") {
                val value = input.text.toString().trim()
                if (value.isEmpty()) Ui.toast(this, "Paste a link first")
                else routeLink(value)
            }
        )
        col.addView(pasteCard)

        // Site shortcut tiles
        col.addView(Ui.sectionTitle(this, "Sites — সাইট"))
        col.addView(siteTiles())

        // Trending
        col.addView(Ui.sectionTitle(this, "Trending on YouTube — ট্রেন্ডিং"))
        val trendingBox = Ui.vertical(this)
        trendingBox.addView(
            Ui.text(this, "Loading trending…", 13f, color = Ui.subtextColor(this))
        )
        col.addView(trendingBox)
        Bg.run({ ExtractorHelper.trending() }) { result ->
            trendingBox.removeAllViews()
            result.onSuccess { items ->
                if (items.isEmpty()) {
                    trendingBox.addView(Ui.text(this, "Nothing loaded — check connection", 13f))
                }
                items.take(12).forEach { item ->
                    trendingBox.addView(
                        Rows.videoRow(this, item,
                            onClick = { Rows.openItem(this, it) },
                            onDownload = { Rows.downloadItem(this, it) })
                    )
                }
            }.onFailure {
                trendingBox.addView(
                    Ui.text(
                        this, "Trending failed: ${it.message}",
                        13f, color = Ui.subtextColor(this)
                    )
                )
            }
        }
        return col
    }

    private data class SiteTile(
        val label: String, val icon: Int, val brand: Int, val pastel: Int,
        val action: () -> Unit
    )

    private fun siteTiles(): View {
        val tiles = listOf(
            SiteTile("YouTube", R.drawable.ic_youtube, 0xFFFF0000.toInt(), 0xFFFFE9E9.toInt()) {
                BrowserActivity.open(this, "https://m.youtube.com")
            },
            SiteTile("Facebook", R.drawable.ic_facebook, 0xFF1877F2.toInt(), 0xFFE7F0FE.toInt()) {
                BrowserActivity.open(this, "https://m.facebook.com")
            },
            SiteTile("Instagram", R.drawable.ic_instagram, 0xFFE1306C.toInt(), 0xFFFDE9F2.toInt()) {
                BrowserActivity.open(this, "https://www.instagram.com")
            },
            SiteTile("TikTok", R.drawable.ic_tiktok, 0xFF111111.toInt(), 0xFFEDEDED.toInt()) {
                BrowserActivity.open(this, "https://www.tiktok.com")
            },
            SiteTile("WhatsApp Status", R.drawable.ic_whatsapp, 0xFF25D366.toInt(), 0xFFE6F9ED.toInt()) {
                startActivity(Intent(this, StatusSaverActivity::class.java))
            },
            SiteTile("Twitter / X", R.drawable.ic_twitter, 0xFF111111.toInt(), 0xFFEDEDED.toInt()) {
                BrowserActivity.open(this, "https://x.com")
            },
            SiteTile("Dailymotion", R.drawable.ic_dailymotion, 0xFF333399.toInt(), 0xFFE9E9F7.toInt()) {
                BrowserActivity.open(this, "https://www.dailymotion.com")
            },
            SiteTile("Vimeo", R.drawable.ic_vimeo, 0xFF17B3E8.toInt(), 0xFFE5F6FD.toInt()) {
                BrowserActivity.open(this, "https://vimeo.com")
            },
            SiteTile("Browser", R.drawable.ic_browser, 0xFF555555.toInt(), 0xFFF0F0F0.toInt()) {
                BrowserActivity.open(this, "https://duckduckgo.com")
            }
        )
        val grid = Ui.vertical(this)
        tiles.chunked(3).forEach { rowTiles ->
            val row = Ui.horizontal(this)
            for (tile in rowTiles) {
                val cell = Ui.vertical(this)
                cell.gravity = Gravity.CENTER_HORIZONTAL
                Ui.pad(cell, this, 6, 10, 6, 10)
                cell.background = Ui.rippleCard(this, 14)
                val iconWrap = FrameLayout(this)
                val sz = Ui.dp(this, 46)
                iconWrap.layoutParams = LinearLayout.LayoutParams(sz, sz)
                iconWrap.background = Ui.roundedRect(
                    this,
                    if (nightMode) 0xFF2A2A2A.toInt() else tile.pastel, 14
                )
                val iv = ImageView(this).apply {
                    setImageResource(tile.icon)
                    setColorFilter(tile.brand)
                    layoutParams = FrameLayout.LayoutParams(
                        Ui.dp(this@MainActivity, 26), Ui.dp(this@MainActivity, 26),
                        Gravity.CENTER
                    )
                }
                iconWrap.addView(iv)
                cell.addView(iconWrap)
                cell.addView(
                    Ui.text(this, tile.label, 11.5f, color = Ui.subtextColor(this))
                        .apply { gravity = Gravity.CENTER }
                )
                cell.setOnClickListener { tile.action() }
                row.addView(
                    cell,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
            repeat(3 - rowTiles.size) {
                row.addView(
                    View(this),
                    LinearLayout.LayoutParams(0, 1, 1f)
                )
            }
            grid.addView(row)
        }
        return grid
    }

    // ------------------------------------------------------------- YouTube tab

    private fun youtubeContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 8, 16, 20)
        col.addView(Ui.text(this, "YouTube", 20f, bold = true))
        col.addView(
            Ui.text(
                this, "ট্রেন্ডিং ও সার্চ — Trending and search",
                12.5f, color = Ui.subtextColor(this)
            )
        )
        col.addView(Ui.accentButton(this, "Search YouTube") {
            SearchActivity.start(this, music = false)
        }.apply {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this@MainActivity, 10)
            layoutParams = lp
        })
        val box = Ui.vertical(this)
        box.addView(Ui.text(this, "Loading trending…", 13f, color = Ui.subtextColor(this)))
        col.addView(box)
        Bg.run({ ExtractorHelper.trending() }) { result ->
            box.removeAllViews()
            result.onSuccess { items ->
                items.take(20).forEach { item ->
                    box.addView(
                        Rows.videoRow(this, item,
                            onClick = { Rows.openItem(this, it) },
                            onDownload = { Rows.downloadItem(this, it) })
                    )
                }
            }.onFailure {
                box.addView(Ui.text(this, "Failed: ${it.message}", 13f))
            }
        }
        return col
    }

    // ------------------------------------------------------------- Music tab

    private fun musicContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 8, 16, 20)
        col.addView(Ui.text(this, "Music", 20f, bold = true))
        col.addView(
            Ui.text(
                this, "গান খুঁজুন, ডাউনলোড করুন, লিরিক্সসহ শুনুন — Search, download and listen with lyrics",
                12.5f, color = Ui.subtextColor(this)
            )
        )
        fun bigCard(icon: Int, title: String, sub: String, action: () -> Unit): View {
            val row = Ui.horizontal(this)
            row.background = Ui.rippleCard(this, 16)
            Ui.pad(row, this, 14, 14, 14, 14)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this, 10)
            row.layoutParams = lp
            row.addView(Ui.icon(this, icon, 30))
            val texts = Ui.vertical(this)
            texts.setPadding(Ui.dp(this, 12), 0, 0, 0)
            texts.addView(Ui.text(this, title, 16f, bold = true))
            texts.addView(Ui.text(this, sub, 12.5f, color = Ui.subtextColor(this)))
            row.addView(texts)
            row.setOnClickListener { action() }
            return row
        }
        col.addView(bigCard(R.drawable.ic_youtube, "YouTube Music search", "Songs from YouTube (Music filter)") {
            SearchActivity.start(this, music = true)
        })
        col.addView(bigCard(R.drawable.ic_soundcloud, "SoundCloud search", "Tracks from SoundCloud") {
            SearchActivity.start(this, music = true, soundCloudOnly = true)
        })
        col.addView(bigCard(R.drawable.ic_playlist, "My playlists", "Playlists made from your downloads") {
            showSection(Section.LIBRARY)
            libraryAudio = true
            showSection(Section.LIBRARY)
        })
        col.addView(
            Ui.text(
                this,
                "Tip: downloaded songs automatically look up synced lyrics (LRCLIB) " +
                    "and show them in the music player.",
                12.5f, color = Ui.subtextColor(this)
            ).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = Ui.dp(this@MainActivity, 14)
                layoutParams = lp
            }
        )
        return col
    }

    // ------------------------------------------------------------- More tab

    private fun moreContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 8, 16, 20)
        col.addView(Ui.text(this, "More tools", 20f, bold = true))
        data class Tool(val label: String, val sub: String, val icon: Int, val action: () -> Unit)
        val tools = listOf(
            Tool("Built-in Browser", "Browse sites, auto-detect videos", R.drawable.ic_browser) {
                BrowserActivity.open(this, "https://duckduckgo.com")
            },
            Tool("Downloads Manager", "Progress, pause, resume, retry", R.drawable.ic_download) {
                startActivity(Intent(this, DownloadsActivity::class.java))
            },
            Tool("WhatsApp Status Saver", "Save status photos & videos", R.drawable.ic_whatsapp) {
                startActivity(Intent(this, StatusSaverActivity::class.java))
            },
            Tool("Vault", "PIN-protected private downloads", R.drawable.ic_lock) {
                startActivity(Intent(this, VaultActivity::class.java))
            },
            Tool("Playlist Download", "Download a whole YouTube playlist", R.drawable.ic_playlist) {
                askPlaylistUrl()
            },
            Tool("Console", "App log for troubleshooting", R.drawable.ic_console) {
                startActivity(Intent(this, ConsoleActivity::class.java))
            }
        )
        tools.chunked(2).forEach { pair ->
            val row = Ui.horizontal(this)
            for (tool in pair) {
                val cell = Ui.vertical(this)
                cell.background = Ui.rippleCard(this, 16)
                Ui.pad(cell, this, 14, 14, 14, 14)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginEnd = Ui.dp(this, 8)
                lp.topMargin = Ui.dp(this, 8)
                cell.layoutParams = lp
                cell.addView(Ui.icon(this, tool.icon, 28))
                cell.addView(Ui.text(this, tool.label, 14.5f, bold = true))
                cell.addView(Ui.text(this, tool.sub, 11.5f, color = Ui.subtextColor(this)))
                cell.setOnClickListener { tool.action() }
                row.addView(cell)
            }
            if (pair.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            col.addView(row)
        }
        // Night mode quick toggle
        val nightRow = Ui.horizontal(this)
        nightRow.background = Ui.card(this)
        Ui.pad(nightRow, this, 14, 12, 14, 12)
        val nlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        nlp.topMargin = Ui.dp(this, 14)
        nightRow.layoutParams = nlp
        nightRow.addView(Ui.icon(this, R.drawable.ic_moon, 24))
        val nt = Ui.text(this, "Night mode", 15f, bold = true)
        nt.setPadding(Ui.dp(this, 10), 0, 0, 0)
        nightRow.addView(
            nt, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        val sw = Switch(this).apply {
            isChecked = nightMode
            setOnCheckedChangeListener { _, checked ->
                nightMode = checked
                recreate()
            }
        }
        nightRow.addView(sw)
        col.addView(nightRow)
        return col
    }

    private fun askPlaylistUrl() {
        val input = EditText(this).apply {
            hint = "YouTube playlist link"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Playlist download")
            .setView(input)
            .setPositiveButton("Open") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isNotEmpty()) PlaylistPageActivity.start(this, url)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------- Library (Play)

    private fun libraryContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 10, 16, 20)
        col.addView(Ui.text(this, "Library — লাইব্রেরি", 20f, bold = true))
        val all = DownloadEngine.libraryItems()
        col.addView(
            Ui.text(
                this, LibraryHelper.storageLine(all),
                12.5f, color = Ui.subtextColor(this)
            )
        )

        // Filter + sort row
        val controls = Ui.horizontal(this)
        val videosBtn = Ui.ghostButton(this, "Videos") {
            libraryAudio = false
            showSection(Section.LIBRARY)
        }
        val audioBtn = Ui.ghostButton(this, "Music") {
            libraryAudio = true
            showSection(Section.LIBRARY)
        }
        val sortBtn = Ui.ghostButton(this, "Sort: ${librarySort.name.lowercase()}") {
            val names = arrayOf("Date", "Size", "Name")
            AlertDialog.Builder(this)
                .setTitle("Sort library")
                .setItems(names) { _, which ->
                    librarySort = LibraryHelper.Sort.values()[which]
                    showSection(Section.LIBRARY)
                }
                .show()
        }
        val clp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        clp.marginEnd = Ui.dp(this, 6)
        controls.addView(videosBtn, clp)
        controls.addView(audioBtn, clp)
        controls.addView(sortBtn, clp)
        col.addView(controls)

        val items = LibraryHelper.sorted(
            all.filter { it.isAudio == libraryAudio }, librarySort
        )
        if (items.isEmpty()) {
            col.addView(
                Ui.text(
                    this,
                    if (libraryAudio) "No downloaded songs yet.\nগান ডাউনলোড করলে এখানে আসবে।"
                    else "No downloaded videos yet.\nভিডিও ডাউনলোড করলে এখানে আসবে।",
                    14f, color = Ui.subtextColor(this)
                ).apply {
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.topMargin = Ui.dp(this@MainActivity, 20)
                    layoutParams = lp
                }
            )
        }
        items.forEachIndexed { index, item ->
            col.addView(libraryRow(item, items, index))
        }

        if (libraryAudio) {
            col.addView(Ui.sectionTitle(this, "Playlists — প্লেলিস্ট"))
            val newBtn = Ui.accentButton(this, "New playlist") {
                val input = EditText(this).apply { hint = "Playlist name" }
                AlertDialog.Builder(this)
                    .setTitle("New playlist")
                    .setView(input)
                    .setPositiveButton("Create") { _, _ ->
                        val name = input.text.toString().trim()
                        if (name.isNotEmpty()) {
                            PlaylistStore.create(this, name)
                            showSection(Section.LIBRARY)
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            col.addView(newBtn)
            PlaylistStore.all(this).forEach { playlist ->
                val row = Ui.horizontal(this)
                row.background = Ui.rippleCard(this, 14)
                Ui.pad(row, this, 12, 12, 12, 12)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = Ui.dp(this, 8)
                row.layoutParams = lp
                row.addView(Ui.icon(this, R.drawable.ic_playlist, 26))
                val texts = Ui.vertical(this)
                texts.setPadding(Ui.dp(this, 10), 0, 0, 0)
                texts.addView(Ui.text(this, playlist.name, 15f, bold = true))
                texts.addView(
                    Ui.text(
                        this, "${playlist.trackIds.size} tracks",
                        12f, color = Ui.subtextColor(this)
                    )
                )
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.setOnClickListener {
                    val tracks = playlist.trackIds.mapNotNull { id ->
                        all.find { it.taskId == id }
                    }
                    if (tracks.isEmpty()) {
                        Ui.toast(this, "This playlist has no downloaded tracks yet")
                    } else {
                        MusicPlayerActivity.start(this, tracks, 0)
                    }
                }
                row.setOnLongClickListener {
                    AlertDialog.Builder(this)
                        .setTitle(playlist.name)
                        .setItems(arrayOf("Delete playlist")) { _, _ ->
                            PlaylistStore.delete(this, playlist.id)
                            showSection(Section.LIBRARY)
                        }
                        .show()
                    true
                }
                col.addView(row)
            }
        }
        return col
    }

    private fun libraryRow(item: LibraryItem, queue: List<LibraryItem>, index: Int): View {
        val row = Ui.horizontal(this)
        row.background = Ui.rippleCard(this, 14)
        Ui.pad(row, this, 12, 10, 12, 10)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = Ui.dp(this, 8)
        row.layoutParams = lp
        row.addView(
            Ui.icon(
                this,
                if (item.isAudio) R.drawable.ic_music else R.drawable.ic_video, 28
            )
        )
        val texts = Ui.vertical(this)
        texts.setPadding(Ui.dp(this, 10), 0, 0, 0)
        texts.addView(Ui.text(this, item.name, 14.5f, bold = true, maxLines = 2))
        texts.addView(
            Ui.text(
                this, FormatUtils.size(item.sizeBytes),
                12f, color = Ui.subtextColor(this)
            )
        )
        row.addView(
            texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(Ui.icon(this, R.drawable.ic_play, 26, 0xFFB8860B.toInt()))
        row.setOnClickListener { playLibraryItem(queue, index) }
        row.setOnLongClickListener {
            libraryActions(item)
            true
        }
        return row
    }

    private fun playLibraryItem(queue: List<LibraryItem>, index: Int) {
        val item = queue[index]
        if (item.isAudio) {
            MusicPlayerActivity.start(this, queue.filter { it.isAudio }, index)
        } else {
            PlayerActivity.start(this, queue.filter { !it.isAudio }, index)
        }
    }

    private fun libraryActions(item: LibraryItem) {
        val actions = arrayOf("Play", "Share", "Rename", "Move to Vault", "Add to playlist", "Delete")
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        val all = DownloadEngine.libraryItems()
                        playLibraryItem(all, all.indexOf(item).coerceAtLeast(0))
                    }
                    1 -> LibraryHelper.share(this, item)
                    2 -> {
                        val input = EditText(this).apply {
                            setText(item.name.substringBeforeLast('.'))
                            setSingleLine(true)
                        }
                        AlertDialog.Builder(this)
                            .setTitle("Rename")
                            .setView(input)
                            .setPositiveButton("Save") { _, _ ->
                                val ok = LibraryHelper.rename(
                                    this, item, input.text.toString()
                                )
                                Ui.toast(this, if (ok) "Renamed" else "Rename failed")
                                showSection(Section.LIBRARY)
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                    3 -> {
                        Bg.run({ VaultStore.moveIn(this, item) }) { result ->
                            val moved = result.getOrNull()
                            if (moved != null) {
                                Ui.toast(this, "Moved to Vault (copy kept in Library too)")
                            } else {
                                Ui.toast(this, "Could not move to Vault")
                            }
                        }
                    }
                    4 -> {
                        val playlists = PlaylistStore.all(this)
                        if (playlists.isEmpty()) {
                            Ui.toast(this, "Create a playlist first (Library → Music)")
                        } else {
                            AlertDialog.Builder(this)
                                .setTitle("Add to playlist")
                                .setItems(playlists.map { it.name }.toTypedArray()) { _, i ->
                                    PlaylistStore.addTrack(this, playlists[i].id, item.taskId)
                                    Ui.toast(this, "Added to ${playlists[i].name}")
                                }
                                .show()
                        }
                    }
                    5 -> {
                        AlertDialog.Builder(this)
                            .setTitle("Delete file?")
                            .setMessage(item.name)
                            .setPositiveButton("Delete") { _, _ ->
                                val ok = LibraryHelper.delete(this, item)
                                Ui.toast(this, if (ok) "Deleted" else "Delete failed")
                                showSection(Section.LIBRARY)
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
            .show()
    }

    // ------------------------------------------------------------- Settings

    private fun settingsContent(): View {
        val col = Ui.vertical(this)
        Ui.pad(col, this, 16, 10, 16, 20)
        col.addView(Ui.text(this, "Settings — সেটিংস", 20f, bold = true))

        fun switchRow(icon: Int, title: String, sub: String, checked: Boolean,
                      onChange: (Boolean) -> Unit): View {
            val row = Ui.horizontal(this)
            row.background = Ui.card(this)
            Ui.pad(row, this, 14, 12, 14, 12)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this, 10)
            row.layoutParams = lp
            row.addView(Ui.icon(this, icon, 24))
            val texts = Ui.vertical(this)
            texts.setPadding(Ui.dp(this, 10), 0, 0, 0)
            texts.addView(Ui.text(this, title, 15f, bold = true))
            texts.addView(Ui.text(this, sub, 12f, color = Ui.subtextColor(this)))
            row.addView(
                texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val sw = Switch(this).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, v -> onChange(v) }
            }
            row.addView(sw)
            return row
        }

        col.addView(switchRow(R.drawable.ic_moon, "Night mode", "Dark theme", nightMode) {
            nightMode = it
            recreate()
        })
        col.addView(
            switchRow(
                R.drawable.ic_browser, "Wi-Fi only downloads",
                "Wait for Wi-Fi before downloading", wifiOnly
            ) { wifiOnly = it }
        )
        col.addView(
            switchRow(
                R.drawable.ic_play, "Continuous playback",
                "Auto-play the next video/song", continuousPlay
            ) { continuousPlay = it }
        )

        // Max parallel
        val parallelRow = Ui.horizontal(this)
        parallelRow.background = Ui.card(this)
        Ui.pad(parallelRow, this, 14, 12, 14, 12)
        val plp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        plp.topMargin = Ui.dp(this, 10)
        parallelRow.layoutParams = plp
        parallelRow.addView(Ui.icon(this, R.drawable.ic_download, 24))
        val pTexts = Ui.vertical(this)
        pTexts.setPadding(Ui.dp(this, 10), 0, 0, 0)
        pTexts.addView(Ui.text(this, "Parallel downloads", 15f, bold = true))
        val pValue = Ui.text(this, "${maxParallel} at a time", 12f, color = Ui.subtextColor(this))
        pTexts.addView(pValue)
        parallelRow.addView(
            pTexts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        parallelRow.addView(Ui.ghostButton(this, "−") {
            maxParallel = (maxParallel - 1).coerceAtLeast(1)
            pValue.text = "${maxParallel} at a time"
        })
        parallelRow.addView(Ui.ghostButton(this, "+") {
            maxParallel = (maxParallel + 1).coerceAtMost(5)
            pValue.text = "${maxParallel} at a time"
        })
        col.addView(parallelRow)

        // Default quality
        val qualityRow = Ui.horizontal(this)
        qualityRow.background = Ui.rippleCard(this)
        Ui.pad(qualityRow, this, 14, 12, 14, 12)
        val qlp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        qlp.topMargin = Ui.dp(this, 10)
        qualityRow.layoutParams = qlp
        qualityRow.addView(Ui.icon(this, R.drawable.ic_video, 24))
        val qTexts = Ui.vertical(this)
        qTexts.setPadding(Ui.dp(this, 10), 0, 0, 0)
        qTexts.addView(Ui.text(this, "Default video quality", 15f, bold = true))
        qTexts.addView(
            Ui.text(
                this,
                if (defaultQuality == 0) "Best available" else "${defaultQuality}p preferred",
                12f, color = Ui.subtextColor(this)
            )
        )
        qualityRow.addView(qTexts)
        qualityRow.setOnClickListener {
            val labels = arrayOf("Best available", "2160p (4K)", "1440p", "1080p", "720p", "480p", "360p")
            val values = intArrayOf(0, 2160, 1440, 1080, 720, 480, 360)
            AlertDialog.Builder(this)
                .setTitle("Default video quality")
                .setItems(labels) { _, which ->
                    defaultQuality = values[which]
                    showSection(Section.SETTINGS)
                }
                .show()
        }
        col.addView(qualityRow)

        col.addView(
            Ui.text(
                this,
                "Downloads are saved to: Downloads/Saitube/\n" +
                    "ডাউনলোড এই ফোল্ডারে সেভ হয়",
                12.5f, color = Ui.subtextColor(this)
            ).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = Ui.dp(this@MainActivity, 16)
                layoutParams = lp
            }
        )

        col.addView(Ui.accentButton(this, "Open Console (app log)") {
            startActivity(Intent(this, ConsoleActivity::class.java))
        }.apply {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this@MainActivity, 14)
            layoutParams = lp
        })
        col.addView(Ui.ghostButton(this, "About Saitube") {
            AlertDialog.Builder(this)
                .setTitle("About Saitube")
                .setMessage(
                    "Saitube 1.0\n\nAll-format video & music downloader and player.\n" +
                        "Search and downloads are powered by the open-source " +
                        "NewPipeExtractor (YouTube, SoundCloud, media.ccc.de, " +
                        "PeerTube, Bandcamp). Other sites work through the " +
                        "built-in browser's media detection.\n\n" +
                        "Downloads: Downloads/Saitube/"
                )
                .setPositiveButton("OK", null)
                .show()
        }.apply {
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this@MainActivity, 10)
            layoutParams = lp
        })
        return col
    }

    // ------------------------------------------------------------- link routing

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                extractUrl(text)?.let { routeLink(it) }
            }
            Intent.ACTION_VIEW -> {
                intent.dataString?.let { routeLink(it) }
            }
        }
    }

    private fun extractUrl(text: String): String? {
        val matcher = Patterns.WEB_URL.matcher(text)
        return if (matcher.find()) matcher.group() else null
    }

    fun routeLink(raw: String) {
        val url = extractUrl(raw) ?: raw.trim()
        if (!url.startsWith("http")) {
            // Treat plain text as a search query.
            SearchActivity.start(this, music = false, initialQuery = raw.trim())
            return
        }
        AppLog.log("route", "routing $url")
        Bg.run({ ExtractorHelper.linkType(url) }) { result ->
            val type = result.getOrDefault(StreamingServiceFallback.NONE)
            when (type) {
                StreamingServiceFallback.PLAYLIST -> PlaylistPageActivity.start(this, url)
                StreamingServiceFallback.STREAM -> VideoPageActivity.start(this, url)
                else -> {
                    val service = ExtractorHelper.serviceForUrl(url)
                    val lower = url.lowercase()
                    val directExt = listOf(
                        ".mp4", ".webm", ".mkv", ".mp3", ".m4a", ".opus", ".3gp"
                    ).any { lower.substringBefore('?').endsWith(it) }
                    when {
                        service != null -> VideoPageActivity.start(this, url)
                        directExt -> DownloadSheet.showDetected(this, listOf(url))
                        else -> BrowserActivity.open(this, url)
                    }
                }
            }
        }
    }

    /** Local alias so the routing code reads cleanly. */
    private object StreamingServiceFallback {
        val NONE = org.schabi.newpipe.extractor.StreamingService.LinkType.NONE
        val PLAYLIST = org.schabi.newpipe.extractor.StreamingService.LinkType.PLAYLIST
        val STREAM = org.schabi.newpipe.extractor.StreamingService.LinkType.STREAM
    }

    private fun checkClipboard() {
        try {
            val cm = getSystemService(ClipboardManager::class.java)
            val clip = cm.primaryClip
            val text = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).text?.toString()
            } else null
            val url = text?.let { extractUrl(it) }
            val banner = clipboardBanner ?: return
            if (url != null && url != clipboardUrl) {
                clipboardUrl = url
                banner.text = "Link detected — tap to download:\n$url"
                banner.visibility = View.VISIBLE
            }
        } catch (t: Throwable) {
            // Clipboard may be restricted on some Android versions; stay silent.
        }
    }
}
