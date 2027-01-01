package com.kona.mediadownloader

import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.MediaStoreTarget
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.PostProcess
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.StoreCollection
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamLabels
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.core.StreamValidator
import com.kona.mediadownloader.download.HlsDownloader
import com.kona.mediadownloader.extract.toStreamOption
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

private fun npAudio(id: String, url: String, fmt: MediaFormat, method: DeliveryMethod, kbps: Int): AudioStream =
    AudioStream.Builder().setId(id).setContent(url, true).setMediaFormat(fmt).setDeliveryMethod(method)
        .setAverageBitrate(kbps).build()

private fun info(vararg s: StreamOption) = MediaInfo(Platform.YOUTUBE, "https://example/x", "T", null, 100, null, s.toList())

/** YouTube audio: WebM/Opus must be extracted, planned, named, labelled and stored as WebM — never as M4A/MP3. */
class YoutubeWebmOpusRegressionTest {
    // Shaped like NewPipe's YouTube itag 251 (WebM Opus) and itag 140 (M4A AAC) audio streams.
    private val opus = npAudio("251", "https://rr1---sn.googlevideo.com/videoplayback?itag=251", MediaFormat.WEBMA_OPUS, DeliveryMethod.PROGRESSIVE_HTTP, 160)
    private val m4a = npAudio("140", "https://rr1---sn.googlevideo.com/videoplayback?itag=140", MediaFormat.M4A, DeliveryMethod.PROGRESSIVE_HTTP, 128)

    @Test fun extractionKeepsWebmMimeAndExtension() {
        val s = opus.toStreamOption(false)!!
        assertEquals("audio/webm", s.mimeType); assertEquals("webm", s.ext)
        assertEquals(StreamKind.AUDIO_ONLY, s.kind); assertEquals(Delivery.HTTP, s.delivery); assertTrue(s.chunked)
        assertEquals("Opus (WebM)", StreamLabels.audioFormatName(s.ext, s.mimeType, "opus"))
        assertTrue(StreamValidator.isDownloadable(s))
    }

    @Test fun planKeepsWebmAndIsNeverRelabelled() {
        val i = info(opus.toStreamOption(false)!!, m4a.toStreamOption(false)!!)
        // An explicitly chosen Opus stream stays WebM.
        val p = DownloadPlanner.plan(i, Selection(DownloadMode.AUDIO_ONLY, audioId = i.streams.first { it.ext == "webm" }.id))
        assertEquals("webm", p.outputExt); assertEquals("audio/webm", p.outputMime); assertEquals(PostProcess.NONE, p.post)
        assertEquals("Song.webm", FileNames.build("Song", p))
        // Default (2026-12 owner request): the widely playable M4A, not Opus.
        val aac = DownloadPlanner.plan(i, Selection(DownloadMode.AUDIO_ONLY))
        assertEquals("m4a", aac.outputExt); assertEquals("audio/mp4", aac.outputMime)
    }

    @Test fun mediaStoreAudioCollectionIsNotUsedForWebm() {
        // Root cause of "Unsupported MIME type audio/webm": MediaStore.Audio rejects it.
        val t = MediaStoreTarget.choose("audio/webm", isAudio = true)
        assertEquals(StoreCollection.DOWNLOADS, t.collection); assertEquals("Download/KONA MD", t.relativePath)
        assertEquals(StoreCollection.AUDIO, MediaStoreTarget.choose("audio/mp4", true).collection)
        assertEquals(StoreCollection.AUDIO, MediaStoreTarget.choose("audio/mpeg", true).collection)
        assertEquals(StoreCollection.VIDEO, MediaStoreTarget.choose("video/mp4", false).collection)
        assertEquals(StoreCollection.VIDEO, MediaStoreTarget.choose("video/webm", false).collection)
        assertEquals(StoreCollection.DOWNLOADS, MediaStoreTarget.choose("audio/opus", true).collection)
    }
}

