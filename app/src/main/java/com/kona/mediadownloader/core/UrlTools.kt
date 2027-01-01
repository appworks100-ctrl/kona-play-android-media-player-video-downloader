package com.kona.mediadownloader.core

import com.kona.mediadownloader.net.UserAgents
import com.kona.mediadownloader.net.executeCancellable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface SharedInput {
    data class Remote(val url: String) : SharedInput
    /** A content:// or file:// URI — a local file, never a web URL. */
    data class Local(val uri: String) : SharedInput
    data object None : SharedInput
}

/** Pure-Kotlin parsing of share/view intents (the Android layer only passes strings in). */
object ShareInputParser {
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_VIEW = "android.intent.action.VIEW"

    private val urlRegex = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"'“”‘’]+""")
    private const val trailing = ".,;:!?)]}>*…"

    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = urlRegex.find(text) ?: return null
        var u = m.value.trimEnd { it in trailing || it == '”' || it == '’' }
        if (u.startsWith("www.", ignoreCase = true)) u = "https://$u"
        return u.toHttpUrlOrNull()?.let { u }
    }

    fun parse(action: String?, dataString: String?, extraText: String?, streamUri: String?): SharedInput {
        fun classify(s: String): SharedInput = when {
            s.startsWith("http://", true) || s.startsWith("https://", true) ->
                extractUrl(s)?.let { SharedInput.Remote(it) } ?: SharedInput.None
            s.startsWith("content:", true) || s.startsWith("file:", true) -> SharedInput.Local(s)
            else -> SharedInput.None
        }
        return when (action) {
            ACTION_VIEW -> dataString?.let(::classify) ?: SharedInput.None
            ACTION_SEND -> {
                extractUrl(extraText)?.let { return SharedInput.Remote(it) }
                streamUri?.let(::classify) ?: dataString?.let(::classify) ?: SharedInput.None
            }
            else -> SharedInput.None
        }
    }
}

object UrlNormalizer {
    private val trackingParams = setOf(
        "fbclid", "igshid", "igsh", "gclid", "feature", "si", "pp", "ref", "ref_src", "ref_url",
        "share_id", "ttclid", "is_from_webapp", "sender_device", "_r", "_t", "mibextid", "app", "cbrd",
    )

    fun isHttp(raw: String) = raw.startsWith("http://", true) || raw.startsWith("https://", true)

    /** Validates and normalizes a URL. Throws [KonaError] with INVALID_URL when it is not a web URL. */
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        val withScheme = if (trimmed.startsWith("www.", true)) "https://$trimmed" else trimmed
        val url = withScheme.toHttpUrlOrNull()
            ?: throw KonaError(ErrorCode.INVALID_URL, "Not a valid web URL")
        val host = url.host.lowercase()
        val b = url.newBuilder().fragment(null)
        // Strip tracking parameters.
        for (name in url.queryParameterNames) {
            val n = name.lowercase()
            val twitterTracking = host.endsWith("twitter.com") || host == "x.com" || host.endsWith(".x.com")
            if (n.startsWith("utm_") || n in trackingParams || (twitterTracking && (n == "s" || n == "t"))) {
                b.removeAllQueryParameters(name)
            }
        }
        var out = b.build()

        // YouTube → canonical watch URL.
        youtubeId(out)?.let { id ->
            val t = out.queryParameter("t")
            val list = out.queryParameter("list")
            val nb = HttpUrl.Builder().scheme("https").host("www.youtube.com").addPathSegment("watch")
                .addQueryParameter("v", id)
            if (list != null) nb.addQueryParameter("list", list)
            if (t != null) nb.addQueryParameter("t", t)
            return nb.build().toString()
        }
        // Mobile / alias hosts.
        val newHost = when (host) {
            "mobile.twitter.com", "twitter.com", "www.twitter.com", "mobile.x.com", "www.x.com" -> "x.com"
            "m.facebook.com", "mbasic.facebook.com", "web.facebook.com", "mobile.facebook.com" -> "www.facebook.com"
            "m.soundcloud.com" -> "soundcloud.com"
            "m.tiktok.com" -> "www.tiktok.com"
            else -> host
        }
        if (newHost != host) out = out.newBuilder().host(newHost).build()
        return out.toString()
    }

    /** Video id of a YouTube watch/shorts/live/embed/youtu.be URL, else null. */
    fun youtubeId(url: HttpUrl): String? {
        val host = url.host.lowercase().removePrefix("www.").removePrefix("m.")
        val segs = url.pathSegments.filter { it.isNotEmpty() }
        val id = when {
            host == "youtu.be" -> segs.firstOrNull()
            host == "youtube.com" || host == "youtube-nocookie.com" -> when (segs.firstOrNull()) {
                "watch" -> url.queryParameter("v")
                "shorts", "live", "embed", "v" -> segs.getOrNull(1)
                else -> null
            }
            else -> null
        }
        return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,15}")) }
    }
}

/** Resolves shortened / share-redirect links to the real content URL. */
class RedirectResolver(private val client: OkHttpClient) {
    private val shortHosts = setOf(
        "t.co", "bit.ly", "tinyurl.com", "goo.gl", "lnkd.in", "vm.tiktok.com", "vt.tiktok.com", "fb.watch",
        "on.soundcloud.com", "snd.sc", "instagr.am",
    )

    fun needsResolving(raw: String): Boolean {
        val url = raw.toHttpUrlOrNull() ?: return false
        val host = url.host.lowercase()
        val path = url.encodedPath
        return host in shortHosts ||
            (host.endsWith("tiktok.com") && path.startsWith("/t/")) ||
            (host.endsWith("facebook.com") && path.startsWith("/share/")) ||
            (host.endsWith("instagram.com") && path.startsWith("/share/"))
    }

    suspend fun resolve(url: String): String =
        if (needsResolving(url)) runCatching { follow(url) }.getOrDefault(url) else url

    /** Follows HTTP redirects and returns the final URL (OkHttp follows up to 20 hops). */
    suspend fun follow(url: String): String {
        // Instagram answers /share/ links with an HTML page (no redirect) to browsers; link-preview
        // crawlers get a real HTTP redirect to /reel/<code>/ or /p/<code>/.
        val host = url.toHttpUrlOrNull()?.host.orEmpty().lowercase()
        val ua = if (host.endsWith("instagram.com") || host == "instagr.am") UserAgents.CRAWLER else UserAgents.MOBILE
        val req = Request.Builder().url(url).header("User-Agent", ua).get().build()
        return client.executeCancellable(req) { it.request.url.toString() }
    }
}
