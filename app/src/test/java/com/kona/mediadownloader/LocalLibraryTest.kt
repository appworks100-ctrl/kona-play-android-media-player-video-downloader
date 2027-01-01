package com.kona.mediadownloader

import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.MediaEntry
import com.kona.mediadownloader.library.MediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryTest {
    private fun e(uri: String, title: String, artist: String? = null, album: String? = null, folder: String? = "Music",
                  audio: Boolean = true, added: Long = 0, src: MediaSource = MediaSource.PHONE) =
        MediaEntry(uri, title, artist, album, folder, 1000, 10, added, audio, null, null, src)

    @Test fun mergePrefersDownloadAndSortsNewestFirst() {
        val dl = listOf(e("content://media/1", "Downloaded", added = 5, src = MediaSource.DOWNLOAD))
        val phone = listOf(e("content://media/1", "Phone copy", added = 9), e("content://media/2", "Other", added = 7))
        val m = LocalLibrary.merge(dl, phone)
        assertEquals(listOf("Other", "Downloaded"), m.map { it.title })
    }

    @Test fun mergeMatchesSameMediaStoreFileAcrossCollections() {
        val dl = listOf(e("content://media/external_primary/audio/media/42", "Nice title", folder = "KONA", added = 5, src = MediaSource.DOWNLOAD))
        val phone = listOf(e("content://media/external/audio/media/42", "raw_name", folder = "KONA MD", added = 5))
        val m = LocalLibrary.merge(dl, phone)
        assertEquals(1, m.size)
        assertEquals("Nice title", m[0].title)
        assertEquals("KONA MD", m[0].folder)
        assertEquals("ms:42", LocalLibrary.sameFileKey("content://media/external/video/media/42"))
        assertEquals("file:///x.mp3", LocalLibrary.sameFileKey("file:///x.mp3"))
    }

    @Test fun groupsByAlbumArtistFolder() {
        val items = listOf(
            e("a", "One", "Fairuz", "Best", "Music"), e("b", "Two", "Fairuz", "Best", "Music"),
            e("c", "Three", "Umm Kulthum", null, "WhatsApp Audio"), e("d", "Clip", folder = "Camera", audio = false),
        )
        assertEquals(listOf("Best"), LocalLibrary.albums(items).map { it.title })
        assertEquals(2, LocalLibrary.albums(items).single().items.size)
        assertEquals(listOf("Fairuz", "Umm Kulthum"), LocalLibrary.artists(items).map { it.title })
        assertEquals(listOf("Camera", "Music", "WhatsApp Audio"), LocalLibrary.folders(items).map { it.title })
    }

    @Test fun searchMatchesTitleArtistAlbumFolder() {
        val items = listOf(e("a", "Song", "Fairuz", "Best"), e("b", "Talk", folder = "Podcasts"))
        assertEquals(1, LocalLibrary.search(items, "fair").size)
        assertEquals(1, LocalLibrary.search(items, "podc").size)
        assertEquals(2, LocalLibrary.search(items, "  ").size)
        assertTrue(LocalLibrary.search(items, "zzz").isEmpty())
    }

    @Test fun recentIsNewestFirst() {
        val items = listOf(e("a", "Old", added = 1), e("b", "New", added = 3), e("c", "Mid", added = 2))
        assertEquals(listOf("New", "Mid"), LocalLibrary.recent(items, 2).map { it.title })
    }
}
