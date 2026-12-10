package com.videodownloader.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Library operations over completed downloads: sort, share, rename, delete. */
object LibraryHelper {

    enum class Sort { DATE, SIZE, NAME }

    fun sorted(items: List<LibraryItem>, sort: Sort): List<LibraryItem> = when (sort) {
        Sort.DATE -> items.sortedByDescending { it.dateAdded }
        Sort.SIZE -> items.sortedByDescending { it.sizeBytes }
        Sort.NAME -> items.sortedBy { it.name.lowercase() }
    }

    fun storageLine(items: List<LibraryItem>): String {
        val videos = items.filter { !it.isAudio }
        val audios = items.filter { it.isAudio }
        val total = items.sumOf { it.sizeBytes }
        return "${items.size} files • ${FormatUtils.size(total)} used • " +
            "${videos.size} videos, ${audios.size} songs"
    }

    fun playUri(context: Context, item: LibraryItem): Uri {
        val raw = item.uriString
        if (raw.startsWith("content://") || raw.startsWith("file://")) return Uri.parse(raw)
        val file = File(raw)
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (t: Throwable) {
            Uri.fromFile(file)
        }
    }

    fun share(context: Context, item: LibraryItem) {
        val uri = playUri(context, item)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = FormatUtils.mimeForExtension(item.name.substringAfterLast('.', "mp4"))
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${item.name}"))
    }

    /** Deletes the underlying file/record. Returns true on success. */
    fun delete(context: Context, item: LibraryItem): Boolean {
        var ok = false
        try {
            val raw = item.uriString
            if (raw.startsWith("content://")) {
                ok = context.contentResolver.delete(Uri.parse(raw), null, null) > 0
            } else {
                val file = File(Uri.parse(raw).path ?: raw)
                ok = file.delete()
            }
        } catch (t: Throwable) {
            AppLog.log("library", "delete failed: ${t.message}")
        }
        if (ok) DownloadEngine.remove(item.taskId)
        return ok
    }

    /** Renames the underlying file. MediaStore display-name on Android 10+. */
    fun rename(context: Context, item: LibraryItem, newBaseName: String): Boolean {
        val ext = item.name.substringAfterLast('.', "")
        val newName = FormatUtils.safeFileName(newBaseName, "file") +
            if (ext.isNotEmpty()) ".$ext" else ""
        return try {
            val raw = item.uriString
            if (raw.startsWith("content://")) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, newName)
                }
                val rows = context.contentResolver.update(Uri.parse(raw), values, null, null)
                if (rows > 0) {
                    DownloadEngine.task(item.taskId)?.let { it.title = it.title }
                    true
                } else false
            } else {
                val file = File(Uri.parse(raw).path ?: raw)
                val target = File(file.parentFile, newName)
                file.renameTo(target)
            }
        } catch (t: Throwable) {
            AppLog.log("library", "rename failed: ${t.message}")
            false
        }
    }
}
