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

/** X / Twitter via the public syndication endpoint that powers embedded posts (public posts only). */
class TwitterExtractor(private val http: Http = Http()) : MediaExtractor {
    override val platform = Platform.TWITTER

    override suspend fun extract(url: String): MediaInfo {
        val id = statusId(url) ?: throw KonaError(ErrorCode.INVALID_URL, "No post id found in URL")
        val api = "https://cdn.syndication.twimg.com/tweet-result?id=$id&lang=en&token=${token(id)}"
        val json = http.getJson(api, mapOf("User-Agent" to UserAgents.DESKTOP, "Referer" to "https://platform.twitter.com/"))
        return parseTweet(json, url)
    }

    internal fun parseTweet(root: JsonElement, sourceUrl: String): MediaInfo {
        if (root["__typename"].str == "TweetTombstone") {
            throw KonaError(ErrorCode.PRIVATE_CONTENT, "This post is unavailable (deleted, protected, or restricted)")
        }
        val details = root["mediaDetails"].list().filter { it["type"].str.let { t -> t == "video" || t == "animated_gif" } }
        val media = details.firstOrNull()
            ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "This post does not contain a downloadable video")
        val variants = media.at("video_info", "variants").list()
            .filter { it["content_type"].str == "video/mp4" && !it["url"].str.isNullOrBlank() }
        if (variants.isEmpty()) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No MP4 variants in this post")
        val dims = Regex("""/(\d{2,5})x(\d{2,5})/""")
        val streams = variants.map { v ->
            val u = v["url"].str!!
            val m = dims.find(u)
            val w = m?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val h = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val br = (v["bitrate"].int ?: 0) / 1000
            StreamOption(
                id = "tw-$br-${w}x$h", kind = StreamKind.MUXED, url = u, mimeType = "video/mp4", ext = "mp4",
                width = w, height = h, bitrateKbps = br,
            )
        }
        val user = root["user"]
        val text = root["text"].str?.replace(Regex("https://t\\.co/\\S+"), "")?.trim().orEmpty()
        val handle = user["screen_name"].str
        return MediaInfo(
            platform = platform,
            sourceUrl = sourceUrl,
            title = text.take(100).ifBlank { "Post by @${handle ?: "unknown"}" },
            uploader = user["name"].str ?: handle,
            durationSec = media.at("video_info", "duration_millis").long?.div(1000),
            thumbnailUrl = media["media_url_https"].str,
            streams = streams,
        )
    }

    companion object {
        fun statusId(url: String): String? = Regex("""/status(?:es)?/(\d+)""").find(url)?.groupValues?.get(1)

        /**
         * Token expected by the syndication endpoint: base-36 form of (id / 1e15) * PI without zeros/dot.
         * Limitation note: This token algorithm is reverse-engineered from Twitter's web syndication client.
         * If Twitter modifies the syndication requirements, requests will fail gracefully with typed KonaErrors.
         */
        fun token(id: String): String {
            val v = id.toDouble() / 1e15 * Math.PI
            val ip = v.toLong()
            val sb = StringBuilder(ip.toString(36)).append('.')
            var frac = v - ip
            repeat(11) {
                frac *= 36
                val d = frac.toInt()
                sb.append(d.toString(36))
                frac -= d
            }
            return sb.toString().replace(Regex("(0+|\\.)"), "")
        }
    }
}
