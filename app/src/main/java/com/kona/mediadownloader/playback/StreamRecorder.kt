package com.kona.mediadownloader.playback

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Turns the timestamps of a live stream into those of one file. It starts at a key frame. A jump (pause,
 * live edge) continues at the next key frame right after what is already written; when the player reads a
 * few seconds again, those are skipped, since they are in the file already.
 */
class RecordingClock {
    private var base = NONE
    private var outBase = 0L
    private var last = NONE
    private var maxPts = NONE
    private var floor = 0L
    private var waitKey = true
    private var rebase = true
    var maxOut = 0L
        private set

    /** Time in the file for a picture, or null when it cannot be used. */
    fun video(pts: Long, key: Boolean): Long? {
        if (last != NONE) {
            if (pts - last > JUMP_US || last - pts > REREAD_US) { waitKey = true; rebase = true }
            else if (!waitKey && ((key && pts <= maxPts) || pts < maxPts - 1_000_000L)) waitKey = true
        }
        last = pts
        if (waitKey) {
            if (!key || (!rebase && pts <= maxPts)) return null
            if (rebase) { outBase = if (base == NONE) 0L else maxOut + 40_000L; base = pts }
            waitKey = false; rebase = false
            floor = pts - base + outBase
            maxPts = pts
        }
        val out = pts - base + outBase
        if (out < floor) return null // shown before the key frame, but needs the picture before it
        if (pts > maxPts) maxPts = pts
        if (out > maxOut) maxOut = out
        return out
    }

    /** Time in the file for sound, or null when no picture goes with it. */
    fun audio(pts: Long): Long? {
        if (base == NONE || rebase) return null
        val out = pts - base + outBase
        return if (out < outBase || out > maxOut + 5_000_000L) null else out
    }

    private companion object { const val NONE = Long.MIN_VALUE; const val JUMP_US = 3_000_000L; const val REREAD_US = 10_000_000L }
}

/**
 * Broadcast pictures separate their parts with 3-byte start codes (00 00 01), but Android's MP4 writer only
 * recognises the 4-byte form (00 00 00 01): it finds no picture settings and refuses the file. Everything is
 * therefore rewritten with 4-byte codes.
 */
object StartCodes {
    /** The parts of [d], without their start codes. */
    fun parts(d: ByteArray): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = -1
        var i = 0
        while (i + 2 < d.size) {
            if (d[i + 2] > 1) { i += 3; continue }
            if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && d[i + 2].toInt() == 1) {
                if (start >= 0) add(out, d, start, i)
                start = i + 3
                i += 3
            } else i++
        }
        if (start >= 0) add(out, d, start, d.size)
        return out
    }

    private fun add(out: ArrayList<IntRange>, d: ByteArray, from: Int, to: Int) {
        var end = to
        while (end > from && d[end - 1].toInt() == 0) end--
        if (end > from) out += from until end
    }

    fun normalize(d: ByteArray, keep: (Int) -> Boolean = { true }): ByteArray {
        val p = parts(d).filter { keep(d[it.first].toInt() and 0xFF) }
        val out = ByteArray(p.sumOf { 4 + it.last - it.first + 1 })
        var at = 0
        for (r in p) {
            out[at + 3] = 1; at += 4
            val n = r.last - r.first + 1
            System.arraycopy(d, r.first, out, at, n); at += n
        }
        return out
    }
}

/**
 * Records a TV channel with picture and sound (.mp4 in Movies/KONA MD/Recordings). The picture is saved
 * exactly as the channel sends it, taken from what the player already received: nothing is downloaded
 * twice and nothing is compressed again. Only the sound is encoded (AAC).
 */
@UnstableApi
object StreamRecorder {
    @Volatile var active = false
        private set

    private class Sample(val video: Boolean, val data: ByteBuffer, val info: MediaCodec.BufferInfo)

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null

    // Worker-thread state.
    private var app: Context? = null
    private var title = ""
    private var clock = RecordingClock()
    private var uri: Uri? = null
    private var name = ""
    private var fd: ParcelFileDescriptor? = null
    private var muxer: MediaMuxer? = null
    private var started = false
    private var video: Format? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var aac: MediaCodec? = null
    private var aacFormat: MediaFormat? = null
    private var rate = 0
    private var channels = 0
    private var nextAudioUs = 0L
    private var failed = false
    private val waiting = ArrayList<Sample>()
    // A recording can consist of several files: a new one begins when the channel changes its picture format.
    private var savedName: String? = null
    private var doneMs = 0L
    private var problems = 0

    /** Why the last recording failed, for the message to the user. */
    @Volatile var problem: String? = null
        private set

    // After the quality is fixed the player reads the stream again; recording begins with that.
    @Volatile private var settleUntil = 0L

    /** Playback thread: the player started to read a stream. */
    fun onStream() { settleUntil = 0L }

    fun supports(f: Format?): Boolean =
        f != null && f.drmInitData == null && (f.sampleMimeType == MimeTypes.VIDEO_H264 || f.sampleMimeType == MimeTypes.VIDEO_H265)

