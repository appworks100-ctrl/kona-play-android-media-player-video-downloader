package com.kona.mediadownloader

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/*
 * Sound signals and flight of the "Cosmic Horizon" visualizer. Same formulas as the owner's
 * Cosmic-Horizon v1.0 (audio.js, ship.js), fed by SpectrumAnalyzer.readDb. The beat answers faster than
 * there: the glow is at full strength about 20 ms after the hit.
 */

private fun ease(dt: Float, tau: Float) = 1f - exp(-dt / tau)

internal class CosmicAudio {
    var bass = 0f; private set
    var mid = 0f; private set
    var high = 0f; private set
    /** Glow swell of a beat. */
    var beat = 0f; private set
    /** Engine push of a beat, slower than [beat]. */
    var thrust = 0f; private set
    /** Loudness of the passage. */
    var energy = 0f; private set
    val spectrum = FloatArray(BANDS)
    var beats = 0; private set

    /** Tracks the recent dynamic range of a dB signal and maps it to 0..1. */
    private class Range(private var hi: Float) {
        private var lo = hi - 26f
        fun map(db: Float, dt: Float): Float {
            hi = if (db > hi) hi + (db - hi) * ease(dt, 0.05f) else hi - (1f + 0.08f * (hi - db)) * dt
            lo = if (db < lo) lo + (db - lo) * ease(dt, 0.25f) else lo + 1.6f * dt
            lo = max(lo, hi - 34f)
            val range = max(9f, hi - lo)
            return ((db - (hi - range)) / range).coerceIn(0f, 1f)
        }
    }

    private class Band(val lo: Int, val hi: Int, ref: Float, val attack: Float, val release: Float) {
        private val range = Range(ref)
        var level = 0f; private set
        fun update(db: FloatArray, live: Boolean, dt: Float) {
            val to = if (live) range.map(power(db, lo, hi), dt).pow(1.4f) else 0f
            level += (to - level) * ease(dt, if (to > level) attack else release)
        }
        private fun power(db: FloatArray, a: Int, b: Int): Float {
            var s = 0f
            for (i in a..b) s += 10f.pow(db[i] / 10f)
            return 10f * log10(s / (b - a + 1) + 1e-11f)
        }
    }

    // Bands of SpectrumAnalyzer: about 40-170 Hz, 300-2600 Hz and 4.5-14 kHz.
    private val b = Band(0, 3, -12f, 0.018f, 0.22f)
    private val m = Band(6, 20, -14f, 0.040f, 0.32f)
    private val h = Band(23, 28, -19f, 0.015f, 0.20f)
    private var presence = 0f
    private var silentFor = 10f
    private var t = 0.0
    private val prevLow = FloatArray(LOW)
    private var haveLow = false
    private var fluxMean = 0f; private var fluxDev = 0f
    private var sinceBeat = 1f
    private var beatDrive = 0f; private var beatNow = 0f
    private var thrustDrive = 0f; private var thrustNow = 0f
    private var loudRef = -13f; private var energyNow = 0f
    private var specCeil = -16f
    private val binCeil = FloatArray(BANDS) { -26f }

    /** [db]: [BANDS] band levels in dB, then the loudness in dB. [live]: false when nothing plays. */
    fun update(db: FloatArray, live: Boolean, gain: Float, dt: Float) {
        t += dt
        silentFor = if (live && db[BANDS] > SILENCE_DB) 0f else silentFor + dt
        val on = live && silentFor < 0.5f
        presence += ((if (on) 1f else 0f) - presence) * ease(dt, if (on) 0.15f else 0.9f)
        sinceBeat += dt
        b.update(db, on, dt); m.update(db, on, dt); h.update(db, on, dt)
        if (on) {
            detectBeat(db, dt)
            val loud = db[BANDS]
            loudRef = max(loud, loudRef - (0.05f + 0.02f * (loudRef - loud)) * dt)
            val e = ((loud - (loudRef - 20f)) / 18f).coerceIn(0f, 1f)
            energyNow += (e - energyNow) * ease(dt, if (e > energyNow) 0.7f else 1.4f)
        } else {
            energyNow -= energyNow * ease(dt, 1.4f)
            haveLow = false
        }
        // Impulse, decaying drive, very short attack: quick, but never a hard step.
        beatDrive *= exp(-dt / 0.20f)
        beatNow += (beatDrive - beatNow) * ease(dt, if (beatDrive > beatNow) 0.016f else 0.16f)
        thrustDrive *= exp(-dt / 0.30f)
        thrustNow += (thrustDrive - thrustNow) * ease(dt, if (thrustDrive > thrustNow) 0.040f else 0.24f)
        updateSpectrum(db, on, gain, dt)

        // Without sound the scene moves slowly by itself.
        fun mix(own: Float, x: Float) = own + (min(1.6f, x * gain) - own) * presence
        bass = mix(0.22f + 0.14f * vnoise(t * 0.13), b.level)
        mid = mix(0.26f + 0.16f * vnoise(t * 0.09 + 31), m.level)
        high = mix(0.22f + 0.14f * vnoise(t * 0.21 + 71), h.level)
        beat = mix(0.12f * max(0f, vnoise(t * 0.19 + 9)), beatNow)
        thrust = mix(0f, thrustNow)
        energy = mix(0.18f + 0.10f * vnoise(t * 0.05 + 3), energyNow)
    }

