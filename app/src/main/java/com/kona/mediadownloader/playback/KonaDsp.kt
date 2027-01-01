package com.kona.mediadownloader.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Settings for the software sound chain (VLC-style "Audio Effects"): 10-band equalizer with preamp
 * and 2-pass, compressor, spatializer (room reverb) and stereo widener. Read on the audio thread.
 */
data class DspParams(
    val eqOn: Boolean = false,
    /** Final dB per band of [KonaDsp.BANDS_HZ] (preset / hand-set plus the bass and vocal knobs). */
    val eqDb: FloatArray = FloatArray(10),
    /** Extra level in dB before the equalizer (VLC preamp minus its 12 dB headroom). */
    val preampDb: Float = 0f,
    val twoPass: Boolean = false,
    val comp: CompressorSettings = CompressorSettings(),
    val space: SpatializerSettings = SpatializerSettings(),
    val widen: WidenerSettings = WidenerSettings(),
) {
    val active get() = eqOn || comp.enabled || space.enabled || widen.enabled
}

@kotlinx.serialization.Serializable
data class CompressorSettings(
    val enabled: Boolean = false,
    /** 0 = RMS, 1 = peak. */
    val rmsPeak: Float = 0.2f,
    val attackMs: Float = 25f,
    val releaseMs: Float = 100f,
    val thresholdDb: Float = -11f,
    val ratio: Float = 4f,
    val kneeDb: Float = 5f,
    val makeupDb: Float = 7f,
)

@kotlinx.serialization.Serializable
data class SpatializerSettings(
    val enabled: Boolean = false,
    /** All 0..10 like VLC's dialog. */
    val size: Float = 8.5f,
    val width: Float = 10f,
    val wet: Float = 4f,
    val dry: Float = 5f,
    val damp: Float = 5f,
)

@kotlinx.serialization.Serializable
data class WidenerSettings(
    val enabled: Boolean = false,
    val delayMs: Float = 20f,
    /** 0..0.9 */
    val feedback: Float = 0.3f,
    /** 0..0.8 */
    val crossfeed: Float = 0.3f,
    /** 0..1 */
    val dryMix: Float = 0.8f,
)

/** Shared state between the effects screen and the audio thread. */
object KonaDsp {
    /** VLC's equalizer bands (Hz). */
    val BANDS_HZ = intArrayOf(60, 170, 310, 600, 1000, 3000, 6000, 12000, 14000, 16000)
    const val MIN_DB = -20f
    const val MAX_DB = 20f

    @Volatile var params = DspParams()
        private set
    @Volatile var version = 0
        private set

    fun set(p: DspParams) { params = p; version++ }
}

/** Biquad peaking filter (RBJ cookbook), direct form I, one per band and channel. */
internal class Biquad {
    var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
    private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f

    fun peaking(rate: Int, hz: Double, db: Float, q: Double) {
        val a = 10.0.pow(db / 40.0)
        val w = 2 * PI * hz.coerceAtMost(rate * 0.45) / rate
        val alpha = sin(w) / (2 * q)
        val a0 = 1 + alpha / a
        b0 = ((1 + alpha * a) / a0).toFloat(); b1 = (-2 * cos(w) / a0).toFloat(); b2 = ((1 - alpha * a) / a0).toFloat()
        a1 = (-2 * cos(w) / a0).toFloat(); a2 = ((1 - alpha / a) / a0).toFloat()
    }

    fun reset() { x1 = 0f; x2 = 0f; y1 = 0f; y2 = 0f }

    fun run(x: Float): Float {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = if (abs(y) < 1e-20f) 0f else y
        return y1
    }
}

