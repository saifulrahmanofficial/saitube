package com.videodownloader.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import okhttp3.Request
import java.util.concurrent.Executors

/** Tiny async thumbnail loader (OkHttp + LruCache), no external image library. */
object ThumbLoader {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(imageView: ImageView, url: String?) {
        if (url.isNullOrBlank()) {
            imageView.tag = null
            imageView.setImageDrawable(null)
            return
        }
        imageView.tag = url
        cache.get(url)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageDrawable(null)
        pool.execute {
            try {
                val req = Request.Builder().url(url).build()
                OkHttpDownloader.sharedClient.newCall(req).execute().use { resp ->
                    val bytes = resp.body?.bytes() ?: return@use
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@use
                    cache.put(url, bmp)
                    main.post {
                        if (imageView.tag == url) imageView.setImageBitmap(bmp)
                    }
                }
            } catch (t: Throwable) {
                AppLog.log("thumb", "failed $url: ${t.message}")
            }
        }
    }
}
