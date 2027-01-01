package com.kona.mediadownloader

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.RedirectResolver
import com.kona.mediadownloader.core.SharedInput
import com.kona.mediadownloader.core.ShareInputParser
import com.kona.mediadownloader.core.UrlNormalizer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareInputParserTest {
    private val send = ShareInputParser.ACTION_SEND
    private val view = ShareInputParser.ACTION_VIEW

    @Test fun sendTextWithSurroundingWordsExtractsUrl() {
        val r = ShareInputParser.parse(send, null, "Check this out https://youtu.be/abc123XYZ_1?si=foo. Cool!", null)
        assertEquals(SharedInput.Remote("https://youtu.be/abc123XYZ_1?si=foo"), r)
    }

    @Test fun trailingPunctuationAndParensAreTrimmed() {
        val r = ShareInputParser.parse(send, null, "(https://x.com/a/status/1)", null)
        assertEquals(SharedInput.Remote("https://x.com/a/status/1"), r)
    }

    @Test fun wwwWithoutSchemeGetsHttps() {
        val r = ShareInputParser.parse(send, null, "see www.example.com/video.mp4 now", null)
        assertEquals(SharedInput.Remote("https://www.example.com/video.mp4"), r)
    }

    @Test fun viewIntentWithHttpsData() {
        assertEquals(SharedInput.Remote("https://vimeo.com/123"), ShareInputParser.parse(view, "https://vimeo.com/123", null, null))
    }

    @Test fun contentUriIsLocalNotRemote() {
        assertTrue(ShareInputParser.parse(send, null, null, "content://media/external/video/1") is SharedInput.Local)
        assertTrue(ShareInputParser.parse(view, "file:///sdcard/a.mp4", null, null) is SharedInput.Local)
    }

    @Test fun textUrlWinsOverStream() {
        val r = ShareInputParser.parse(send, null, "https://soundcloud.com/a/c", "content://x/1")
        assertEquals(SharedInput.Remote("https://soundcloud.com/a/c"), r)
    }

    @Test fun noUrlGivesNone() {
        assertEquals(SharedInput.None, ShareInputParser.parse(send, null, "hello world", null))
        assertEquals(SharedInput.None, ShareInputParser.parse(null, null, null, null))
    }
}

class UrlNormalizerTest {
    @Test fun stripsTrackingParams() {
        assertEquals("https://soundcloud.com/a/b?foo=1", UrlNormalizer.normalize("https://soundcloud.com/a/b?utm_source=a&foo=1#frag"))
    }

    @Test fun twitterAliasAndTracking() {
        assertEquals("https://x.com/u/status/1", UrlNormalizer.normalize("https://twitter.com/u/status/1?s=20&t=abc"))
        assertEquals("https://x.com/u/status/1", UrlNormalizer.normalize("https://mobile.twitter.com/u/status/1"))
    }

    @Test fun youtubeVariantsBecomeCanonical() {
        val c = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        assertEquals(c, UrlNormalizer.normalize("https://youtu.be/dQw4w9WgXcQ?si=x"))
        assertEquals(c, UrlNormalizer.normalize("https://m.youtube.com/watch?v=dQw4w9WgXcQ&feature=share"))
        assertEquals(c, UrlNormalizer.normalize("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("$c&t=42", UrlNormalizer.normalize("https://youtu.be/dQw4w9WgXcQ?t=42&si=x"))
    }

    @Test fun mobileFacebookHost() {
        assertEquals("https://www.facebook.com/watch/?v=1", UrlNormalizer.normalize("https://m.facebook.com/watch/?v=1"))
    }

    @Test fun invalidUrlsThrowTypedError() {
        for (bad in listOf("not a url", "ftp://example.com/a", "")) {
            val e = assertThrows(KonaError::class.java) { UrlNormalizer.normalize(bad) }
            assertEquals(ErrorCode.INVALID_URL, e.code)
        }
    }
}

class PlatformDetectionTest {
    @Test fun detectsHosts() {
        val cases = mapOf(
            "www.youtube.com" to Platform.YOUTUBE, "youtu.be" to Platform.YOUTUBE, "m.youtube.com" to Platform.YOUTUBE,
            "music.youtube.com" to Platform.YOUTUBE, "soundcloud.com" to Platform.SOUNDCLOUD, "on.soundcloud.com" to Platform.SOUNDCLOUD,
            "x.com" to Platform.TWITTER, "twitter.com" to Platform.TWITTER, "t.co" to Platform.TWITTER,
            "www.facebook.com" to Platform.FACEBOOK, "fb.watch" to Platform.FACEBOOK, "vm.tiktok.com" to Platform.TIKTOK,
            "www.instagram.com" to Platform.INSTAGRAM, 
            "example.com" to Platform.DIRECT, "notyoutube.com" to Platform.DIRECT,
        )
        cases.forEach { (host, p) -> assertEquals(host, p, Platform.detect(host)) }
    }
}

class RedirectResolverTest {
    @Test fun followsRedirectChain() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/b"))
            s.enqueue(MockResponse().setResponseCode(301).setHeader("Location", "/c"))
            s.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
            s.start()
            val final = RedirectResolver(OkHttpClient()).follow(s.url("/a").toString())
            assertEquals(s.url("/c").toString(), final)
        }
    }

    @Test fun knowsWhichLinksNeedResolving() {
        val r = RedirectResolver(OkHttpClient())
        assertTrue(r.needsResolving("https://vm.tiktok.com/ZMabc/"))
        assertTrue(r.needsResolving("https://t.co/abc"))
        assertTrue(r.needsResolving("https://www.facebook.com/share/v/abc/"))
        assertTrue(r.needsResolving("https://on.soundcloud.com/example"))
        assertTrue(r.needsResolving("https://snd.sc/example"))
        assertFalse(r.needsResolving("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    }
}
