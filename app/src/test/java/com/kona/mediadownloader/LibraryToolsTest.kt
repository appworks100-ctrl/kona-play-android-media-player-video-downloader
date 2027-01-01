package com.kona.mediadownloader

import com.kona.mediadownloader.library.Id3Writer
import com.kona.mediadownloader.library.MediaEntry
import com.kona.mediadownloader.library.MediaSource
import com.kona.mediadownloader.library.TagOverride
import com.kona.mediadownloader.library.UserLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class LibraryToolsTest {
    private val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64, 1, 2, 3, 4, 5, 6, 7, 8)

    private fun rewrite(input: ByteArray, tags: Id3Writer.Tags): ByteArray =
        ByteArrayOutputStream().also { Id3Writer.rewrite(ByteArrayInputStream(input), it, tags) }.toByteArray()

    @Test fun addsTagToUntaggedMp3AndKeepsAudio() {
        val out = rewrite(audio, Id3Writer.Tags(title = "سورة مريم", artist = "Reciter", album = "Quran"))
        val t = Id3Writer.read(ByteArrayInputStream(out))
        assertEquals("سورة مريم", t["TIT2"])
        assertEquals("Reciter", t["TPE1"])
        assertEquals("Quran", t["TALB"])
        assertTrue(out.takeLast(audio.size).toByteArray().contentEquals(audio))
    }

    @Test fun rewritingKeepsOtherFramesAndReplacesChanged() {
        val first = rewrite(audio, Id3Writer.Tags(title = "Old", artist = "A", album = "B"))
        val second = rewrite(first, Id3Writer.Tags(title = "New"))
        val t = Id3Writer.read(ByteArrayInputStream(second))
        assertEquals("New", t["TIT2"])
        assertEquals("A", t["TPE1"])
        assertEquals("B", t["TALB"])
        assertTrue(second.takeLast(audio.size).toByteArray().contentEquals(audio))
    }

    @Test fun blankValueRemovesFrame() {
        val first = rewrite(audio, Id3Writer.Tags(title = "T", album = "B"))
        val t = Id3Writer.read(ByteArrayInputStream(rewrite(first, Id3Writer.Tags(album = ""))))
        assertEquals("T", t["TIT2"])
        assertFalse(t.containsKey("TALB"))
    }

    @Test fun detectsMp3() {
        assertTrue(Id3Writer.looksLikeMp3(audio))
        assertTrue(Id3Writer.looksLikeMp3("ID3".toByteArray()))
        assertFalse(Id3Writer.looksLikeMp3(byteArrayOf(0, 0, 0, 0x20, 'f'.code.toByte(), 't'.code.toByte())))
    }

    private fun entry(uri: String, title: String) =
        MediaEntry(uri, title, null, null, null, 0, 0, 0, true, "audio/mpeg", null, MediaSource.PHONE)

    @Test fun playlistsFavouritesAndOverrides() {
        UserLists.resetForTest()
        val id = UserLists.create("Mix", listOf("u1", "u2"))
        UserLists.add(id, listOf("u2", "u3"))
        assertEquals(listOf("u1", "u2", "u3"), UserLists.playlist(id)!!.items)
        UserLists.move(id, 2, 0)
        assertEquals(listOf("u3", "u1", "u2"), UserLists.playlist(id)!!.items)
        UserLists.sort(id, { mapOf("u1" to "b", "u2" to "c", "u3" to "a")[it]!! })
        assertEquals(listOf("u3", "u1", "u2"), UserLists.playlist(id)!!.items)
        UserLists.toggleFavorite(listOf("u1", "u2"))
        assertTrue(UserLists.isFavorite("u1"))
        UserLists.setOverride("u1", TagOverride(title = "Renamed"))
        assertEquals("Renamed", UserLists.applyOverrides(listOf(entry("u1", "x"))).single().title)
        UserLists.forget(listOf("u1"))
        assertFalse(UserLists.isFavorite("u1"))
        assertEquals(listOf("u3", "u2"), UserLists.playlist(id)!!.items)
        assertTrue(UserLists.toM3u(UserLists.playlist(id)!!) { it }.startsWith("#EXTM3U"))
        UserLists.delete(id)
        assertEquals(null, UserLists.playlist(id))
    }
}
