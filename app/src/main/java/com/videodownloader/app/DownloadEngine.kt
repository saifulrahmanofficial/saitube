package com.videodownloader.app

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.videodownloader.app.Prefs.maxParallel
import com.videodownloader.app.Prefs.wifiOnly
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class TaskState { QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

data class DownloadTask(
    val id: String,
    var title: String,
    val url: String,
    val fileName: String,
    val extension: String,
    val isAudio: Boolean,
    val isSubtitle: Boolean = false,
    var totalBytes: Long = -1,
    var downloadedBytes: Long = 0,
    var state: TaskState = TaskState.QUEUED,
    var error: String? = null,
    val sourceUrl: String = "",
    var finalUri: String? = null,
    var localPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    @Transient var speedBps: Double = 0.0
) {
    val progressPercent: Int
        get() = if (totalBytes > 0) (downloadedBytes * 100 / totalBytes).toInt() else 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("title", title); put("url", url)
        put("fileName", fileName); put("extension", extension)
        put("isAudio", isAudio); put("isSubtitle", isSubtitle)
        put("totalBytes", totalBytes); put("downloadedBytes", downloadedBytes)
        put("state", state.name); put("error", error ?: JSONObject.NULL)
        put("sourceUrl", sourceUrl); put("finalUri", finalUri ?: JSONObject.NULL)
        put("localPath", localPath ?: JSONObject.NULL); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject): DownloadTask = DownloadTask(
            id = o.getString("id"),
            title = o.optString("title"),
            url = o.getString("url"),
            fileName = o.optString("fileName"),
            extension = o.optString("extension"),
            isAudio = o.optBoolean("isAudio"),
            isSubtitle = o.optBoolean("isSubtitle"),
            totalBytes = o.optLong("totalBytes", -1),
            downloadedBytes = o.optLong("downloadedBytes", 0),
            state = try {
                TaskState.valueOf(o.optString("state", "QUEUED"))
            } catch (e: Exception) {
                TaskState.QUEUED
            },
            error = o.optString("error").ifEmpty { null },
            sourceUrl = o.optString("sourceUrl"),
            finalUri = if (o.isNull("finalUri")) null else o.optString("finalUri"),
            localPath = if (o.isNull("localPath")) null else o.optString("localPath"),
            createdAt = o.optLong("createdAt", System.currentTimeMillis())
        )
    }
}

/**
 * The download engine: parallel queue (default 3), HTTP Range pause/resume,
 * retry, speed/ETA, persisted task list, publishes finished files into
 * Downloads/Saitube via MediaStore (API 29+) or the public
 * Downloads folder (older devices).
 */
object DownloadEngine {
    private lateinit var appContext: Context
    private val tasks = CopyOnWriteArrayList<DownloadTask>()
    private val listeners = CopyOnWriteArrayList<(List<DownloadTask>) -> Unit>()
    private val running = ConcurrentHashMap<String, Boolean>()
    private val workerPool = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    @Volatile private var loaded = false

    fun init(context: Context) {
        appContext = context.applicationContext
        load()
    }

    // ---------- persistence ----------

    private fun storeFile(): File = File(appContext.filesDir, "downloads.json")

    private fun partsDir(): File =
        File(appContext.filesDir, "parts").apply { mkdirs() }

