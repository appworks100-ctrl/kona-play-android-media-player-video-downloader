package com.kona.mediadownloader

import com.kona.mediadownloader.core.*
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.MediaActions
import com.kona.mediadownloader.playback.BuiltInStations
import com.kona.mediadownloader.playback.ExternalPlays
import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.ui.KonaPalettes
import com.kona.mediadownloader.ui.skin.NeuPalette
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

/** Round 1.0.12: safe delete, chat audio, built-in stations, playlist folders, readable windows. */
class Round112Test {
    @Test fun systemDeleteRequestGetsAnAddressItAccepts() {
        assertEquals("content://media/external/audio/media/12", MediaActions.requestUri("content://media/external/downloads/12", true))
        assertEquals("content://media/external/video/media/7", MediaActions.requestUri("content://media/external/file/7", false))
        assertEquals("content://media/external/audio/media/3", MediaActions.requestUri("content://media/external/audio/media/3", true))
    }

    @Test fun chatAudioStaysOutOfTheLibrary() {
        assertTrue(LocalLibrary.isChatAudio("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202652/"))
        assertTrue(LocalLibrary.isChatAudio("Recordings/Call/"))
        assertFalse(LocalLibrary.isChatAudio("Music/KONA MD/Recordings/"))
        assertFalse(LocalLibrary.isChatAudio("Music/Quran/"))
        assertFalse(LocalLibrary.isChatAudio(null))
    }

    @Test fun builtInStationsAreAlwaysThere() {
        val fresh = BuiltInStations.ensure(emptyList())
        assertEquals(2, fresh.size); assertTrue(fresh.all { it.saved })
        assertEquals(fresh, BuiltInStations.ensure(fresh))
        // Added by hand with the same link: no second copy, and it cannot leave "My stations".
        val mine = Station(id = "x", name = "Mine", url = BuiltInStations.all[0].url, saved = false)
        val list = BuiltInStations.ensure(listOf(mine))
        assertEquals(2, list.size); assertEquals("Mine", list[0].name); assertTrue(list[0].saved)
        assertEquals(2, BuiltInStations.stored(fresh, "EG", null).size)
        assertEquals(2, BuiltInStations.stored(fresh, "AE", "AE").size)
        assertTrue(BuiltInStations.stored(fresh, "SA", "AE").isEmpty())
    }

    @Test fun externalFilesAreOnlyMarkedWhilePlayedFromOutside() {
        ExternalPlays.mark("content://a"); assertTrue(ExternalPlays.has("content://a"))
        ExternalPlays.unmark(listOf("content://a")); assertFalse(ExternalPlays.has("content://a")); assertFalse(ExternalPlays.has(null))
    }

    @Test fun playlistNameBecomesFolderAndAlbum() {
        assertEquals("Best of A B", FileNames.folder("Best of A/B"))
        assertNull(FileNames.folder(null)); assertNull(FileNames.folder(" "))
        assertEquals("Music/KONA MD/Mix", StoreTarget(StoreCollection.AUDIO, "Music/KONA MD").inFolder("Mix").relativePath)
        val json = Json { ignoreUnknownKeys = true }
        val name = "قائمة \"A\""
        val plan = DownloadPlan(Selection(DownloadMode.AUDIO_ONLY, album = name), outputExt = "m4a", outputMime = "audio/mp4")
        assertEquals(name, LocalLibrary.playlistOf(json.encodeToString(plan)))
        assertNull(LocalLibrary.playlistOf(json.encodeToString(plan.copy(selection = Selection(DownloadMode.AUDIO_ONLY)))))
    }

    @Test fun windowsAreReadableInEveryTheme() {
        for (id in KonaPalettes.ids) for (dark in listOf(true, false)) for (neu in listOf(true, false)) {
            val p = if (neu) NeuPalette.of(id, dark) else KonaPalettes.of(id, dark)
            assertTrue("$id $dark $neu text", NeuPalette.contrast(p.text1, p.card) >= 7)
            assertTrue("$id $dark $neu second", NeuPalette.contrast(p.text2, p.card) >= 4.5)
            assertTrue("$id $dark $neu buttons", NeuPalette.contrast(p.lavender, p.card) >= 4.5)
            for (c in if (dark) listOf(0xFFFF5252, 0xFF4ADE80, 0xFFFBBF24) else listOf(0xFFC62828, 0xFF15803D, 0xFF9A4A00))
                assertTrue("$id $dark $neu ${c.toString(16)} ${NeuPalette.contrast(c, p.card)}", NeuPalette.contrast(c, p.card) >= 3)
        }
    }
}
