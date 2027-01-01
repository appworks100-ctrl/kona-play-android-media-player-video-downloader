package com.kona.mediadownloader

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** Smooth 1-D value noise in -1..1. */
internal fun vnoise(x: Double): Float {
    val i = floor(x); val f = (x - i).toFloat()
    val u = f * f * f * (f * (f * 6f - 15f) + 10f)
    return hash1(i.toInt()) * (1f - u) + hash1(i.toInt() + 1) * u
}

private fun hash1(i: Int): Float {
    var h = i * 374761393
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return ((h.toLong() and 0xffffffffL) / 4294967295.0 * 2.0 - 1.0).toFloat()
}

/**
 * Procedural director of the "Cone Nebula" visualizer: cross-fades (4-8 s, no jumps) between nine
 * phenomena in a weighted random order that never repeats the same one twice. Loud music favours the
 * intense ones, silence the calm ones. [lock] holds one phenomenon.
 */
internal class ConeNebulaDirector(private val rng: Random = Random.Default) {
    /** Every parameter of a phenomenon, with its default. */
    enum class K(val def: Float) {
        speed(3.0f), inflow(0f), focal(1.0f), radius(2.6f), shell(1.4f), density(1.0f), thr(0.5f), knee(0.32f),
        xy(0.2f), warp(0.55f), detail(1.0f), wisp(0.5f), dust(0.45f), band(0f), twist(0.012f), spin(0.03f),
        shear(0f), funnel(0f), funnelLen(10f), curve(0.7f), lookFollow(0.4f), wander(0.05f), roll(0.12f),
        breath(0.12f), hueC(0.45f), hueS(0.4f), hueR(0f), coreGold(0.4f), fog(0.025f), glow(4.4f), near(2.0f),
        light(0.35f), coreDark(0f), ring(0f), blur(0f), stars(0.8f), glitter(0.8f), motes(0.5f), streaks(0.1f),
        trail(1.0f), aperture(0.06f), focus(6f), ribbons(0.25f), helix(0.15f), undulate(1.0f), ribbonFar(30f),
        ribbonWidth(1.0f), haze(0.7f), hazeHue(0.0f), exposure(1.45f), bloom(0.42f), sat(1.06f), evoRate(0.6f),
        veins(0.6f), planar(0f), gap(0f), planeAngle(0f), planeOffset(0f), spectrum(0f), sideHue(0f), jag(0f)
    }

    class Phase(
        val id: String, val label: String, val weight: Float, val holdMin: Float, val holdMax: Float,
        val intense: Boolean, vararg p: Pair<K, Float>,
    ) {
        val v = FloatArray(K.entries.size) { K.entries[it].def }.also { a -> p.forEach { (k, x) -> a[k.ordinal] = x } }
    }

    private class Wander(val k: K, val amount: Float, val multiply: Boolean)

    private var cur = 0
    private var next = -1
    private val from = PHASES[0].v.copyOf()
    private val mix = PHASES[0].v.copyOf()
    private val out = mix.copyOf()
    private var transT = 0f
    private var transDur = 1f
    private var hold = holdFor(0)
    private var locked = -1
    private var time = 0.0
    private val history = ArrayDeque(listOf(0))

    val current: String get() = PHASES[if (next >= 0) next else cur].id

    operator fun get(k: K): Float = out[k.ordinal]

    private fun holdFor(i: Int) = PHASES[i].holdMin + rng.nextFloat() * (PHASES[i].holdMax - PHASES[i].holdMin)

    private fun pick(energy: Float): Int {
        val e = energy.coerceIn(0f, 1f)
        val w = FloatArray(PHASES.size) { i ->
            if (i == cur) return@FloatArray 0f
            val p = PHASES[i]
            var x = p.weight * 0.4f.pow(history.takeLast(3).count { it == i })
            if (p.id == "exhale") x *= if (PHASES[cur].intense) 1.6f else 0.5f
            x * if (p.intense) 0.6f + 0.9f * e else 1.3f - 0.7f * e
        }
        var r = rng.nextFloat() * w.sum()
        for (i in w.indices) { r -= w[i]; if (r <= 0f && w[i] > 0f) return i }
        return (cur + 1) % PHASES.size
    }

