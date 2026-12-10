package com.videodownloader.app

import android.app.AlertDialog
import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Records fatal crashes to a file and shows the trace on the next launch. */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val file = File(appContext.filesDir, FILE_NAME)
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(Date())
                val text = buildString {
                    append("Crash at ").append(stamp).append(" on thread ")
                        .append(thread.name).append("\n\n")
                    append(error.stackTraceToString())
                }
                file.writeText(text)
            } catch (_: Throwable) {
                // Never let the crash handler crash.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)
        return if (file.exists()) file.readText() else null
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }

    /** Call from an activity's onCreate: shows and clears any stored crash. */
    fun showPendingCrash(context: Context) {
        val text = read(context) ?: return
        clear(context)
        AlertDialog.Builder(context)
            .setTitle("Previous crash recorded")
            .setMessage(text.take(3000))
            .setPositiveButton("OK", null)
            .setNeutralButton("Copy") { _, _ ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("crash log", text)
                )
            }
            .show()
    }
}
