package com.videodownloader.app

import android.os.Handler
import android.os.Looper
import okhttp3.Request
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.Executors

/** Runs blocking work on a pool and delivers results on the main thread. */
object Bg {
    private val pool = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, done: (Result<T>) -> Unit) {
        pool.execute {
            val result = runCatching(work)
            main.post { done(result) }
        }
    }

    fun fire(work: () -> Unit) {
        pool.execute { runCatching(work) }
    }
}

/**
 * All NewPipeExtractor access in one place. Every method here is blocking and
 * must be called from [Bg]. API names were verified against the real
 * v0.27.1 jar (javap), not from memory.
 */
object ExtractorHelper {

    fun youtube(): StreamingService = ServiceList.YouTube
    fun soundCloud(): StreamingService = ServiceList.SoundCloud

    fun serviceForUrl(url: String): StreamingService? = try {
        NewPipe.getServiceByUrl(url)
    } catch (t: Throwable) {
        null
    }

    fun linkType(url: String): StreamingService.LinkType {
        val service = serviceForUrl(url) ?: return StreamingService.LinkType.NONE
        return try {
            service.getLinkTypeByUrl(url)
        } catch (t: Throwable) {
            StreamingService.LinkType.NONE
        }
    }

    // ---------- search ----------

    fun searchYouTube(query: String, music: Boolean): List<VideoItem> {
        val service = youtube()
        val filter = if (music) YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        else YoutubeSearchQueryHandlerFactory.VIDEOS
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(service, handler)
        return info.relatedItems.mapNotNull { it.toVideoItem() }
    }

    fun searchYouTubePlaylists(query: String): List<VideoItem> {
        val service = youtube()
        val handler = service.searchQHFactory.fromQuery(
            query, listOf(YoutubeSearchQueryHandlerFactory.PLAYLISTS), ""
        )
        val info = SearchInfo.getInfo(service, handler)
        return info.relatedItems.mapNotNull { it.toVideoItem() }
    }

    fun searchSoundCloud(query: String): List<VideoItem> {
        val service = soundCloud()
        val handler = service.searchQHFactory.fromQuery(query)
        val info = SearchInfo.getInfo(service, handler)
        return info.relatedItems.mapNotNull { item ->
            item.toVideoItem()?.copy(
                kind = if (item is StreamInfoItem) VideoItem.Kind.AUDIO else item.toVideoItem()!!.kind
            )
        }
    }

    // ---------- trending / kiosk ----------

    fun trending(): List<VideoItem> {
        val service = youtube()
        val info = KioskInfo.getInfo(service, service.kioskList.defaultKioskId)
        return info.relatedItems.mapNotNull { it.toVideoItem() }
    }

    // ---------- stream page ----------

    fun streamInfo(url: String): StreamInfo = StreamInfo.getInfo(url)

    fun relatedOf(info: StreamInfo): List<VideoItem> =
        info.relatedItems.mapNotNull { (it as? InfoItem)?.toVideoItem() }

    // ---------- playlists ----------

    data class PlaylistPage(
        val title: String,
        val uploader: String,
        val streamCount: Long,
        val items: List<VideoItem>,
        val nextPage: org.schabi.newpipe.extractor.Page?,
        val url: String
    )

    fun playlist(url: String): PlaylistPage {
        val info = PlaylistInfo.getInfo(url)
        return PlaylistPage(
            title = info.name ?: "",
            uploader = info.uploaderName ?: "",
            streamCount = info.streamCount,
            items = info.relatedItems.mapNotNull { it.toVideoItem() },
            nextPage = if (info.hasNextPage()) info.nextPage else null,
            url = url
        )
    }

    fun playlistMore(url: String, page: org.schabi.newpipe.extractor.Page): Pair<List<VideoItem>, org.schabi.newpipe.extractor.Page?> {
        val service = serviceForUrl(url) ?: youtube()
        val result = PlaylistInfo.getMoreItems(service, url, page)
        return result.items.mapNotNull { it.toVideoItem() } to
            if (result.hasNextPage()) result.nextPage else null
    }

    // ---------- mapping ----------

    fun InfoItem.toVideoItem(): VideoItem? {
        val serviceName = try {
            NewPipe.getService(serviceId).serviceInfo.name
        } catch (t: Throwable) {
            ""
        }
        val thumb = thumbnails.bestUrl()
        return when (this) {
            is StreamInfoItem -> VideoItem(
                title = name ?: "",
                url = url ?: return null,
                uploader = uploaderName ?: "",
                durationSec = duration,
                viewCount = viewCount,
                thumbUrl = thumb,
                serviceId = serviceId,
                serviceName = serviceName,
                kind = VideoItem.Kind.VIDEO,
                uploadDate = textualUploadDate ?: ""
            )
            is PlaylistInfoItem -> VideoItem(
                title = name ?: "",
                url = url ?: return null,
                thumbUrl = thumb,
                serviceId = serviceId,
                serviceName = serviceName,
                kind = VideoItem.Kind.PLAYLIST
            )
            is ChannelInfoItem -> VideoItem(
                title = name ?: "",
                url = url ?: return null,
                thumbUrl = thumb,
                serviceId = serviceId,
                serviceName = serviceName,
                kind = VideoItem.Kind.CHANNEL
            )
            else -> null
        }
    }

