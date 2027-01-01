package com.kona.mediadownloader.playback

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records what the player is playing (radio quick record): the decoded sound is encoded to AAC (.m4a)
 * and saved in Music/KONA MD/Recordings. Works for every stream format; a pause is simply not recorded.
 */
object Recorder {
    /** Milliseconds recorded so far, or null when not recording. */
    private val _recorded = MutableStateFlow<Long?>(null)
    val recordedMs: StateFlow<Long?> = _recorded.asStateFlow()

    @Volatile var active = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var worker: Handler? = null

    // Worker-thread state.
    private var app: Context? = null
    private var title = ""
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var file: File? = null
    private var track = -1
    private var rate = 0
    private var channels = 0
    private var frames = 0L

    internal fun publish(ms: Long?) { _recorded.value = ms }

    /** Tells the user where the recording is, or why there is none. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun announce(ctx: Context, saved: String?) {
        val why = StreamRecorder.problem
        if (saved == null && why != null) {
            android.widget.Toast.makeText(ctx, ctx.getString(com.kona.mediadownloader.R.string.rec_failed, why), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val text = when {
            saved == null -> com.kona.mediadownloader.R.string.rec_nothing
            saved.endsWith(".mp4") -> com.kona.mediadownloader.R.string.rec_saved_video
            else -> com.kona.mediadownloader.R.string.rec_saved
        }
        android.widget.Toast.makeText(ctx, ctx.getString(text), android.widget.Toast.LENGTH_LONG).show()
    }

    /** Records what plays: a channel with its picture, a radio station with its sound. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun start(ctx: Context, name: String) {
        if (active || StreamRecorder.active) return
        val picture = PlaybackHub.videoFormat()
        if (picture != null && StreamRecorder.supports(picture)) {
            val again = PlaybackHub.lockVideoQuality()
            StreamRecorder.start(ctx, name, settle = again)
            return
        }
        if (picture != null) android.widget.Toast.makeText(ctx, com.kona.mediadownloader.R.string.rec_sound_only, android.widget.Toast.LENGTH_LONG).show()
        val t = HandlerThread("kona-record").also { it.start() }
        thread = t
        val w = Handler(t.looper)
        worker = w
        w.post { app = ctx.applicationContext; title = name }
        _recorded.value = 0L
        active = true
    }

    /** Called on the audio thread with 16-bit PCM. */
    fun feed(pcm: ByteArray, sampleRate: Int, channelCount: Int) {
        if (!active) return
        worker?.post { runCatching { encode(pcm, sampleRate, channelCount) }.onFailure { main.post { stop() } } }
    }

    /** Stops and saves; [done] gets the saved file name, or null when nothing was recorded. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun stop(done: (String?) -> Unit = {}) {
        if (StreamRecorder.active) { PlaybackHub.unlockVideoQuality(); StreamRecorder.stop(done); return }
        if (!active) return
        active = false
        _recorded.value = null
        val w = worker ?: return
        val t = thread
        w.post {
            val saved = runCatching { finish() }.getOrNull()
            main.post { done(saved) }
            t?.quitSafely()
        }
        worker = null; thread = null
    }

    private fun encode(pcm: ByteArray, sampleRate: Int, channelCount: Int) {
        if (channelCount !in 1..2) return
        if (codec == null) {
            rate = sampleRate; channels = channelCount; frames = 0; track = -1
            file = File(app!!.cacheDir, "record_${System.currentTimeMillis()}.m4a")
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, if (channels == 2) 192_000 else 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start()
            }
            muxer = MediaMuxer(file!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
        // The format cannot change inside one file; a different one is ignored.
        if (sampleRate != rate || channelCount != channels) return
        val c = codec!!
        var off = 0
        while (off < pcm.size) {
            val i = c.dequeueInputBuffer(10_000)
            if (i < 0) { drain(false); continue }
            val buf = c.getInputBuffer(i)!!
            val n = minOf(buf.remaining(), pcm.size - off)
            buf.put(pcm, off, n)
            c.queueInputBuffer(i, 0, n, frames * 1_000_000 / rate, 0)
            frames += n / (2 * channels)
            off += n
            drain(false)
        }
        if (active) _recorded.value = frames * 1000 / rate
    }

    private fun drain(end: Boolean) {
        val c = codec ?: return
        val m = muxer ?: return
        val info = MediaCodec.BufferInfo()
        var waits = 0
        while (true) {
            val o = c.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = m.addTrack(c.outputFormat); m.start() }
                o >= 0 -> {
                    val data = c.getOutputBuffer(o)!!
                    if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.writeSampleData(track, data, info)
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> if (!end || ++waits > 100) return
            }
        }
    }

    private fun finish(): String? {
        val c = codec ?: return null
        val f = file
        try {
            val i = c.dequeueInputBuffer(100_000)
            if (i >= 0) c.queueInputBuffer(i, 0, 0, frames * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
        } finally {
            runCatching { c.stop() }; runCatching { c.release() }
            runCatching { muxer?.stop() }; runCatching { muxer?.release() }
            codec = null; muxer = null
        }
        if (f == null || frames < rate / 2) { f?.delete(); return null }
        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(60).ifEmpty { "Radio" }
        val name = "$safe ${SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date())}.m4a"
        val resolver = app!!.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/KONA MD/Recordings")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        f.delete()
        return name
    }
}