    private fun partFile(id: String): File = File(partsDir(), "$id.part")

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            val f = storeFile()
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val task = DownloadTask.fromJson(arr.getJSONObject(i))
                    if (task.state == TaskState.RUNNING) task.state = TaskState.PAUSED
                    tasks += task
                }
            }
        } catch (t: Throwable) {
            AppLog.log("engine", "load failed: ${t.message}")
        }
    }

    @Synchronized
    private fun save() {
        try {
            val arr = JSONArray()
            tasks.forEach { arr.put(it.toJson()) }
            storeFile().writeText(arr.toString())
        } catch (t: Throwable) {
            AppLog.log("engine", "save failed: ${t.message}")
        }
    }

    // ---------- listeners ----------

    fun addListener(listener: (List<DownloadTask>) -> Unit) {
        listeners += listener
        listener(snapshot())
    }

    fun removeListener(listener: (List<DownloadTask>) -> Unit) {
        listeners -= listener
    }

    fun snapshot(): List<DownloadTask> = tasks.toList()

    private fun notifyChanged() {
        save()
        val snap = snapshot()
        main.post { listeners.forEach { it(snap) } }
    }

    // ---------- public operations ----------

    fun enqueue(
        title: String, url: String, fileNameBase: String, extension: String,
        isAudio: Boolean, isSubtitle: Boolean = false, sourceUrl: String = "",
        knownSize: Long = -1
    ): DownloadTask {
        val safeBase = FormatUtils.safeFileName(fileNameBase, "download")
        val task = DownloadTask(
            id = UUID.randomUUID().toString(),
            title = title,
            url = url,
            fileName = "$safeBase.$extension",
            extension = extension,
            isAudio = isAudio,
            isSubtitle = isSubtitle,
            totalBytes = knownSize,
            sourceUrl = sourceUrl
        )
        tasks.add(0, task)
        AppLog.log("engine", "queued ${task.fileName}")
        notifyChanged()
        DownloadService.start(appContext)
        pump()
        return task
    }

    fun pause(id: String) {
        val task = tasks.find { it.id == id } ?: return
        if (task.state == TaskState.RUNNING || task.state == TaskState.QUEUED) {
            task.state = TaskState.PAUSED
            running.remove(id)
            notifyChanged()
            pump()
        }
    }

    fun resume(id: String) {
        val task = tasks.find { it.id == id } ?: return
        if (task.state == TaskState.PAUSED || task.state == TaskState.FAILED) {
            task.state = TaskState.QUEUED
            task.error = null
            notifyChanged()
            DownloadService.start(appContext)
            pump()
        }
    }

    fun cancel(id: String) {
        val task = tasks.find { it.id == id } ?: return
        task.state = TaskState.CANCELLED
        running.remove(id)
        partFile(id).delete()
        notifyChanged()
        pump()
    }

    fun remove(id: String) {
        tasks.removeAll { it.id == id }
        partFile(id).delete()
        notifyChanged()
    }

    fun retry(id: String) {
        val task = tasks.find { it.id == id } ?: return
        partFile(id).delete()
        task.downloadedBytes = 0
        task.totalBytes = -1
        resume(id)
    }

    fun task(id: String): DownloadTask? = tasks.find { it.id == id }

    fun libraryItems(): List<LibraryItem> = tasks
        .filter { it.state == TaskState.COMPLETED && !it.isSubtitle }
        .map {
            LibraryItem(
                taskId = it.id,
                name = it.fileName,
                uriString = it.finalUri ?: it.localPath ?: "",
                sizeBytes = if (it.totalBytes > 0) it.totalBytes else it.downloadedBytes,
                dateAdded = it.createdAt,
                isAudio = it.isAudio,
                sourceUrl = it.sourceUrl
            )
        }

    // ---------- scheduling ----------

    @Synchronized
    private fun pump() {
        val max = try {
            appContext.maxParallel
        } catch (t: Throwable) {
            3
        }
        val activeCount = running.size
        if (activeCount >= max) return
        val next = tasks.firstOrNull {
            it.state == TaskState.QUEUED && !running.containsKey(it.id)
        } ?: return
        if (appContext.wifiOnly && !isOnWifi()) {
            AppLog.log("engine", "wifi-only on, holding ${next.fileName}")
            return
        }
        running[next.id] = true
        next.state = TaskState.RUNNING
        notifyChanged()
        workerPool.execute { runTask(next) }
        pump()
    }

    private fun isOnWifi(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        } catch (t: Throwable) {
            true
        }
    }

    // ---------- the actual download ----------

    private fun runTask(task: DownloadTask) {
        val part = partFile(task.id)
        var attempt = 0
        try {
            while (true) {
                try {
                    downloadOnce(task, part)
                    break
                } catch (e: DownloadPausedException) {
                    return
                } catch (e: Exception) {
                    attempt++
                    if (attempt >= 3 || task.state != TaskState.RUNNING) {
                        throw e
                    }
                    AppLog.log("engine", "retry $attempt for ${task.fileName}: ${e.message}")
                    Thread.sleep(1500L * attempt)
                }
            }
            publish(task, part)
            task.state = TaskState.COMPLETED
            task.speedBps = 0.0
            AppLog.log("engine", "completed ${task.fileName}")
            if (task.isAudio) {
                // Best-effort lyrics download (LRCLIB) alongside the song.
                val fileName = task.fileName
                Bg.fire {
                    val (track, artist) = LyricsHelper.guessTrackArtist(fileName, "")
                    LyricsHelper.fetch(track, artist)?.let { lyrics ->
                        LyricsHelper.saveLrc(appContext.filesDir, fileName, lyrics)
                        AppLog.log("engine", "lyrics saved for $fileName")
                    }
                }
            }
        } catch (e: DownloadPausedException) {
            // state already set by pause()
        } catch (e: Exception) {
            if (task.state == TaskState.RUNNING) {
                task.state = TaskState.FAILED
                task.error = e.message ?: e.javaClass.simpleName
                AppLog.log("engine", "failed ${task.fileName}: ${task.error}")
            }
        } finally {
            running.remove(task.id)
            notifyChanged()
            pump()
        }
    }

    private class DownloadPausedException : Exception()

    private fun downloadOnce(task: DownloadTask, part: File) {
        val resumeFrom = if (part.exists()) part.length() else 0L
        val reqBuilder = Request.Builder()
            .url(task.url)
            .header("User-Agent", OkHttpDownloader.USER_AGENT)
        if (resumeFrom > 0) reqBuilder.header("Range", "bytes=$resumeFrom-")

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.code == 416) {
                // Range not satisfiable: file may already be complete.
                if (task.totalBytes > 0 && resumeFrom >= task.totalBytes) return
                part.delete()
                throw IllegalStateException("Server refused resume (416), tap retry")
            }
            if (!resp.isSuccessful && resp.code != 206) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val appending = resp.code == 206 && resumeFrom > 0
            if (!appending && resumeFrom > 0) {
                part.delete()
            }
            val startBytes = if (appending) resumeFrom else 0L
            val contentLength = body.contentLength()
            task.totalBytes = when {
                appending && contentLength > 0 -> startBytes + contentLength
                contentLength > 0 -> contentLength
                else -> task.totalBytes
            }
            task.downloadedBytes = startBytes

            val out = FileOutputStream(part, appending)
            val buffer = ByteArray(64 * 1024)
            val input = body.byteStream()
            var lastUi = System.currentTimeMillis()
            var windowStart = System.currentTimeMillis()
            var windowBytes = 0L
            out.use {
                while (true) {
                    if (task.state != TaskState.RUNNING) throw DownloadPausedException()
                    val read = input.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    task.downloadedBytes += read
                    windowBytes += read
                    val now = System.currentTimeMillis()
                    if (now - lastUi > 300) {
                        val elapsed = (now - windowStart) / 1000.0
                        if (elapsed > 0) {
                            task.speedBps = windowBytes / elapsed
                            windowStart = now
                            windowBytes = 0
                        }
                        lastUi = now
                        notifyChanged()
                    }
                }
                out.flush()
            }
            // Keep .part length authoritative (RandomAccessFile not needed beyond this).
            if (task.totalBytes in 1 until task.downloadedBytes) {
                task.totalBytes = task.downloadedBytes
            }
        }
    }

    // ---------- publishing into Downloads/Saitube ----------

    private fun publish(task: DownloadTask, part: File) {
        val mime = FormatUtils.mimeForExtension(task.extension)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, task.fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Saitube"
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed")
            resolver.openOutputStream(uri)?.use { out ->
                part.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Could not open output stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            task.finalUri = uri.toString()
            task.totalBytes = part.length()
            part.delete()
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Saitube"
            )
            if (!dir.exists()) dir.mkdirs()
            var target = File(dir, task.fileName)
            var n = 1
            while (target.exists()) {
                val base = task.fileName.substringBeforeLast('.')
                target = File(dir, "$base (${n++}).${task.extension}")
            }
            part.copyTo(target, overwrite = true)
            part.delete()
            task.localPath = target.absolutePath
            task.finalUri = Uri.fromFile(target).toString()
            task.totalBytes = target.length()
        }
    }

    /** Publishes an arbitrary local file (e.g. a saved WhatsApp status). */
    fun publishExternalFile(
        source: File, displayName: String, subFolder: String = ""
    ): Uri? {
        val ext = displayName.substringAfterLast('.', "")
        val mime = FormatUtils.mimeForExtension(ext)
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rel = Environment.DIRECTORY_DOWNLOADS + "/Saitube" +
                    if (subFolder.isNotEmpty()) "/$subFolder" else ""
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, rel)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { it.copyTo(out) }
                }
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS
                    ),
                    "Saitube" + if (subFolder.isNotEmpty()) "/$subFolder" else ""
                )
                if (!dir.exists()) dir.mkdirs()
                val target = File(dir, displayName)
                source.copyTo(target, overwrite = true)
                Uri.fromFile(target)
            }
        } catch (t: Throwable) {
            AppLog.log("engine", "publishExternal failed: ${t.message}")
            null
        }
    }
}
