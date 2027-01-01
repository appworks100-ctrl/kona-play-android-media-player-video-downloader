package com.kona.mediadownloader.extract

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.RedirectResolver
import com.kona.mediadownloader.core.StreamValidator
import com.kona.mediadownloader.core.UrlNormalizer
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

interface MediaExtractor {
    val platform: Platform
    fun canHandle(url: HttpUrl): Boolean = Platform.detect(url.host) == platform
    /** [url] is already normalized and redirect-resolved. */
    suspend fun extract(url: String): MediaInfo
}

class ExtractorRegistry(
    private val extractors: List<MediaExtractor>,
    private val resolver: RedirectResolver,
) {
    fun forUrl(url: HttpUrl): MediaExtractor? = extractors.firstOrNull { it.canHandle(url) }

    /** Full pipeline: normalize → resolve redirects → pick provider → extract → validate streams. */
    suspend fun extract(rawUrl: String): MediaInfo {
        val normalized = UrlNormalizer.normalize(rawUrl)
        val resolved = UrlNormalizer.normalize(resolver.resolve(normalized))
        val http = resolved.toHttpUrlOrNull() ?: throw KonaError(ErrorCode.INVALID_URL, "Invalid URL")
        val ex = forUrl(http) ?: throw KonaError(ErrorCode.UNSUPPORTED_PLATFORM, "No provider for ${http.host}")
        val info = try {
            ex.extract(resolved)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            throw ErrorMapper.fromThrowable(t)
        }
        val valid = StreamValidator.filter(info.streams)
        if (valid.isEmpty() && info.playlistEntries.isNullOrEmpty()) {
            val why = if (info.streams.isEmpty()) "the extractor returned no streams"
            else "rejected: " + info.streams.take(5).joinToString { "${it.id} [${it.delivery}, ${it.mimeType}]" }
            throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "${info.platform.displayName}: no supported stream ($why)")
        }
        return info.copy(streams = valid)
    }
}
