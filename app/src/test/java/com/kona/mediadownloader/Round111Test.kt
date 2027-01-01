package com.kona.mediadownloader

import com.kona.mediadownloader.core.*
import com.kona.mediadownloader.edit.*
import com.kona.mediadownloader.extract.DirectMediaExtractor
import com.kona.mediadownloader.ui.KonaPalettes
import com.kona.mediadownloader.ui.skin.NeuPalette
import org.junit.Assert.*
import org.junit.Test

/** Round 1.0.11: copied links, higher audio qualities, editor arithmetic, neumorphic colours. */
class Round111Test {
    @Test fun copiedLinkIsOfferedOnlyWhenItCanBeDownloaded() {
        assertEquals("https://youtu.be/abc123", ClipLink.pick("look https://youtu.be/abc123"))
        assertEquals("https://example.com/a/song.mp3", ClipLink.pick("https://example.com/a/song.mp3"))
        assertNull(ClipLink.pick("https://example.com/news"))
        assertNull(ClipLink.pick("https://www.youtube.com/"))
        assertNull(ClipLink.pick("no link here"))
        assertNull(ClipLink.pick(null))
    }

    @Test fun qualityInFileNames() {
        assertEquals(320, DirectMediaExtractor.bitrateInName("https://x.com/song-320.mp3"))
        assertEquals(192, DirectMediaExtractor.bitrateInName("https://x.com/song_192kbps.mp3?k=1"))
        assertEquals(0, DirectMediaExtractor.bitrateInName("https://x.com/1964.mp3"))
        assertEquals(0, DirectMediaExtractor.bitrateInName("https://x.com/track-64.mp3"))
        assertEquals(DirectMediaExtractor.stem("https://x.com/song.flac"), DirectMediaExtractor.stem("https://x.com/song_320kb.mp3"))
        assertNotEquals(DirectMediaExtractor.stem("https://x.com/a.mp3"), DirectMediaExtractor.stem("https://x.com/b.mp3"))
    }

    @Test fun mp3QualitiesAndFlacAreAllOffered() {
        fun aud(id: String, ext: String, kbps: Int, mime: String) =
            StreamOption(id, StreamKind.AUDIO_ONLY, "https://x.com/$id", mime, ext, codec = ext, bitrateKbps = kbps)
        val i = MediaInfo(Platform.DIRECT, "https://x.com/a", "T", null, 100, null,
            listOf(aud("m192", "mp3", 192, "audio/mpeg"), aud("f", "flac", 900, "audio/flac"), aud("m320", "mp3", 320, "audio/mpeg")))
        assertEquals(setOf("f", "m320", "m192"), DownloadPlanner.practicalAudioChoices(i).map { it.id }.toSet())
    }

    @Test fun copyingIsChosenOnlyWhenTheTracksAllowIt() {
        assertEquals(OutFormat.MP4, EditMath.copyVideoTo("video/avc", EditMath.AAC))
        assertEquals(OutFormat.WEBM, EditMath.copyVideoTo("video/x-vnd.on2.vp9", "audio/opus"))
        assertNull(EditMath.copyVideoTo("video/avc", "audio/opus"))
        assertEquals(OutFormat.FLAC, EditMath.sameAudio("audio/raw", "audio/flac"))
        assertEquals(OutFormat.WAV, EditMath.sameAudio("audio/raw", "audio/x-wav"))
        assertNull(EditMath.sameAudio("audio/ac3", null))
        assertTrue(EditMath.copiesAudio("audio/mpeg", OutFormat.MP3, 1f))
        assertFalse(EditMath.copiesAudio("audio/mpeg", OutFormat.MP3, 1.5f))
        assertFalse(EditMath.copiesAudio("audio/mpeg", OutFormat.M4A, 1f))
    }

    @Test fun croppedSizeIsEvenAndLimited() {
        assertEquals(1080 to 1080, EditMath.outputSize(1920, 1080, EditMath.centred(1f, 1920, 1080), 0))
        assertEquals(1280 to 720, EditMath.outputSize(1920, 1080, CropRect(), 720))
        assertEquals(1920 to 1080, EditMath.outputSize(1920, 1080, CropRect(), 2160)) // never enlarged
        val (w, h) = EditMath.outputSize(1919, 1079, CropRect(0.13f, 0.07f, 0.71f, 0.93f), 0)
        assertEquals(0, w % 2); assertEquals(0, h % 2)
    }