    fun start(ctx: Context, name: String, settle: Boolean) {
        if (active) return
        val t = HandlerThread("kona-record-tv").also { it.start() }
        thread = t
        val w = Handler(t.looper)
        worker = w
        w.post {
            app = ctx.applicationContext; title = name; failed = false
            savedName = null; doneMs = 0; problems = 0
            clearFile()
        }
        problem = null
        settleUntil = if (settle) SystemClock.elapsedRealtime() + 2_000 else 0L
        Recorder.publish(0L)
        active = true
    }

    fun stop(done: (String?) -> Unit) {
        if (!active) return
        active = false
        Recorder.publish(null)
        val w = worker ?: return
        val t = thread
        worker = null; thread = null
        w.post {
            closeFile()
            val saved = savedName
            main.post { done(saved) }
            t?.quitSafely()
        }
    }

    /** Playback thread: a compressed picture on its way to the decoder. */
    fun onVideo(f: Format, data: ByteBuffer, ptsUs: Long, key: Boolean) {
        val w = worker ?: return
        if (SystemClock.elapsedRealtime() < settleUntil) return
        val src = data.duplicate()
        val copy = ByteArray(src.remaining()).also { src.get(it) }
        w.post { guard { video(f, copy, ptsUs, key) } }
    }

    /** Playback thread: decoded 16-bit sound with its time. */
    fun onAudio(data: ByteBuffer, ptsUs: Long, sampleRate: Int, channelCount: Int) {
        val w = worker ?: return
        if (sampleRate <= 0 || channelCount <= 0 || SystemClock.elapsedRealtime() < settleUntil) return
        val src = data.duplicate()
        val copy = ByteBuffer.allocate(src.remaining()).order(ByteOrder.LITTLE_ENDIAN).apply { put(src); flip() }
        w.post { guard { audio(copy, ptsUs, sampleRate, channelCount) } }
    }

    /** A problem closes the file and starts a new one; after a few of them the recording ends. */
    private inline fun guard(block: () -> Unit) {
        if (failed) return
        try { block() } catch (e: Exception) {
            android.util.Log.w("KonaRecord", e)
            problem = e.javaClass.simpleName + (e.message?.let { ": " + it.take(90) } ?: "")
            closeFile()
            if (++problems >= 4) {
                failed = true
                main.post { Recorder.stop { saved -> app?.let { Recorder.announce(it, saved) } } }
            }
        }
    }

    private fun clearFile() {
        clock = RecordingClock()
        uri = null; fd = null; muxer = null; started = false; video = null; videoTrack = -1; audioTrack = -1
        aac = null; aacFormat = null; rate = 0; channels = 0; nextAudioUs = 0; waiting.clear()
    }

    private fun closeFile() {
        val ms = clock.maxOut / 1000
        runCatching { finish() }
            .onFailure { if (problem == null) problem = it.javaClass.simpleName + ": " + it.message?.take(90) }
            .getOrNull()?.let { savedName = it; doneMs += ms }
        clearFile()
    }

    private fun video(f: Format, raw: ByteArray, pts: Long, key: Boolean) {
        val v = video
        // Another picture format cannot go into the same file.
        if (v != null && (v.width != f.width || v.height != f.height || v.sampleMimeType != f.sampleMimeType || !v.initializationDataEquals(f))) closeFile()
        if (video == null) {
            if (!key || f.initializationData.isEmpty()) return
            open(f)
        }
        val out = clock.video(pts, key) ?: return
        val data = ByteBuffer.wrap(StartCodes.normalize(raw))
        if (!data.hasRemaining()) return
        val info = MediaCodec.BufferInfo().apply { set(0, data.remaining(), out, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) }
        write(Sample(true, data, info))
        if (active) Recorder.publish(doneMs + clock.maxOut / 1000)
        // A channel without sound still gets its file.
        if (!started && clock.maxOut > 3_000_000L) begin()
    }