    private fun goTo(i: Int) {
        if (i == (if (next >= 0) next else cur)) return
        mix.copyInto(from) // always from the current mixed state, so nothing ever jumps
        next = i; transT = 0f; transDur = 4f + rng.nextFloat() * 4f
    }

    /** Glides to a phenomenon and holds it; null hands control back to the director. */
    fun lock(id: String?) {
        val i = PHASES.indexOfFirst { it.id == id }
        if (i == locked) return
        locked = i
        if (i >= 0) goTo(i) else if (next < 0) hold = min(hold, 4f + rng.nextFloat() * 4f)
    }

    fun update(dt: Float, energy: Float) {
        time += dt
        if (next >= 0) {
            transT += dt
            val t = min(1f, transT / transDur)
            val e = t * t * t * (t * (t * 6f - 15f) + 10f)
            val to = PHASES[next].v
            for (i in mix.indices) mix[i] = from[i] + (to[i] - from[i]) * e
            if (t >= 1f) {
                cur = next; next = -1
                history.addLast(cur); if (history.size > 8) history.removeFirst()
                hold = holdFor(cur)
            }
        } else if (locked < 0) {
            hold -= dt
            if (hold <= 0f) goTo(pick(energy))
        }
        mix.copyInto(out)
        // Key values wander slowly, so no two visits of a phenomenon look alike.
        WANDER.forEachIndexed { j, w ->
            val n = vnoise(time * 0.045 + j * 17.3) * 0.7f + vnoise(time * 0.11 + j * 5.1) * 0.3f
            val i = w.k.ordinal
            if (w.multiply) out[i] *= 1f + w.amount * n else out[i] += w.amount * n
        }
    }

