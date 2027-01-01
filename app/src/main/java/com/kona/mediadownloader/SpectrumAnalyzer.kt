package com.kona.mediadownloader

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Live audio spectrum for the player's visualizer, taken from the decoded audio inside the player
 * itself (no RECORD_AUDIO / Visualizer API needed).
 *
 * The audio sink sees each decoded PCM buffer with its media timestamp and reports how far playback
 * has actually reached. Spectra are computed when audio enters the sink (ahead of the speaker) and
 * stored with their timestamp, so the UI shows the frame that matches what is heard right now.
 */
object SpectrumAnalyzer {
    const val BANDS = 30
    /** Samples of the waveform kept with each frame. */
    const val WAVE = 512
    private const val FFT_SIZE = 1024
    private const val HOP = 512
    private const val HISTORY = 128
    private const val METER = 192
    private const val MIN_HZ = 40.0
    private const val MAX_HZ = 16_000.0
    private const val RANGE_DB = 30f
    private const val AGC_DECAY_DB = 0.03f // per analysis frame (~12 ms): about 2.5 dB a second
    private const val MIN_CEILING_DB = -40f

    /** Set by the visualizer while it is on screen; nothing is computed otherwise. */
    @Volatile var active = false

    /** Set while the rain of a style is lowered during speech: then the loudness of the sound is measured, also with the screen off. */
    @Volatile var metering = false
    private val meterPts = LongArray(METER) { Long.MIN_VALUE }
    private val meterDb = FloatArray(METER)
    private var meterHead = 0

    private val lock = Any()
    private val ptsRing = LongArray(HISTORY) { Long.MIN_VALUE }
    private val bandRing = FloatArray(HISTORY * BANDS)
    /** The same frames without automatic gain: [BANDS] levels in dB, then the loudness in dB. */
    private val dbRing = FloatArray(HISTORY * (BANDS + 1))
    /** The last [WAVE] samples of each frame, 0..255 with silence at 128. */
    private val waveRing = ByteArray(HISTORY * WAVE)
    private var ringHead = 0

    @Volatile private var playedUs = Long.MIN_VALUE
    @Volatile private var playedAtNanos = 0L

    // Playback-thread state.
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private val window = FloatArray(FFT_SIZE) { (0.5 - 0.5 * cos(2 * Math.PI * it / (FFT_SIZE - 1))).toFloat() }
    private val mono = FloatArray(FFT_SIZE)
    private var monoFill = 0
    private var monoWrite = 0
    private var sinceHop = 0
    private val re = FloatArray(FFT_SIZE)
    private val im = FloatArray(FFT_SIZE)
    private val bandEdges = IntArray(BANDS + 1)
    private val bandTilt = FloatArray(BANDS)
    private val dbs = FloatArray(BANDS)
    private var loudest = MIN_CEILING_DB

    internal fun configure(format: Format) {
        sampleRate = format.sampleRate
        channels = format.channelCount
        encoding = if (MimeTypes.AUDIO_RAW == format.sampleMimeType) format.pcmEncoding else C.ENCODING_INVALID
        if (sampleRate > 0) {
            val binHz = sampleRate.toDouble() / FFT_SIZE
            val top = min(MAX_HZ, sampleRate / 2.0 - binHz)
            var prev = 1
            for (b in 0..BANDS) {
                val hz = MIN_HZ * (top / MIN_HZ).pow(b.toDouble() / BANDS)
                // Every band covers at least one bin of its own.
                val bin = max(prev + if (b == 0) 0 else 1, (hz / binHz).toInt()).coerceAtMost(FFT_SIZE / 2 - 1)
                bandEdges[b] = bin; prev = bin
            }
            // Music has far less energy up high: lift the treble so all bars move.
            for (b in 0 until BANDS) bandTilt[b] = 3f * (log10(max(1.0, (bandEdges[b] * binHz) / MIN_HZ)) / log10(2.0)).toFloat()
        }
        loudest = MIN_CEILING_DB
        clear()
    }

    internal fun clear() {
        monoFill = 0; monoWrite = 0; sinceHop = 0
        playedUs = Long.MIN_VALUE
        synchronized(lock) { ptsRing.fill(Long.MIN_VALUE); meterPts.fill(Long.MIN_VALUE) }
    }

