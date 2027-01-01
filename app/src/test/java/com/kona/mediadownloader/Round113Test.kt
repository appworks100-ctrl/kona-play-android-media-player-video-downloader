package com.kona.mediadownloader

import com.kona.mediadownloader.core.*
import com.kona.mediadownloader.library.*
import com.kona.mediadownloader.playback.*
import com.kona.mediadownloader.ui.MoreApp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Round 1.0.13: queue, album order, sorting, resume rule, search groups, loudness, crossfade, other apps. */
class Round113Test {
    private fun song(uri: String, title: String, album: String? = null, artist: String? = null, track: Int = 0, ms: Long = 200_000, size: Long = 1, added: Long = 0, audio: Boolean = true) =
        MediaEntry(uri, title, artist, album, "F", ms, size, added, audio, null, null, MediaSource.PHONE, track)

    @Test fun albumsKeepTheOrderOfTheRecord() {
        val l = listOf(song("a", "Alpha", "X", track = 2001), song("b", "Zed", "X", track = 1001), song("c", "Beta", "X"), song("d", "Mid", "X", track = 1002))
        assertEquals(listOf("b", "d", "a", "c"), LocalLibrary.albums(l).single().items.map { it.uri })
        assertEquals(listOf("b", "d", "a", "c"), LocalLibrary.folders(l).single().items.map { it.uri })
        assertEquals(listOf("a", "e", "b"), LocalLibrary.folders(listOf(l[0], l[1], song("e", "Gamma", "Y"))).single().items.map { it.uri })
    }

    @Test fun oldPlaylistDownloadsGetTheirPlaces() {
        val old = listOf(song("a", "A", "P"), song("b", "B", "P"), song("c", "C"))
        val r = LocalLibrary.fillPlaces(old, mapOf("a" to 9L, "b" to 3L, "c" to 1L)).associate { it.uri to it.track }
        assertEquals(mapOf("a" to 2, "b" to 1, "c" to 0), r)
        val stored = listOf(song("a", "A", "P", track = 7), song("b", "B", "P"))
        assertEquals(stored, LocalLibrary.fillPlaces(stored, emptyMap()))
        val d = LocalLibrary.merge(listOf(song("x", "T", "P", track = 4)), listOf(song("x", "t", "Other", track = 1))).single()
        assertEquals(4, d.track); assertEquals("P", d.album)
    }

    @Test fun placeInPlaylistSurvivesSaving() {
        val json = Json { ignoreUnknownKeys = true }
        val s = Selection(DownloadMode.AUDIO_ONLY, album = "P", position = 12)
        assertEquals(s, json.decodeFromString<Selection>(json.encodeToString(s)))
        assertFalse("position" in json.encodeToString(s.copy(position = null)))
    }

    @Test fun sortingAndItsReverse() {
        val l = listOf(song("a", "b", ms = 3, size = 1, added = 2), song("b", "A", ms = 1, size = 9, added = 3), song("c", "c", ms = 2, size = 5, added = 1))
        fun by(k: SortKey, d: Boolean) = LocalLibrary.sorted(l, LibSort(k, d)).joinToString("") { it.uri }
        assertEquals("bac", by(SortKey.NAME, false)); assertEquals("cab", by(SortKey.NAME, true))
        assertEquals("bac", by(SortKey.DATE, true)); assertEquals("acb", by(SortKey.DURATION, true)); assertEquals("acb", by(SortKey.SIZE, false))
        val s = LibSort(SortKey.SIZE, true)
        assertEquals(s, LibSort.parse(s.store(), LibSort(SortKey.NAME, false)))
        assertEquals(s, LibSort.parse("junk", s)); assertEquals(s, LibSort.parse(null, s))
    }