    companion object {
        private val WANDER = listOf(
            Wander(K.speed, 0.12f, true), Wander(K.density, 0.1f, true), Wander(K.hueC, 0.07f, false),
            Wander(K.twist, 0.15f, true), Wander(K.spin, 0.2f, true), Wander(K.curve, 0.15f, true),
            Wander(K.light, 0.15f, true), Wander(K.xy, 0.07f, true), Wander(K.warp, 0.15f, true),
            Wander(K.hazeHue, 0.1f, false), Wander(K.helix, 0.15f, true),
        )

        val PHASES: List<Phase> = listOf(
            Phase("drift", "Drift", 1.25f, 16f, 26f, false,
                K.speed to 2.2f, K.focal to 0.95f, K.radius to 2.6f, K.shell to 1.7f, K.density to 1.12f,
                K.thr to 0.57f, K.knee to 0.24f, K.xy to 0.17f, K.near to 3.5f, K.glow to 5.5f, K.warp to 0.7f,
                K.wisp to 0.55f, K.dust to 0.55f, K.twist to 0.008f, K.spin to 0.025f, K.curve to 0.7f,
                K.lookFollow to 0.35f, K.wander to 0.07f, K.roll to 0.16f, K.breath to 0.22f, K.hueC to 0.48f,
                K.hueS to 0.42f, K.coreGold to 0.45f, K.fog to 0.022f, K.light to 0.35f, K.stars to 0.7f,
                K.glitter to 0.75f, K.motes to 0.6f, K.streaks to 0.04f, K.trail to 0.6f, K.aperture to 0.07f,
                K.focus to 5f, K.ribbons to 0.22f, K.helix to 0.1f, K.undulate to 1.0f, K.haze to 0.8f,
                K.hazeHue to 0.05f, K.evoRate to 0.7f, K.veins to 0.55f),
            Phase("warp", "Warp", 1.0f, 10f, 16f, true,
                K.speed to 13f, K.focal to 0.82f, K.radius to 3.4f, K.shell to 1.3f, K.density to 0.8f,
                K.thr to 0.54f, K.knee to 0.26f, K.xy to 0.34f, K.near to 3.2f, K.glow to 6.0f, K.warp to 0.4f,
                K.wisp to 0.25f, K.dust to 0.25f, K.twist to 0.004f, K.spin to 0.0f, K.curve to 0.55f,
                K.lookFollow to 0.6f, K.wander to 0.025f, K.roll to 0.08f, K.breath to 0.05f, K.hueC to 0.15f,
                K.hueS to 0.3f, K.coreGold to 0.25f, K.fog to 0.03f, K.light to 0.75f, K.blur to 0.03f,
                K.stars to 1.0f, K.glitter to 0.5f, K.motes to 0.2f, K.streaks to 1.0f, K.trail to 1.0f,
                K.aperture to 0.03f, K.ribbons to 0.0f, K.haze to 0.45f, K.hazeHue to 0.0f, K.exposure to 1.35f,
                K.bloom to 0.5f, K.evoRate to 0.4f, K.veins to 0.5f),
            Phase("corridor", "Corridor", 1.0f, 12f, 20f, true,
                K.speed to 7.5f, K.focal to 0.92f, K.radius to 2.0f, K.shell to 0.95f, K.density to 0.95f,
                K.thr to 0.54f, K.knee to 0.26f, K.xy to 0.24f, K.near to 2.2f, K.warp to 0.85f, K.wisp to 0.45f,
                K.dust to 0.4f, K.band to 1.0f, K.twist to 0.022f, K.spin to 0.06f, K.curve to 1.7f,
                K.lookFollow to 0.75f, K.wander to 0.03f, K.roll to 0.22f, K.breath to 0.08f, K.hueC to 0.58f,
                K.hueS to 0.5f, K.coreGold to 0.5f, K.light to 0.5f, K.streaks to 0.3f, K.trail to 0.8f,
                K.glitter to 0.7f, K.ribbons to 1.35f, K.helix to 0.55f, K.undulate to 0.7f, K.ribbonFar to 12f,
                K.ribbonWidth to 2.8f, K.haze to 0.5f, K.hazeHue to 0.35f, K.bloom to 0.5f, K.evoRate to 0.8f,
                K.veins to 1.0f),
            Phase("vortex", "Vortex", 0.9f, 12f, 18f, true,
                K.speed to 2.6f, K.inflow to 3.2f, K.focal to 1.02f, K.radius to 2.5f, K.shell to 1.4f,
                K.density to 1.1f, K.thr to 0.53f, K.knee to 0.26f, K.near to 3.5f, K.xy to 0.26f, K.warp to 0.55f,
                K.wisp to 0.75f, K.dust to 0.5f, K.twist to 0.05f, K.spin to 0.32f, K.shear to 2.4f, K.funnel to 1.0f,
                K.funnelLen to 9f, K.curve to 0.15f, K.lookFollow to 0.2f, K.wander to 0.015f, K.roll to 0.05f,
                K.breath to 0.1f, K.hueC to 0.62f, K.hueS to 0.32f, K.hueR to 0.55f, K.coreGold to 0.6f,
                K.light to 0.12f, K.coreDark to 0.85f, K.ring to 0.6f, K.glitter to 1.0f, K.motes to 0.4f,
                K.streaks to 0.25f, K.trail to 0.7f, K.ribbons to 0.7f, K.helix to 0.6f, K.undulate to 0.5f,
                K.ribbonFar to 40f, K.ribbonWidth to 1.3f, K.haze to 0.55f, K.hazeHue to 0.6f, K.bloom to 0.48f,
                K.evoRate to 0.6f, K.veins to 0.8f),
            Phase("exhale", "Exhale", 0.8f, 10f, 16f, false,
                K.speed to 0.9f, K.focal to 1.0f, K.radius to 3.2f, K.shell to 1.6f, K.density to 0.6f,
                K.thr to 0.53f, K.knee to 0.3f, K.xy to 0.16f, K.near to 6f, K.warp to 0.6f, K.wisp to 0.15f,
                K.dust to 0.3f, K.twist to 0.006f, K.spin to 0.012f, K.curve to 0.4f, K.lookFollow to 0.2f,
                K.wander to 0.09f, K.roll to 0.1f, K.breath to 0.3f, K.hueC to 0.35f, K.hueS to 0.3f,
                K.coreGold to 0.3f, K.light to 0.2f, K.stars to 1.0f, K.glitter to 1.0f, K.motes to 0.85f,
                K.streaks to 0.0f, K.trail to 0.4f, K.aperture to 0.09f, K.focus to 4f, K.ribbons to 0.0f,
                K.haze to 1.5f, K.hazeHue to 0.8f, K.exposure to 1.8f, K.bloom to 0.4f, K.evoRate to 0.35f,
                K.veins to 0.15f),
            Phase("plane", "Spectrum", 0.9f, 11f, 18f, true,
                K.planar to 1f, K.gap to 0f, K.planeAngle to 0.62f, K.planeOffset to 0.0f, K.spectrum to 1.0f,
                K.sideHue to 0f, K.speed to 7f, K.focal to 0.95f, K.radius to 2.4f, K.shell to 0.32f,
                K.density to 1.6f, K.thr to 0.5f, K.knee to 0.26f, K.xy to 0.3f, K.warp to 0.6f, K.wisp to 0.6f,
                K.dust to 0.3f, K.twist to 0.0f, K.spin to 0.015f, K.curve to 0.3f, K.lookFollow to 0.3f,
                K.wander to 0.02f, K.roll to 0.05f, K.breath to 0.08f, K.hueC to 0.42f, K.hueS to 0.35f,
                K.coreGold to 0.55f, K.light to 0.2f, K.near to 4.0f, K.stars to 1.0f, K.glitter to 1.2f,
                K.motes to 0.3f, K.streaks to 0.8f, K.trail to 1.0f, K.aperture to 0.04f, K.ribbons to 0.25f,
                K.helix to 0.05f, K.undulate to 0.5f, K.haze to 0.5f, K.hazeHue to 0.4f, K.bloom to 0.5f,
                K.evoRate to 0.5f, K.veins to 0.7f),
            Phase("twin", "Twin planes", 0.9f, 11f, 18f, true,
                K.planar to 1f, K.gap to 2.1f, K.planeAngle to 0.25f, K.planeOffset to 0f, K.spectrum to 0.5f,
                K.sideHue to 0.42f, K.speed to 7f, K.focal to 0.9f, K.radius to 2.4f, K.shell to 0.85f,
                K.density to 1.15f, K.thr to 0.53f, K.knee to 0.26f, K.xy to 0.3f, K.warp to 0.7f, K.wisp to 0.5f,
                K.dust to 0.3f, K.twist to 0.0f, K.spin to 0.02f, K.curve to 0.5f, K.lookFollow to 0.4f,
                K.wander to 0.02f, K.roll to 0.06f, K.breath to 0.08f, K.hueC to 0.35f, K.hueS to 0.3f,
                K.coreGold to 0.5f, K.light to 0.25f, K.near to 3.8f, K.stars to 1.0f, K.glitter to 1.0f,
                K.motes to 0.3f, K.streaks to 0.9f, K.trail to 1.0f, K.aperture to 0.04f, K.ribbons to 0.0f,
                K.haze to 0.45f, K.hazeHue to 0.2f, K.bloom to 0.5f, K.evoRate to 0.5f, K.veins to 0.6f),
            Phase("storm", "Storm", 0.8f, 10f, 16f, true,
                K.speed to 6f, K.focal to 0.95f, K.radius to 2.2f, K.shell to 1.1f, K.density to 0.45f, K.thr to 0.6f,
                K.knee to 0.24f, K.xy to 0.28f, K.glow to 4.5f, K.warp to 0.9f, K.wisp to 0.9f, K.dust to 0.4f,
                K.twist to 0.015f, K.spin to 0.05f, K.curve to 0.8f, K.lookFollow to 0.5f, K.wander to 0.03f,
                K.roll to 0.12f, K.breath to 0.1f, K.hueC to 0.12f, K.hueS to 0.6f, K.coreGold to 0.5f,
                K.light to 0.25f, K.near to 2.0f, K.glitter to 0.9f, K.motes to 0.3f, K.streaks to 0.5f,
                K.trail to 0.9f, K.ribbons to 1.1f, K.helix to 0.3f, K.undulate to 1.0f, K.jag to 1.0f,
                K.ribbonFar to 24f, K.ribbonWidth to 0.7f, K.haze to 0.4f, K.hazeHue to 0.3f, K.bloom to 0.55f,
                K.evoRate to 1.0f, K.veins to 2.2f),
            Phase("ink", "Ink", 0.9f, 12f, 20f, false,
                K.speed to 1.6f, K.focal to 1.0f, K.radius to 1.9f, K.shell to 1.8f, K.density to 1.0f,
                K.thr to 0.62f, K.knee to 0.24f, K.xy to 0.12f, K.glow to 2.6f, K.warp to 1.5f, K.detail to 1.2f,
                K.wisp to 0.4f, K.dust to 0.6f, K.twist to 0.01f, K.spin to 0.04f, K.curve to 0.5f,
                K.lookFollow to 0.3f, K.wander to 0.06f, K.roll to 0.15f, K.breath to 0.2f, K.hueC to 0.6f,
                K.hueS to 0.45f, K.coreGold to 0.55f, K.light to 0.15f, K.near to 1.2f, K.stars to 0.6f,
                K.glitter to 0.4f, K.motes to 0.4f, K.streaks to 0.1f, K.trail to 0.6f, K.ribbons to 0.2f,
                K.helix to 0.1f, K.haze to 0.6f, K.hazeHue to 0.7f, K.bloom to 0.45f, K.evoRate to 1.4f,
                K.veins to 0.3f),
        )
    }
}

