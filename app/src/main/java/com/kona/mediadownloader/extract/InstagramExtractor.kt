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

/**
 * Instagram public posts/reels. Strategy: (1) Open Graph tags served to link-preview crawlers,
 * (2) the public /embed/captioned page (video element or embedded context JSON).
 * Private accounts and login-walled content cannot be downloaded.
 */
class InstagramExtractor(private val http: Http = Http()) : MediaExtractor {
    override val platform = Platform.INSTAGRAM

    override suspend fun extract(url: String): MediaInfo {
        val code = shortcode(url) ?: throw KonaError(ErrorCode.INVALID_URL, "No post/reel id in Instagram URL")
        val main = http.get(url, mapOf("User-Agent" to UserAgents.CRAWLER, "Accept-Language" to "en-US,en;q=0.9"))
        if (main.code == 404) throw KonaError(ErrorCode.HTTP_404, "Post not found")
        if (main.code in 200..299) {
            parseOpenGraph(Jsoup.parse(main.body), url)?.let { return it }
            parseEmbed(main.body, url)?.let { return it }
        }
        val embed = http.get(
            "https://www.instagram.com/p/$code/embed/captioned/",
            mapOf("User-Agent" to UserAgents.DESKTOP),
        )
        if (embed.code in 200..299) parseEmbed(embed.body, url)?.let { return it }
        throw KonaError(
            ErrorCode.AUTH_REQUIRED,
            "Instagram did not expose a public video for this link (private account, photo post, or login required)",
        )
    }

    internal fun parseOpenGraph(doc: Document, sourceUrl: String): MediaInfo? {
        fun meta(p: String) = doc.select("meta[property=$p]").attr("content").ifBlank { null }
        val video = meta("og:video:secure_url") ?: meta("og:video") ?: return null
        val s = StreamOption(
            id = "ig-og", kind = StreamKind.MUXED, url = video.replace("&amp;", "&"), mimeType = "video/mp4", ext = "mp4",
            width = meta("og:video:width")?.toIntOrNull() ?: 0, height = meta("og:video:height")?.toIntOrNull() ?: 0,
            headers = mapOf("User-Agent" to UserAgents.DESKTOP)
        )
        val title = meta("og:title").orEmpty()
        return MediaInfo(
            platform, sourceUrl,
            title = title.ifBlank { "Instagram video" },
            uploader = title.substringBefore(" on Instagram", "").ifBlank { null },
            durationSec = null, thumbnailUrl = meta("og:image"), streams = listOf(s),
        )
    }

    internal fun parseEmbed(html: String, sourceUrl: String): MediaInfo? {
        val doc = Jsoup.parse(html)
        var videoUrl = doc.selectFirst("video[src]")?.attr("src")?.ifBlank { null }
        if (videoUrl == null) {
            for (script in doc.select("script")) {
                val text = script.data()
                // contextJSON is a JSON string holding another JSON document.
                for (ctx in JsonScan.stringValues(text, "contextJSON")) {
                    val el = runCatching { lenientJson.parseToJsonElement(ctx) }.getOrNull() ?: continue
                    el.findFirstString("video_url")?.let { videoUrl = it }
                    if (videoUrl != null) break
                }
                if (videoUrl == null) videoUrl = JsonScan.stringValues(text, "video_url").firstOrNull()
                if (videoUrl != null) break
            }
        }
        val u = videoUrl?.replace("\\/", "/")?.replace("&amp;", "&") ?: return null
        return MediaInfo(
            platform, sourceUrl,
            title = doc.select("div.Caption, .Caption").text().take(100).ifBlank { "Instagram video" },
            uploader = doc.selectFirst(".UsernameText")?.text(),
            durationSec = null,
            thumbnailUrl = doc.selectFirst("img.EmbeddedMediaImage")?.attr("src")?.ifBlank { null },
            streams = listOf(StreamOption(id = "ig-embed", kind = StreamKind.MUXED, url = u, mimeType = "video/mp4", ext = "mp4", headers = mapOf("User-Agent" to UserAgents.DESKTOP))),
        )
    }

    companion object {
        fun shortcode(url: String): String? =
            Regex("""instagram\.com/(?:[A-Za-z0-9_.]+/)?(?:p|reel|reels|tv|share/p|share/reel)/([A-Za-z0-9_-]+)""").find(url)?.groupValues?.get(1)
    }
}
