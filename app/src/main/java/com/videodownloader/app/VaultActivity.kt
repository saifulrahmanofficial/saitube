package com.videodownloader.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File

/**
 * The Vault: PIN-gated private downloads. Files live in app-private storage,
 * are only listed/played after the PIN, and can be moved back out to
 * Downloads/Saitube.
 */
class VaultActivity : Activity() {

    private lateinit var box: LinearLayout
    private var unlocked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.applyStatusBar(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Ui.bg(this))
        box = Ui.vertical(this)
        Ui.pad(box, this, 16, 14, 16, 24)
        scroll.addView(box)
        setContentView(scroll)
        CrashLog.showPendingCrash(this)
        if (VaultStore.hasPin(this)) askPin(unlock = true) else askPin(unlock = false)
    }

    private fun pinField(hint: String): EditText = EditText(this).apply {
        this.hint = hint
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        setSingleLine(true)
    }

    private fun askPin(unlock: Boolean) {
        box.removeAllViews()
        box.addView(Ui.text(this, "Vault — ভল্ট", 20f, bold = true))
        if (!unlock) {
            box.addView(
                Ui.text(
                    this,
                    "Set a PIN to protect your private downloads. Files moved here " +
                        "are stored inside the app only — invisible to the gallery " +
                        "and other apps.",
                    13.5f, color = Ui.subtextColor(this)
                )
            )
            val first = pinField("New PIN (4+ digits)")
            val second = pinField("Repeat PIN")
            box.addView(first)
            box.addView(second)
            box.addView(Ui.accentButton(this, "Set PIN & open Vault") {
                val a = first.text.toString()
                val b = second.text.toString()
                when {
                    a.length < 4 -> Ui.toast(this, "PIN must be at least 4 digits")
                    a != b -> Ui.toast(this, "PINs do not match")
                    else -> {
                        VaultStore.setPin(this, a)
                        unlocked = true
                        renderList()
                    }
                }
            })
        } else {
            box.addView(
                Ui.text(
                    this, "Enter your PIN to open the Vault.",
                    13.5f, color = Ui.subtextColor(this)
                )
            )
            val field = pinField("PIN")
            box.addView(field)
            box.addView(Ui.accentButton(this, "Unlock") {
                if (VaultStore.checkPin(this, field.text.toString())) {
                    unlocked = true
                    renderList()
                } else {
                    Ui.toast(this, "Wrong PIN")
                }
            })
        }
    }

    private fun renderList() {
        if (!unlocked) return
        box.removeAllViews()
        box.addView(Ui.text(this, "Vault — ভল্ট", 20f, bold = true))
        box.addView(Ui.accentButton(this, "Add from Library") { pickFromLibrary() })
        val items = VaultStore.items(this)
        if (items.isEmpty()) {
            box.addView(
                Ui.text(
                    this,
                    "Vault is empty. Long-press any download in the Library and " +
                        "choose “Move to Vault”.",
                    13.5f, color = Ui.subtextColor(this)
                )
            )
            return
        }
        items.forEach { item ->
            val row = Ui.horizontal(this)
            row.background = Ui.rippleCard(this, 14)
            Ui.pad(row, this, 12, 10, 12, 10)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = Ui.dp(this, 8)
            row.layoutParams = lp
            row.addView(
                Ui.icon(this, if (item.isAudio) R.drawable.ic_music else R.drawable.ic_video, 26)
            )
            val texts = Ui.vertical(this)
            texts.setPadding(Ui.dp(this, 10), 0, 0, 0)
            texts.addView(Ui.text(this, item.name, 14.5f, bold = true, maxLines = 2))
            texts.addView(
                Ui.text(this, FormatUtils.size(item.sizeBytes), 12f, color = Ui.subtextColor(this))
            )
            row.addView(
                texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.setOnClickListener { playVaultItem(item) }
            row.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle(item.name)
                    .setItems(arrayOf("Play", "Move back to Downloads/Saitube", "Delete")) { _, which ->
                        when (which) {
                            0 -> playVaultItem(item)
                            1 -> moveOut(item)
                            2 -> {
                                VaultStore.remove(this, item)
                                renderList()
                            }
                        }
                    }
                    .show()
                true
            }
            box.addView(row)
        }
    }

    private fun playVaultItem(item: VaultItem) {
        val file = VaultStore.fileOf(this, item)
        val libraryItem = LibraryItem(
            taskId = "vault-${item.id}",
            name = item.name,
            uriString = file.absolutePath,
            sizeBytes = item.sizeBytes,
            dateAdded = item.addedAt,
            isAudio = item.isAudio
        )
        if (item.isAudio) MusicPlayerActivity.start(this, listOf(libraryItem), 0)
        else PlayerActivity.start(this, listOf(libraryItem), 0)
    }

    private fun moveOut(item: VaultItem) {
        val file = VaultStore.fileOf(this, item)
        Bg.run({ DownloadEngine.publishExternalFile(file, item.name) }) { result ->
            val uri = result.getOrNull()
            if (uri != null) {
                VaultStore.remove(this, item)
                Ui.toast(this, "Moved back to Downloads/Saitube")
                renderList()
            } else {
                Ui.toast(this, "Move failed")
            }
        }
    }

    private fun pickFromLibrary() {
        val library = DownloadEngine.libraryItems()
        if (library.isEmpty()) {
            Ui.toast(this, "No downloads in the Library yet")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add from Library")
            .setItems(library.map { it.name }.toTypedArray()) { _, which ->
                Bg.run({ VaultStore.moveIn(this, library[which]) }) { result ->
                    if (result.getOrNull() != null) {
                        Ui.toast(this, "Added to Vault")
                        renderList()
                    } else {
                        Ui.toast(this, "Could not add to Vault")
                    }
                }
            }
            .show()
    }
}
