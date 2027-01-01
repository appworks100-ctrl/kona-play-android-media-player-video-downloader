package com.kona.mediadownloader.edit

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Part of the displayed picture to keep; 0..1 from the top left corner. */
data class CropRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width get() = right - left
    val height get() = bottom - top
    val isFull get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

/** What the edited file is written as. */
enum class OutFormat(val ext: String, val mime: String) {
    MP4("mp4", "video/mp4"), WEBM("webm", "video/webm"),
    MP3("mp3", "audio/mpeg"), M4A("m4a", "audio/mp4"), OGG("ogg", "audio/ogg"),
    FLAC("flac", "audio/flac"), WAV("wav", "audio/wav");

    val isVideo get() = this == MP4 || this == WEBM
}

/** Decisions and arithmetic of the editor, free of Android classes so they can be unit tested. */
object EditMath {
    private val mp4Video = setOf("video/avc", "video/hevc", "video/mp4v-es", "video/3gpp")
    private val webmVideo = setOf("video/x-vnd.on2.vp8", "video/x-vnd.on2.vp9")
    private val webmAudio = setOf("audio/opus", "audio/vorbis")
    const val AAC = "audio/mp4a-latm"

    /** File type into which these tracks can be copied without touching them, or null. */
    fun copyVideoTo(videoMime: String?, audioMime: String?): OutFormat? = when {
        videoMime in mp4Video && (audioMime == null || audioMime == AAC) -> OutFormat.MP4
        videoMime in webmVideo && (audioMime == null || audioMime in webmAudio) -> OutFormat.WEBM
        else -> null
    }

    fun videoCopiesToMp4(videoMime: String?) = videoMime in mp4Video

    /**
     * The type that keeps the sound exactly as it is. MP3, AAC and Opus are copied; FLAC and WAV are written
     * again without loss. Null for formats that can only be converted. [fileMime] tells FLAC from WAV, because
     * the system hands both over as plain samples.
     */
    fun sameAudio(audioMime: String?, fileMime: String?): OutFormat? = when (audioMime) {
        "audio/mpeg" -> OutFormat.MP3
        AAC -> OutFormat.M4A
        "audio/opus" -> OutFormat.OGG
        "audio/flac" -> OutFormat.FLAC
        "audio/raw" -> if (fileMime?.contains("flac", true) == true) OutFormat.FLAC else OutFormat.WAV
        else -> null
    }

    /** Sound can be copied as it is: same type, normal volume. */
    fun copiesAudio(audioMime: String?, out: OutFormat, volume: Float): Boolean = volume == 1f && when (out) {
        OutFormat.MP3 -> audioMime == "audio/mpeg"
        OutFormat.M4A, OutFormat.MP4 -> audioMime == AAC
        OutFormat.OGG -> audioMime == "audio/opus"
        else -> false
    }

    /** Size of the new picture: the cropped part, not larger than [maxShort] on its shorter side, even numbers. */
    fun outputSize(width: Int, height: Int, crop: CropRect, maxShort: Int, align: Int = 2): Pair<Int, Int> {
        val w = width * crop.width
        val h = height * crop.height
        val k = if (maxShort > 0) min(1f, maxShort / min(w, h)) else 1f
        fun fit(v: Float) = max(align * 8, (v * k / align).roundToInt() * align)
        return fit(w) to fit(h)
    }

    /**
     * Texture coordinates (u, v from the bottom left) for the corners bottom-left, bottom-right, top-left, top-right
     * of the new picture. [rotation]: how far the stored picture is turned clockwise to be displayed.
     */
    fun texCoords(crop: CropRect, rotation: Int): FloatArray {
        val out = FloatArray(8)
        val corners = listOf(crop.left to crop.bottom, crop.right to crop.bottom, crop.left to crop.top, crop.right to crop.top)
        corners.forEachIndexed { i, (dx, dy) ->
            val (cx, cy) = when (((rotation % 360) + 360) % 360) {
                90 -> dy to 1f - dx
                180 -> 1f - dx to 1f - dy
                270 -> 1f - dy to dx
                else -> dx to dy
            }
            out[i * 2] = cx
            out[i * 2 + 1] = 1f - cy
        }
        return out
    }

    /** The largest centred part of a picture with the shape [aspect] (width / height); null = the whole picture. */
    fun centred(aspect: Float?, width: Int, height: Int): CropRect {
        if (aspect == null || width <= 0 || height <= 0) return CropRect()
        val own = width.toFloat() / height
        return if (aspect < own) (aspect / own).let { CropRect(0.5f - it / 2, 0f, 0.5f + it / 2, 1f) }
        else (own / aspect).let { CropRect(0f, 0.5f - it / 2, 1f, 0.5f + it / 2) }
    }

    /** [crop] after the picture is turned a quarter clockwise. */
    fun turned(crop: CropRect) = CropRect(1f - crop.bottom, crop.left, 1f - crop.top, crop.right)

