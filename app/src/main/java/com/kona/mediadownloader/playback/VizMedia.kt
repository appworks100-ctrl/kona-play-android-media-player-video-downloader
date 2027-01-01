package com.kona.mediadownloader.playback

import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.min
import kotlin.math.sqrt

/** The strength of a thunder over time, for the light in the picture: one byte for every [STEP_MS]. */
object ThunderShape {
    const val STEP_MS = 50
    /** From silence to full takes at least this long, so the picture never flashes. */
    const val RISE_MS = 150f
    private const val FALL_MS = 500f

    /** From loudness values (any scale) to 0-1, rising and falling softly. */
    fun of(rms: FloatArray): FloatArray {
        val top = rms.maxOrNull()?.takeIf { it > 0f } ?: return FloatArray(rms.size)
        var v = 0f
        return FloatArray(rms.size) { i ->
            val to = rms[i] / top
            v = to.coerceIn(v - STEP_MS / FALL_MS, v + STEP_MS / RISE_MS).coerceIn(0f, 1f)
            v
        }
    }

    fun at(shape: FloatArray, ms: Long): Float {
        val x = ms / STEP_MS.toFloat(); val i = x.toInt()
        if (ms < 0 || i >= shape.size) return 0f
        val a = shape[i]; val b = shape.getOrElse(i + 1) { 0f }
        return a + (b - a) * (x - i)
    }

    fun write(f: File, shape: FloatArray) = f.writeBytes(ByteArray(shape.size) { (shape[it] * 255f).toInt().toByte() })
    fun read(f: File): FloatArray = runCatching { f.readBytes().let { b -> FloatArray(b.size) { (b[it].toInt() and 255) / 255f } } }.getOrDefault(FloatArray(0))
}

/** Checks the picture and the sounds of a style and stores them under names of the app's own. Off the main thread. */
internal object VizMedia {
    private fun bad(name: String, why: String): Nothing = throw VizPack.Refused(VizPack.Problem.BAD_MEDIA, "$name: $why")

    fun store(pack: VizPack, zip: ByteArray) {
        val a = pack.ambience
        val limits = HashMap<String, Int>()
        a?.thunder?.forEach { limits[it] = VizPack.MAX_THUNDER }
        a?.rain?.let { limits[it] = VizPack.MAX_RAIN }
        pack.background?.let { limits[it] = VizPack.MAX_PICTURE }
        if (limits.isEmpty()) return
        val files = VizPack.media(ByteArrayInputStream(zip), limits)
        pack.background?.let { n ->
            val b = files.getValue(n)
            if (!VizPack.isPicture(b)) bad(n, "not a still WebP or JPEG picture")
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            if (o.outWidth !in 64..2048 || o.outHeight !in 64..2048) bad(n, "${o.outWidth} x ${o.outHeight}, allowed are 64 to 2048 pixels on each side")
            pack.backgroundFile.writeBytes(b)
        }
        a?.rain?.let { n -> sound(n, files.getValue(n), pack.rainFile, 10.0..60.0) }
        a?.thunder?.forEachIndexed { i, n ->
            sound(n, files.getValue(n), pack.thunderFile(i), 2.0..20.0)
            val rms = runCatching { loudness(pack.thunderFile(i)) }.getOrElse { bad(n, "cannot be decoded") }
            ThunderShape.write(pack.thunderShape(i), ThunderShape.of(rms))
        }
    }

    private fun sound(name: String, bytes: ByteArray, to: File, seconds: ClosedFloatingPointRange<Double>) {
        if (!VizPack.isSound(bytes)) bad(name, "not an Ogg or M4A file")
        to.writeBytes(bytes)
        val x = MediaExtractor()
        try {
            val f = runCatching { x.setDataSource(to.path); audio(x) }.getOrNull() ?: bad(name, "no sound that can be read")
            if (f.getString(MediaFormat.KEY_MIME) !in setOf("audio/vorbis", "audio/opus", "audio/mp4a-latm")) bad(name, "only Vorbis, Opus and AAC")
            if (f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) !in 1..2) bad(name, "only mono or stereo")
            if (f.getInteger(MediaFormat.KEY_SAMPLE_RATE).let { it != 44_100 && it != 48_000 }) bad(name, "only 44.1 or 48 kHz")
            val s = (if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L) / 1e6
            // A quarter second of grace: encoders add a little at the ends.
            if (s < seconds.start - 0.25 || s > seconds.endInclusive + 0.25) bad(name, "%.1f s long, allowed are %.0f to %.0f s".format(java.util.Locale.US, s, seconds.start, seconds.endInclusive))
        } finally { x.release() }
    }

    /** Selects the first sound track. */
    private fun audio(x: MediaExtractor): MediaFormat? {
        for (i in 0 until x.trackCount) {
            val f = x.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { x.selectTrack(i); return f }
        }
        return null
    }

    /** Decodes a short sound; one loudness value for every [ThunderShape.STEP_MS]. */
    private fun loudness(file: File): FloatArray {
        val x = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            x.setDataSource(file.path)
            val f = audio(x) ?: error("no sound")
            val c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(f, null, null, 0); c.start()
            var step = f.getInteger(MediaFormat.KEY_SAMPLE_RATE) * f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * ThunderShape.STEP_MS / 1000
            val out = ArrayList<Float>(); var sum = 0.0; var n = 0
            val info = MediaCodec.BufferInfo(); var fed = false
            val until = System.nanoTime() + 20_000_000_000L
            while (true) {
                if (System.nanoTime() > until) error("too slow")
                if (!fed) {
                    val i = c.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val r = x.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (r < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, r, x.sampleTime, 0); x.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) c.outputFormat.let {
                    step = it.getInteger(MediaFormat.KEY_SAMPLE_RATE) * it.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * ThunderShape.STEP_MS / 1000
                }
                if (o < 0) continue
                val b = c.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                while (b.hasRemaining()) {
                    val v = b.get() / 32768.0; sum += v * v
                    if (++n >= step) { out += sqrt(sum / n).toFloat(); sum = 0.0; n = 0 }
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            if (out.isEmpty()) error("empty")
            return out.toFloatArray().let { it.copyOf(min(it.size, 22_000 / ThunderShape.STEP_MS)) }
        } finally { runCatching { codec?.release() }; x.release() }
    }
}
