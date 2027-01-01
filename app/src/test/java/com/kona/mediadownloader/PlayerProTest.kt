package com.kona.mediadownloader

import com.kona.mediadownloader.playback.EqBands
import com.kona.mediadownloader.playback.EqPresets
import com.kona.mediadownloader.playback.StreamLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerProTest {
    @Test fun flatPresetIsZeroOnAnyBandLayout() {
        val g = EqPresets.gainsFor("flat", EqBands(listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000), -12f, 12f))
        assertEquals(10, g.size)
        assertTrue(g.all { it == 0f })
    }

    @Test fun bassPresetLiftsLowsNotHighs() {
        val g = EqPresets.gainsFor("bass", EqBands.FALLBACK)
        assertEquals(5, g.size)
        assertTrue(g.first() > 4f)
        assertEquals(0f, g.last(), 0.01f)
    }

    @Test fun presetGainsStayInsideDeviceRange() {
        val narrow = EqBands(listOf(60, 230, 910, 3600, 14000), -3f, 3f)
        EqPresets.curves.keys.forEach { id ->
            assertTrue(id, EqPresets.gainsFor(id, narrow).all { it in -3f..3f })
        }
    }

    @Test fun unknownPresetFallsBackToFlat() {
        assertTrue(EqPresets.gainsFor("nope", EqBands.FALLBACK).all { it == 0f })
    }

    @Test fun parsesPlsAndM3uPlaylists() {
        val pls = "[playlist]\nNumberOfEntries=1\nFile1=http://stream.example.com:8000/live\nTitle1=Test\n"
        assertEquals("http://stream.example.com:8000/live", StreamLinks.parsePlaylist(pls))
        val m3u = "#EXTM3U\n#EXTINF:-1,Radio\nhttps://radio.example.org/stream.mp3\n"
        assertEquals("https://radio.example.org/stream.mp3", StreamLinks.parsePlaylist(m3u))
        val asx = "<asx><entry><ref href=\"http://a.example.net/s\"/></entry></asx>"
        assertEquals("http://a.example.net/s", StreamLinks.parsePlaylist(asx))
        assertNull(StreamLinks.parsePlaylist("[playlist]\nNumberOfEntries=0\n"))
    }

    @Test fun validatesStreamLinks() {
        assertTrue(StreamLinks.isValid("https://example.com/live.m3u8"))
        assertTrue(StreamLinks.isValid("rtsp://cam.local/stream"))
        assertFalse(StreamLinks.isValid("not a link"))
        assertTrue(StreamLinks.looksLikeVideo("https://x.example/tv/index.m3u8?token=1"))
        assertFalse(StreamLinks.looksLikeVideo("https://x.example/radio.mp3"))
        assertEquals("stream.example.com", StreamLinks.defaultName("https://stream.example.com/a"))
    }
}