/** Freeverb-style room (8 combs + 4 all-pass per side), the model behind VLC's spatializer. */
internal class Room(rate: Int) {
    private val scale = rate / 44100.0
    private val combL = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Comb((it * scale).toInt()) }
    private val combR = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { Comb(((it + 23) * scale).toInt()) }
    private val apL = intArrayOf(556, 441, 341, 225).map { AllPass((it * scale).toInt()) }
    private val apR = intArrayOf(556, 441, 341, 225).map { AllPass(((it + 23) * scale).toInt()) }
    private var wet1 = 0f; private var wet2 = 0f; private var dry = 0f

    fun set(s: SpatializerSettings) {
        val room = (s.size / 10f).coerceIn(0f, 1.1f) * 0.28f + 0.7f
        val damp = (s.damp / 10f).coerceIn(0f, 1f) * 0.4f
        (combL + combR).forEach { it.feedback = room.coerceAtMost(0.98f); it.damp = damp }
        val wet = (s.wet / 10f).coerceIn(0f, 1f) * 3f
        val width = (s.width / 10f).coerceIn(0f, 1f)
        wet1 = wet * (width / 2f + 0.5f); wet2 = wet * ((1f - width) / 2f)
        dry = (s.dry / 10f).coerceIn(0f, 1f) * 2f
    }

    fun process(l: Float, r: Float, out: FloatArray) {
        val input = (l + r) * 0.015f
        var ol = 0f; var or = 0f
        for (c in combL) ol += c.run(input)
        for (c in combR) or += c.run(input)
        for (a in apL) ol = a.run(ol)
        for (a in apR) or = a.run(or)
        out[0] = ol * wet1 + or * wet2 + l * dry * 0.5f
        out[1] = or * wet1 + ol * wet2 + r * dry * 0.5f
    }

    private class Comb(size: Int) {
        private val buf = FloatArray(max(1, size)); private var i = 0; private var store = 0f
        var feedback = 0.84f; var damp = 0.2f
        fun run(x: Float): Float {
            val y = buf[i]
            store = y * (1 - damp) + store * damp
            buf[i] = x + store * feedback
            if (++i >= buf.size) i = 0
            return y
        }
    }

    private class AllPass(size: Int) {
        private val buf = FloatArray(max(1, size)); private var i = 0
        fun run(x: Float): Float {
            val b = buf[i]
            buf[i] = x + b * 0.5f
            if (++i >= buf.size) i = 0
            return b - x
        }
    }
}

/**
 * The software sound chain inside the player's audio output. 16-bit PCM in and out (the format the
 * player uses), any channel count; the stereo effects need two channels.
 */
