package com.kona.mediadownloader

import com.kona.mediadownloader.playback.RecordingClock
import com.kona.mediadownloader.playback.StartCodes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingClockTest {
    @Test fun startsAtKeyFrameAndKeepsSoundWithPicture() {
        val c = RecordingClock()
        assertNull(c.audio(10_000_000))
        assertNull(c.video(10_000_000, false))
        assertEquals(0L, c.video(10_040_000, true))
        assertNull(c.video(10_020_000, false)) // belongs before the key frame
        assertEquals(80_000L, c.video(10_120_000, false))
        assertEquals(40_000L, c.video(10_080_000, false)) // pictures arrive out of order
        assertNull(c.audio(10_030_000))
        assertEquals(60_000L, c.audio(10_100_000))
    }

    @Test fun jumpContinuesAtNextKeyFrame() {
        val c = RecordingClock()
        c.video(1_000_000, true); c.video(2_000_000, false)
        assertNull(c.video(60_000_000, false))
        assertNull(c.audio(60_000_000))
        assertEquals(1_040_000L, c.video(60_500_000, true))
        assertEquals(1_140_000L, c.audio(60_600_000))
    }

    @Test fun readingAgainIsSkippedWithoutGoingBack() {
        val c = RecordingClock()
        c.video(10_000_000, true); c.video(12_000_000, false)
        assertNull(c.video(9_000_000, true)) // the player went back
        assertNull(c.video(11_000_000, false))
        assertEquals(1_500_000L, c.audio(11_500_000)) // the sound goes on
        assertEquals(3_000_000L, c.video(13_000_000, true))
        assertEquals(3_040_000L, c.video(13_040_000, false))
    }

    @Test fun startCodesBecomeFourBytes() {
        val raw = byteArrayOf(0, 0, 0, 1, 9, 16, 0, 0, 1, 0x67, 5, 6, 0, 0, 1, 0x68, 0, 0, 3, 7)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 9, 16, 0, 0, 0, 1, 0x67, 5, 6, 0, 0, 0, 1, 0x68, 0, 0, 3, 7), StartCodes.normalize(raw))
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x67, 5, 6), StartCodes.normalize(raw) { it and 0x1F == 7 })
    }
}
