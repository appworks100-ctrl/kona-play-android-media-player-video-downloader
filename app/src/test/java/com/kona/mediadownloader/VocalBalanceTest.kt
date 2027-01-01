package com.kona.mediadownloader

import com.kona.mediadownloader.playback.VocalBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocalBalanceTest {
    @Test fun centreKnobChangesNothing() {
        listOf(60, 230, 910, 3600, 14000).forEach { assertEquals(0f, VocalBalance.offsetDb(it, 0), 0.0001f) }
    }

    @Test fun vocalLiftsTheVoiceRangeAndLowersTheEdges() {
        assertTrue(VocalBalance.offsetDb(910, 100) > 3f)
        assertTrue(VocalBalance.offsetDb(3600, 100) > 1f)
        assertTrue(VocalBalance.offsetDb(60, 100) < -1f)
        assertTrue(VocalBalance.offsetDb(14000, 100) < 0f)
    }

    @Test fun instrumentsIsTheMirrorImage() {
        listOf(60, 910, 14000).forEach { assertEquals(-VocalBalance.offsetDb(it, 70), VocalBalance.offsetDb(it, -70), 0.0001f) }
    }
}
