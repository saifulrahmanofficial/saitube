package com.videodownloader.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small timestamped in-app log, viewable from the Console screen. */
object AppLog {
    private const val FILE_NAME = "app_log.txt"
    private const val MAX_CHARS = 120_000
    private var file: File? = null
    private val lock = Any()

    fun init(context: Context) {
        file = File(context.applicationContext.filesDir, FILE_NAME)
    }

    fun log(tag: String, message: String) {
        val line = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date()) +
            " [$tag] $message\n"
        synchronized(lock) {
            try {
                val f = file ?: return
                f.appendText(line)
                if (f.length() > MAX_CHARS) {
                    val text = f.readText()
                    f.writeText(text.substring(text.length - MAX_CHARS / 2))
                }
            } catch (_: Throwable) {
            }
        }
        android.util.Log.d("Saitube/$tag", message)
    }

    fun read(context: Context): String {
        val f = File(context.filesDir, FILE_NAME)
        return if (f.exists()) f.readText() else "(log is empty)"
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
        init(context)
    }
}