/**
 * Turns the live spectrum into the signals that move the scene. Hits come through at once (about one
 * frame) and fall off smoothly; each band is measured against its own recent peak, so quiet and loud
 * tracks move equally. Without sound it eases into a slow motion of its own.
 */
internal class ConeNebulaAudio {
    var bass = 0f; private set
    var mid = 0f; private set
    var high = 0f; private set
    /** Bass hit, 0..1.5: jumps on the beat, gone about 0.3 s later. */
    var beat = 0f; private set
    /** The same for snares, claps and hi-hats. */
    var snap = 0f; private set
    /** 0 = own slow motion, 1 = driven by sound. */
    var presence = 0f; private set
    /** Loudness over the last seconds, for the director. */
    var energy = 0f; private set

    private class Band(val lo: Int, val hi: Int, val attack: Float, val release: Float) {
        var env = 0f; private var peak = 0.5f; private var slow = 0f; private var hit = 0f
        fun level(raw: FloatArray, live: Boolean, dt: Float) {
            var s = 0f
            if (live) for (i in lo..hi) s += raw[i]
            s /= (hi - lo + 1)
            peak = max(max(s, 0.25f), peak * exp(-dt * 0.22f))
            val v = (s / peak).pow(1.35f)
            env += (v - env) * (1f - exp(-dt / (if (v > env) attack else release)))
        }
        fun hit(dt: Float): Float {
            slow += (env - slow) * (1f - exp(-dt / 0.32f))
            val onset = ((env - slow - 0.05f) * 2.8f).coerceIn(0f, 1f)
            hit = if (onset > hit) hit + (onset - hit) * (1f - exp(-dt / 0.012f)) else hit * exp(-dt / 0.17f)
            return hit
        }
    }

