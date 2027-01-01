package com.kona.mediadownloader

import com.kona.mediadownloader.playback.LibEdit
import com.kona.mediadownloader.playback.LibraryEdits
import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.playback.VisualizerStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class Round103Test {
    @Test fun libraryEditsRenameRelinkAndHide() {
        val list = listOf(Station(name = "A", url = "http://a"), Station(name = "B", url = "http://b"), Station(name = "C", url = "http://c"))
        val map = mapOf("http://a" to LibEdit(name = "A2", url = "http://a2"), "http://b" to LibEdit(hidden = true))
        val out = LibraryEdits.apply(list, map)
        assertEquals(listOf("A2", "C"), out.map { it.name })
        assertEquals("http://a2", out[0].url)
        assertEquals("http://a", LibraryEdits.originOf(out[0]))
        // Applying again keeps the same result (edits keyed by the library link).
        assertEquals(out, LibraryEdits.apply(out, map))
    }

    @Test fun visualizerRegistry() {
        assertEquals(VisualizerStyle.CLASSIC, VisualizerStyle.of(null))
        // Styles removed in 1.0.6 fall back to the closest one, and every heavy style is in "Advanced".
        assertEquals(VisualizerStyle.CONE_NEBULA, VisualizerStyle.of("cone_nebula_galactic"))
        assertEquals(VisualizerStyle.GALACTIC, VisualizerStyle.of("galactic_shader"))
        assertEquals(true, VisualizerStyle.entries.filter { it.heavy }.all { it.advanced })
        assertEquals(13, VisualizerStyle.entries.size)
        VisualizerStyle.entries.forEach { assertEquals(it, VisualizerStyle.of(it.key)) }
        assertEquals(VisualizerStyle.CONE_NEBULA, VisualizerStyle.WAVE.next())
        assertEquals(VisualizerStyle.CLASSIC, VisualizerStyle.COSMIC_HORIZON.next())
        assertEquals(listOf(VisualizerStyle.CONE_NEBULA, VisualizerStyle.NEBULA_TRAVEL, VisualizerStyle.CONE_NEBULA_V2, VisualizerStyle.COSMIC_HORIZON), VisualizerStyle.entries.filter { it.heavy })
    }
}
