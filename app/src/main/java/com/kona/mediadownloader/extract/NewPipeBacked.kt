package com.kona.mediadownloader.extract

import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.HttpClients
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request.Builder as OkRequestBuilder
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

/** OkHttp-based downloader required by NewPipeExtractor. */
class NewPipeDownloader : Downloader() {
    private val client = HttpClients.newPipe

    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody()
            method == "POST" || method == "PUT" || method == "PATCH" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val rb = OkRequestBuilder().url(request.url()).method(method, body)
        request.headers().forEach { (name, values) ->
            rb.removeHeader(name)
            values.forEach { rb.addHeader(name, it) }
        }
        if (request.headers().keys.none { it.equals("User-Agent", true) }) {
            rb.header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
        }
        client.newCall(rb.build()).execute().use { resp ->
            if (resp.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            return Response(resp.code, resp.message, resp.headers.toMultimap(), resp.body?.string(), resp.request.url.toString())
        }
    }

    companion object {
        @Volatile private var initialized = false
        fun ensureInit() {
            if (!initialized) synchronized(this) {
                if (!initialized) {
                    NewPipe.init(NewPipeDownloader(), Localization.DEFAULT)
                    initialized = true
                }
            }
        }
    }
}

/** YouTube and SoundCloud via NewPipeExtractor (maintained signature/throttling handling). */
class NewPipeBackedExtractor(
    override val platform: Platform,
    private val service: StreamingService,
) : MediaExtractor {

    private class PlaylistResult(val info: PlaylistInfo, val items: List<StreamInfoItem>)

    /** Cleans a playlist URL the way the original stable build did (YouTube: bare list id; SoundCloud: no query). */
    internal fun cleanPlaylistUrl(url: String): String = when (platform) {
        Platform.YOUTUBE -> Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
            ?.let { "https://www.youtube.com/playlist?list=$it" } ?: url
        Platform.SOUNDCLOUD -> url.substringBefore('?').replace(Regex("(%20|\\s)+$"), "")
        else -> url
    }

    /** URL of the single item only: YouTube watch URLs lose their playlist parameters. */
    internal fun singleItemUrl(url: String): String {
        if (platform != Platform.YOUTUBE) return url
        val u = url.toHttpUrlOrNull() ?: return url
        if (u.queryParameter("list") == null && u.queryParameter("index") == null) return url
        return u.newBuilder().removeAllQueryParameters("list").removeAllQueryParameters("index")
            .removeAllQueryParameters("start_radio").removeAllQueryParameters("pp").build().toString()
    }

    /** Loads the first page plus every following page (up to [MAX_PLAYLIST_ITEMS]). */
    private fun loadPlaylist(url: String): PlaylistResult {
        val info = PlaylistInfo.getInfo(service, url)
        val items = ArrayList<StreamInfoItem>(info.relatedItems)
        var page = info.nextPage
        // Page.isValid: NewPipe returns an empty (non-null) next page for short SoundCloud sets;
        // requesting it fails with "Page doesn't contain IDs" and lost the whole playlist.
        while (Page.isValid(page) && items.size < MAX_PLAYLIST_ITEMS) {
            val more = try {
                PlaylistInfo.getMoreItems(service, url, page)
            } catch (t: Throwable) {
                if (items.isEmpty()) throw t else break // keep the items already loaded
            }
            if (more.items.isEmpty()) break
            items += more.items
            page = more.nextPage
        }
        return PlaylistResult(info, items.take(MAX_PLAYLIST_ITEMS))
    }

    override suspend fun extract(url: String): MediaInfo {
        NewPipeDownloader.ensureInit()

        val path = url.toHttpUrlOrNull()?.encodedPath.orEmpty()
        val isPurePlaylist = path.startsWith("/playlist") || path.contains("/sets/")
        val hasPlaylistIndicator = isPurePlaylist || url.contains("list=", ignoreCase = true)

        // Single item (skipped for dedicated playlist / set URLs). The single video is read from a clean
        // watch URL: NewPipe rejects watch URLs that still carry list=/index= parameters.
        val singleUrl = singleItemUrl(url)
        val singleInfo = if (isPurePlaylist) null else withContext(Dispatchers.IO) {
            runCatching { StreamInfo.getInfo(service, singleUrl) }.getOrNull()
        }
        val singleStreams = if (singleInfo != null) {
            buildList {
                singleInfo.videoStreams.forEach { addAll(listOfNotNull(it.toStreamOption(StreamKind.MUXED))) }
                singleInfo.videoOnlyStreams.forEach { addAll(listOfNotNull(it.toStreamOption(StreamKind.VIDEO_ONLY))) }
                val multiTrack = singleInfo.audioStreams.map { it.audioTrackId }.distinct().size > 1
                singleInfo.audioStreams.forEach { addAll(listOfNotNull(it.toStreamOption(multiTrack))) }
            }
        } else emptyList()

        // Playlist / set, with URL cleanup and pagination. The real error is kept instead of being swallowed.
        var playlistError: Throwable? = null
        val playlist = if (hasPlaylistIndicator || singleStreams.isEmpty()) {
            withContext(Dispatchers.IO) {
                try {
                    loadPlaylist(cleanPlaylistUrl(url))
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    playlistError = t
                    null
                }
            }
        } else null
        val playlistInfo = playlist?.info

        val entries = playlist?.items?.takeIf { it.isNotEmpty() }?.mapIndexed { i, item ->
            MediaInfo(
                platform = platform,
                sourceUrl = item.url,
                title = item.name.orEmpty().ifBlank { "Track ${i + 1}" },
                uploader = item.uploaderName?.takeIf { it.isNotBlank() },
                durationSec = item.duration.takeIf { it > 0 },
                thumbnailUrl = item.thumbnails.maxByOrNull { it.height }?.url,
                streams = emptyList()
            )
        }

        if (singleStreams.isNotEmpty() || !entries.isNullOrEmpty()) {
            val title = singleInfo?.name?.takeIf { it.isNotBlank() }
                ?: playlistInfo?.name?.takeIf { it.isNotBlank() }
                ?: platform.displayName
            val uploader = singleInfo?.uploaderName?.takeIf { it.isNotBlank() }
                ?: playlistInfo?.uploaderName?.takeIf { it.isNotBlank() }
            val thumb = singleInfo?.thumbnails?.maxByOrNull { it.height }?.url
                ?: playlistInfo?.thumbnails?.maxByOrNull { it.height }?.url
            val duration = singleInfo?.duration?.takeIf { it > 0 }

            return MediaInfo(
                platform = platform,
                sourceUrl = if (singleStreams.isNotEmpty()) singleUrl else url,
                title = title,
                uploader = uploader,
                durationSec = duration,
                thumbnailUrl = thumb,
                streams = singleStreams,
                playlistEntries = entries,
                playlistTitle = playlistInfo?.name?.takeIf { it.isNotBlank() },
            )
        }

        // Nothing worked: for playlist URLs report the playlist error (not the misleading single-item one).
        if (isPurePlaylist) throw (playlistError ?: IllegalStateException("Playlist is empty or unavailable"))

        val info = withContext(Dispatchers.IO) { StreamInfo.getInfo(service, singleUrl) }
        val fallbackStreams = buildList {
            info.videoStreams.forEach { addAll(listOfNotNull(it.toStreamOption(StreamKind.MUXED))) }
            info.videoOnlyStreams.forEach { addAll(listOfNotNull(it.toStreamOption(StreamKind.VIDEO_ONLY))) }
            val multiTrack = info.audioStreams.map { it.audioTrackId }.distinct().size > 1
            info.audioStreams.forEach { addAll(listOfNotNull(it.toStreamOption(multiTrack))) }
        }
        return MediaInfo(
            platform = platform,
            sourceUrl = singleUrl,
            title = info.name.orEmpty().ifBlank { platform.displayName },
            uploader = info.uploaderName?.takeIf { it.isNotBlank() },
            durationSec = info.duration.takeIf { it > 0 },
            thumbnailUrl = info.thumbnails.maxByOrNull { it.height }?.url,
            streams = fallbackStreams,
        )
    }

    companion object {
        const val MAX_PLAYLIST_ITEMS = 1000
        fun youtube() = NewPipeBackedExtractor(Platform.YOUTUBE, ServiceList.YouTube)
        fun soundCloud() = NewPipeBackedExtractor(Platform.SOUNDCLOUD, ServiceList.SoundCloud)
    }
}

