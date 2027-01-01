package com.kona.mediadownloader

import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.playback.StationM3u
import com.kona.mediadownloader.playback.TvDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationListTest {
    private val sample = """
        #EXTM3U
        #EXTINF:-1 tvg-id="AjmanTV.ae@SD" tvg-logo="https://x/logo.png" group-title="General",Ajman TV (1080p)
        https://cdn1.logichost.in/ajmantv/live/playlist.m3u8
        #EXTINF:-1 tvg-id="X",Some Channel (720p) [Not 24/7]
        https://example.com/x/index.m3u8
        #EXTINF:-1 tvg-id="Y",Restream
        http://185.9.2.18/chid_146/index.m3u8
        #EXTINF:-1,Broken
        not a link
    """.trimIndent()

    @Test fun parsesNamesLogosAndGroups() {
        val l = StationM3u.parse(sample, Station.KIND_LIVE, "AE")
        assertEquals(3, l.size)
        assertEquals("Ajman TV (1080p)", l[0].name)
        assertEquals("https://x/logo.png", l[0].logo)
        assertEquals("General", l[0].tags)
        assertTrue(l.all { it.kind == Station.KIND_LIVE && it.country == "AE" })
    }

    @Test fun tvDirectoryDropsBareIpLinksAndTidiesNames() {
        val l = TvDirectory.clean(StationM3u.parse(sample, Station.KIND_LIVE))
        assertEquals(listOf("Ajman TV (1080p)", "Some Channel (720p)"), l.map { it.name })
    }

    @Test fun exportRoundTrips() {
        val list = listOf(
            Station(name = "Quran", url = "https://r.example/q.mp3", category = "Quran", logo = "https://r.example/q.png"),
            Station(name = "News TV", url = "https://t.example/n.m3u8", kind = Station.KIND_LIVE),
        )
        val text = StationM3u.export(list)
        assertTrue(text.startsWith("#EXTM3U"))
        val back = StationM3u.parse(text, Station.KIND_RADIO)
        assertEquals(list.map { it.name to it.url }, back.map { it.name to it.url })
        assertEquals(listOf("Quran", "TV"), back.map { it.tags })
    }
}