    fun List<Image>?.bestUrl(): String? =
        this?.maxByOrNull { it.width }?.url

    // ---------- stream options for the download sheet ----------

    fun streamOptions(info: StreamInfo): List<StreamOption> {
        val base = FormatUtils.safeFileName(info.name ?: "video")
        val out = ArrayList<StreamOption>()

        // Progressive (muxed, audio+video) first — these play anywhere.
        val progressive = info.videoStreams.orEmpty()
            .filter { !it.isVideoOnly }
            .sortedByDescending { it.heightOrResolution() }
        val seenHeights = HashSet<String>()
        for (s in progressive) {
            val streamUrl = s.url ?: continue
            val key = s.resolution + s.format?.suffix
            if (!seenHeights.add(key)) continue
            out += StreamOption(
                kind = StreamOption.Kind.VIDEO,
                label = s.resolutionLabel(),
                detail = "${s.formatName()} • video + audio",
                url = streamUrl,
                extension = s.format?.suffix ?: "mp4",
                height = s.heightOrResolution(),
                fileNameBase = base
            )
        }
        // Video-only (DASH) streams — offered honestly, they have no audio track.
        val videoOnly = info.videoOnlyStreams.orEmpty()
            .sortedByDescending { it.heightOrResolution() }
        val seenVo = HashSet<String>()
        for (s in videoOnly) {
            val streamUrl = s.url ?: continue
            val key = s.resolution + s.format?.suffix
            if (!seenVo.add(key)) continue
            out += StreamOption(
                kind = StreamOption.Kind.VIDEO,
                label = s.resolutionLabel(),
                detail = "${s.formatName()} • video only (no audio — needs muxing)",
                url = streamUrl,
                extension = s.format?.suffix ?: "mp4",
                height = s.heightOrResolution(),
                videoOnly = true,
                fileNameBase = base
            )
        }
        // Audio streams with real bitrates.
        val audios = info.audioStreams.orEmpty()
            .sortedByDescending { it.averageBitrate }
        for (s in audios) {
            val streamUrl = s.url ?: continue
            val ext = s.format?.suffix ?: "m4a"
            out += StreamOption(
                kind = StreamOption.Kind.AUDIO,
                label = "${s.formatName()} audio",
                detail = if (s.averageBitrate > 0) "${s.averageBitrate} kbps" else s.codec ?: "",
                url = streamUrl,
                extension = ext,
                bitrate = s.averageBitrate,
                fileNameBase = base
            )
        }
        // Subtitles.
        for (s in info.subtitles.orEmpty()) {
            val streamUrl = s.url ?: continue
            val ext = s.extension?.takeIf { it.isNotBlank() } ?: s.format?.suffix ?: "vtt"
            out += StreamOption(
                kind = StreamOption.Kind.SUBTITLE,
                label = s.displayLanguageName ?: "Subtitle",
                detail = if (s.isAutoGenerated) "auto-generated • ${ext.uppercase()}"
                else ext.uppercase(),
                url = streamUrl,
                extension = ext.lowercase(),
                fileNameBase = base
            )
        }
        return out
    }

    private fun org.schabi.newpipe.extractor.stream.VideoStream.heightOrResolution(): Int {
        if (height > 0) return height
        val digits = resolution?.filter { it.isDigit() } ?: ""
        return digits.toIntOrNull() ?: 0
    }

    private fun org.schabi.newpipe.extractor.stream.VideoStream.resolutionLabel(): String {
        val r = resolution
        if (!r.isNullOrBlank() && r != org.schabi.newpipe.extractor.stream.VideoStream.RESOLUTION_UNKNOWN) return r
        val h = heightOrResolution()
        return if (h > 0) "${h}p" else "Unknown quality"
    }

    private fun org.schabi.newpipe.extractor.stream.Stream.formatName(): String =
        format?.name ?: "MP4"

    /** Best playable URL for the built-in player: DASH, then HLS, then best progressive. */
    fun playableUrl(info: StreamInfo): String? {
        if (!info.dashMpdUrl.isNullOrBlank()) return info.dashMpdUrl
        if (!info.hlsUrl.isNullOrBlank()) return info.hlsUrl
        return info.videoStreams.orEmpty().maxByOrNull { it.heightOrResolution() }?.url
            ?: info.videoOnlyStreams.orEmpty().maxByOrNull { it.heightOrResolution() }?.url
    }

    /**
     * Cheap size probe: a 1-byte ranged GET whose Content-Range header reveals
     * the total size. Returns -1 when the server does not reveal it.
     */
    fun probeSize(url: String): Long {
        return try {
            val req = Request.Builder().url(url).header("Range", "bytes=0-0").build()
            OkHttpDownloader.sharedClient.newCall(req).execute().use { resp ->
                val range = resp.header("Content-Range")
                if (range != null && range.contains("/")) {
                    range.substringAfterLast("/").toLongOrNull() ?: -1
                } else {
                    resp.header("Content-Length")?.toLongOrNull() ?: -1
                }
            }
        } catch (t: Throwable) {
            -1
        }
    }
}
