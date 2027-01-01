package com.kona.mediadownloader

import com.kona.mediadownloader.core.ByteRange
import com.kona.mediadownloader.core.DedupeKey
import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.PostProcess
import com.kona.mediadownloader.core.RangePlanner
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamLabels
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.core.StreamValidator
import com.kona.mediadownloader.data.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

private fun vid(id: String, kind: StreamKind, h: Int, ext: String = "mp4", codec: String? = "avc1.64001F", size: Long? = null) =
    StreamOption(id, kind, "https://cdn.example/$id", "video/$ext", ext, codec = codec, width = h * 16 / 9, height = h, sizeBytes = size)

private fun aud(id: String, ext: String, kbps: Int, codec: String?, mime: String = "audio/$ext", orig: Boolean = true) =
    StreamOption(id, StreamKind.AUDIO_ONLY, "https://cdn.example/$id", mime, ext, codec = codec, bitrateKbps = kbps, isOriginalTrack = orig)

private fun info(vararg s: StreamOption) = MediaInfo(Platform.YOUTUBE, "https://www.youtube.com/watch?v=x", "T", null, 100, null, s.toList())

private val youtubeLike = info(
    vid("mx360", StreamKind.MUXED, 360), vid("mx720", StreamKind.MUXED, 720),
    vid("vo1080m", StreamKind.VIDEO_ONLY, 1080), vid("vo1080w", StreamKind.VIDEO_ONLY, 1080, "webm", "vp9"),
    vid("vo2160w", StreamKind.VIDEO_ONLY, 2160, "webm", "vp09.00.50.08"), vid("vo720m", StreamKind.VIDEO_ONLY, 720),
    vid("vo480m", StreamKind.VIDEO_ONLY, 480),
    aud("a128", "m4a", 128, "mp4a.40.2", "audio/mp4"), aud("a48", "m4a", 48, "mp4a.40.5", "audio/mp4"),
    aud("a160", "webm", 160, "opus", "audio/webm"),
)

class DownloadPlannerTest {
    @Test fun offersOnlyExistingHeights() {
        val h = DownloadPlanner.availableHeights(youtubeLike, DownloadMode.VIDEO_AUDIO)
        assertEquals(listOf(2160, 1080, 720, 480, 360), h)
        assertFalse(1440 in h)
    }

