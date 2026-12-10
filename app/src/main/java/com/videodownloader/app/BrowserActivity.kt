package com.videodownloader.app

import android.annotation.SuppressLint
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
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Bookmark(val title: String, val url: String)

/**
 * Built-in browser: tabs, address bar (search-or-URL), bookmarks, and video
 * detection — after each page load a JS pass collects <video>/<source> and
 * og:video URLs; the floating download button shows the count and opens the
 * download sheet for them.
 */
class BrowserActivity : Activity() {

    private class Tab(val webView: WebView, var url: String)

    private val tabs = ArrayList<Tab>()
    private var current = 0
    private lateinit var host: FrameLayout
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var detectButton: FrameLayout
    private lateinit var detectBadge: TextView
    private var detected: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        buildUi()
        CrashLog.showPendingCrash(this)
        val startUrl = intent.getStringExtra(EXTRA_URL) ?: "https://duckduckgo.com"
        newTab(startUrl)
    }

    private fun buildUi() {
        val root = Ui.vertical(this)
        root.setBackgroundColor(Ui.bg(this))

        val toolbar = Ui.horizontal(this)
        Ui.pad(toolbar, this, 8, 8, 8, 4)
        fun tool(icon: Int, action: () -> Unit): View {
            val iv = Ui.icon(this, icon, 22)
            val wrap = FrameLayout(this)
            wrap.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38))
            iv.layoutParams = FrameLayout.LayoutParams(
                Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER
            )
            wrap.addView(iv)
            wrap.setOnClickListener { action() }
            return wrap
        }
        toolbar.addView(tool(R.drawable.ic_back) { currentWebView()?.goBack() })
        toolbar.addView(tool(R.drawable.ic_forward) { currentWebView()?.goForward() })
        toolbar.addView(tool(R.drawable.ic_reload) { currentWebView()?.reload() })

        address = EditText(this).apply {
            setSingleLine(true)
            hint = "Search or type a URL"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Ui.textColor(this@BrowserActivity))
            setHintTextColor(Ui.subtextColor(this@BrowserActivity))
            background = Ui.roundedRect(
                this@BrowserActivity, Ui.cardBg(this@BrowserActivity), 18,
                Ui.dividerColor(this@BrowserActivity)
            )
            setPadding(Ui.dp(this@BrowserActivity, 12), 0, Ui.dp(this@BrowserActivity, 12), 0)
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    event?.keyCode == KeyEvent.KEYCODE_ENTER
                ) {
                    loadInput(text.toString())
                    true
                } else false
            }
        }
        toolbar.addView(
            address,
            LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f)
        )
        toolbar.addView(tool(R.drawable.ic_plus) { newTab("https://duckduckgo.com") })
        toolbar.addView(tool(R.drawable.ic_grid) { showTabsDialog() })
        toolbar.addView(tool(R.drawable.ic_bookmark) { showBookmarks() })
        root.addView(toolbar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        root.addView(
            progress,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3))
        )

        val frame = FrameLayout(this)
        host = FrameLayout(this)
        frame.addView(
            host,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        // Floating detect button
        detectButton = FrameLayout(this)
        val btnSize = Ui.dp(this, 56)
        detectButton.layoutParams = FrameLayout.LayoutParams(
            btnSize, btnSize, Gravity.BOTTOM or Gravity.END
        ).apply {
            marginEnd = Ui.dp(this@BrowserActivity, 16)
            bottomMargin = Ui.dp(this@BrowserActivity, 20)
        }
        detectButton.background = Ui.roundedRect(this, Ui.ACCENT, 28)
        val dlIcon = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_download)
            setColorFilter(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                Ui.dp(this@BrowserActivity, 26), Ui.dp(this@BrowserActivity, 26),
                Gravity.CENTER
            )
        }
        detectButton.addView(dlIcon)
        detectBadge = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            setBackgroundColor(0xFFE53935.toInt())
            setPadding(10, 2, 10, 2)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        }
        detectButton.addView(detectBadge)
        detectButton.setOnClickListener {
            if (detected.isEmpty()) {
                runDetection()
                Ui.toast(this, "Scanning page for videos…")
            } else {
                DownloadSheet.showDetected(this, detected)
            }
        }
        frame.addView(detectButton)
        root.addView(
            frame,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
    }

    private fun currentWebView(): WebView? = tabs.getOrNull(current)?.webView

    @SuppressLint("SetJavaScriptEnabled")
    private fun newTab(url: String) {
        val webView = WebView(this)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = true
            displayZoomControls = false
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                super.onPageFinished(view, finishedUrl)
                if (view == currentWebView() && finishedUrl != null) {
                    address.setText(finishedUrl)
                    tabs.getOrNull(current)?.url = finishedUrl
                    runDetection()
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view == currentWebView()) {
                    progress.progress = newProgress
                    progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
                }
            }
        }
        webView.setDownloadListener { downloadUrl, _, _, _, _ ->
            if (downloadUrl != null) {
                DownloadSheet.showDetected(this, listOf(downloadUrl))
            }
        }
        val tab = Tab(webView, url)
        tabs += tab
        current = tabs.lastIndex
        host.removeAllViews()
        host.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        address.setText(url)
        webView.loadUrl(url)
        AppLog.log("browser", "new tab $url (total ${tabs.size})")
    }

    private fun showTabsDialog() {
        val labels = tabs.mapIndexed { i, tab ->
            (if (i == current) "● " else "○ ") + (tab.webView.title ?: tab.url)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Tabs (${tabs.size})")
            .setItems(labels) { _, which ->
                current = which
                val tab = tabs[which]
                host.removeAllViews()
                (tab.webView.parent as? android.view.ViewGroup)?.removeView(tab.webView)
                host.addView(tab.webView)
                address.setText(tab.url)
                runDetection()
            }
            .setPositiveButton("Close current tab") { _, _ ->
                if (tabs.size > 1) {
                    val removed = tabs.removeAt(current)
                    removed.webView.destroy()
                    current = current.coerceAtMost(tabs.lastIndex)
                    val tab = tabs[current]
                    host.removeAllViews()
                    (tab.webView.parent as? android.view.ViewGroup)?.removeView(tab.webView)
                    host.addView(tab.webView)
                    address.setText(tab.url)
                } else {
                    finish()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadInput(raw: String) {
        val input = raw.trim()
        if (input.isEmpty()) return
        val url = when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            input.contains(".") && !input.contains(" ") ->
                "https://" + input
            else -> "https://duckduckgo.com/?q=" +
                android.net.Uri.encode(input)
        }
        currentWebView()?.loadUrl(url)
    }

    // ---------------------------------------------------------- detection

    private fun runDetection() {
        val webView = currentWebView() ?: return
        val js = """
            (function(){
              var v=[];
              document.querySelectorAll('video').forEach(function(e){
                if(e.currentSrc) v.push(e.currentSrc);
                else if(e.src) v.push(e.src);
                e.querySelectorAll('source').forEach(function(s){ if(s.src) v.push(s.src); });
              });
              var og=document.querySelector('meta[property="og:video"]');
              if(og && og.content) v.push(og.content);
              var og2=document.querySelector('meta[property="og:video:secure_url"]');
              if(og2 && og2.content) v.push(og2.content);
              document.querySelectorAll('a[href]').forEach(function(a){
                if(/\.(mp4|webm|mkv|mp3|m4a)(\?|$)/i.test(a.href)) v.push(a.href);
              });
              return JSON.stringify(v);
            })()
        """.trimIndent()
        webView.evaluateJavascript(js) { raw ->
            val found = parseDetected(raw).toMutableList()
            val pageUrl = webView.url ?: ""
            val lower = pageUrl.lowercase().substringBefore('?')
            if (lower.endsWith(".mp4") || lower.endsWith(".webm") ||
                lower.endsWith(".mp3") || lower.endsWith(".m4a")
            ) {
                if (pageUrl !in found) found.add(0, pageUrl)
            }
            detected = found.distinct().filter { it.startsWith("http") }
            if (detected.isNotEmpty()) {
                detectBadge.text = detected.size.toString()
                detectBadge.visibility = View.VISIBLE
            } else {
                detectBadge.visibility = View.GONE
            }
            AppLog.log("browser", "detected ${detected.size} media url(s)")
        }
    }

    private fun parseDetected(raw: String?): List<String> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return try {
            val inner = org.json.JSONTokener(raw).nextValue() as? String ?: return emptyList()
            val arr = JSONArray(inner)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    // ---------------------------------------------------------- bookmarks

    private fun bookmarksFile(): File = File(filesDir, "bookmarks.json")

    private fun loadBookmarks(): MutableList<Bookmark> {
        val presets = mutableListOf(
            Bookmark("YouTube", "https://m.youtube.com"),
            Bookmark("Facebook", "https://m.facebook.com"),
            Bookmark("Instagram", "https://www.instagram.com"),
            Bookmark("TikTok", "https://www.tiktok.com"),
            Bookmark("Twitter / X", "https://x.com"),
            Bookmark("Dailymotion", "https://www.dailymotion.com"),
            Bookmark("Vimeo", "https://vimeo.com")
        )
        try {
            val f = bookmarksFile()
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                val stored = ArrayList<Bookmark>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    stored += Bookmark(o.getString("title"), o.getString("url"))
                }
                if (stored.isNotEmpty()) return stored
            }
        } catch (t: Throwable) {
            AppLog.log("browser", "bookmarks load failed: ${t.message}")
        }
        return presets
    }

    private fun saveBookmarks(list: List<Bookmark>) {
        try {
            val arr = JSONArray()
            list.forEach {
                arr.put(JSONObject().put("title", it.title).put("url", it.url))
            }
            bookmarksFile().writeText(arr.toString())
        } catch (t: Throwable) {
            AppLog.log("browser", "bookmarks save failed: ${t.message}")
        }
    }

    private fun showBookmarks() {
        val bookmarks = loadBookmarks()
        val labels = bookmarks.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(labels) { _, which ->
                currentWebView()?.loadUrl(bookmarks[which].url)
            }
            .setPositiveButton("Bookmark this page") { _, _ ->
                val webView = currentWebView() ?: return@setPositiveButton
                val title = webView.title ?: webView.url ?: "Page"
                val url = webView.url ?: return@setPositiveButton
                bookmarks += Bookmark(title, url)
                saveBookmarks(bookmarks)
                Ui.toast(this, "Bookmarked")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onBackPressed() {
        val webView = currentWebView()
        if (webView != null && webView.canGoBack()) webView.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        tabs.forEach { it.webView.destroy() }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URL = "url"

        fun open(context: Context, url: String) {
            context.startActivity(
                Intent(context, BrowserActivity::class.java).putExtra(EXTRA_URL, url)
            )
        }
    }
}
