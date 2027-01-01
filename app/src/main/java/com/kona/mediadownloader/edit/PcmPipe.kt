package com.kona.mediadownloader.edit

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal fun MediaFormat.int(key: String, default: Int): Int = if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
internal fun MediaFormat.mime(): String = getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
internal fun stuck(what: String): Nothing = throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "The $what of this phone stopped answering")

/** One track of a file, ready to read. */
internal class TrackReader(ctx: Context, uri: Uri, prefix: String) : Closeable {
    val ex = MediaExtractor()
    val format: MediaFormat

    init {
        try {
            ex.setDataSource(ctx, uri, null)
            val i = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).mime().startsWith(prefix) }
                ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No $prefix track in this file")
            format = ex.getTrackFormat(i)
            ex.selectTrack(i)
        } catch (t: Throwable) { ex.release(); throw t }
    }

    fun buffer(): ByteBuffer = ByteBuffer.allocateDirect(maxOf(format.int(MediaFormat.KEY_MAX_INPUT_SIZE, 0), if (format.mime().startsWith("video/")) 4 shl 20 else 1 shl 18))
    override fun close() = ex.release()
}

/**
 * Decodes the sound between two moments to 16-bit samples, one or two channels, at most [maxRate] Hz,
 * with the volume applied.
 */
internal class PcmReader(
    ctx: Context, uri: Uri, private val startUs: Long, private val endUs: Long,
    private val gain: Float = 1f, private val maxRate: Int = Int.MAX_VALUE,
) : Closeable {
    private val track = TrackReader(ctx, uri, "audio/")
    private var codec: MediaCodec? = null
    private val info = MediaCodec.BufferInfo()
    private val raw: ByteBuffer
    private var fedAll = false
    private var done = false
    private var idle = 0
    private var srcRate = 44100
    private var srcChannels = 2
    private var encoding = AudioFormat.ENCODING_PCM_16BIT
    private var step = 1
    private var held: ShortArray? = null
    // Running sums while several samples become one (rates above maxRate).
    private var sumL = 0f
    private var sumR = 0f
    private var summed = 0

    var rate = 0; private set
    var channels = 0; private set

    init {
        try {
            raw = track.buffer()
            use(track.format)
            track.ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val mime = track.format.mime()
            if (mime != "audio/raw") codec = MediaCodec.createDecoderByType(mime).also { it.configure(track.format, null, null, 0); it.start() }
            held = next()
            if (rate == 0) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No sound in the chosen part")
        } catch (t: Throwable) { close(); throw t }
    }

    private fun use(f: MediaFormat) {
        srcRate = f.int(MediaFormat.KEY_SAMPLE_RATE, srcRate)
        srcChannels = f.int(MediaFormat.KEY_CHANNEL_COUNT, srcChannels).coerceAtLeast(1)
        encoding = f.int(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
    }

    /** The next samples (interleaved), or null at the end. */
    fun read(): ShortArray? { held?.let { held = null; return it }; return next() }

    private fun next(): ShortArray? {
        while (!done) {
            val c = codec
            if (c == null) {
                raw.clear()
                val n = track.ex.readSampleData(raw, 0)
                val t = track.ex.sampleTime
                if (n < 0 || t > endUs) { done = true; break }
                track.ex.advance()
                raw.position(0); raw.limit(n)
                convert(raw, t)?.let { return it }
                continue
            }
            feed(c)
            val i = c.dequeueOutputBuffer(info, 10_000)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { use(c.outputFormat); idle = 0; continue }
            if (i < 0) { if (++idle > 600) stuck("audio decoder"); continue }
            idle = 0
            val out = if (info.size > 0) c.getOutputBuffer(i)?.let { b ->
                b.position(info.offset); b.limit(info.offset + info.size); convert(b, info.presentationTimeUs)
            } else null
            c.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs > endUs) done = true
            if (out != null) return out
        }
        return null
    }

    private fun feed(c: MediaCodec) {
        while (!fedAll) {
            val i = c.dequeueInputBuffer(0)
            if (i < 0) return
            val b = c.getInputBuffer(i) ?: return
            val n = track.ex.readSampleData(b, 0)
            val t = track.ex.sampleTime
            if (n < 0 || t > endUs + 200_000) {
                c.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fedAll = true
            } else { c.queueInputBuffer(i, 0, n, t, 0); track.ex.advance() }
        }
    }

    private fun convert(b: ByteBuffer, ptsUs: Long): ShortArray? {
        b.order(ByteOrder.LITTLE_ENDIAN)
        val width = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT, 22 /* 32 bit */ -> 4
            21 /* 24 bit */ -> 3
            else -> 2
        }
        val base = b.position()
        val frames = (b.limit() - base) / (width * srcChannels)
        val from = if (ptsUs < startUs) ((startUs - ptsUs) * srcRate / 1_000_000).toInt() else 0
        val to = minOf(frames.toLong(), (endUs - ptsUs).coerceAtLeast(0) * srcRate / 1_000_000).toInt()
        if (rate == 0) {
            step = if (srcRate <= maxRate) 1 else (srcRate + maxRate - 1) / maxRate
            rate = srcRate / step
            channels = minOf(srcChannels, 2)
        }
        if (from >= to) return null
        fun sample(frame: Int, ch: Int): Float {
            val p = base + (frame * srcChannels + ch) * width
            return when (width) {
                1 -> ((b.get(p).toInt() and 0xFF) - 128) * 256f
                3 -> ((b.get(p).toInt() and 0xFF) or ((b.get(p + 1).toInt() and 0xFF) shl 8) or (b.get(p + 2).toInt() shl 16)) / 256f
                4 -> if (encoding == AudioFormat.ENCODING_PCM_FLOAT) b.getFloat(p) * 32768f else b.getInt(p) / 65536f
                else -> b.getShort(p).toFloat()
            }
        }
        val out = ShortArray(((to - from + summed) / step) * channels)
        var o = 0
        for (f in from until to) {
            var l = sample(f, 0)
            var r = if (srcChannels > 1) sample(f, 1) else l
            if (srcChannels > 2) {
                // Surround to stereo: centre and back channels join both sides, a little softer.
                val centre = sample(f, 2) * 0.7f
                val backL = if (srcChannels >= 6) sample(f, 4) * 0.7f else 0f
                val backR = if (srcChannels >= 6) sample(f, 5) * 0.7f else 0f
                l = (l + centre + backL) * 0.5f; r = (r + centre + backR) * 0.5f
            }
            sumL += l; sumR += r
            if (++summed < step) continue
            out[o++] = level(sumL / step)
            if (channels == 2) out[o++] = level(sumR / step)
            sumL = 0f; sumR = 0f; summed = 0
        }
        return if (o == 0) null else if (o == out.size) out else out.copyOf(o)
    }

    private fun level(v: Float): Short = Math.round(v * gain).coerceIn(-32768, 32767).toShort()

    override fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        track.close()
    }
}