    /**
     * The crop after a drag of [dx], [dy] (parts of the picture). [hx], [hy]: the side held, -1 left/top, 1 right/bottom,
     * 0 none (both 0 = move the whole frame). [ratio]: width / height to keep, in parts of the picture; null = free.
     */
    fun drag(crop: CropRect, hx: Int, hy: Int, dx: Float, dy: Float, ratio: Float?, least: Float = 0.08f): CropRect {
        if (hx == 0 && hy == 0) {
            val l = (crop.left + dx).coerceIn(0f, max(0f, 1f - crop.width))
            val t = (crop.top + dy).coerceIn(0f, max(0f, 1f - crop.height))
            return CropRect(l, t, l + crop.width, t + crop.height)
        }
        if (ratio == null) return CropRect(
            if (hx < 0) (crop.left + dx).coerceIn(0f, crop.right - least) else crop.left,
            if (hy < 0) (crop.top + dy).coerceIn(0f, crop.bottom - least) else crop.top,
            if (hx > 0) (crop.right + dx).coerceIn(crop.left + least, 1f) else crop.right,
            if (hy > 0) (crop.bottom + dy).coerceIn(crop.top + least, 1f) else crop.bottom,
        )
        if (hx == 0 || hy == 0) return crop
        // The opposite corner stays where it is.
        val roomX = if (hx > 0) 1f - crop.left else crop.right
        val roomY = if (hy > 0) 1f - crop.top else crop.bottom
        val most = min(roomX, roomY * ratio)
        val w = (crop.width + hx * dx).coerceIn(min(max(least, least * ratio), most), most)
        val h = w / ratio
        val l = if (hx > 0) crop.left else crop.right - w
        val t = if (hy > 0) crop.top else crop.bottom - h
        return CropRect(l, t, l + w, t + h)
    }

    /** Sensible H.264 bitrate for a size and frame rate. */
    fun videoBitrate(w: Int, h: Int, fps: Int): Int = (w.toLong() * h * fps.coerceIn(10, 60) * 12 / 100).coerceIn(800_000, 24_000_000).toInt()

    /** AAC cannot hold more than 6 bits per sample and channel, so low sample rates get a lower bitrate. */
    fun aacBitrate(kbps: Int, rate: Int, channels: Int): Int = min(kbps * 1000, 5 * rate * channels)
}

/** Writes the number of samples into a FLAC header that was made before the length was known. */
object FlacHeader {
    private val marker = byteArrayOf(0x66, 0x4C, 0x61, 0x43) // "fLaC"

    /** A complete file start from what the encoder hands over (with or without marker and block header). */
    fun normalise(csd: ByteArray): ByteArray = when {
        // Only the first block and not marked as the last one: mark it, or players would look for more.
        csd.size == 42 && csd.copyOf(4).contentEquals(marker) && csd[4] >= 0 -> csd.copyOf().also { it[4] = (it[4].toInt() or 0x80).toByte() }
        csd.size >= 4 && csd.copyOf(4).contentEquals(marker) -> csd
        csd.size == 34 -> marker + byteArrayOf(0x80.toByte(), 0, 0, 34) + csd
        else -> marker + csd
    }

    /** The five bytes at offset 21 with [samples] in them; [old] is the byte there now (its high half is kept). */
    fun totalSamples(old: Byte, samples: Long): ByteArray = byteArrayOf(
        ((old.toInt() and 0xF0) or ((samples shr 32).toInt() and 0x0F)).toByte(),
        (samples shr 24).toByte(), (samples shr 16).toByte(), (samples shr 8).toByte(), samples.toByte(),
    )
    const val TOTAL_OFFSET = 21L
}

/** The "Xing" information frame of an MP3 file: without it players guess the length of a cut file wrongly. */
object Mp3Info {
    private val v1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val v2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    private val rates = intArrayOf(44100, 48000, 32000)

    private fun isV1(h: Int) = (h ushr 19) and 3 == 3
    private fun sideInfo(h: Int): Int { val mono = (h ushr 6) and 3 == 3; return if (isV1(h)) (if (mono) 17 else 32) else (if (mono) 9 else 17) }

    /** Length in bytes of the layer III frame with header [h], or 0 when it is not one. */
    fun frameSize(h: Int): Int {
        if ((h ushr 21) != 0x7FF || (h ushr 17) and 3 != 1) return 0
        val br = (h ushr 12) and 15
        val sr = (h ushr 10) and 3
        if (br == 0 || br == 15 || sr == 3) return 0
        val rate = rates[sr] shr when ((h ushr 19) and 3) { 3 -> 0; 2 -> 1; 0 -> 2; else -> return 0 }
        val pad = (h ushr 9) and 1
        return if (isV1(h)) 144 * v1[br] * 1000 / rate + pad else 72 * v2[br] * 1000 / rate + pad
    }

    /** Header for the information frame: like [first], but large enough to hold the table. Null if [first] is no MP3 header. */
    fun infoHeader(first: Int): Int? {
        if (frameSize(first) == 0) return null
        val base = (first or 0x00010000) and 0x0000F200.inv() // no checksum, no padding, bitrate to be filled in
        for (br in ((first ushr 12) and 15)..14) {
            val h = base or (br shl 12)
            if (frameSize(h) >= 4 + sideInfo(h) + 116) return h
        }
        return null
    }

    fun build(header: Int, frameSizes: IntArray): ByteArray {
        val out = ByteArray(frameSize(header))
        fun put(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v ushr (24 - 8 * i)).toByte() }
        put(0, header)
        var p = 4 + sideInfo(header)
        "Xing".forEachIndexed { i, c -> out[p + i] = c.code.toByte() }
        put(p + 4, 7) // frames, bytes, table
        put(p + 8, frameSizes.size)
        val total = out.size + frameSizes.sumOf { it.toLong() }
        put(p + 12, total.toInt())
        p += 16
        var frame = 0
        var bytes = out.size.toLong()
        for (i in 0 until 100) {
            val until = (frameSizes.size.toLong() * i / 100).toInt()
            while (frame < until) bytes += frameSizes[frame++]
            out[p + i] = (bytes * 256 / total).coerceAtMost(255).toByte()
        }
        return out
    }
}