    @Test fun bestPicksHighestAndMatchingContainer() {
        val p = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO))
        assertEquals("vo2160w", p.video!!.id); assertEquals("a160", p.audio!!.id)
        assertEquals(PostProcess.MUX, p.post); assertEquals("webm", p.outputExt)
    }

    @Test fun mp4PairPreferredAtSameHeight() {
        val p = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 1080))
        assertEquals("vo1080m", p.video!!.id); assertEquals("a128", p.audio!!.id)
        assertEquals("mp4", p.outputExt)
    }

    @Test fun muxedStreamUsedWithoutProcessing() {
        val p = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 720))
        assertEquals("mx720", p.video!!.id); assertNull(p.audio); assertEquals(PostProcess.NONE, p.post)
    }

    @Test fun nearestLowerHeightIsUsed() {
        val p = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 700))
        assertEquals(480, p.video!!.height)
        assertEquals(480, DownloadPlanner.pickHeight(listOf(1080, 480), 500))
        assertEquals(480, DownloadPlanner.pickHeight(listOf(1080, 480), 100)) // below all: lowest
    }

    @Test fun audioOnlySelection() {
        // Default is the best widely playable format (M4A), not Opus; only practical choices are offered.
        assertEquals("a128", DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.AUDIO_ONLY)).audio!!.id)
        assertEquals(listOf("a128"), DownloadPlanner.practicalAudioChoices(youtubeLike).map { it.id })
        assertEquals("a48", DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.AUDIO_ONLY, audioId = "a48")).audio!!.id)
        assertEquals("a128", DownloadPlanner.audioForMaxBitrate(youtubeLike, 128)!!.id)
        assertEquals("a48", DownloadPlanner.audioForMaxBitrate(youtubeLike, 64)!!.id)
    }

    @Test fun videoOnlyMode() {
        val p = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_ONLY, 1080))
        assertEquals(StreamKind.VIDEO_ONLY, p.video!!.kind); assertNull(p.audio)
    }

    @Test fun av1OrVp9InMp4IsNotMuxedIntoMp4() {
        val i = info(vid("v", StreamKind.VIDEO_ONLY, 1080, "mp4", "av01.0.08M.08"), aud("a", "m4a", 128, "mp4a.40.2", "audio/mp4"))
        assertTrue(DownloadPlanner.availableHeights(i, DownloadMode.VIDEO_AUDIO).isEmpty())
    }

    @Test fun muxedOnlySourceWithUnknownHeightAndAudioExtraction() {
        val i = info(StreamOption("d", StreamKind.MUXED, "https://x/a.mp4", "video/mp4", "mp4"))
        assertTrue(DownloadPlanner.availableHeights(i, DownloadMode.VIDEO_AUDIO).isEmpty())
        assertEquals(listOf(DownloadMode.VIDEO_AUDIO, DownloadMode.AUDIO_ONLY), DownloadPlanner.availableModes(i))
        assertEquals(PostProcess.NONE, DownloadPlanner.plan(i, Selection(DownloadMode.VIDEO_AUDIO)).post)
        val a = DownloadPlanner.plan(i, Selection(DownloadMode.AUDIO_ONLY))
        assertEquals(PostProcess.EXTRACT_AUDIO, a.post); assertEquals("m4a", a.outputExt)
    }

    @Test fun audioOnlySourceOffersOnlyAudio() {
        val i = info(aud("mp3", "mp3", 128, "mp3", "audio/mpeg"))
        assertEquals(listOf(DownloadMode.AUDIO_ONLY), DownloadPlanner.availableModes(i))
        assertThrows(KonaError::class.java) { DownloadPlanner.plan(i, Selection(DownloadMode.VIDEO_AUDIO)) }
    }

    @Test fun tagQualitiesForFacebookStyleSources() {
        val i = info(
            StreamOption("hd", StreamKind.MUXED, "https://x/hd.mp4", "video/mp4", "mp4", qualityTag = "HD"),
            StreamOption("sd", StreamKind.MUXED, "https://x/sd.mp4", "video/mp4", "mp4", qualityTag = "SD"),
        )
        assertEquals(listOf(720, 360), DownloadPlanner.availableHeights(i, DownloadMode.VIDEO_AUDIO))
        assertEquals("HD", DownloadPlanner.qualityText(i, 720))
        assertEquals("sd", DownloadPlanner.plan(i, Selection(DownloadMode.VIDEO_AUDIO, 480)).video!!.id)
    }

    @Test fun verticalVideoUsesShorterSideAsQuality() {
        val s = StreamOption("t", StreamKind.MUXED, "https://x/t.mp4", "video/mp4", "mp4", width = 1080, height = 1920)
        assertEquals(1080, s.quality); assertEquals("1080p", s.qualityText())
    }
}

class StreamLabelAndValidatorTest {
    @Test fun audioFormatsAreNeverMislabelledAsMp3() {
        assertEquals("M4A (AAC)", StreamLabels.audioFormatName("m4a", "audio/mp4", "mp4a.40.2"))
        assertEquals("Opus (WebM)", StreamLabels.audioFormatName("webm", "audio/webm", "opus"))
        assertEquals("AAC", StreamLabels.audioFormatName("aac", "audio/aac", null))
        assertEquals("MP3", StreamLabels.audioFormatName("mp3", "audio/mpeg", "mp3"))
        assertFalse(aud("x", "m4a", 128, "mp4a.40.2", "audio/mp4").label().contains("MP3"))
        assertTrue(aud("x", "m4a", 128, "mp4a.40.2", "audio/mp4").label().contains("128 kbps"))
    }