@UnstableApi
class KonaDspProcessor : BaseAudioProcessor() {
    private var rate = 44100
    private var channels = 2
    private var seen = -1
    private var p = DspParams()
    private var eq = Array(2) { Array(10) { Biquad() } }
    private var eq2 = Array(2) { Array(10) { Biquad() } }
    private var room: Room? = null
    private var envDb = -90f
    private var compGain = 1f
    private var delay = FloatArray(1); private var dW = 0
    private val tmp = FloatArray(2)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        rate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        seen = -1
        return inputAudioFormat
    }

    private fun refresh() {
        if (seen == KonaDsp.version) return
        seen = KonaDsp.version
        val n = KonaDsp.params
        val rebuildRoom = room == null
        p = n
        for (c in 0..1) for (b in 0 until 10) {
            eq[c][b].peaking(rate, KonaDsp.BANDS_HZ[b].toDouble(), n.eqDb.getOrElse(b) { 0f }, 1.4)
            eq2[c][b].peaking(rate, KonaDsp.BANDS_HZ[b].toDouble(), n.eqDb.getOrElse(b) { 0f }, 1.4)
        }
        if (rebuildRoom) room = Room(rate)
        room?.set(n.space)
        val need = ((n.widen.delayMs.coerceIn(1f, 100f) / 1000f) * rate).toInt() * 2 + 2
        if (delay.size != need) { delay = FloatArray(need); dW = 0 }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        refresh()
        val out = replaceOutputBuffer(bytes)
        val src = inputBuffer.order(ByteOrder.nativeOrder())
        // Radio quick record takes the sound as it arrives, before the effects.
        if (Recorder.active) {
            val copy = ByteArray(bytes)
            src.duplicate().get(copy)
            Recorder.feed(copy, rate, channels)
        }
        if (!p.active || channels < 1) {
            out.put(src); out.flip(); return
        }
        val pre = 10f.pow(p.preampDb / 20f)
        val frames = bytes / (2 * channels)
        val stereo = channels >= 2
        val atk = exp(-1f / (max(0.1f, p.comp.attackMs) * 0.001f * rate))
        val rel = exp(-1f / (max(1f, p.comp.releaseMs) * 0.001f * rate))
        val dlen = delay.size / 2
        val dSamples = ((p.widen.delayMs.coerceIn(1f, 100f) / 1000f) * rate).toInt().coerceIn(1, dlen - 1)
        for (f in 0 until frames) {
            var l = src.short.toFloat() / 32768f
            var r = if (stereo) src.short.toFloat() / 32768f else l
            val rest = if (channels > 2) FloatArray(channels - 2) { src.short.toFloat() / 32768f } else null

            if (p.eqOn) {
                l *= pre; r *= pre
                for (b in 0 until 10) if (p.eqDb[b] != 0f) { l = eq[0][b].run(l); r = eq[1][b].run(r) }
                if (p.twoPass) for (b in 0 until 10) if (p.eqDb[b] != 0f) { l = eq2[0][b].run(l); r = eq2[1][b].run(r) }
            }
            if (p.comp.enabled) {
                // Level detector between RMS (0) and peak (1), in dB.
                val peak = max(abs(l), abs(r))
                val rms = sqrt((l * l + r * r) / 2f)
                val lvl = rms + (peak - rms) * p.comp.rmsPeak.coerceIn(0f, 1f)
                val db = 20f * log10(lvl + 1e-9f)
                envDb = if (db > envDb) atk * envDb + (1 - atk) * db else rel * envDb + (1 - rel) * db
                val over = envDb - p.comp.thresholdDb
                val k = p.comp.kneeDb.coerceAtLeast(0.01f)
                val ratio = p.comp.ratio.coerceAtLeast(1f)
                val reduce = when {
                    over <= -k / 2 -> 0f
                    over >= k / 2 -> over * (1 - 1 / ratio)
                    else -> (1 - 1 / ratio) * (over + k / 2) * (over + k / 2) / (2 * k)
                }
                compGain = 10f.pow((p.comp.makeupDb - reduce) / 20f)
                l *= compGain; r *= compGain
            }
            if (stereo && p.widen.enabled) {
                var rd = dW - dSamples; if (rd < 0) rd += dlen
                val dl = delay[rd * 2]; val dr = delay[rd * 2 + 1]
                delay[dW * 2] = l + dl * p.widen.feedback
                delay[dW * 2 + 1] = r + dr * p.widen.feedback
                if (++dW >= dlen) dW = 0
                val cf = p.widen.crossfeed; val dm = p.widen.dryMix
                val nl = l * dm + (l - dr * cf) * (1 - dm)
                val nr = r * dm + (r - dl * cf) * (1 - dm)
                l = nl; r = nr
            }
            if (stereo && p.space.enabled) {
                room?.process(l, r, tmp); l = tmp[0]; r = tmp[1]
            }
            out.putShort(toPcm(l))
            if (stereo) out.putShort(toPcm(r))
            rest?.forEach { out.putShort(toPcm(if (p.eqOn) it * pre else it)) }
        }
        out.flip()
    }

    /** Soft limiter: transparent below -1 dBFS, rounds peaks off instead of hard clipping. */
    private fun toPcm(x: Float): Short {
        val a = abs(x)
        val y = if (a <= 0.89f) x else {
            val over = a - 0.89f
            val limited = 0.89f + 0.11f * (over / (over + 0.11f))
            if (x < 0) -limited else limited
        }
        return (y * 32767f).toInt().coerceIn(-32768, 32767).toShort()
    }

    override fun onFlush() {
        eq.forEach { ch -> ch.forEach { it.reset() } }
        eq2.forEach { ch -> ch.forEach { it.reset() } }
        envDb = -90f; java.util.Arrays.fill(delay, 0f); dW = 0
        room = null; seen = -1
    }

    override fun onReset() { onFlush() }
}

/** Audio / video sync: a positive delay plays the sound later than the picture (like VLC). */
object AvSync {
    @Volatile var audioDelayUs = 0L
}
