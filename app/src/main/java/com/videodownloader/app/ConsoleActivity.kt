package com.videodownloader.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** In-app console: the app log + last crash, with Copy / Clear. */
class ConsoleActivity : Activity() {

    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        val root = Ui.vertical(this)
        root.setBackgroundColor(Ui.bg(this))
        Ui.pad(root, this, 16, 14, 16, 12)
        root.addView(Ui.text(this, "Console — কনসোল", 20f, bold = true))
        root.addView(
            Ui.text(
                this, "Everything the app does is logged here. Copy and send it if something breaks.",
                12.5f, color = Ui.subtextColor(this)
            )
        )
        val actions = Ui.horizontal(this)
        actions.addView(Ui.accentButton(this, "Refresh") { refresh() })
        actions.addView(Ui.ghostButton(this, "Copy") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Saitube log", logView.text.toString()))
            Ui.toast(this, "Log copied")
        })
        actions.addView(Ui.ghostButton(this, "Clear") {
            AppLog.clear(this)
            CrashLog.clear(this)
            refresh()
        })
        root.addView(actions)

        val scroll = ScrollView(this)
        logView = Ui.text(this, "", 11.5f).apply {
            typeface = android.graphics.Typeface.MONOSPACE
        }
        scroll.addView(logView)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        setContentView(root)
        refresh()
    }

    private fun refresh() {
        val crash = CrashLog.read(this)
        val log = AppLog.read(this)
        logView.text = buildString {
            if (crash != null) {
                append("===== LAST CRASH =====\n")
                append(crash)
                append("\n\n===== APP LOG =====\n")
            }
            append(log)
        }
    }
}
