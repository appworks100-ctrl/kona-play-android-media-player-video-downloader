package com.kona.mediadownloader.core

import com.kona.mediadownloader.extract.DirectMediaExtractor
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Decides whether copied text holds a link this app can download, so ordinary web links are left alone. */
object ClipLink {
    fun pick(text: String?): String? {
        val url = ShareInputParser.extractUrl(text) ?: return null
        val http = url.toHttpUrlOrNull() ?: return null
        val known = Platform.detect(http.host) != Platform.DIRECT && http.pathSegments.any { it.isNotEmpty() }
        return url.takeIf { known || DirectMediaExtractor.guessFromExtension(url) != null }
    }
}
