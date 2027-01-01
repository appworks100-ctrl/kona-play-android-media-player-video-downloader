package com.kona.mediadownloader.extract

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.UserAgents
import kotlinx.serialization.json.JsonElement
import org.jsoup.Jsoup

/**
 * TikTok: reads the hydration JSON (`__UNIVERSAL_DATA_FOR_REHYDRATION__`) of the video page.
 * Session cookies set by the page are kept in the shared cookie jar and re-used by the downloader.
 */
class TikTokExtractor(private val http: Http = Http()) : MediaExtractor {
    override val platform = Platform.TIKTOK

    override suspend fun extract(url: String): MediaInfo {
        val r = http.get(url, mapOf("User-Agent" to UserAgents.DESKTOP, "Accept-Language" to "en-US,en;q=0.9"))
        if (r.code == 404) throw KonaError(ErrorCode.HTTP_404, "Video not found")
        if (r.code !in 200..299) throw ErrorMapperHttp.of(r.code, url)
        val doc = Jsoup.parse(r.body)
        val script = doc.selectFirst("script#__UNIVERSAL_DATA_FOR_REHYDRATION__")
            ?: doc.selectFirst("script#SIGI_STATE")
            ?: doc.selectFirst("script#__FRONTEND_DATA__")
            ?: throw KonaError(ErrorCode.EXTRACTION_FAILED, "TikTok page layout not recognised (data block missing)")
        return parse(lenientJson.parseToJsonElement(script.data()), url)
    }

    internal fun parse(root: JsonElement, sourceUrl: String): MediaInfo {
        val scope = root["__DEFAULT_SCOPE__"]
        val status = scope?.at("webapp.video-detail", "statusCode")?.int
        if (status != null && status != 0) {
            val code = if (status == 10222) ErrorCode.PRIVATE_CONTENT else ErrorCode.HTTP_404
            throw KonaError(code, "TikTok reports this video is unavailable (status $status)")
        }
        val item = scope?.at("webapp.video-detail", "itemInfo", "itemStruct")
            ?: (root["ItemModule"] as? kotlinx.serialization.json.JsonObject)?.values?.firstOrNull()
            ?: root["itemStruct"]
            ?: root["aweme_detail"]
            ?: throw KonaError(ErrorCode.EXTRACTION_FAILED, "Video data not found in TikTok page")
        val video = item["video"] ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "This TikTok post has no video (photo post?)")
        val headers = mapOf("Referer" to "https://www.tiktok.com/", "User-Agent" to UserAgents.DESKTOP)

        val candidates = mutableListOf<StreamOption>()
        for (b in video["bitrateInfo"].list()) {
            val addr = b["PlayAddr"]
            val u = addr["UrlList"].list().firstNotNullOfOrNull { it.str } ?: continue
            val codec = b["CodecType"].str.orEmpty()
            val w = addr["Width"].int ?: 0
            val h = addr["Height"].int ?: 0
            candidates += StreamOption(
                id = "tt-${b["GearName"].str ?: b["QualityType"].int ?: h}-$codec",
                kind = StreamKind.MUXED, url = u, mimeType = "video/mp4", ext = "mp4",
                codec = if (codec.contains("264")) "avc1" else if (codec.contains("265")) "hvc1" else null,
                width = w, height = h, bitrateKbps = (b["Bitrate"].int ?: 0) / 1000,
                sizeBytes = addr["DataSize"].str?.toLongOrNull() ?: addr["DataSize"].long, headers = headers,
            )
        }
        // Prefer H.264 (widest compatibility); keep H.265 only if there is nothing else.
        val h264 = candidates.filter { it.codec == "avc1" }
        var streams = (if (h264.isNotEmpty()) h264 else candidates).distinctBy { it.quality }
        if (streams.isEmpty()) {
            val playAddr = video["playAddr"] ?: video["play_addr"] ?: video["downloadAddr"]
            val u = playAddr?.str?.takeIf { it.isNotBlank() }
                ?: playAddr?.findFirstString("UrlList")
                ?: playAddr?.findFirstString("url_list")
                ?: video.findFirstString("playAddr")
                ?: video.findFirstString("play_addr")
                ?: video.findFirstString("downloadAddr")
            if (!u.isNullOrBlank()) {
                streams = listOf(
                    StreamOption(
                        id = "tt-play", kind = StreamKind.MUXED, url = u.replace("\\/", "/"), mimeType = "video/mp4", ext = "mp4",
                        width = video["width"].int ?: 0, height = video["height"].int ?: 0, headers = headers,
                    ),
                )
            }
        }
        if (streams.isEmpty()) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No playable stream in TikTok data")
        val author = item["author"]
        return MediaInfo(
            platform = platform,
            sourceUrl = sourceUrl,
            title = item["desc"].str?.takeIf { it.isNotBlank() } ?: "TikTok video",
            uploader = author["nickname"].str ?: author["uniqueId"].str,
            durationSec = video["duration"].long,
            thumbnailUrl = video["cover"].str ?: video["originCover"].str,
            streams = streams,
        )
    }
}

/** Small helper so extractors map statuses without depending on the core ErrorMapper import cycle in tests. */
internal object ErrorMapperHttp {
    fun of(code: Int, url: String) = com.kona.mediadownloader.core.ErrorMapper.fromHttp(code, url)
}
