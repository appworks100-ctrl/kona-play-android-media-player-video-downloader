package com.kona.mediadownloader.extract

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.UserAgents
import okhttp3.HttpUrl
import org.jsoup.Jsoup

/** Any other site: direct media links, or pages that expose a media file via og:video / <video> / <audio>. */
class DirectMediaExtractor(private val http: Http = Http()) : MediaExtractor {
    override val platform = Platform.DIRECT
    override fun canHandle(url: HttpUrl) = true

    private val ua = mapOf("User-Agent" to UserAgents.DESKTOP)

    override suspend fun extract(url: String): MediaInfo {
        val p = http.probe(url, ua)
        if (p.code !in 200..299) throw ErrorMapper.fromHttp(p.code, url)
        val ct = p.contentType?.substringBefore(';')?.trim()?.lowercase()
        val byExt = guessFromExtension(url)
        val type = when {
            ct != null && (ct.startsWith("video/") || ct.startsWith("audio/")) -> ct
            ct != null && ct.endsWith("octet-stream") -> byExt
            ct == null || !ct.contains("html") -> byExt
            else -> null
        }
        if (type != null) return direct(p.finalUrl, type, null, p.totalBytes)

        // HTML page: look for an embedded media file.
        val page = http.getText(url, ua)
        val doc = Jsoup.parse(page, url)
        val candidate = listOf(
            doc.select("meta[property=og:video:secure_url]").attr("content"),
            doc.select("meta[property=og:video]").attr("content"),
            doc.select("meta[property=og:audio]").attr("content"),
            doc.select("video[src]").attr("abs:src"),
            doc.select("video source[src]").attr("abs:src"),
            doc.select("audio[src]").attr("abs:src"),
            doc.select("audio source[src]").attr("abs:src"),
        ).firstOrNull { it.isNotBlank() }
            ?: audioLinks(doc).let { l -> l.firstOrNull()?.takeIf { first -> l.all { stem(it) == stem(first) } } }
            ?: throw KonaError(ErrorCode.UNSUPPORTED_PLATFORM, "No directly accessible media found on this page")
        val cp = http.probe(candidate, ua)
        if (cp.code !in 200..299) throw ErrorMapper.fromHttp(cp.code, candidate)
        val cct = cp.contentType?.substringBefore(';')?.trim()?.lowercase()
        val mt = cct?.takeIf { it.startsWith("video/") || it.startsWith("audio/") } ?: guessFromExtension(candidate)
            ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Unsupported media type: ${cct ?: "unknown"}")
        val info = direct(cp.finalUrl, mt, doc.select("meta[property=og:title]").attr("content").ifBlank { doc.title() }, cp.totalBytes)
        if (!mt.startsWith("audio/")) return info
        // The same recording in other qualities on this page (FLAC, MP3 320, MP3 192, ...).
        val others = audioLinks(doc).filter { it != candidate && stem(it) == stem(candidate) }.take(5).mapIndexedNotNull { i, link ->
            val op = runCatching { http.probe(link, ua) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            val type = guessFromExtension(link)
            if (op == null || type == null || op.code !in 200..299 || op.contentType?.contains("html", true) == true) null
            else direct(op.finalUrl, type, null, op.totalBytes).streams.first().let { it.copy(id = "${it.id}-${i + 1}", bitrateKbps = bitrateInName(link)) }
        }
        val main = info.streams.first().copy(bitrateKbps = bitrateInName(candidate))
        return info.copy(streams = listOf(main) + others)
    }

    /** Links of this page that point straight at an audio file. */
    private fun audioLinks(doc: org.jsoup.nodes.Document): List<String> =
        (doc.select("audio[src], audio source[src]").map { it.attr("abs:src") } + doc.select("a[href]").map { it.attr("abs:href") })
            .filter { it.startsWith("http", true) && guessFromExtension(it)?.startsWith("audio/") == true }.distinct()

    private fun direct(url: String, mime: String, title: String?, size: Long?): MediaInfo {
        val ext = extensionFor(mime) ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Unsupported media type: $mime")
        val isAudio = mime.startsWith("audio/")
        val s = StreamOption(
            id = "direct-$ext", kind = if (isAudio) StreamKind.AUDIO_ONLY else StreamKind.MUXED,
            url = url, mimeType = mime, ext = ext, sizeBytes = size,
        )
        val name = title?.takeIf { it.isNotBlank() }
            ?: url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.').ifBlank { "media" }
        return MediaInfo(Platform.DIRECT, url, name, runCatching { java.net.URI(url).host }.getOrNull(), null, null, listOf(s))
    }

    companion object {
        private val quality = Regex("""[_\-. (]+(?:(?:320|256|192)[_\- ]?(?:kbps|kb|k)?|(?:160|128|96|64)[_\- ]?(?:kbps|kb|k)|vbr)[)]?$""", RegexOption.IGNORE_CASE)

        private fun fileName(url: String) = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringBeforeLast('.')

        /** File name without its quality mark: "song_320kb.mp3" and "song.flac" are the same recording. */
        fun stem(url: String): String = fileName(url).lowercase().replace("%20", " ").let { quality.replace(it, "").ifBlank { it } }

        /** Bitrate written in the file name ("song-320.mp3"), or 0. */
        fun bitrateInName(url: String): Int = quality.find(fileName(url).replace("%20", " "))?.value?.filter { it.isDigit() }?.toIntOrNull() ?: 0

        fun guessFromExtension(url: String): String? =
            when (url.substringBefore('?').substringAfterLast('.', "").lowercase()) {
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                "mov" -> "video/quicktime"
                "mkv" -> "video/x-matroska"
                "3gp" -> "video/3gpp"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "aac" -> "audio/aac"
                "ogg", "oga", "opus" -> "audio/ogg"
                "wav" -> "audio/wav"
                "flac" -> "audio/flac"
                else -> null
            }

        fun extensionFor(mime: String): String? = when (mime.lowercase().substringBefore(';').trim()) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            "video/3gpp" -> "3gp"
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a" -> "m4a"
            "audio/aac" -> "aac"
            "audio/ogg" -> "ogg"
            "audio/webm" -> "webm"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/flac", "audio/x-flac" -> "flac"
            else -> null
        }
    }
}
