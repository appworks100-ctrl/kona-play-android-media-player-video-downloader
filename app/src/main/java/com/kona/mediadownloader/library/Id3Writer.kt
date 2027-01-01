package com.kona.mediadownloader.library

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Writes title / artist / album (and optional year, genre, track) into the ID3v2 tag of an MP3 file.
 * Other frames already in the tag (cover art, lyrics...) are kept. Files with no tag get a new ID3v2.3 tag.
 * Text is written as UTF-16 with BOM, which every player reads, Arabic included.
 */
object Id3Writer {
    /** Frame id -> new text; a blank value removes the frame. */
    data class Tags(
        val title: String? = null, val artist: String? = null, val album: String? = null,
        val year: String? = null, val genre: String? = null, val track: String? = null,
    ) {
        fun frames(): Map<String, String?> = linkedMapOf(
            "TIT2" to title, "TPE1" to artist, "TALB" to album, "TYER" to year, "TCON" to genre, "TRCK" to track,
        ).filterValues { it != null }
    }

    class UnsupportedTag(msg: String) : Exception(msg)

    private class Frame(val id: String, val flags: ByteArray, val data: ByteArray)

    /** True when the stream starts like an MP3 file (ID3 tag or MPEG audio frame sync). */
    fun looksLikeMp3(head: ByteArray): Boolean =
        (head.size >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) ||
            (head.size >= 2 && (head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xE0) == 0xE0)

    /** Reads [input] (a whole MP3) and writes it to [output] with the new tags. */
    fun rewrite(input: InputStream, output: OutputStream, tags: Tags) {
        val head = ByteArray(10)
        val n = readFully(input, head)
        var version = 3
        var frames = mutableListOf<Frame>()
        var rest: ByteArray = ByteArray(0)
        if (n == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            version = head[3].toInt()
            if (version != 3 && version != 4) throw UnsupportedTag("ID3v2.$version")
            val flags = head[5].toInt() and 0xFF
            if (flags and 0x80 != 0) throw UnsupportedTag("unsynchronised tag")
            val size = syncsafe(head, 6)
            val body = ByteArray(size)
            if (readFully(input, body) != size) throw UnsupportedTag("short tag")
            if (flags and 0x10 != 0) readFully(input, ByteArray(10)) // footer
            var pos = 0
            if (flags and 0x40 != 0) { // extended header: skip it
                val ext = if (version == 4) syncsafe(body, 0) else be32(body, 0) + 4
                pos = ext
            }
            frames = parseFrames(body, pos, version)
        } else {
            rest = head.copyOf(n)
        }
        val wanted = tags.frames()
        val kept = frames.filterNot { it.id in wanted.keys || (version == 4 && it.id == "TDRC" && "TYER" in wanted) }
        val out = ByteArrayOutputStream()
        kept.forEach { writeFrame(out, it.id, it.flags, it.data, version) }
        wanted.forEach { (id, text) ->
            if (!text.isNullOrBlank()) {
                val fid = if (version == 4 && id == "TYER") "TDRC" else id
                writeFrame(out, fid, ByteArray(2), textData(text), version)
            }
        }
        val body = out.toByteArray()
        val padding = 256
        output.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, 0))
        output.write(syncsafeBytes(body.size + padding))
        output.write(body)
        output.write(ByteArray(padding))
        output.write(rest)
        input.copyTo(output)
    }

    /** Text frames that are in an MP3's tag, for showing the current values (title, artist, album...). */
    fun read(input: InputStream): Map<String, String> {
        val head = ByteArray(10)
        if (readFully(input, head) < 10 || head[0] != 'I'.code.toByte() || head[1] != 'D'.code.toByte() || head[2] != '3'.code.toByte()) return emptyMap()
        val version = head[3].toInt()
        if ((version != 3 && version != 4) || (head[5].toInt() and 0x80) != 0) return emptyMap()
        val body = ByteArray(syncsafe(head, 6))
        readFully(input, body)
        return parseFrames(body, 0, version).filter { it.id.startsWith("T") && it.data.isNotEmpty() }
            .associate { it.id to decodeText(it.data) }
    }

    private fun parseFrames(body: ByteArray, start: Int, version: Int): MutableList<Frame> {
        val list = mutableListOf<Frame>()
        var pos = start
        while (pos + 10 <= body.size) {
            if (body[pos].toInt() == 0) break // padding
            val id = String(body, pos, 4, Charsets.ISO_8859_1)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) break
            val size = if (version == 4) syncsafe(body, pos + 4) else be32(body, pos + 4)
            if (size < 0 || pos + 10 + size > body.size) break
            list += Frame(id, body.copyOfRange(pos + 8, pos + 10), body.copyOfRange(pos + 10, pos + 10 + size))
            pos += 10 + size
        }
        return list
    }

    private fun writeFrame(out: ByteArrayOutputStream, id: String, flags: ByteArray, data: ByteArray, version: Int) {
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        out.write(if (version == 4) syncsafeBytes(data.size) else be32Bytes(data.size))
        out.write(flags)
        out.write(data)
    }

    internal fun textData(text: String): ByteArray {
        val b = ByteArrayOutputStream()
        b.write(1) // UTF-16 with BOM
        b.write(text.toByteArray(Charsets.UTF_16LE).let { byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + it })
        return b.toByteArray()
    }

    internal fun decodeText(data: ByteArray): String {
        val enc = data[0].toInt()
        val raw = data.copyOfRange(1, data.size)
        val s = when (enc) {
            1 -> String(raw, Charsets.UTF_16)
            2 -> String(raw, Charsets.UTF_16BE)
            3 -> String(raw, Charsets.UTF_8)
            else -> String(raw, Charsets.ISO_8859_1)
        }
        return s.trimEnd('\u0000')
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val r = input.read(buf, off, buf.size - off)
            if (r < 0) break
            off += r
        }
        return off
    }

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun be32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun syncsafeBytes(v: Int) = byteArrayOf(((v shr 21) and 0x7F).toByte(), ((v shr 14) and 0x7F).toByte(), ((v shr 7) and 0x7F).toByte(), (v and 0x7F).toByte())
    private fun be32Bytes(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
}