    @Test fun onlyVideoAndLongSoundIsResumed() {
        val long = PlaybackPositions.LONG_AUDIO_MS
        assertEquals(true, PlaybackPositions.remembers(true, 60_000)); assertEquals(true, PlaybackPositions.remembers(true, -1))
        assertEquals(true, PlaybackPositions.remembers(false, long)); assertEquals(true, PlaybackPositions.remembers(null, long))
        assertEquals(false, PlaybackPositions.remembers(false, long - 1))
        // Unknown: nothing that is stored gets lost.
        assertNull(PlaybackPositions.remembers(null, 60_000)); assertNull(PlaybackPositions.remembers(false, -1))
    }

    @Test fun searchIsGrouped() {
        val l = listOf(song("a", "One", "Nile", "Umm"), song("b", "Nile song", "Z", "Q"), song("v", "Nile film", audio = false), song("c", "Two", "Z", "Nile Band"))
        val r = LocalLibrary.searchGroups(l, " nile ")
        assertEquals(listOf("b", "a", "c"), r.songs.map { it.uri })
        assertEquals(listOf("Nile"), r.albums.map { it.title }); assertEquals(listOf("Nile Band"), r.artists.map { it.title })
        assertEquals(listOf("v"), r.videos.map { it.uri })
        assertTrue(LocalLibrary.searchGroups(l, "  ").isEmpty)
    }

    @Test fun playNextIsNextAlsoWithShuffle() {
        // Plays 2, 0, 3, 1; song 0 is on: two songs added at index 1.
        assertEquals(listOf(4, 0, 1, 2, 5, 3), QueueOrder.insert(listOf(2, 0, 3, 1), 1, 2, 0))
        assertEquals(listOf(2, 0, 1, 3), QueueOrder.insert(listOf(2, 0, 1), 3, 1, null))
        assertEquals((0..5).toList(), QueueOrder.insert(listOf(2, 0, 3, 1), 4, 2, 1).sorted())
    }

    @Test fun onlyFileProblemsAreSkipped() {
        assertTrue(QueueErrors.isFileProblem(androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertTrue(QueueErrors.isFileProblem(androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(QueueErrors.isFileProblem(androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(QueueErrors.isFileProblem(androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(QueueErrors.isFileProblem(androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
    }

    @Test fun loudnessValuesAreRead() {
        assertEquals(-7.3f, ReplayGain.parse("replaygain_track_gain", "-7.30 dB")!!, 0.001f)
        assertEquals(2.5f, ReplayGain.parse("REPLAYGAIN_TRACK_GAIN", "+2.5 dB")!!, 0.001f)
        assertEquals(3f, ReplayGain.parse("R128_TRACK_GAIN", "-512")!!, 0.001f)
        assertNull(ReplayGain.parse("REPLAYGAIN_ALBUM_GAIN", "-7 dB")); assertNull(ReplayGain.parse("REPLAYGAIN_TRACK_GAIN", "x"))
        assertEquals(0.5f, ReplayGain.factor(-6.02f), 0.001f); assertEquals(1f, ReplayGain.factor(4f), 0f)
    }

    @Test fun crossfadeKeepsTheLoudness() {
        assertEquals(1f, FadeCurve.ending(0f), 0.001f); assertEquals(0f, FadeCurve.ending(1f), 0.001f); assertEquals(0f, FadeCurve.starting(0f), 0.001f)
        for (i in 0..10) { val p = i / 10f; assertEquals(1f, FadeCurve.ending(p) * FadeCurve.ending(p) + FadeCurve.starting(p) * FadeCurve.starting(p), 0.001f) }
    }

    @Test fun otherAppsShowOnlyWhenComplete() {
        assertTrue(MoreApp.parse("[]").isEmpty()); assertTrue(MoreApp.parse("oops").isEmpty())
        val l = MoreApp.parse("""[{"name":"A","name_ar":"أ","line":"x","url":"https://a.b"},{"name":"","url":"https://a.b"},{"name":"C","url":"http://c"}]""")
        assertEquals(1, l.size); assertEquals("أ", l[0].title(true)); assertEquals("A", l[0].title(false)); assertEquals("x", l[0].text(true))
        assertTrue(MoreApp.parse(java.io.File("src/main/assets/more_apps/apps.json").readText()).isEmpty())
    }
}
