package com.kona.mediadownloader

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Star field, clouds and particle seeds of the "Cosmic Horizon" visualizer, made once by calculation
 * (nothing is bundled or downloaded). Takes a moment, so the view builds it off the drawing thread.
 * The seed is fixed: it is always the star field the design was tuned with.
 */
internal class CosmicField {
    private var seed = 7

    private fun rand(): Double {
        seed += 0x6d2b79f5
        var t = (seed xor (seed ushr 15)) * (1 or seed)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }

    /** RGBA. R, G: broad clouds. B: medium detail. A: long filaments along the flight axis. */
    val noise: ByteBuffer
    /** RGBA. R: fine dust. G: clear stars. B: rare bright stars. A: soft halos of B. */
    val stars: ByteBuffer
    /** Per layer: x, height, z, random. */
    val seedA: List<FloatBuffer>
    /** Per layer: size, brightness, hue. */
    val seedB: List<FloatBuffer>

    init {
        noise = makeNoise()
        stars = makeStars()
        val a = ArrayList<FloatBuffer>(); val b = ArrayList<FloatBuffer>()
        for (l in LAYERS) {
            val fa = FloatArray(l.count * 4); val fb = FloatArray(l.count * 3)
            for (i in 0 until l.count) {
                val x: Double; val y: Double
                if (l.spread > 0) {
                    // Denser near the flight path, where perspective spreads particles apart.
                    val r = rand() * 2 - 1
                    x = sign(r) * abs(r).pow(1.5) * l.spread; y = rand()
                } else { x = (rand() * 2 - 1) * 9; y = -1.2 + 3.6 * rand() }
                val size = l.sizeLo + (l.sizeHi - l.sizeLo) * rand().pow(7)
                fa[i * 4] = x.toFloat(); fa[i * 4 + 1] = y.toFloat()
                fa[i * 4 + 2] = (rand() * l.len).toFloat(); fa[i * 4 + 3] = rand().toFloat()
                fb[i * 3] = size.toFloat(); fb[i * 3 + 1] = (l.bright * (0.4 + 0.9 * rand())).toFloat(); fb[i * 3 + 2] = rand().toFloat()
            }
            a += direct(fa); b += direct(fb)
        }
        seedA = a; seedB = b
    }

    private fun direct(d: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(d.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(d); position(0) }

    private fun direct(d: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(d.size).apply { put(d); position(0) }

    /** Tileable cloud field, 0..1. */
    private fun fbm(size: Int, cellsX: Int, cellsY: Int, octaves: Int): FloatArray {
        val out = FloatArray(size * size)
        var amp = 1f; var cx = cellsX; var cy = cellsY
        val xi = IntArray(size); val xf = FloatArray(size)
        repeat(octaves) {
            val g = FloatArray(cx * cy) { rand().toFloat() }
            for (x in 0 until size) {
                val u = x.toDouble() / size * cx; val f = (u % 1.0).toFloat()
                xi[x] = floor(u).toInt(); xf[x] = f * f * (3f - 2f * f)
            }
            for (y in 0 until size) {
                val v = y.toDouble() / size * cy; val f = (v % 1.0).toFloat(); val fy = f * f * (3f - 2f * f)
                val r0 = floor(v).toInt() * cx; val r1 = ((floor(v).toInt() + 1) % cy) * cx
                for (x in 0 until size) {
                    val a = xi[x]; val b = (a + 1) % cx; val fx = xf[x]
                    val top = g[r0 + a] + (g[r0 + b] - g[r0 + a]) * fx
                    val bot = g[r1 + a] + (g[r1 + b] - g[r1 + a]) * fx
                    out[y * size + x] += amp * (top + (bot - top) * fy)
                }
            }
            amp *= 0.52f; cx *= 2; cy *= 2
        }
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (v in out) { if (v < lo) lo = v; if (v > hi) hi = v }
        for (i in out.indices) out[i] = (out[i] - lo) / (hi - lo)
        return out
    }

    private fun makeNoise(): ByteBuffer {
        val n = NOISE
        val ch = arrayOf(fbm(n, 4, 4, 6), fbm(n, 5, 5, 6), fbm(n, 16, 16, 4), fbm(n, 64, 4, 3))
        val d = ByteArray(n * n * 4)
        for (i in 0 until n * n) for (c in 0..3) d[i * 4 + c] = (ch[c][i] * 255f).toInt().toByte()
        return direct(d)
    }

    private fun makeStars(): ByteBuffer {
        val size = STARS
        val data = ByteArray(size * size * 4)
        val cluster = fbm(128, 5, 5, 4)
        val density = (size / 2048.0) * (size / 2048.0)

        fun splat(ch: Int, x: Double, y: Double, radius: Double, peak: Double) {
            val r = ceil(radius * 2.6).toInt()
            val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
            for (j in -r..r) for (i in -r..r) {
                val dx = x0 + i - x; val dy = y0 + j - y
                val v = peak * exp(-(dx * dx + dy * dy) / (radius * radius))
                val k = (((y0 + j + size) % size) * size + ((x0 + i + size) % size)) * 4 + ch
                data[k] = ((data[k].toInt() and 255) + v).coerceAtMost(255.0).toInt().toByte()
            }
        }
        fun scatter(ch: Int, count: Int, radius: Double, peak: Double, bias: Double) {
            var n = (count * density).roundToInt()
            while (n > 0) {
                val x = rand() * size; val y = rand() * size
                val c = cluster[floor(y / size * 128).toInt() * 128 + floor(x / size * 128).toInt()].toDouble()
                if (rand() > c.pow(bias) * 1.6) continue
                val rad = radius * (0.75 + 0.5 * rand())
                splat(ch, x, y, rad, peak * (0.25 + 0.75 * rand().pow(3)))
                n--
            }
        }
        scatter(0, 110_000, 0.95, 210.0, 3.2)
        scatter(1, 9_000, 1.35, 255.0, 2.4)
        scatter(2, 420, 2.5, 255.0, 1.5)
        for (y in 0 until size) for (x in 0 until size) {
            if ((data[(y * size + x) * 4 + 2].toInt() and 255) > 150) splat(3, x.toDouble(), y.toDouble(), 9.0, 5.0)
        }
        return direct(data)
    }

    /** [kind]: 0 sky, 1 golden plane, 2 motes passing the ship. */
    class Layer(val kind: Int, val count: Int, val len: Float, val spread: Double, val sizeLo: Double, val sizeHi: Double, val bright: Double)

    companion object {
        const val NOISE = 512
        const val STARS = 1024
        /** The particle numbers of the design for phones (half of those for computers). */
        val LAYERS = listOf(
            Layer(0, 7500, 96f, 58.0, 0.006, 0.030, 1.5),
            Layer(1, 13000, 64f, 34.0, 0.0035, 0.016, 1.5),
            Layer(2, 450, 36f, 0.0, 0.003, 0.008, 1.1),
        )
    }
}
