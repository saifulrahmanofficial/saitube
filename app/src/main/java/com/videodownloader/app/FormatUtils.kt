package com.videodownloader.app

import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object FormatUtils {
    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceAtMost(4)
        val value = bytes / 1024.0.pow(exp)
        val unit = "KMGT"[exp - 1]
        return String.format(Locale.US, "%.1f %sB", value, unit)
    }

    fun duration(totalSeconds: Long): String {
        if (totalSeconds < 0) return ""
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun count(value: Long): String {
        return when {
            value < 0 -> ""
            value >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", value / 1e9)
            value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1e6)
            value >= 1_000 -> String.format(Locale.US, "%.1fK", value / 1e3)
            else -> value.toString()
        }
    }

    fun speed(bytesPerSecond: Double): String =
        if (bytesPerSecond <= 0) "" else size(bytesPerSecond.toLong()) + "/s"

    fun eta(seconds: Long): String =
        if (seconds < 0 || seconds > 24 * 3600) "" else "ETA " + duration(seconds)

    /** Makes a string safe to use as a file name. */
    fun safeFileName(name: String, fallback: String = "download"): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ").trim().take(120).trimEnd('.', ' ')
        return cleaned.ifEmpty { fallback }
    }

    fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "3gp" -> "video/3gpp"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/opus"
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "vtt" -> "text/vtt"
        "srt" -> "application/x-subrip"
        else -> "application/octet-stream"
    }

    fun isAudioExtension(ext: String): Boolean =
        ext.lowercase() in setOf("m4a", "opus", "mp3", "ogg", "webm", "aac", "wav", "flac")
}