    @Test fun textureCornersFollowTheTurn() {
        // Not turned: bottom-left, bottom-right, top-left, top-right.
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), EditMath.texCoords(CropRect(), 0), 1e-6f)
        // A quarter clockwise: the stored top left corner is shown top right.
        val t = EditMath.texCoords(CropRect(), 90)
        assertArrayEquals(floatArrayOf(0f, 1f), t.copyOfRange(6, 8), 1e-6f)
        // Half a turn: the stored top left corner is shown bottom right.
        assertArrayEquals(floatArrayOf(0f, 1f), EditMath.texCoords(CropRect(), 180).copyOfRange(2, 4), 1e-6f)
        assertArrayEquals(EditMath.texCoords(CropRect(), 270), EditMath.texCoords(CropRect(), -90), 1e-6f)
    }

    @Test fun cropFrameStaysInsideAndKeepsItsShape() {
        val c = EditMath.centred(1f, 1920, 1080)
        val ratio = 1080f / 1920
        var x = c
        repeat(50) { x = EditMath.drag(x, 1, 1, 0.07f, 0.02f, ratio) }
        assertTrue(x.right <= 1.0001f && x.bottom <= 1.0001f)
        assertEquals(ratio, x.width / x.height, 0.001f)
        repeat(50) { x = EditMath.drag(x, 1, 1, -0.2f, 0f, ratio) }
        assertTrue(x.width > 0.03f); assertEquals(ratio, x.width / x.height, 0.001f)
        val moved = EditMath.drag(CropRect(0.2f, 0.2f, 0.6f, 0.6f), 0, 0, 5f, -5f, null)
        assertEquals(1f, moved.right, 1e-5f); assertEquals(0f, moved.top, 1e-5f); assertEquals(0.4f, moved.width, 1e-5f)
        var full = CropRect(0.1f, 0.2f, 0.5f, 0.9f)
        repeat(4) { full = EditMath.turned(full) }
        assertEquals(0.1f, full.left, 1e-5f); assertEquals(0.9f, full.bottom, 1e-5f)
    }

    @Test fun mp3FrameSizesAndInfoFrame() {
        val h = 0xFFFB9064.toInt() // MPEG 1 layer III, 128 kbps, 44.1 kHz, joint stereo
        assertEquals(417, Mp3Info.frameSize(h))
        assertEquals(0, Mp3Info.frameSize(0x49443303)) // "ID3"
        val info = Mp3Info.infoHeader(h)!!
        val sizes = IntArray(1000) { if (it % 2 == 0) 417 else 418 }
        val frame = Mp3Info.build(info, sizes)
        assertEquals(Mp3Info.frameSize(info), frame.size)
        assertEquals("Xing", String(frame, 36, 4, Charsets.US_ASCII))
        fun int(at: Int) = (0..3).fold(0) { a, i -> (a shl 8) or (frame[at + i].toInt() and 255) }
        assertEquals(1000, int(44))
        assertEquals(frame.size + sizes.sum(), int(48))
        val toc = (0 until 100).map { frame[52 + it].toInt() and 255 }
        assertEquals(toc.sorted(), toc); assertTrue(toc.last() in 245..255)
        // A very low bitrate has no room for the table, so a larger frame is taken.
        assertTrue(Mp3Info.frameSize(Mp3Info.infoHeader(0xFFFB1064.toInt())!!) >= 152)
    }

    @Test fun flacLengthIsWrittenBehindTheFormatBits() {
        val b = FlacHeader.totalSamples(0xF0.toByte(), 0x3_1234_5678L)
        assertArrayEquals(byteArrayOf(0xF3.toByte(), 0x12, 0x34, 0x56, 0x78), b)
        val bare = FlacHeader.normalise(ByteArray(34))
        assertEquals(42, bare.size); assertEquals('f'.code.toByte(), bare[0])
        assertSame(bare, FlacHeader.normalise(bare))
    }

    @Test fun neumorphicColoursAreReadableInEveryPalette() {
        for (id in KonaPalettes.ids) for (dark in listOf(true, false)) {
            val p = NeuPalette.of(id, dark)
            val s = p.surface
            assertEquals(s, p.bg); assertEquals(s, p.card)
            for ((n, c) in listOf("text1" to p.text1, "text2" to p.text2, "text3" to p.text3, "mauve" to p.mauve, "lavender" to p.lavender, "muted" to p.lavenderMuted))
                assertTrue("$id dark=$dark $n ${NeuPalette.contrast(c, s)}", NeuPalette.contrast(c, s) >= 4.5)
            // Both shadows are visible, and neither is pure black or white.
            val l = NeuPalette.light(s, dark); val d = NeuPalette.shade(s, dark)
            assertTrue("$id $dark light", NeuPalette.contrast(l, s) > 1.05)
            assertTrue("$id $dark shade", NeuPalette.contrast(d, s) > 1.1)
            assertNotEquals(0xFFFFFFFF, l); assertNotEquals(0xFF000000, d)
        }
    }
}
