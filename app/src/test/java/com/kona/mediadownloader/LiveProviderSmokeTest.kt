package com.kona.mediadownloader

import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.RedirectResolver
import com.kona.mediadownloader.extract.ExtractorRegistry
import com.kona.mediadownloader.extract.FacebookExtractor
import com.kona.mediadownloader.extract.InstagramExtractor
import com.kona.mediadownloader.extract.NewPipeBackedExtractor
import com.kona.mediadownloader.extract.NewPipeDownloader
import com.kona.mediadownloader.extract.TikTokExtractor
import com.kona.mediadownloader.extract.TwitterExtractor
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.HttpClients
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Real-network smoke test of the providers (extraction + first bytes of the chosen stream).
 * Skipped unless the environment variable KONA_LIVE=1 is set, so normal offline runs are unaffected.
 * Run: set KONA_LIVE=1, then ./gradlew :app:testDebugUnitTest --tests "*LiveProviderSmokeTest*"
 */
class LiveProviderSmokeTest {
    private val http = Http()
    private val registry = ExtractorRegistry(
        listOf(
            NewPipeBackedExtractor.youtube(),
            NewPipeBackedExtractor.soundCloud(),
            FacebookExtractor(http),
            TikTokExtractor(http),
            InstagramExtractor(http),
            TwitterExtractor(http),
        ),
        RedirectResolver(HttpClients.shared),
    )

    private fun live() {
        assumeTrue("Set KONA_LIVE=1 to run live provider tests", System.getenv("KONA_LIVE") == "1")
        // Always install the real downloader: other test classes replace NewPipe's global downloader with fakes.
        org.schabi.newpipe.extractor.NewPipe.init(NewPipeDownloader(), org.schabi.newpipe.extractor.localization.Localization.DEFAULT)
    }

    /** Extracts [url] and checks that the first stream really serves media bytes. */
    private fun single(url: String): MediaInfo = runBlocking {
        val info = registry.extract(url)
        assertTrue("no streams for $url", info.streams.isNotEmpty())
        val s = info.streams.first()
        val p = http.probe(s.url, s.headers)
        println("LIVE ${info.platform} '${info.title.take(40)}' streams=${info.streams.size} probe=${p.code} ${p.contentType}")
        assertTrue("media request for $url returned HTTP ${p.code}", p.code in 200..299)
        info
    }

    private fun playlist(url: String) = runBlocking {
        val info = registry.extract(url)
        val entries = info.playlistEntries.orEmpty()
        println("LIVE ${info.platform} playlist '${info.title.take(40)}' entries=${entries.size}")
        assertTrue("playlist $url returned ${entries.size} entries", entries.size > 1)
        // Some tracks are paid-only (e.g. SoundCloud Go+): the first downloadable entry of the first 3 must work.
        val errors = mutableListOf<String>()
        for (e in entries.take(3)) {
            try { single(e.sourceUrl); return@runBlocking } catch (t: Throwable) { errors += "${e.title}: ${t.message}" }
        }
        throw AssertionError("no playable entry in $url: $errors")
    }

    @Test fun youtubeSingle() { live(); single("https://www.youtube.com/watch?v=jNQXAC9IVRw") }
    @Test fun youtubePlaylist() { live(); playlist("https://www.youtube.com/playlist?list=PLMC9KNkIncKtPzgY-5rmhvj7fax8fdxoj") }
    @Test fun soundCloudSingle() { live(); single("https://soundcloud.com/ethmusic/lostin-powers-she-so-heavy") }
    @Test fun soundCloudPlaylist() { live(); playlist("https://soundcloud.com/the-concept-band/sets/the-royal-concept-ep") }
    @Test fun soundCloudLargePlaylist() { live(); playlist("https://soundcloud.com/nocopyrightsounds/sets/ncs-the-best-of-2023") }
    @Test fun instagramShareLinkResolves() = runBlocking {
        live()
        val r = RedirectResolver(HttpClients.shared).resolve("https://www.instagram.com/share/_vvskUPKb")
        println("LIVE INSTAGRAM share -> $r")
        assertTrue("share link not resolved: $r", InstagramExtractor.shortcode(r) != null)
    }
    @Test fun facebook() { live(); single("https://www.facebook.com/facebook/videos/10153231379946729/") }
    @Test fun tiktok() { live(); single("https://www.tiktok.com/@scout2015/video/6718335390845095173") }
    @Test fun instagram() { live(); single("https://www.instagram.com/p/aye83DjauH/") }
}