    @Test fun validatorRejectsUnusableStreams() {
        val ok = vid("a", StreamKind.MUXED, 720)
        assertTrue(StreamValidator.isDownloadable(ok))
        assertFalse(StreamValidator.isDownloadable(ok.copy(url = "ftp://x/a.mp4")))
        assertFalse(StreamValidator.isDownloadable(ok.copy(url = "content://x/a")))
        assertFalse(StreamValidator.isDownloadable(ok.copy(mimeType = "text/html")))
        assertFalse(StreamValidator.isDownloadable(ok.copy(ext = "")))
        assertFalse(StreamValidator.isDownloadable(vid("v", StreamKind.VIDEO_ONLY, 0)))
        val hlsMp3 = aud("h", "mp3", 128, "mp3", "audio/mpeg").copy(delivery = Delivery.HLS)
        assertTrue(StreamValidator.isDownloadable(hlsMp3))
        assertFalse(StreamValidator.isDownloadable(hlsMp3.copy(mimeType = "audio/webm")))
        assertFalse(StreamValidator.isDownloadable(ok.copy(delivery = Delivery.HLS)))
        assertEquals(1, StreamValidator.filter(listOf(ok, ok)).size) // duplicate ids dropped
    }
}

class RangePlannerTest {
    @Test fun singleOpenRequest() {
        assertEquals(ByteRange(0, 999), RangePlanner.nextRange(0, 1000, null))
        assertEquals("bytes=500-999", RangePlanner.nextRange(500, 1000, null)!!.header())
        assertEquals("bytes=0-", RangePlanner.nextRange(0, null, null)!!.header())
    }

    @Test fun chunking() {
        assertEquals(ByteRange(0, 399), RangePlanner.nextRange(0, 1000, 400))
        assertEquals(ByteRange(800, 999), RangePlanner.nextRange(800, 1000, 400))
        assertEquals(ByteRange(0, 399), RangePlanner.nextRange(0, null, 400))
    }

    @Test fun finishedWhenPositionReachesTotal() {
        assertNull(RangePlanner.nextRange(1000, 1000, 400))
        assertNull(RangePlanner.nextRange(1200, 1000, null))
    }

    @Test fun parsesContentRange() {
        assertEquals(12345L, RangePlanner.totalFromContentRange("bytes 0-0/12345"))
        assertNull(RangePlanner.totalFromContentRange("bytes 0-0/*"))
        assertNull(RangePlanner.totalFromContentRange(null))
    }
}

class StateAndNamingTest {
    @Test fun statusTransitions() {
        assertTrue(DownloadStatus.RUNNING.canPause); assertTrue(DownloadStatus.QUEUED.canPause)
        assertFalse(DownloadStatus.PAUSED.canPause); assertTrue(DownloadStatus.PAUSED.canResume)
        assertTrue(DownloadStatus.FAILED.canRetry); assertTrue(DownloadStatus.CANCELLED.canRetry)
        assertFalse(DownloadStatus.COMPLETED.canRetry); assertFalse(DownloadStatus.COMPLETED.canCancel)
        assertTrue(DownloadStatus.PAUSED.canCancel)
    }

