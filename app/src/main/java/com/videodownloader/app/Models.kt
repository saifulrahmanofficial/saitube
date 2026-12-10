package com.videodownloader.app

/** A searchable / browsable media entry (video, audio track, playlist, channel). */
data class VideoItem(
    val title: String,
    val url: String,
    val uploader: String = "",
    val durationSec: Long = -1,
    val viewCount: Long = -1,
    val thumbUrl: String? = null,
    val serviceId: Int = 0,
    val serviceName: String = "",
    val kind: Kind = Kind.VIDEO,
    val uploadDate: String = ""
) {
    enum class Kind { VIDEO, AUDIO, PLAYLIST, CHANNEL }
}

/** One downloadable stream option shown in the download sheet. */
data class StreamOption(
    val kind: Kind,
    val label: String,
    val detail: String,
    val url: String,
    val extension: String,
    val sizeBytes: Long = -1,
    val bitrate: Int = 0,
    val height: Int = 0,
    val videoOnly: Boolean = false,
    val fileNameBase: String
) {
    enum class Kind { VIDEO, AUDIO, SUBTITLE }
}

/** A file in the Library (completed download). */
data class LibraryItem(
    val taskId: String,
    val name: String,
    val uriString: String,
    val sizeBytes: Long,
    val dateAdded: Long,
    val isAudio: Boolean,
    val sourceUrl: String = ""
)
