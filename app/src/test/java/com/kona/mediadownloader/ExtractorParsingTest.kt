package com.kona.mediadownloader

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.extract.FacebookExtractor
import com.kona.mediadownloader.extract.InstagramExtractor
import com.kona.mediadownloader.extract.JsonScan
import com.kona.mediadownloader.extract.TikTokExtractor
import com.kona.mediadownloader.extract.TwitterExtractor
import com.kona.mediadownloader.extract.lenientJson
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractorParsingTest {
    private fun json(s: String) = lenientJson.parseToJsonElement(s)

    @Test fun twitterVariants() {
        val j = json(
            """{"text":"clip https://t.co/abc","user":{"name":"Alice","screen_name":"alice"},
            "mediaDetails":[{"type":"video","media_url_https":"https://pbs/t.jpg","video_info":{"duration_millis":5000,"variants":[
            {"content_type":"application/x-mpegURL","url":"https://v/pl.m3u8"},
            {"bitrate":832000,"content_type":"video/mp4","url":"https://video.twimg.com/vid/avc1/640x360/a.mp4"},
            {"bitrate":2176000,"content_type":"video/mp4","url":"https://video.twimg.com/vid/avc1/1280x720/b.mp4"}]}}]}""",
        )
        val info = TwitterExtractor().parseTweet(j, "https://x.com/alice/status/1")
        assertEquals(listOf(360, 720), info.streams.map { it.quality })
        assertEquals("clip", info.title); assertEquals("Alice", info.uploader); assertEquals(5L, info.durationSec)
        assertTrue(info.streams.all { it.kind == StreamKind.MUXED && it.ext == "mp4" })
    }

    @Test fun twitterWithoutVideoOrTombstone() {
        val e = assertThrows(KonaError::class.java) { TwitterExtractor().parseTweet(json("""{"text":"hi","mediaDetails":[{"type":"photo"}]}"""), "u") }
        assertEquals(ErrorCode.UNSUPPORTED_STREAM, e.code)
        val t = assertThrows(KonaError::class.java) { TwitterExtractor().parseTweet(json("""{"__typename":"TweetTombstone"}"""), "u") }
        assertEquals(ErrorCode.PRIVATE_CONTENT, t.code)
        assertEquals("1234567890", TwitterExtractor.statusId("https://x.com/a/status/1234567890/video/1"))
        assertTrue(TwitterExtractor.token("1234567890123456789").isNotEmpty())
    }

    @Test fun tiktokPrefersH264AndReadsMetadata() {
        val j = json(
            """{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"statusCode":0,"itemInfo":{"itemStruct":{"desc":"Hello","author":{"uniqueId":"u","nickname":"Nick"},
            "video":{"duration":15,"cover":"https://c/x.jpg","width":576,"height":1024,"playAddr":"https://p/play.mp4","bitrateInfo":[
            {"Bitrate":1200000,"GearName":"normal_540_0","CodecType":"h264","PlayAddr":{"UrlList":["https://v/a.mp4"],"DataSize":"5000","Width":576,"Height":1024}},
            {"Bitrate":2500000,"GearName":"normal_720_0","CodecType":"h265","PlayAddr":{"UrlList":["https://v/b.mp4"],"DataSize":"7000","Width":720,"Height":1280}}]}}}}}}""",
        )
        val info = TikTokExtractor().parse(j, "https://www.tiktok.com/@u/video/1")
        assertEquals(1, info.streams.size)
        val s = info.streams.single()
        assertEquals(576, s.quality); assertEquals(5000L, s.sizeBytes); assertEquals("https://www.tiktok.com/", s.headers["Referer"])
        assertEquals("Nick", info.uploader); assertEquals(15L, info.durationSec)
    }

    @Test fun tiktokUnavailableStatus() {
        val j = json("""{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"statusCode":10204}}}""")
        assertThrows(KonaError::class.java) { TikTokExtractor().parse(j, "u") }
    }

    @Test fun facebookReadsEmbeddedJson() {
        val html = """<html><head><meta property="og:title" content="FB title"/></head><body>
            <script type="application/json">{"a":{"b":[{"browser_native_hd_url":"https://v/hd.mp4","browser_native_sd_url":"https://v/sd.mp4"}]}}</script></body></html>"""
        val info = FacebookExtractor().parse(Jsoup.parse(html), "https://www.facebook.com/watch/?v=1")
        assertEquals(listOf("HD", "SD"), info.streams.map { it.qualityTag }); assertEquals("FB title", info.title)
        val none = assertThrows(KonaError::class.java) { FacebookExtractor().parse(Jsoup.parse("<html></html>"), "u") }
        assertEquals(ErrorCode.AUTH_REQUIRED, none.code)
    }

    @Test fun instagramOpenGraphAndEmbed() {
        val og = """<meta property="og:video" content="https://v/r.mp4"/><meta property="og:video:width" content="720"/>
            <meta property="og:video:height" content="1280"/><meta property="og:title" content="alice on Instagram: hi"/>"""
        val info = InstagramExtractor().parseOpenGraph(Jsoup.parse(og), "https://www.instagram.com/reel/AbC/")!!
        assertEquals(720, info.streams.single().quality); assertEquals("alice", info.uploader)
        assertNull(InstagramExtractor().parseOpenGraph(Jsoup.parse("<html></html>"), "u"))

        val embed = """<html><body><script>window.__x({"contextJSON":"{\"gql_data\":{\"video_url\":\"https:\/\/v\/e.mp4\"}}"});</script></body></html>"""
        val e = InstagramExtractor().parseEmbed(embed, "u")
        assertEquals("https://v/e.mp4", e!!.streams.single().url)
        assertEquals("AbC_1-x", InstagramExtractor.shortcode("https://www.instagram.com/reel/AbC_1-x/?igsh=1"))
    }

    @Test fun jsonScanDecodesEscapes() {
        val text = """var a = {"k": "https:\/\/x\/y?a=1\u0026b=2", "other":"z"}; {"k":"second"}"""
        assertEquals(listOf("https://x/y?a=1&b=2", "second"), JsonScan.stringValues(text, "k"))
        assertNotNull(lenientJson.parseToJsonElement("""{"a":1}"""))
    }
}