    @Test fun dedupeKeyDependsOnMediaAndSelection() {
        val p720 = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 720))
        val p480 = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 480))
        val u = "https://www.youtube.com/watch?v=x"
        assertEquals(DedupeKey.of(u, p720), DedupeKey.of(u, p720))
        assertFalse(DedupeKey.of(u, p720) == DedupeKey.of(u, p480))
        assertFalse(DedupeKey.of(u, p720) == DedupeKey.of("$u&other", p720))
    }

    @Test fun fileNamesAreSafe() {
        assertEquals("a b c", FileNames.sanitize("a/b:c"))
        assertEquals("media", FileNames.sanitize("///"))
        assertTrue(FileNames.sanitize("x".repeat(500)).length <= 100)
        val v = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 1080))
        assertEquals("T (1080p).mp4", FileNames.build("T", v))
        val a = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.AUDIO_ONLY, audioId = "a128"))
        assertEquals("T.m4a", FileNames.build("T", a))
    }

    @Test fun arabicAndEnglishFilenameHandling() {
        val v = DownloadPlanner.plan(youtubeLike, Selection(DownloadMode.VIDEO_AUDIO, 1080))

        // 1. Arabic single-item filename
        val arabicSingle = "فيديو جديد 2025: شرح التحميل والمميزات | تجربة"
        val sanitizedSingle = FileNames.sanitize(arabicSingle)
        assertEquals("فيديو جديد 2025 شرح التحميل والمميزات تجربة", sanitizedSingle)
        val builtSingle = FileNames.build(arabicSingle, v)
        assertEquals("فيديو جديد 2025 شرح التحميل والمميزات تجربة (1080p).mp4", builtSingle)

        // 2. Arabic playlist filename
        val arabicPlaylistItem = "قائمة تشغيل - الحلقة الأولى (1/10) | دورة تعلم أندرويد"
        val sanitizedPlaylistItem = FileNames.sanitize(arabicPlaylistItem)
        assertEquals("قائمة تشغيل - الحلقة الأولى (1 10) دورة تعلم أندرويد", sanitizedPlaylistItem)
        val builtPlaylistFile = FileNames.build(arabicPlaylistItem, v)
        assertEquals("قائمة تشغيل - الحلقة الأولى (1 10) دورة تعلم أندرويد (1080p).mp4", builtPlaylistFile)

        // 3. Existing English filename behavior
        val englishTitle = "My Test Video | 1080p HD [Official Video]"
        assertEquals("My Test Video 1080p HD [Official Video]", FileNames.sanitize(englishTitle))
        assertEquals("My Test Video 1080p HD [Official Video] (1080p).mp4", FileNames.build(englishTitle, v))
    }
}

class ErrorMapperTest {
    private class PrivateContentException(m: String) : Exception(m)
    private class GeographicRestrictionException(m: String) : Exception(m)
    private class AgeRestrictedContentException(m: String) : Exception(m)
    private class ReCaptchaException(m: String) : Exception(m)

    @Test fun httpStatuses() {
        assertEquals(ErrorCode.HTTP_403, ErrorMapper.fromHttp(403).code)
        assertEquals(ErrorCode.HTTP_404, ErrorMapper.fromHttp(404).code)
        assertEquals(ErrorCode.HTTP_429, ErrorMapper.fromHttp(429).code)
        assertEquals(ErrorCode.EXPIRED_URL, ErrorMapper.fromHttp(410).code)
        assertEquals(ErrorCode.AUTH_REQUIRED, ErrorMapper.fromHttp(401).code)
        assertEquals(ErrorCode.REGION_RESTRICTED, ErrorMapper.fromHttp(451).code)
        assertEquals(ErrorCode.NETWORK, ErrorMapper.fromHttp(503).code)
    }

    @Test fun signedQueryStringsNeverAppearInMessages() {
        val m = ErrorMapper.fromHttp(403, "https://cdn.example/v.mp4?signature=SECRET&token=abc").message!!
        assertFalse(m.contains("SECRET")); assertFalse(m.contains("token"))
    }

    @Test fun throwablesAreClassified() {
        assertEquals(ErrorCode.PRIVATE_CONTENT, ErrorMapper.fromThrowable(PrivateContentException("x")).code)
        assertEquals(ErrorCode.REGION_RESTRICTED, ErrorMapper.fromThrowable(GeographicRestrictionException("x")).code)
        assertEquals(ErrorCode.AUTH_REQUIRED, ErrorMapper.fromThrowable(AgeRestrictedContentException("x")).code)
        assertEquals(ErrorCode.HTTP_429, ErrorMapper.fromThrowable(ReCaptchaException("x")).code)
        assertEquals(ErrorCode.NETWORK, ErrorMapper.fromThrowable(SocketTimeoutException("t")).code)
        assertEquals(ErrorCode.EXTRACTION_FAILED, ErrorMapper.fromThrowable(IllegalStateException("boom")).code)
        val k = KonaError(ErrorCode.STORAGE, "s")
        assertTrue(ErrorMapper.fromThrowable(k) === k)
    }
}
