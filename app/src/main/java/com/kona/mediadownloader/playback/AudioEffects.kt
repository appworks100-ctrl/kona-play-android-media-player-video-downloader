package com.kona.mediadownloader.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.math.roundToInt

/** User settings for the sound effects. Gains are in dB, strengths 0..100 (%). */
@Serializable
data class EffectsState(
    val enabled: Boolean = false,
    /** Preset id from [EqPresets], or "custom" once a band was moved by hand. */
    val preset: String = "flat",
    /** One gain (dB) per band of the device equalizer; empty = take it from the preset. */
    val gains: List<Float> = emptyList(),
    val bass: Int = 0,
    val virtualizer: Int = 0,
    /** Extra loudness in dB (0..12). */
    val boostDb: Float = 0f,
    /** Instruments (-100) <-> vocal (+100) balance, applied on top of the equalizer. */
    val vocal: Int = 0,
    /** VLC-style preamp in dB (-20..20); 12 is unity (VLC keeps 12 dB of headroom). */
    val preamp: Float = 12f,
    /** Runs the equalizer twice for a stronger effect (VLC "2 Pass"). */
    val twoPass: Boolean = false,
    val comp: CompressorSettings = CompressorSettings(),
    val space: SpatializerSettings = SpatializerSettings(),
    val widen: WidenerSettings = WidenerSettings(),
)

/** Turns the instruments / vocal knob into extra dB per band: vocals live around 300 Hz - 4 kHz. */
object VocalBalance {
    /** Extra gain (dB) for a band centred at [hz] when the knob is at [amount] (-100..100). */
    fun offsetDb(hz: Int, amount: Int): Float {
        if (amount == 0) return 0f
        val f = hz.toDouble().coerceAtLeast(20.0)
        // Bell on a log scale centred at ~1.6 kHz: +1 inside the voice range, about -0.6 far outside.
        val d = (ln(f) - ln(1600.0)) / ln(2.0)
        val bell = kotlin.math.exp(-(d * d) / (2 * 1.6 * 1.6))
        val shape = bell * 1.6 - 0.6
        return (shape * MAX_DB * amount / 100.0).toFloat()
    }

    /** dB at the centre of the voice range with the knob fully turned (was 5; raised so the change is clearly heard). */
    const val MAX_DB = 8.0
}

/**
 * The bass knob also lifts the low bands of the equalizer (a low shelf), because the platform BassBoost
 * is weak or missing on many phones and does nothing on some speakers.
 */
object BassShelf {
    const val MAX_DB = 9.0

    /** Extra gain (dB) for a band centred at [hz] when the bass knob is at [percent] (0..100). */
    fun offsetDb(hz: Int, percent: Int): Float {
        if (percent <= 0) return 0f
        val f = hz.toDouble().coerceAtLeast(20.0)
        // Full lift up to 90 Hz, fading out (log scale) by 500 Hz.
        val t = ((ln(500.0) - ln(f)) / (ln(500.0) - ln(90.0))).coerceIn(0.0, 1.0)
        val shape = t * t * (3 - 2 * t)
        return (shape * MAX_DB * percent / 100.0).toFloat()
    }
}

/** Equalizer bands that the device offers (centre frequency in Hz) and the gain range in dB. */
data class EqBands(val centersHz: List<Int>, val minDb: Float, val maxDb: Float) {
    companion object {
        /** Typical 5-band layout, used until a player audio session exists. */
        val FALLBACK = EqBands(listOf(60, 230, 910, 3600, 14000), -15f, 15f)
        /** The software equalizer: VLC's 10 bands, -20..+20 dB. */
        val VLC = EqBands(KonaDsp.BANDS_HZ.toList(), KonaDsp.MIN_DB, KonaDsp.MAX_DB)
    }
}

/**
 * Presets are curves (dB at fixed frequencies), so they fit any number of device bands.
 * The ids are stable; labels come from string resources (eq_preset_<id>).
 */
object EqPresets {
    /** Presets were too gentle to hear on phone speakers; their curves are applied 1.6x. */
    const val STRENGTH = 1.6