/** AAC or FLAC encoder of the phone. [onFormat] comes before the first [onData]. */
internal class PcmEncoder(
    mime: String, private val rate: Int, private val channels: Int, kbps: Int,
    private val onFormat: (MediaFormat) -> Unit, private val onConfig: (ByteArray) -> Unit = {},
    private val onData: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
) : Closeable {
    private val codec = MediaCodec.createEncoderByType(mime)
    private val info = MediaCodec.BufferInfo()
    var frames = 0L; private set

    init {
        try {
            val f = MediaFormat.createAudioFormat(mime, rate, channels)
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                f.setInteger(MediaFormat.KEY_BIT_RATE, EditMath.aacBitrate(kbps, rate, channels))
            } else f.setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
            codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        } catch (t: Throwable) { codec.release(); throw t }
    }

    fun write(pcm: ShortArray) {
        var off = 0
        var idle = 0
        while (off < pcm.size) {
            val i = codec.dequeueInputBuffer(10_000)
            if (i >= 0) {
                idle = 0
                val b = codec.getInputBuffer(i)!!
                b.clear()
                val n = minOf(b.remaining() / 2 / channels * channels, pcm.size - off)
                b.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, off, n)
                codec.queueInputBuffer(i, 0, n * 2, frames * 1_000_000 / rate, 0)
                frames += n / channels; off += n
            } else if (++idle > 600) stuck("audio encoder")
            drain(false)
        }
    }

    fun finish() {
        var idle = 0
        while (true) {
            val i = codec.dequeueInputBuffer(10_000)
            if (i >= 0) { codec.queueInputBuffer(i, 0, 0, frames * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); break }
            if (++idle > 600) stuck("audio encoder")
            drain(false)
        }
        drain(true)
    }

    private fun drain(toEnd: Boolean) {
        var idle = 0
        while (true) {
            val i = codec.dequeueOutputBuffer(info, if (toEnd) 10_000 else 0)
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!toEnd) return; if (++idle > 600) stuck("audio encoder"); continue }
            idle = 0
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { onFormat(codec.outputFormat); continue }
            if (i < 0) continue
            val b = codec.getOutputBuffer(i)
            if (b != null && info.size > 0) {
                b.position(info.offset); b.limit(info.offset + info.size)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) onConfig(ByteArray(info.size).also { b.get(it) }) else onData(b, info)
            }
            codec.releaseOutputBuffer(i, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    override fun close() { runCatching { codec.stop() }; runCatching { codec.release() } }
}

internal class WavWriter(file: File, private val rate: Int, private val channels: Int) : Closeable {
    private val out = RandomAccessFile(file, "rw").apply { setLength(0); write(ByteArray(44)) }
    private var bytes = 0L
    private var closed = false

    fun write(pcm: ShortArray) {
        val b = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.asShortBuffer().put(pcm)
        out.write(b.array()); bytes += pcm.size * 2L
    }

    override fun close() {
        if (closed) return
        closed = true
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt((36 + bytes).toInt()).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2)
            .putShort((channels * 2).toShort()).putShort(16).put("data".toByteArray()).putInt(bytes.toInt())
        out.seek(0); out.write(h.array()); out.close()
    }
}

/** Joins the frames of the FLAC encoder to a file and fills in the length at the end. */
internal class FlacWriter(file: File) : Closeable {
    private val out = RandomAccessFile(file, "rw").apply { setLength(0) }
    private var started = false

    fun header(csd: ByteArray?) {
        if (started || csd == null || csd.isEmpty()) return
        out.write(FlacHeader.normalise(csd)); started = true
    }

    fun frame(b: ByteBuffer) {
        if (!started) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "The FLAC encoder gave no header")
        val a = ByteArray(b.remaining()); b.get(a); out.write(a)
    }

    fun finish(samples: Long) {
        if (!started) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "The FLAC encoder gave no data")
        out.seek(FlacHeader.TOTAL_OFFSET)
        val old = out.readByte()
        out.seek(FlacHeader.TOTAL_OFFSET); out.write(FlacHeader.totalSamples(old, samples))
    }

    override fun close() = out.close()
}
