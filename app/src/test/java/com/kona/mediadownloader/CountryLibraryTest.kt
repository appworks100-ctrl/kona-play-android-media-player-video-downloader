package com.kona.mediadownloader

import com.kona.mediadownloader.playback.CountryLib
import com.kona.mediadownloader.playback.CountryLibrary
import com.kona.mediadownloader.playback.LibEntry
import com.kona.mediadownloader.playback.Station
import org.junit.Assert.assertEquals
import org.junit.Test

class CountryLibraryTest {
    @Test fun parsesTheHostFormatAndIgnoresUnknownFields() {
        val text = """{"v":1,"country":"ae","updated":"2026-12-15","extra":true,
            "tv":[{"name":"Ajman TV","url":"https://cdn1.logichost.in/ajmantv/live/playlist.m3u8","logo":null}],
            "radio":[{"name":"Quran","url":"https://r.example/q.mp3","tags":"quran"}]}"""
        val lib = CountryLib.parse(text)
        val tv = lib.tvStations().single()
        assertEquals(Station.KIND_LIVE, tv.kind)
        assertEquals("AE", tv.country)
        val radio = lib.radioStations().single()
        assertEquals("Quran", radio.name)
        assertEquals("AE", radio.countryCode)
    }

    @Test fun roundTrips() {
        val lib = CountryLib(country = "EG", tv = listOf(LibEntry("A", "https://a/x.m3u8")), radio = listOf(LibEntry("B", "https://b/y.mp3", "https://b/l.png", "news")))
        assertEquals(lib, CountryLib.parse(CountryLib.encode(lib)))
    }

    @Test fun flagEmoji() {
        assertEquals("🇦🇪", CountryLibrary.flag("ae"))
        assertEquals("", CountryLibrary.flag("x"))
    }
}