internal fun VideoStream.toStreamOption(kind: StreamKind): StreamOption? {
    if (deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP || !isUrl) return null
    val fmt = format ?: return null
    val h = height.takeIf { it > 0 } ?: resolution.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
    val prefix = if (kind == StreamKind.VIDEO_ONLY) "vo" else "mx"
    val size = itagItem?.contentLength?.takeIf { it > 0 }
    return StreamOption(
        id = "$prefix-$itag-$h-$fps-${fmt.suffix}",
        kind = kind,
        url = content,
        mimeType = fmt.mimeType,
        ext = fmt.suffix,
        codec = codec,
        width = width.coerceAtLeast(0),
        height = h,
        fps = fps.coerceAtLeast(0),
        bitrateKbps = (bitrate / 1000).coerceAtLeast(0),
        sizeBytes = size,
        chunked = content.contains("googlevideo.com"),
    )
}

internal fun AudioStream.toStreamOption(multiTrack: Boolean): StreamOption? {
    val fmt = format ?: return null
    if (!isUrl) return null
    val delivery = when (deliveryMethod) {
        DeliveryMethod.PROGRESSIVE_HTTP -> Delivery.HTTP
        DeliveryMethod.HLS -> Delivery.HLS
        else -> return null
    }
    val kbps = averageBitrate.takeIf { it > 0 } ?: (bitrate / 1000).coerceAtLeast(0)
    val original = audioTrackType == null || audioTrackType == AudioTrackType.ORIGINAL
    val size = itagItem?.contentLength?.takeIf { it > 0 }
    return StreamOption(
        id = "au-${id}-${fmt.suffix}-$kbps-${audioTrackId ?: ""}-${delivery.name}",
        kind = StreamKind.AUDIO_ONLY,
        url = content,
        mimeType = fmt.mimeType,
        ext = fmt.suffix,
        delivery = delivery,
        codec = codec,
        bitrateKbps = kbps,
        sizeBytes = size,
        chunked = content.contains("googlevideo.com"),
        isOriginalTrack = original,
        trackName = if (multiTrack) audioTrackName else null,
    )
}