/** SoundCloud: current tracks expose only HLS AAC transcodings (aac_160k, aac_96k, abr_sq) — they must be offered. */
class SoundCloudSelectionRegressionTest {
    private val url160 = "https://cf-hls-media.sndcdn.com/playlist/AAA.160.m3u8?Policy=p&Signature=s&Key-Pair-Id=k"
    private val url96 = "https://cf-hls-media.sndcdn.com/playlist/AAA.96.m3u8?Policy=p&Signature=s&Key-Pair-Id=k"

    // The same presets/protocol/format NewPipe produces from the recorded SoundCloud API response.
    private val recorded = listOf(
        npAudio("aac_160k", url160, MediaFormat.M4A, DeliveryMethod.HLS, 160),
        npAudio("aac_96k", url96, MediaFormat.M4A, DeliveryMethod.HLS, 96),
    )

    private fun info(list: List<AudioStream>) =
        MediaInfo(Platform.SOUNDCLOUD, "https://soundcloud.com/a/b", "T", "U", 183, null, list.mapNotNull { it.toStreamOption(false) })

    @Test fun hlsAacStreamsMapToValidStreams() {
        val streams = recorded.map { it.toStreamOption(false)!! }
        assertTrue(streams.all { it.delivery == Delivery.HLS && it.mimeType == "audio/mp4" && it.ext == "m4a" })
        assertEquals(listOf(160, 96), streams.map { it.bitrateKbps })
        assertEquals(2, StreamValidator.filter(streams).size) // previously 0 → "no downloadable stream found"
    }

    @Test fun bestSelectionIsAac160RemuxedToM4a() {
        val i = info(recorded)
        assertEquals(listOf(DownloadMode.AUDIO_ONLY), DownloadPlanner.availableModes(i))
        val p = DownloadPlanner.plan(i, Selection(DownloadMode.AUDIO_ONLY))
        assertEquals(160, p.audio!!.bitrateKbps); assertEquals(PostProcess.EXTRACT_AUDIO, p.post)
        assertEquals("m4a", p.outputExt); assertEquals("audio/mp4", p.outputMime); assertNull(p.video)
        val low = DownloadPlanner.plan(i, Selection(DownloadMode.AUDIO_ONLY, audioId = i.streams.last().id))
        assertEquals(96, low.audio!!.bitrateKbps)
        assertEquals(96, DownloadPlanner.audioForMaxBitrate(i, 128)!!.bitrateKbps)
    }

    @Test fun mp3StreamsStillWorkWithoutProcessing() {
        val prog = npAudio("mp3_0_1", "https://cf-media.sndcdn.com/x.mp3", MediaFormat.MP3, DeliveryMethod.PROGRESSIVE_HTTP, 128)
        val hlsMp3 = npAudio("hls_mp3", "https://x/p.m3u8", MediaFormat.MP3, DeliveryMethod.HLS, 128)
        for (a in listOf(prog, hlsMp3)) {
            val p = DownloadPlanner.plan(info(listOf(a)), Selection(DownloadMode.AUDIO_ONLY))
            assertEquals(PostProcess.NONE, p.post); assertEquals("mp3", p.outputExt); assertEquals("audio/mpeg", p.outputMime)
        }
    }

    @Test fun unsupportedHlsVariantsAreStillRejectedNotFaked() {
        val opusHls = npAudio("opus_0_0", "https://x/o.m3u8", MediaFormat.OPUS, DeliveryMethod.HLS, 64).toStreamOption(false)!!
        assertFalse(StreamValidator.isDownloadable(opusHls))
        assertTrue(StreamValidator.filter(listOf(opusHls)).isEmpty())
    }
}