    private val freqs = doubleArrayOf(32.0, 64.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    val curves: LinkedHashMap<String, FloatArray> = linkedMapOf(
        "flat" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "bass" to floatArrayOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        "treble" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f),
        "vocal" to floatArrayOf(-2f, -2f, -1f, 1f, 3f, 4f, 4f, 3f, 1f, 0f),
        "pop" to floatArrayOf(-1f, 1f, 3f, 4f, 3f, 1f, 0f, 1f, 2f, 2f),
        "rock" to floatArrayOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 5f),
        "jazz" to floatArrayOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f),
        "classical" to floatArrayOf(4f, 3f, 2f, 1f, 0f, 0f, 0f, 2f, 3f, 4f),
        "electronic" to floatArrayOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f),
        "hiphop" to floatArrayOf(5f, 4f, 2f, 3f, -1f, -1f, 1f, 0f, 2f, 3f),
        "acoustic" to floatArrayOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f),
        "spoken" to floatArrayOf(-4f, -3f, -1f, 1f, 3f, 4f, 4f, 2f, 0f, -2f),
        "car" to floatArrayOf(4f, 3f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 3f),
        "night" to floatArrayOf(-3f, -2f, -1f, 0f, 1f, 2f, 2f, 1f, -1f, -3f),
    )

    /** VLC's presets: preamp then 10 gains at [KonaDsp.BANDS_HZ] (values from VLC's equalizer). */
    val vlc: LinkedHashMap<String, FloatArray> = linkedMapOf(
        "vlc_club" to floatArrayOf(6f, 0f, 0f, 8f, 5.6f, 5.6f, 5.6f, 3.2f, 0f, 0f, 0f),
        "vlc_dance" to floatArrayOf(5f, 9.6f, 7.2f, 2.4f, 0f, 0f, -5.6f, -7.2f, -7.2f, 0f, 0f),
        "vlc_fullbass" to floatArrayOf(5f, -8f, 9.6f, 9.6f, 5.6f, 1.6f, -4f, -8f, -10.4f, -11.2f, -11.2f),
        "vlc_fullbasstreble" to floatArrayOf(4f, 7.2f, 5.6f, 0f, -7.2f, -4.8f, 1.6f, 8f, 11.2f, 12f, 12f),
        "vlc_fulltreble" to floatArrayOf(3f, -9.6f, -9.6f, -9.6f, -4f, 2.4f, 11.2f, 16f, 16f, 16f, 16.8f),
        "vlc_headphones" to floatArrayOf(4f, 4.8f, 11.2f, 5.6f, -3.2f, -2.4f, 1.6f, 4.8f, 9.6f, 12.8f, 14.4f),
        "vlc_largehall" to floatArrayOf(5f, 10.4f, 10.4f, 5.6f, 5.6f, 0f, -4.8f, -4.8f, -4.8f, 0f, 0f),
        "vlc_live" to floatArrayOf(7f, -4.8f, 0f, 4f, 5.6f, 5.6f, 5.6f, 4f, 2.4f, 2.4f, 2.4f),
        "vlc_party" to floatArrayOf(6f, 7.2f, 7.2f, 0f, 0f, 0f, 0f, 0f, 0f, 7.2f, 7.2f),
        "vlc_reggae" to floatArrayOf(8f, 0f, 0f, 0f, -5.6f, 0f, 6.4f, 6.4f, 0f, 0f, 0f),
        "vlc_ska" to floatArrayOf(6f, -2.4f, -4.8f, -4f, 0f, 4f, 5.6f, 8.8f, 9.6f, 11.2f, 9.6f),
        "vlc_soft" to floatArrayOf(5f, 4.8f, 1.6f, 0f, -2.4f, 0f, 4f, 8f, 9.6f, 11.2f, 12f),
        "vlc_softrock" to floatArrayOf(7f, 4f, 4f, 2.4f, 0f, -4f, -5.6f, -3.2f, 0f, 2.4f, 8.8f),
        "vlc_techno" to floatArrayOf(5f, 8f, 5.6f, 0f, -5.6f, -4.8f, 0f, 8f, 9.6f, 9.6f, 8.8f),
    )

    /** Every preset id in menu order: the KONA curves, then VLC's. */
    val allIds: List<String> get() = curves.keys.toList() + vlc.keys

    /** Preamp (VLC scale, 12 = unity) that goes with a preset. */
    fun preampFor(preset: String): Float = vlc[preset]?.get(0) ?: 12f

    /** Gains (dB) of [preset] for the given band centres, read off the curve on a log-frequency scale. */
    fun gainsFor(preset: String, bands: EqBands): List<Float> {
        vlc[preset]?.let { v ->
            val f = KonaDsp.BANDS_HZ
            return bands.centersHz.map { hz ->
                val x = ln(hz.toDouble().coerceIn(f.first().toDouble(), f.last().toDouble()))
                var i = 0
                while (i < f.size - 2 && x > ln(f[i + 1].toDouble())) i++
                val x0 = ln(f[i].toDouble()); val x1 = ln(f[i + 1].toDouble())
                val t = ((x - x0) / (x1 - x0)).coerceIn(0.0, 1.0)
                (v[i + 1] + (v[i + 2] - v[i + 1]) * t).toFloat().coerceIn(bands.minDb, bands.maxDb)
            }
        }
        val curve = curves[preset] ?: curves.getValue("flat")
        return bands.centersHz.map { hz ->
            val x = ln(hz.toDouble().coerceIn(freqs.first(), freqs.last()))
            var i = 0
            while (i < freqs.size - 2 && x > ln(freqs[i + 1])) i++
            val x0 = ln(freqs[i]); val x1 = ln(freqs[i + 1])
            val t = ((x - x0) / (x1 - x0)).coerceIn(0.0, 1.0)
            ((curve[i] + (curve[i + 1] - curve[i]) * t) * STRENGTH).toFloat().coerceIn(bands.minDb, bands.maxDb)
        }
    }
}