    private fun open(f: Format) {
        val resolver = app!!.contentResolver
        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(60).ifEmpty { "TV" }
        name = "$safe ${SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date())}.mp4"
        val u = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/KONA MD/Recordings")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }) ?: throw java.io.IOException("no media entry")
        uri = u
        // Written straight into its final place, so a long recording never needs its space twice.
        val d = resolver.openFileDescriptor(u, "rw") ?: throw java.io.IOException("no file")
        fd = d
        val m = MediaMuxer(d.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = m
        val mf = MediaFormat.createVideoFormat(f.sampleMimeType!!, f.width, f.height)
        val all = java.io.ByteArrayOutputStream().also { b -> f.initializationData.forEach { b.write(it) } }.toByteArray()
        if (f.sampleMimeType == MimeTypes.VIDEO_H264) {
            mf.setByteBuffer("csd-0", ByteBuffer.wrap(StartCodes.normalize(all) { it and 0x1F == 7 }))
            mf.setByteBuffer("csd-1", ByteBuffer.wrap(StartCodes.normalize(all) { it and 0x1F == 8 }))
        } else mf.setByteBuffer("csd-0", ByteBuffer.wrap(StartCodes.normalize(all)))
        videoTrack = m.addTrack(mf)
        video = f
    }

    private fun begin() {
        val m = muxer ?: return
        aacFormat?.let { audioTrack = m.addTrack(it) }
        m.start()
        started = true
        waiting.forEach { put(it) }
        waiting.clear()
    }

    private fun write(s: Sample) { if (started) put(s) else waiting += s }

    private fun put(s: Sample) {
        val track = if (s.video) videoTrack else audioTrack
        if (track >= 0) muxer?.writeSampleData(track, s.data, s.info)
    }

    private fun audio(pcm: ByteBuffer, pts: Long, r: Int, ch: Int) {
        val out = clock.audio(pts) ?: return
        val outCh = minOf(ch, 2)
        if (aac == null) {
            if (started) return
            rate = r; channels = ch
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, r, outCh).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, if (outCh == 2) 160_000 else 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            aac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
            }
        }
        if (r != rate || ch != channels) return
        // Small overlaps are normal rounding; real repeats are dropped so time only moves forward.
        if (out < nextAudioUs - 20_000) return
        val data = if (ch <= 2) pcm else downmix(pcm, ch)
        val c = aac!!
        var us = maxOf(out, nextAudioUs)
        var tries = 0
        while (data.hasRemaining()) {
            val i = c.dequeueInputBuffer(10_000)
            if (i < 0) { drain(false); if (++tries > 200) throw java.io.IOException("sound encoder stuck"); continue }
            val buf = c.getInputBuffer(i)!!
            val n = minOf(buf.remaining(), data.remaining())
            val part = data.duplicate().apply { limit(position() + n) }
            buf.put(part)
            data.position(data.position() + n)
            c.queueInputBuffer(i, 0, n, us, 0)
            us += n / (2L * outCh) * 1_000_000L / rate
            drain(false)
        }
        nextAudioUs = us
    }

    /** Surround sound to stereo: front left / right plus a share of the centre. */
    private fun downmix(pcm: ByteBuffer, ch: Int): ByteBuffer {
        val frames = pcm.remaining() / (2 * ch)
        val out = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val at = i * ch * 2
            val centre = pcm.getShort(at + 4) * 0.7f
            out.putShort(((pcm.getShort(at) + centre) * 0.6f).toInt().coerceIn(-32768, 32767).toShort())
            out.putShort(((pcm.getShort(at + 2) + centre) * 0.6f).toInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
        return out
    }

    private fun drain(end: Boolean) {
        val c = aac ?: return
        val info = MediaCodec.BufferInfo()
        var waits = 0
        while (true) {
            val o = c.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { aacFormat = c.outputFormat; if (!started) begin() }
                o >= 0 -> {
                    val data = c.getOutputBuffer(o)!!
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val copy = ByteBuffer.allocateDirect(info.size)
                        data.position(info.offset); data.limit(info.offset + info.size)
                        copy.put(data); copy.flip()
                        write(Sample(false, copy, MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, 0) }))
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> if (!end || ++waits > 100) return
            }
        }
    }

    private fun finish(): String? {
        val u = uri
        var ok = false
        try {
            if (video != null) {
                runCatching {
                    aac?.let { c ->
                        val i = c.dequeueInputBuffer(100_000)
                        if (i >= 0) c.queueInputBuffer(i, 0, 0, nextAudioUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        drain(true)
                    }
                }
                if (!started) begin()
                muxer?.stop()
                ok = clock.maxOut > 500_000L
            }
        } finally {
            runCatching { aac?.stop() }; runCatching { aac?.release() }
            runCatching { muxer?.release() }; runCatching { fd?.close() }
            aac = null; muxer = null; fd = null; waiting.clear()
            if (u != null) {
                val resolver = app!!.contentResolver
                if (ok) resolver.update(u, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                else runCatching { resolver.delete(u, null, null) }
            }
        }
        return if (ok) name else null
    }
}

/** The normal video renderer; while a channel is recorded it also hands each compressed picture to [StreamRecorder]. */
@UnstableApi
class RecordingVideoRenderer(
    context: Context,
    adapter: androidx.media3.exoplayer.mediacodec.MediaCodecAdapter.Factory,
    selector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
    joiningMs: Long, fallback: Boolean, handler: Handler,
    listener: androidx.media3.exoplayer.video.VideoRendererEventListener,
) : androidx.media3.exoplayer.video.MediaCodecVideoRenderer(context, adapter, selector, joiningMs, fallback, handler, listener, 50) {
    private var format: Format? = null

    override fun onInputFormatChanged(formatHolder: androidx.media3.exoplayer.FormatHolder): androidx.media3.exoplayer.DecoderReuseEvaluation? {
        format = formatHolder.format
        StreamRecorder.onStream()
        return super.onInputFormatChanged(formatHolder)
    }

    override fun onQueueInputBuffer(buffer: androidx.media3.decoder.DecoderInputBuffer) {
        if (StreamRecorder.active) {
            val f = format
            val d = buffer.data
            if (f != null && d != null && !buffer.isEncrypted && buffer.timeUs != C.TIME_UNSET)
                runCatching { StreamRecorder.onVideo(f, d, buffer.timeUs, buffer.isKeyFrame) }
        }
        super.onQueueInputBuffer(buffer)
    }
}