/** HLS segment download used by SoundCloud: init segment, ordering, master playlist, resume, unsupported variants. */
class HlsDownloaderRegressionTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private val hits = CopyOnWriteArrayList<String>()
    private val seg = listOf(ByteArray(300) { 1 }, ByteArray(400) { 2 }, ByteArray(500) { 3 })
    private val init = ByteArray(100) { 9 }

    @Before fun setUp() { server = MockWebServer() }
    @After fun tearDown() { server.shutdown() }

    private fun serve(files: Map<String, ByteArray>, playlists: Map<String, String>) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.substringBefore('?')
                hits += path
                playlists[path]?.let { return MockResponse().setBody(it) }
                files[path]?.let { return MockResponse().setBody(Buffer().write(it)) }
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    private fun stream(path: String) = StreamOption("h", StreamKind.AUDIO_ONLY, server.url(path).toString(), "audio/mp4", "m4a", delivery = Delivery.HLS)
    private val files get() = mapOf("/s0.ts" to seg[0], "/s1.ts" to seg[1], "/s2.ts" to seg[2], "/init.mp4" to init)
    private val tsPlaylist = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\ns0.ts\n#EXTINF:10,\ns1.ts\n#EXTINF:10,\ns2.ts\n#EXT-X-ENDLIST\n"

    @Test fun concatenatesSegmentsInOrder() = runBlocking {
        serve(files, mapOf("/p.m3u8" to tsPlaylist))
        val f = File(tmp.root, "a.part")
        HlsDownloader().download(stream("/p.m3u8"), f) { _, _ -> }
        assertArrayEquals(seg[0] + seg[1] + seg[2], f.readBytes())
    }

    @Test fun fmp4InitSegmentIsWrittenFirstOnce() = runBlocking {
        val pl = "#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:10,\ns0.ts\n#EXTINF:10,\ns1.ts\n#EXT-X-ENDLIST\n"
        serve(files, mapOf("/p.m3u8" to pl))
        val f = File(tmp.root, "b.part")
        HlsDownloader().download(stream("/p.m3u8"), f) { _, _ -> }
        assertArrayEquals(init + seg[0] + seg[1], f.readBytes())
        assertEquals(1, hits.count { it == "/init.mp4" })
    }

    @Test fun masterPlaylistPicksHighestBandwidth() = runBlocking {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=96000\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=160000\nhigh.m3u8\n"
        serve(files, mapOf("/m.m3u8" to master, "/low.m3u8" to tsPlaylist.replace("s0", "x0"), "/high.m3u8" to tsPlaylist))
        val f = File(tmp.root, "c.part")
        HlsDownloader().download(stream("/m.m3u8"), f) { _, _ -> }
        assertArrayEquals(seg[0] + seg[1] + seg[2], f.readBytes())
    }

    @Test fun resumeSkipsFinishedSegments() = runBlocking {
        serve(files, mapOf("/p.m3u8" to tsPlaylist))
        val f = File(tmp.root, "d.part"); f.writeBytes(seg[0] + ByteArray(77) { 5 }) // second segment half-written garbage
        File(f.path + ".idx").writeText("1:${seg[0].size}")
        HlsDownloader().download(stream("/p.m3u8"), f) { _, _ -> }
        assertArrayEquals(seg[0] + seg[1] + seg[2], f.readBytes())
        assertFalse("/s0.ts" in hits)
    }

    @Test fun encryptedAndByteRangePlaylistsFailClearly() {
        serve(files, mapOf(
            "/enc.m3u8" to "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n#EXTINF:1,\ns0.ts\n",
            "/br.m3u8" to "#EXTM3U\n#EXT-X-BYTERANGE:100@0\n#EXTINF:1,\ns0.ts\n",
        ))
        for (p in listOf("/enc.m3u8", "/br.m3u8")) {
            val e = assertThrows(KonaError::class.java) {
                runBlocking { HlsDownloader().download(stream(p), File(tmp.root, "e.part")) { _, _ -> } }
            }
            assertEquals(ErrorCode.UNSUPPORTED_STREAM, e.code)
        }
    }
}