/**
 * Applies [EffectsState] to the player's audio session with the platform effects
 * (no extra library). Settings are kept in SharedPreferences and survive restarts.
 */
class AudioEffects(context: Context) {
    companion object {
        const val MAX_BOOST_DB = 15f
    }

    private val prefs = context.applicationContext.getSharedPreferences("kona_audio_fx", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<EffectsState> = _state.asStateFlow()

    // The equalizer runs in software (KonaDspProcessor) with VLC's 10 bands on every phone.
    private val _bands = MutableStateFlow(EqBands.VLC)
    val bands: StateFlow<EqBands> = _bands.asStateFlow()

    /** False when the device refused the effects (some devices / emulators have none). */
    private val _available = MutableStateFlow(true)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private val PRIORITY = 1000
    private var sessionId = 0
    private var bassBoost: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null

    private fun load(): EffectsState =
        prefs.getString("state", null)?.let { runCatching { json.decodeFromString(EffectsState.serializer(), it) }.getOrNull() }
            ?: EffectsState()

    /** Called whenever the player's audio session changes. */
    init { apply() }

    fun attach(audioSessionId: Int) {
        if (audioSessionId == sessionId && loud != null) return
        release()
        sessionId = audioSessionId
        if (audioSessionId <= 0) return
        // A high priority keeps control of the session when the phone's own sound effects also attach to it.
        bassBoost = runCatching { BassBoost(PRIORITY, audioSessionId) }.getOrNull()
        virt = runCatching { Virtualizer(PRIORITY, audioSessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
        _available.value = true
        apply()
    }

    fun release() {
        listOf(bassBoost, virt, loud).forEach { runCatching { it?.release() } }
        bassBoost = null; virt = null; loud = null
    }

    /** The gains in use: the hand-set ones when they match the device bands, else the preset curve. */
    fun currentGains(s: EffectsState = _state.value, b: EqBands = _bands.value): List<Float> =
        if (s.preset == "custom" && s.gains.size == b.centersHz.size) s.gains else EqPresets.gainsFor(s.preset, b)

    fun update(transform: (EffectsState) -> EffectsState) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit().putString("state", json.encodeToString(EffectsState.serializer(), next)).apply()
        apply()
    }

    fun setEnabled(on: Boolean) = update { it.copy(enabled = on) }
    fun selectPreset(id: String) = update { it.copy(preset = id, gains = emptyList(), preamp = EqPresets.preampFor(id), enabled = true) }
    fun setPreamp(db: Float) = update { it.copy(preamp = db.coerceIn(-20f, 20f), enabled = true) }
    fun setTwoPass(on: Boolean) = update { it.copy(twoPass = on) }
    fun setCompressor(c: CompressorSettings) = update { it.copy(comp = c) }
    fun setSpatializer(c: SpatializerSettings) = update { it.copy(space = c) }
    fun setWidener(c: WidenerSettings) = update { it.copy(widen = c) }
    fun setBand(index: Int, db: Float) = update { s ->
        val g = currentGains(s).toMutableList()
        if (index in g.indices) g[index] = db
        s.copy(preset = "custom", gains = g, enabled = true)
    }
    fun setBass(p: Int) = update { it.copy(bass = p.coerceIn(0, 100), enabled = true) }
    fun setVirtualizer(p: Int) = update { it.copy(virtualizer = p.coerceIn(0, 100), enabled = true) }
    fun setBoost(db: Float) = update { it.copy(boostDb = db.coerceIn(0f, MAX_BOOST_DB), enabled = true) }
    fun setVocal(v: Int) = update { it.copy(vocal = v.coerceIn(-100, 100), enabled = true) }
    fun reset() = update { EffectsState(enabled = it.enabled, comp = it.comp, space = it.space, widen = it.widen) }

    private fun apply() {
        val s = _state.value
        val on = s.enabled
        // The equalizer also carries the bass and vocal knobs, so it runs when any of them is set.
        val b = _bands.value
        val db = FloatArray(10)
        currentGains(s).forEachIndexed { i, g ->
            if (i < 10) {
                val hz = b.centersHz.getOrElse(i) { 1000 }
                db[i] = (g + VocalBalance.offsetDb(hz, s.vocal) + BassShelf.offsetDb(hz, s.bass)).coerceIn(b.minDb, b.maxDb)
            }
        }
        KonaDsp.set(DspParams(eqOn = on, eqDb = db, preampDb = s.preamp - 12f, twoPass = s.twoPass, comp = s.comp, space = s.space, widen = s.widen))
        bassBoost?.let { b -> runCatching { if (b.strengthSupported) b.setStrength((s.bass * 10).toShort()); b.enabled = on && s.bass > 0 } }
        virt?.let { v -> runCatching { if (v.strengthSupported) v.setStrength((s.virtualizer * 10).toShort()); v.enabled = on && s.virtualizer > 0 } }
        loud?.let { l -> runCatching { l.setTargetGain((s.boostDb * 100).roundToInt()); l.enabled = on && s.boostDb > 0f } }
    }
}
