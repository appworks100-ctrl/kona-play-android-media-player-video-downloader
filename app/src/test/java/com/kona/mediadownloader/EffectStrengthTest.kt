package com.kona.mediadownloader

import com.kona.mediadownloader.playback.BassShelf
import com.kona.mediadownloader.playback.ContentFilter
import com.kona.mediadownloader.playback.EqBands
import com.kona.mediadownloader.playback.EqPresets
import com.kona.mediadownloader.playback.VocalBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectStrengthTest {
    @Test fun bassShelfLiftsLowsOnly() {
        assertEquals(0f, BassShelf.offsetDb(60, 0), 0.0001f)
        assertEquals(BassShelf.MAX_DB.toFloat(), BassShelf.offsetDb(60, 100), 0.01f)
        assertTrue(BassShelf.offsetDb(230, 100) in 1f..8f)
        assertEquals(0f, BassShelf.offsetDb(910, 100), 0.0001f)
        assertEquals(0f, BassShelf.offsetDb(14000, 100), 0.0001f)
    }

    @Test fun presetsAreClearlyAudible() {
        val g = EqPresets.gainsFor("bass", EqBands.FALLBACK)
        assertTrue("bass preset at 60 Hz should be at least +9 dB, was ${g.first()}", g.first() >= 9f)
    }

    @Test fun vocalKnobReachesEightDb() {
        assertTrue(VocalBalance.offsetDb(1600, 100) > 7.5f)
    }

    @Test fun contentFilterDropsOtherFaithChannelsKeepsQuran() {
        listOf(
            "SAT-7 ARABIC", "Noursat", "Al Kawthar TV", "Imam Hussein TV 3", "Aastha Bhajan", "God TV", "Kol Chabad",
            "قناة الكوثر", "Radio Maria", "EWTN",
        ).forEach { assertTrue(it, ContentFilter.blocked(it)) }
        listOf(
            "Quran Radio", "Holy Quran", "Sharjah TV", "Al Arabiya", "Ajman TV (1080p)", "United Kingdom FM",
            "إذاعة القرآن الكريم", "Radio Sawa",
        ).forEach { assertFalse(it, ContentFilter.blocked(it)) }
        assertTrue(ContentFilter.blocked("Hope", "christian,gospel"))
    }
}