    // Bands of SpectrumAnalyzer: about 40-170 Hz, 300-2500 Hz and 4-14 kHz.
    private val b = Band(0, 2, 0.012f, 0.17f)
    private val m = Band(6, 20, 0.025f, 0.22f)
    private val h = Band(23, 29, 0.010f, 0.13f)
    private var t = 97.13

    fun update(raw: FloatArray, live: Boolean, gain: Float, dt: Float) {
        presence += ((if (live) 1f else 0f) - presence) * (1f - exp(-dt / (if (live) 0.12f else 0.8f)))
        b.level(raw, live, dt); m.level(raw, live, dt); h.level(raw, live, dt)
        val hitB = b.hit(dt); val hitH = h.hit(dt)
        t += dt
        fun blend(own: Float, sound: Float) = own + (min(1.5f, sound * gain) - own) * presence
        bass = blend(0.30f + 0.20f * vnoise(t * 0.085) + 0.07f * vnoise(t * 0.31 + 11), b.env)
        mid = blend(0.34f + 0.20f * vnoise(t * 0.061 + 31) + 0.06f * vnoise(t * 0.23 + 5), m.env)
        high = blend(0.26f + 0.16f * vnoise(t * 0.17 + 71) + 0.05f * vnoise(t * 0.53 + 2), h.env)
        beat = blend(0f, hitB); snap = blend(0f, hitH)
        energy += ((if (live) (b.env + m.env) * 0.5f else 0f) - energy) * (1f - exp(-dt / 6f))
    }
}
