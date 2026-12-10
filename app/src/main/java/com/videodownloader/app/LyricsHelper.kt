package com.videodownloader.app

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** One line of (possibly synced) lyrics. */
data class LrcLine(val timeMs: Long, val text: String)

/**
 * Lyrics from the free LRCLIB API (no key): /api/get first, /api/search as a
 * fallback. Synced lyrics are saved as a .lrc next to the audio file and
 * parsed for the music player's scrolling lyrics view. Best-effort: any
 * failure simply means "no lyrics".
 */
object LyricsHelper {

    data class Lyrics(val synced: String?, val plain: String?) {
        val hasSynced: Boolean get() = !synced.isNullOrBlank()
        fun lines(): List<LrcLine> {
            val src = synced?.takeIf { it.isNotBlank() } ?: plain ?: return emptyList()
            return parseLrc(src)
        }
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    /** Blocking network call — run from [Bg]. Returns null when nothing found. */
    fun fetch(track: String, artist: String): Lyrics? {
        val cleanTrack = track.substringBefore(" - ").substringBefore("(").trim()
        val cleanArtist = artist.substringBefore(",").substringBefore("(").trim()
        // 1) exact get
        try {
            val url = "https://lrclib.net/api/get?track_name=${enc(cleanTrack)}" +
                "&artist_name=${enc(cleanArtist)}"
            val body = get(url)
            if (body != null) {
                val json = JSONObject(body)
                val lyrics = Lyrics(
                    synced = json.optString("syncedLyrics").ifBlank { null },
                    plain = json.optString("plainLyrics").ifBlank { null }
                )
                if (lyrics.synced != null || lyrics.plain != null) return lyrics
            }
        } catch (t: Throwable) {
            AppLog.log("lyrics", "get failed: ${t.message}")
        }
        // 2) search fallback
        try {
            val url = "https://lrclib.net/api/search?track_name=${enc(cleanTrack)}" +
                "&artist_name=${enc(cleanArtist)}"
            val body = get(url) ?: return null
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val json = arr.getJSONObject(i)
                val lyrics = Lyrics(
                    synced = json.optString("syncedLyrics").ifBlank { null },
                    plain = json.optString("plainLyrics").ifBlank { null }
                )
                if (lyrics.synced != null || lyrics.plain != null) return lyrics
            }
        } catch (t: Throwable) {
            AppLog.log("lyrics", "search failed: ${t.message}")
        }
        return null
    }

    private fun get(url: String): String? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "Saitube/1.0 (lyrics via LRCLIB)")
            .build()
        OkHttpDownloader.sharedClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    /** Splits "Artist - Title" style names into track/artist guesses. */
    fun guessTrackArtist(fileName: String, uploader: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.')
        val parts = base.split(" - ", limit = 2)
        return if (parts.size == 2) {
            parts[1].trim() to parts[0].trim()
        } else {
            base.trim() to uploader.trim()
        }
    }

    fun parseLrc(text: String): List<LrcLine> {
        val tag = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?\\]")
        val out = ArrayList<LrcLine>()
        var sawTimestamps = false
        for (raw in text.lineSequence()) {
            val matches = tag.findAll(raw).toList()
            val lyric = raw.replace(tag, "").trim()
            if (matches.isEmpty()) {
                if (lyric.isNotEmpty() && !raw.startsWith("[")) {
                    out += LrcLine(-1, lyric)
                }
                continue
            }
            sawTimestamps = true
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0
                val sec = m.groupValues[2].toLongOrNull() ?: 0
                val frac = (m.groupValues.getOrNull(3) ?: "").padEnd(3, '0')
                    .take(3).toLongOrNull() ?: 0
                out += LrcLine(min * 60_000 + sec * 1000 + frac, lyric)
            }
        }
        return if (sawTimestamps) out.sortedBy { it.timeMs } else out
    }

    /** Saves lyrics next to an audio file inside app storage (lyrics cache). */
    fun saveLrc(cacheDir: File, baseName: String, lyrics: Lyrics): File? {
        val content = lyrics.synced ?: lyrics.plain ?: return null
        return try {
            val dir = File(cacheDir, "lyrics").apply { mkdirs() }
            val file = File(dir, "${FormatUtils.safeFileName(baseName, "track")}.lrc")
            file.writeText(content)
            file
        } catch (t: Throwable) {
            null
        }
    }

    fun loadCachedLrc(cacheDir: File, baseName: String): Lyrics? {
        val file = File(
            File(cacheDir, "lyrics"),
            "${FormatUtils.safeFileName(baseName, "track")}.lrc"
        )
        if (!file.exists()) return null
        val text = file.readText()
        val hasTags = text.contains(Regex("\\[\\d{1,2}:\\d{2}"))
        return if (hasTags) Lyrics(synced = text, plain = null)
        else Lyrics(synced = null, plain = text)
    }
}