    /** A sudden rise of the low bands above its own recent average. */
    private fun detectBeat(db: FloatArray, dt: Float) {
        if (!haveLow) { for (i in 0 until LOW) prevLow[i] = db[i]; haveLow = true; return }
        var flux = 0f
        for (i in 0 until LOW) {
            val d = max(db[i], -60f)
            flux += max(0f, d - prevLow[i])
            // Slow release: a sustained bass note does not count again.
            prevLow[i] = max(d, prevLow[i] - 70f * dt)
        }
        flux /= LOW
        val threshold = fluxMean + 1.6f * fluxDev + 1.1f
        if (flux > threshold && sinceBeat > BEAT_GAP && b.level > 0.12f) {
            val strength = min(1f, 0.6f + (flux - threshold) * 0.08f)
            beatDrive = max(beatDrive, strength * 1.35f)
            thrustDrive = min(1.5f, thrustDrive * 0.5f + strength * 1.3f)
            sinceBeat = 0f
            beats++
        }
        val k = ease(dt, 1.5f)
        fluxDev += (abs(flux - fluxMean) - fluxDev) * k
        fluxMean += (flux - fluxMean) * k
    }

    private fun updateSpectrum(db: FloatArray, live: Boolean, gain: Float, dt: Float) {
        if (live) {
            var peak = -90f
            for (i in 0 until BANDS) peak = max(peak, db[i])
            specCeil = max(peak, specCeil - 3f * dt)
        }
        for (i in 0 until BANDS) {
            // Partly shared, partly per-band ceiling: the shape of the mix stays readable while quiet bands still move.
            if (live) binCeil[i] = max(db[i], binCeil[i] - 4f * dt)
            val ceil = 0.4f * specCeil + 0.6f * binCeil[i]
            val now = if (live) ((db[i] - (ceil - 30f)) / 30f).coerceIn(0f, 1f).pow(1.8f) * gain else 0f
            val x = i * 64.0 / BANDS
            val own = 0.16f + 0.13f * vnoise(x * 0.16 + t * 0.35) + 0.05f * vnoise(x * 0.5 - t * 0.6)
            val to = own + (now - own) * presence
            spectrum[i] += (to - spectrum[i]) * ease(dt, if (to > spectrum[i]) 0.022f else 0.20f)
        }
    }

    private companion object {
        const val BANDS = SpectrumAnalyzer.BANDS
        const val LOW = 4
        const val SILENCE_DB = -48f
        /** Seconds between two beats at least; also keeps the glow under about 4 swells a second. */
        const val BEAT_GAP = 0.24f
    }
}

/**
 * The view from the ship: gentle sway, speed driven by the rhythm, random approach and retreat.
 * Everything is summed up or eased, so no value ever jumps.
 */
internal class CosmicShip(private val rng: Random) {
    /** Panel values, 1 = as designed. */
    var sway = 1f; var approach = 1f; var rush = 1f
    var x = 0f; private set
    var y = 0f; private set
    var yaw = 0f; private set
    var pitch = 0f; private set
    var roll = 0f; private set
    var focalMul = 1f; private set
    var speed = 5f; private set
    /** Grows for as long as the player is open. */
    var travel = 0.0; private set

    private var kSway = 1f; private var kZoom = 1f; private var kRush = 1f
    private var lively = 0f
    private var clock = rng.nextDouble() * 500
    // Glide between random distances, with rests.
    private var from = 0f; private var to = 0f; private var gt = 0f; private var move = 1f; private var rest = 1.5f

    private fun glide(dt: Float): Float {
        gt += dt
        if (gt > move + rest) {
            from = to
            do { to = rng.nextFloat() * 2f - 1f } while (abs(to - from) < 0.55f)
            move = 4f + 5.5f * rng.nextFloat() + 1.5f * abs(to - from)
            rest = 0.3f + 2.7f * rng.nextFloat()
            gt = 0f
        }
        val q = min(1f, gt / move)
        return from + (to - from) * q * q * q * (q * (q * 6f - 15f) + 10f)
    }

    fun update(dt: Float, a: CosmicAudio) {
        kSway += (sway - kSway) * ease(dt, 0.5f)
        kZoom += (approach - kZoom) * ease(dt, 0.5f)
        kRush += (rush - kRush) * ease(dt, 0.5f)
        lively += (a.energy - lively) * ease(dt, 1.2f)

        val amp = kSway * (0.75f + 0.5f * lively)
        clock += dt * (0.7f + 0.7f * lively)
        val c = clock
        yaw = 0.085f * amp * (vnoise(c * 0.14) + 0.35f * vnoise(c * 0.33 + 40))
        roll = -amp * (0.095f * (vnoise(c * 0.14 + 0.09) + 0.35f * vnoise(c * 0.33 + 40.2)) + 0.035f * vnoise(c * 0.21 + 90))
        x = 1.1f * amp * vnoise(c * 0.12 + 17)

        // Cruise follows the energy of the passage, every beat adds a push.
        val target = 3.2f + kRush * (6.5f * lively + 1.5f * a.bass + 20f * a.thrust)
        speed += (target - speed) * ease(dt, 0.05f)
        travel += speed * dt

        val z = glide(dt * (0.8f + 0.6f * lively)) * kZoom
        y = 0.24f * amp * vnoise(c * 0.17 + 61) - 0.5f * z
        pitch = amp * 0.035f * vnoise(c * 0.19 + 130) + 0.012f * kRush * a.thrust
        focalMul = exp(0.36f * z) * (1f - 0.055f * min(1.5f, kRush * a.thrust))
    }
}
