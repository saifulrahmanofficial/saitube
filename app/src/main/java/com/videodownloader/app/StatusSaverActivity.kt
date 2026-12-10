package com.videodownloader.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.LinearLayout
import android.widget.ScrollView
import com.videodownloader.app.Prefs.statusTreeUri
import java.io.File

/**
 * WhatsApp Status Saver: pick the Statuses folder once via SAF
 * (ACTION_OPEN_DOCUMENT_TREE), then save any image/video status into
 * Downloads/Saitube/Status. Also reads the legacy .Statuses folders
 * directly when they are accessible.
 */
class StatusSaverActivity : Activity() {

    private data class StatusEntry(
        val name: String,
        val mime: String,
        val sizeBytes: Long,
        val isVideo: Boolean,
        val file: File? = null,
        val docUri: Uri? = null
    )

    private lateinit var box: LinearLayout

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
        render()
    }

    private fun render() {
        box.removeAllViews()
        box.addView(Ui.text(this, "WhatsApp Status Saver", 20f, bold = true))
        box.addView(
            Ui.text(
                this,
                "WhatsApp hides statuses in a protected folder. Tap below and pick " +
                    "the “.Statuses” folder (usually: Android/media/com.whatsapp/" +
                    "WhatsApp/Media/.Statuses), then save any status here.\n" +
                    "সেভ করা স্ট্যাটাস যাবে Downloads/Saitube/Status ফোল্ডারে।",
                13.5f, color = Ui.subtextColor(this)
            )
        )
        box.addView(Ui.accentButton(this, "Choose WhatsApp Statuses folder") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
            startActivityForResult(intent, REQUEST_TREE)
        })

        val entries = ArrayList<StatusEntry>()
        entries += legacyEntries()
        statusTreeUri?.let { uriString ->
            entries += safEntries(Uri.parse(uriString))
        }
        box.addView(Ui.sectionTitle(this, "Statuses found (${entries.size})"))
        if (entries.isEmpty()) {
            box.addView(
                Ui.text(
                    this,
                    "No statuses found yet. View a status in WhatsApp first, then " +
                        "choose the folder above.",
                    13f, color = Ui.subtextColor(this)
                )
            )
        }
        entries.forEach { entry -> box.addView(entryRow(entry)) }
    }

    private fun entryRow(entry: StatusEntry): LinearLayout {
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
            Ui.icon(this, if (entry.isVideo) R.drawable.ic_video else R.drawable.ic_info, 26)
        )
        val texts = Ui.vertical(this)
        texts.setPadding(Ui.dp(this, 10), 0, 0, 0)
        texts.addView(Ui.text(this, entry.name, 14f, bold = true, maxLines = 1))
        texts.addView(
            Ui.text(
                this,
                if (entry.sizeBytes > 0) FormatUtils.size(entry.sizeBytes) else entry.mime,
                12f, color = Ui.subtextColor(this)
            )
        )
        row.addView(
            texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(Ui.accentButton(this, "Save") { saveEntry(entry) })
        return row
    }

    private fun saveEntry(entry: StatusEntry) {
        Bg.run({
            val temp = File(cacheDir, "status_${System.currentTimeMillis()}")
            val input = when {
                entry.file != null -> entry.file.inputStream()
                entry.docUri != null -> contentResolver.openInputStream(entry.docUri)
                else -> null
            } ?: throw IllegalStateException("Cannot read this status")
            input.use { inp -> temp.outputStream().use { inp.copyTo(it) } }
            val uri = DownloadEngine.publishExternalFile(temp, entry.name, "Status")
            temp.delete()
            uri
        }) { result ->
            if (result.getOrNull() != null) {
                Ui.toast(this, "Saved to Downloads/Saitube/Status")
            } else {
                Ui.toast(this, "Save failed")
            }
        }
    }

    // ------------------------------------------------------------ sources

    private fun legacyEntries(): List<StatusEntry> {
        val roots = listOf(
            File(Environment.getExternalStorageDirectory(), "WhatsApp/Media/.Statuses"),
            File(
                Environment.getExternalStorageDirectory(),
                "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
            ),
            File(
                Environment.getExternalStorageDirectory(),
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
            )
        )
        val out = ArrayList<StatusEntry>()
        for (root in roots) {
            val files = try {
                root.listFiles()
            } catch (t: Throwable) {
                null
            } ?: continue
            for (file in files) {
                if (!file.isFile || file.name == ".nomedia") continue
                val ext = file.extension.lowercase()
                val isVideo = ext in setOf("mp4", "3gp", "mkv")
                val isImage = ext in setOf("jpg", "jpeg", "png", "webp")
                if (!isVideo && !isImage) continue
                out += StatusEntry(
                    name = file.name,
                    mime = FormatUtils.mimeForExtension(ext),
                    sizeBytes = file.length(),
                    isVideo = isVideo,
                    file = file
                )
            }
        }
        return out
    }

    private fun safEntries(treeUri: Uri): List<StatusEntry> {
        val out = ArrayList<StatusEntry>()
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri, treeDocId
            )
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: continue
                    val size = if (cursor.isNull(3)) -1 else cursor.getLong(3)
                    val isVideo = mime.startsWith("video/")
                    val isImage = mime.startsWith("image/")
                    if (!isVideo && !isImage) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out += StatusEntry(name, mime, size, isVideo, docUri = docUri)
                }
            }
        } catch (t: Throwable) {
            AppLog.log("status", "SAF scan failed: ${t.message}")
        }
        return out
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_TREE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (t: Throwable) {
                AppLog.log("status", "persist permission failed: ${t.message}")
            }
            statusTreeUri = uri.toString()
            render()
        }
    }

    companion object {
        private const val REQUEST_TREE = 41
    }
}
