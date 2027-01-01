package com.kona.mediadownloader.extract

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.UserAgents
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** Facebook public videos / reels: parses the JSON blobs embedded in the page with a real HTML + JSON parser. */
class FacebookExtractor(private val http: Http = Http()) : MediaExtractor {
    override val platform = Platform.FACEBOOK

    override suspend fun extract(url: String): MediaInfo {
        val r = http.get(url, BROWSER_HEADERS)
        if (r.code == 404) throw KonaError(ErrorCode.HTTP_404, "Video not found")

        var doc = Jsoup.parse(r.body, r.finalUrl)
        var info = runCatching { parse(doc, url) }.getOrNull()

        // Fallback to crawler User-Agent if desktop response returned login wall or no streams
        if (info == null || info.streams.isEmpty()) {
            val crawlerResp = http.get(url, mapOf("User-Agent" to UserAgents.CRAWLER, "Accept-Language" to "en-US,en;q=0.9"))
            if (crawlerResp.code in 200..299) {
                doc = Jsoup.parse(crawlerResp.body, crawlerResp.finalUrl)
                info = runCatching { parse(doc, url) }.getOrNull()
            }
        }

        if (info == null || info.streams.isEmpty()) {
            throw KonaError(
                ErrorCode.AUTH_REQUIRED,
                "No public video stream found. The video may be private or Facebook requires login.",
            )
        }
        return info
    }

    internal fun parse(doc: Document, sourceUrl: String): MediaInfo {
        var hd: String? = null
        var sd: String? = null

        for (script in doc.select("script")) {
            val data = script.data().ifBlank { script.html() }
            if (!data.contains("playable_url") && !data.contains("browser_native") && !data.contains("sd_src") && !data.contains("hd_src")) continue

            val el = runCatching { lenientJson.parseToJsonElement(data) }.getOrNull()
            if (el != null) {
                hd = hd ?: el.findFirstString("browser_native_hd_url")
                    ?: el.findFirstString("playable_url_quality_hd")
                    ?: el.findFirstString("hd_src")
                    ?: el.findFirstString("hd_src_no_ratelimit")
                sd = sd ?: el.findFirstString("browser_native_sd_url")
                    ?: el.findFirstString("playable_url")
                    ?: el.findFirstString("sd_src")
                    ?: el.findFirstString("sd_src_no_ratelimit")
            }

            if (hd == null) {
                hd = Regex("""["'](?:browser_native_hd_url|playable_url_quality_hd|hd_src)["']\s*:\s*["']([^"']+)["']""")
                    .find(data)?.groupValues?.get(1)?.replace("\\/", "/")
            }
            if (sd == null) {
                sd = Regex("""["'](?:browser_native_sd_url|playable_url|sd_src)["']\s*:\s*["']([^"']+)["']""")
                    .find(data)?.groupValues?.get(1)?.replace("\\/", "/")
            }
            if (hd != null && sd != null) break
        }

        if (hd == null && sd == null) {
            sd = doc.select("meta[property=og:video:secure_url]").attr("content").ifBlank {
                doc.select("meta[property=og:video]").attr("content")
            }.ifBlank { null }
        }

        val streams = buildList {
            hd?.let { add(option(it, "HD")) }
            sd?.takeIf { it != hd }?.let { add(option(it, "SD")) }
        }

        if (streams.isEmpty()) {
            throw KonaError(
                ErrorCode.AUTH_REQUIRED,
                "No public video stream found. The video may be private or Facebook requires login.",
            )
        }

        return MediaInfo(
            platform = platform,
            sourceUrl = sourceUrl,
            title = doc.select("meta[property=og:title]").attr("content").ifBlank { doc.title() }.ifBlank { "Facebook video" },
            uploader = null,
            durationSec = doc.select("meta[property=og:video:duration]").attr("content").toLongOrNull(),
            thumbnailUrl = doc.select("meta[property=og:image]").attr("content").ifBlank { null },
            streams = streams,
        )
    }

    companion object {
        /** Browser-like navigation headers; without them Facebook returns its login page instead of the video data. */
        internal val BROWSER_HEADERS = mapOf(
            "User-Agent" to UserAgents.CHROME,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
            "Upgrade-Insecure-Requests" to "1",
        )
    }

    private fun option(u: String, tag: String) = StreamOption(
        id = "fb-${tag.lowercase()}", kind = StreamKind.MUXED, url = u.replace("&amp;", "&"), mimeType = "video/mp4", ext = "mp4", qualityTag = tag,
        headers = mapOf("User-Agent" to UserAgents.DESKTOP)
    )
}