    internal fun onPosition(positionUs: Long) {
        if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET) return
        playedUs = positionUs
        playedAtNanos = System.nanoTime()
    }

    /** Called once for each new PCM buffer, before the sink consumes it. */
    internal fun onBuffer(buffer: ByteBuffer, presentationTimeUs: Long) {
        if (metering && sampleRate > 0 && channels > 0) meter(buffer, presentationTimeUs)
        if (!active || sampleRate <= 0 || channels <= 0) return
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = bytesPerSample * channels
        val frames = data.remaining() / frameBytes
        var pos = data.position()
        for (f in 0 until frames) {
            var sum = 0f
            for (ch in 0 until channels) {
                sum += if (bytesPerSample == 2) data.getShort(pos) / 32768f else data.getFloat(pos)
                pos += bytesPerSample
            }
            // Circular buffer of the last FFT_SIZE mono samples; monoWrite is the oldest one.
            mono[monoWrite] = sum / channels
            monoWrite = (monoWrite + 1) % FFT_SIZE
            if (monoFill < FFT_SIZE) monoFill++
            if (monoFill == FFT_SIZE && ++sinceHop >= HOP) {
                sinceHop = 0
                // Timestamp of the middle of the analysed window.
                val centreUs = presentationTimeUs + (f - FFT_SIZE / 2) * 1_000_000L / sampleRate
                analyse(centreUs)
            }
        }
    }

    /** Loudness of one buffer in dB, from every fourth sample. */
    private fun meter(buffer: ByteBuffer, ptsUs: Long) {
        val size = when (encoding) { C.ENCODING_PCM_16BIT -> 2; C.ENCODING_PCM_FLOAT -> 4; else -> return }
        val data = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0f; var n = 0; var pos = data.position(); val end = data.limit() - size
        while (pos <= end) {
            val v = if (size == 2) data.getShort(pos) / 32768f else data.getFloat(pos)
            sum += v * v; n++; pos += size * 4
        }
        if (n == 0) return
        synchronized(lock) { meterPts[meterHead] = ptsUs; meterDb[meterHead] = 10f * log10(sum / n + 1e-12f); meterHead = (meterHead + 1) % METER }
    }

    /** The loudest moment of the last quarter second as heard now, in dB; null without a measurement. */
    fun heardDb(): Float? {
        val played = playedUs
        if (played == Long.MIN_VALUE) return null
        val now = played + ((System.nanoTime() - playedAtNanos) / 1000).coerceIn(0, 100_000)
        var best: Float? = null
        synchronized(lock) {
            for (i in 0 until METER) if (meterPts[i] != Long.MIN_VALUE && meterPts[i] in now - 250_000..now) best = max(best ?: -120f, meterDb[i])
        }
        return best
    }

    private fun analyse(ptsUs: Long) {
        var energy = 0f
        for (i in 0 until FFT_SIZE) { val v = mono[(monoWrite + i) % FFT_SIZE]; energy += v * v; re[i] = v * window[i]; im[i] = 0f }
        fft(re, im)
        val head: Int
        synchronized(lock) { head = ringHead; ringHead = (ringHead + 1) % HISTORY }
        val out = FloatArray(BANDS)
        val norm = FFT_SIZE / 4f
        for (b in 0 until BANDS) {
            var peak = 0f
            for (k in bandEdges[b] until max(bandEdges[b] + 1, bandEdges[b + 1])) {
                val m = re[k] * re[k] + im[k] * im[k]
                if (m > peak) peak = m
            }
            dbs[b] = 20f * log10(max(1e-9f, sqrt(peak) / norm)) + bandTilt[b]
        }
        // Automatic gain: the loudest recent band fills the bar, RANGE_DB below it is empty, so
        // quiet and loud tracks both move from beat to beat instead of sitting near the top.
        var frameMax = -120f
        for (d in dbs) if (d > frameMax) frameMax = d
        loudest = max(frameMax, max(loudest - AGC_DECAY_DB, MIN_CEILING_DB))
        for (b in 0 until BANDS) {
            val v = ((dbs[b] - (loudest - RANGE_DB)) / RANGE_DB).coerceIn(0f, 1f)
            out[b] = v * v * (3f - 2f * v) // smoothstep: more contrast between beats
        }
        synchronized(lock) {
            System.arraycopy(out, 0, bandRing, head * BANDS, BANDS)
            System.arraycopy(dbs, 0, dbRing, head * (BANDS + 1), BANDS)
            dbRing[head * (BANDS + 1) + BANDS] = 10f * log10(energy / FFT_SIZE + 1e-12f)
            for (i in 0 until WAVE) {
                val v = mono[(monoWrite + FFT_SIZE - WAVE + i) % FFT_SIZE]
                waveRing[head * WAVE + i] = (128f + 127f * v).coerceIn(0f, 255f).toInt().toByte()
            }
            ptsRing[head] = ptsUs
        }
    }

    /**
     * Copies the spectrum of what is being heard now into [dest] (size [BANDS]).
     * Returns false when there is no live data (not playing, unsupported format, nothing yet).
     * [aheadUs] looks that far ahead of the speaker, to make up for the delay of the screen.
     */
    fun read(dest: FloatArray, aheadUs: Long = 0L): Boolean = find(aheadUs) { System.arraycopy(bandRing, it * BANDS, dest, 0, BANDS) }

    /** Like [read], but plain levels in dB without automatic gain, and the loudness in dB as the last value (size [BANDS] + 1). */
    fun readDb(dest: FloatArray, aheadUs: Long = 0L): Boolean = find(aheadUs) { System.arraycopy(dbRing, it * (BANDS + 1), dest, 0, BANDS + 1) }

    /** Like [read], but the waveform (size [WAVE]), 0..255 with silence at 128. */
    fun readWave(dest: ByteArray, aheadUs: Long = 0L): Boolean = find(aheadUs) { System.arraycopy(waveRing, it * WAVE, dest, 0, WAVE) }

    /** Hands the frame being heard now to [copy]. */
    private inline fun find(aheadUs: Long, copy: (Int) -> Unit): Boolean {
        val played = playedUs
        if (played == Long.MIN_VALUE) return false
        val sinceUs = ((System.nanoTime() - playedAtNanos) / 1000).coerceIn(0, 100_000)
        val now = played + sinceUs + aheadUs
        synchronized(lock) {
            var best = -1
            var bestPts = Long.MIN_VALUE
            for (i in 0 until HISTORY) {
                val p = ptsRing[i]
                if (p != Long.MIN_VALUE && p <= now && p > bestPts) { best = i; bestPts = p }
            }
            if (best < 0 || now - bestPts > 250_000) return false
            copy(best)
        }
        return true
    }

    /** In-place radix-2 FFT. */
    private fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = x[i]; x[i] = x[j]; x[j] = t
                t = y[i]; y[i] = y[j]; y[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * Math.PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val tr = x[b] * cr - y[b] * ci
                    val ti = x[b] * ci + y[b] * cr
                    x[b] = x[a] - tr; y[b] = y[a] - ti
                    x[a] += tr; y[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/** Audio sink that feeds [SpectrumAnalyzer] and otherwise plays exactly like the default sink. */
@UnstableApi
private class SpectrumAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var lastPts = Long.MIN_VALUE
    private var pcm: Format? = null

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        pcm = inputFormat.takeIf { it.sampleMimeType == MimeTypes.AUDIO_RAW && it.pcmEncoding == C.ENCODING_PCM_16BIT }
        SpectrumAnalyzer.configure(inputFormat)
        lastPts = Long.MIN_VALUE
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // A buffer the sink could not take whole comes back with the same timestamp: analyse it once.
        if (presentationTimeUs != lastPts) {
            lastPts = presentationTimeUs
            runCatching { SpectrumAnalyzer.onBuffer(buffer, presentationTimeUs) }
            if (com.kona.mediadownloader.playback.StreamRecorder.active) pcm?.let {
                runCatching { com.kona.mediadownloader.playback.StreamRecorder.onAudio(buffer, presentationTimeUs, it.sampleRate, it.channelCount) }
            }
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val pos = super.getCurrentPositionUs(sourceEnded)
        SpectrumAnalyzer.onPosition(pos)
        // Audio / video sync: the picture follows this clock, so shifting it moves the picture against the sound.
        val d = com.kona.mediadownloader.playback.AvSync.audioDelayUs
        return if (pos == AudioSink.CURRENT_POSITION_NOT_SET || d == 0L) pos else (pos - d).coerceAtLeast(0L)
    }

    override fun flush() { lastPts = Long.MIN_VALUE; SpectrumAnalyzer.clear(); super.flush() }

    override fun reset() { lastPts = Long.MIN_VALUE; SpectrumAnalyzer.clear(); super.reset() }
}

@UnstableApi
class SpectrumRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    /** The default video renderer, replaced by the same one that can also record. */
    override fun buildVideoRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
        enableDecoderFallback: Boolean, eventHandler: android.os.Handler, eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long, out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
    ) {
        out.add(com.kona.mediadownloader.playback.RecordingVideoRenderer(context, codecAdapterFactory, mediaCodecSelector,
            allowedVideoJoiningTimeMs, enableDecoderFallback, eventHandler, eventListener))
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? =
        SpectrumAudioSink(
            androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                // Equalizer, compressor, spatializer and stereo widener (VLC-style effects), in software.
                .setAudioProcessors(arrayOf(com.kona.mediadownloader.playback.KonaDspProcessor()))
                .build()
        )
}
