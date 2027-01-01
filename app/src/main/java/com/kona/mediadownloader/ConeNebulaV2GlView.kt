package com.kona.mediadownloader

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.kona.mediadownloader.ConeNebulaDirector.K
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * "Cone Nebula" (GPU): an endless flight through nine deep-space phenomena. Native OpenGL ES 3.0
 * version of the owner's Cone-Nebula-Visualizer v2.2 (no three.js, no WebView, no new library), with a
 * stronger and tighter reaction to the music.
 *
 * Sound is read on the GL thread straight from [SpectrumAnalyzer], a little ahead of the speaker to
 * make up for the time a frame needs to reach the screen, so hits land on the beat.
 *
 * Quality is automatic: five steps, lowered when frames take too long; a step that failed is not
 * tried again. Frames are capped near 60 a second.
 */
@SuppressLint("ViewConstructor")
class ConeNebulaV2GlView(context: Context, private val playing: () -> Boolean) : GLSurfaceView(context) {

    /** Values of the parameter panel; null = automatic. */
    data class Tuning(
        val phase: String? = null, val soft: Boolean = false,
        val bokehSize: Float? = null, val bokehOpacity: Float? = null,
        val bloomStrength: Float? = null, val bloomThreshold: Float? = null,
        val tempo: Float? = null, val drift: Float? = null, val audioGain: Float? = null,
        val fov: Float? = null, val exposure: Float? = null,
    )

    @Volatile var tuning = Tuning()
    @Volatile private var hueMat = ConeNebulaGlView.hueMat3(0f)

    /** Rotates the colours by [deg] degrees toward the app theme colour (0 = original design). */
    fun setHue(deg: Float) { hueMat = ConeNebulaGlView.hueMat3(deg) }

    private var fixedW = 0
    private var fixedH = 0

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(Rend())
        renderMode = RENDERMODE_CONTINUOUSLY
        addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val vw = r - l; val vh = b - t
            if (vw <= 0 || vh <= 0) return@addOnLayoutChangeListener
            val k = min(1f, MAX_SHORT / min(vw, vh))
            val w = (vw * k).toInt(); val h = (vh * k).toInt()
            if (w != fixedW || h != fixedH) { fixedW = w; fixedH = h; holder.setFixedSize(w, h) }
        }
    }

    /** One quality step. [short]: short side of the scene in px; [gas]: gas buffer relative to it. */
    private class Tier(val short: Int, val gas: Float, val steps: Int, val shadow: Float, val particles: Float, val ribbons: Float, val maxPx: Float)

    internal class Prog(val id: Int) {
        private val cache = HashMap<String, Int>()
        private fun u(n: String) = cache.getOrPut(n) { GLES30.glGetUniformLocation(id, n) }
        fun use() = GLES30.glUseProgram(id)
        fun i(n: String, a: Int) = GLES30.glUniform1i(u(n), a)
        fun f(n: String, a: Float) = GLES30.glUniform1f(u(n), a)
        fun f(n: String, a: Float, b: Float) = GLES30.glUniform2f(u(n), a, b)
        fun f(n: String, a: Float, b: Float, c: Float) = GLES30.glUniform3f(u(n), a, b, c)
        fun f(n: String, a: Float, b: Float, c: Float, d: Float) = GLES30.glUniform4f(u(n), a, b, c, d)
        fun v2(n: String, count: Int, a: FloatArray) = GLES30.glUniform2fv(u(n), count, a, 0)
        fun m3(n: String, a: FloatArray) = GLES30.glUniformMatrix3fv(u(n), 1, false, a, 0)
        fun tex(n: String, unit: Int, id: Int, target: Int = GLES30.GL_TEXTURE_2D) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit); GLES30.glBindTexture(target, id); i(n, unit)
        }
    }

    /** Colour texture with its framebuffer. */
    internal class Target {
        var tex = 0; private set
        var w = 0; private set
        var h = 0; private set
        private var fbo = 0

        fun size(w: Int, h: Int, hdr: Boolean) {
            if (tex == 0) {
                val a = IntArray(1)
                GLES30.glGenTextures(1, a, 0); tex = a[0]
                GLES30.glGenFramebuffers(1, a, 0); fbo = a[0]
            }
            this.w = w; this.h = h
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_LINEAR)
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
            if (hdr) GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
            else GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
            GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }

        fun complete(): Boolean {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }

        /** Every pass covers the whole target, so its old content is dropped (saves memory traffic). */
        fun bind() {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR0, 0)
            GLES30.glViewport(0, 0, w, h)
        }

        fun delete() {
            if (tex == 0) return
            GLES30.glDeleteTextures(1, intArrayOf(tex), 0); GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            tex = 0; fbo = 0
        }
    }

    /** One particle layer; see the shader for the meaning of the values. */
    private class Layer(
        val name: String, val segs: Int, val count: Int, val len: Float, val rMin: Float, val rMax: Float, val rPow: Float,
        val size: ClosedFloatingPointRange<Float>, val bright: ClosedFloatingPointRange<Float>, val hot: Float,
        val speed: ClosedFloatingPointRange<Float>, val highGain: Float, val maxPx: Float, val trail: Float, val centre: Float,
        val colorMode: Float, val glitter: Float = 0f, val minCoc: Float = 0f, val farFade: Float = 0.72f, val softFrac: Float = 1f,
    )

    /** A panel value that takes over from the automatic one, and hands back, within about a second. */
    private class Override {
        private var w = 0f; private var value = 0f
        fun mix(auto: Float, manual: Float?, dt: Float): Float {
            if (manual != null) value = manual
            w += ((if (manual != null) 1f else 0f) - w) * (1f - exp(-dt / 0.3f))
            return auto + (value - auto) * w * w * (3f - 2f * w)
        }
    }

    private inner class Rend : Renderer {
        // GL objects
        private var pNoise: Prog? = null
        private lateinit var pGas: Prog
        private lateinit var pAccum: Prog
        private lateinit var pDot: Prog
        private lateinit var pStreak: Prog
        private lateinit var pRibbon: Prog
        private lateinit var pComp: Prog
        private lateinit var pHigh: Prog
        private lateinit var pBlur: Prog
        private lateinit var pComb: Prog
        private lateinit var pFinal: Prog
        private var ok = false
        private var hdr = true
        private var out = 1f                       // brightness pre-scale of 8-bit targets
        private var noise = 0
        private var noiseFbo = 0
        private var slice = 0                      // noise slices made so far
        private var black = 0
        private val vaos = IntArray(LAYERS.size + 1)
        private var gas = Target()
        private var acc = arrayOf(Target(), Target())
        private var scene = Target()
        private var mips = Array(5) { Target() }
        private var tmps = Array(5) { Target() }
        private var bloomOut = Target()
        private var accIdx = 0
        private var fresh = true
        private var W = 1; private var H = 1

        // Quality
        private var ti = 1
        private var ceiling = TIERS.lastIndex
        private var ema = 1f / 60; private var slowFor = 0f; private var goodFor = 0f; private var cooldown = 3f

        // Motion. Distances and clocks are doubles: they grow for as long as the player is open.
        private val rng = Random(System.nanoTime())
        private val dir = ConeNebulaDirector(rng)
        private val a = ConeNebulaAudio()
        private val raw = FloatArray(SpectrumAnalyzer.BANDS)
        private var lastLive = 0L
        private var last = 0L
        private var sdt = 1f / 60
        private var time = 0.0; private var travel = 0.0; private var flow = 0.0; private var rot = 0.0
        private var evo = 0.0; private var pulseClock = 0.0
        private var frame = 0
        private var speed = 0f; private var inflow = 0f; private var rotRate = 0f
        private var vividRaw = if (tuning.soft) 0f else 1f
        private var vivid = vividRaw
        private var lookX = 0f; private var lookY = 0f; private var roll = 0f; private var focal = 1f
        private var camZ = 0f
        private val path = FloatArray(4)
        private val p0 = FloatArray(2); private val p1 = FloatArray(2)
        private var planeAngle = 0f
        private var pRoll = 0f; private var pFocal = 1f; private var pLx = 0f; private var pLy = 0f
        private var pTravel = 0.0; private var pFlow = 0.0; private var pRot = 0.0
        private val oBokeh = Override(); private val oOpac = Override(); private val oBloom = Override(); private val oThr = Override()
        private val oTempo = Override(); private val oDrift = Override(); private val oGain = Override(); private val oFov = Override(); private val oExp = Override()
        private var bokehSize = 1f; private var bokehOpacity = 0.85f; private var bloom = 0.4f; private var bloomThr = 0.95f; private var exposure = 1.45f

        private fun mixv(soft: Float, viv: Float) = soft + (viv - soft) * vividRaw

        // ------------------------------------------------------------------ setup

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // A new context: everything of the old one is gone.
            gas = Target(); acc = arrayOf(Target(), Target()); scene = Target(); bloomOut = Target()
            mips = Array(5) { Target() }; tmps = Array(5) { Target() }
            GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_CULL_FACE); GLES30.glDisable(GLES30.GL_DITHER)
            ok = runCatching { build() }.onFailure { Log.e(TAG, "setup failed", it) }.isSuccess
            last = System.nanoTime()
        }

        private fun build() {
            val s = ConeNebulaV2Shaders
            pNoise = link(s.FULL_V, s.NOISE_F)
            pGas = link(s.FULL_V, s.COMMON + s.GAS_F)
            pAccum = link(s.FULL_V, s.ACCUM_F)
            pDot = link(s.COMMON + s.PARTICLE_V, s.COMMON + s.PARTICLE_F, "#define SEGS 1\n")
            pStreak = link(s.COMMON + s.PARTICLE_V, s.COMMON + s.PARTICLE_F, "#define SEGS $STREAK_SEGS\n")
            pRibbon = link(s.COMMON + s.RIBBON_V, s.RIBBON_F)
            pComp = link(s.FULL_V, s.COMPOSITE_F)
            pHigh = link(s.FULL_V, s.HIGH_F)
            pBlur = link(s.FULL_V, s.BLUR_F)
            pComb = link(s.FULL_V, s.COMBINE_F)
            pFinal = link(s.FULL_V, s.FINAL_F)

            // Half-float targets need a (nearly universal) extension; without it: 8 bits and no bloom.
            val probe = Target().apply { size(4, 4, true) }
            hdr = probe.complete(); probe.delete()
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
            out = if (hdr) 1f else 0.4f

            val t = IntArray(2)
            GLES30.glGenTextures(2, t, 0); noise = t[0]; black = t[1]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, black)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4))
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            val v3 = GLES30.GL_TEXTURE_3D
            GLES30.glBindTexture(v3, noise)
            GLES30.glTexStorage3D(v3, 8, GLES30.GL_RGBA8, NOISE, NOISE, NOISE)
            GLES30.glTexParameteri(v3, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(v3, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R)) GLES30.glTexParameteri(v3, p, GLES30.GL_REPEAT)
            GLES30.glGenFramebuffers(1, t, 0); noiseFbo = t[0]
            slice = 0

            GLES30.glGenVertexArrays(vaos.size, vaos, 0)
            LAYERS.forEachIndexed { i, l -> layerBuffers(i, l) }
            ribbonBuffers()
            GLES30.glBindVertexArray(0)
        }

        private fun link(v: String, f: String, defs: String = ""): Prog {
            fun sh(type: Int, src: String): Int {
                val s = GLES30.glCreateShader(type)
                GLES30.glShaderSource(s, "#version 300 es\n" + defs + ConeNebulaV2Shaders.PRE + src); GLES30.glCompileShader(s)
                val r = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, r, 0)
                check(r[0] != 0) { GLES30.glGetShaderInfoLog(s) }
                return s
            }
            val vs = sh(GLES30.GL_VERTEX_SHADER, v); val fs = sh(GLES30.GL_FRAGMENT_SHADER, f)
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, vs); GLES30.glAttachShader(p, fs); GLES30.glLinkProgram(p)
            GLES30.glDeleteShader(vs); GLES30.glDeleteShader(fs)
            val r = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, r, 0)
            check(r[0] != 0) { GLES30.glGetProgramInfoLog(p) }
            return Prog(p)
        }

        private fun attrib(loc: Int, comps: Int, data: FloatArray, perInstance: Boolean) {
            val b = IntArray(1); GLES30.glGenBuffers(1, b, 0)
            val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, b[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, comps, GLES30.GL_FLOAT, false, 0, 0)
            if (perInstance) GLES30.glVertexAttribDivisor(loc, 1)
        }

        private fun ClosedFloatingPointRange<Float>.at(x: Float) = start + (endInclusive - start) * x

        private fun layerBuffers(i: Int, l: Layer) {
            GLES30.glBindVertexArray(vaos[i])
            // Triangle strip along the trail: (position along it 0..1, side -1..1).
            val strip = FloatArray((l.segs + 1) * 2 * 3)
            for (s in 0..l.segs) for (k in 0..1) { val o = (s * 2 + k) * 3; strip[o] = s.toFloat() / l.segs; strip[o + 1] = k * 2f - 1f }
            attrib(0, 3, strip, false)
            val pa = FloatArray(l.count * 4); val pb = FloatArray(l.count * 4)
            for (n in 0 until l.count) {
                val o = n * 4
                pa[o] = rng.nextFloat() * TAU
                pa[o + 1] = l.rMin + (l.rMax - l.rMin) * rng.nextFloat().pow(l.rPow)
                pa[o + 2] = rng.nextFloat() * l.len
                pa[o + 3] = rng.nextFloat()
                val sz = rng.nextFloat()
                pb[o] = l.size.at(sz * sz)
                pb[o + 1] = l.bright.at(rng.nextFloat()) * (if (rng.nextFloat() < l.hot) 2.2f else 1f)
                pb[o + 2] = max(1, (l.speed.at(rng.nextFloat()) * SPEED_QUANT).roundToInt()) / SPEED_QUANT.toFloat()
                pb[o + 3] = rng.nextFloat()
            }
            attrib(1, 4, pa, true); attrib(2, 4, pb, true)
        }

        private fun ribbonBuffers() {
            GLES30.glBindVertexArray(vaos[LAYERS.size])
            val strip = FloatArray((RIBBON_SEGS + 1) * 4)
            for (s in 0..RIBBON_SEGS) for (k in 0..1) { val o = (s * 2 + k) * 2; strip[o] = s.toFloat() / RIBBON_SEGS; strip[o + 1] = k * 2f - 1f }
            attrib(0, 2, strip, false)
            val r0 = FloatArray(RIBBONS * 4); val r1 = FloatArray(RIBBONS * 4)
            for (n in 0 until RIBBONS) {
                val o = n * 4
                r0[o] = rng.nextFloat() * TAU; r0[o + 1] = 0.42f + rng.nextFloat() * 0.48f
                r0[o + 2] = rng.nextFloat() * RIBBON_WIN; r0[o + 3] = rng.nextFloat()
                r1[o] = 10f + rng.nextFloat() * 16f
                r1[o + 1] = 0.025f + rng.nextFloat().pow(1.6f) * 0.07f
                r1[o + 2] = (0.35f + rng.nextFloat() * 0.9f) * (if (rng.nextFloat() < 0.15f) 1.8f else 1f)
                r1[o + 3] = rng.nextFloat()
            }
            attrib(1, 4, r0, true); attrib(2, 4, r1, true)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            W = max(1, width); H = max(1, height)
            if (ok) sizeTargets()
        }

        private fun sizeTargets() {
            val t = TIERS[ti]
            val k = min(1f, t.short / min(W, H).toFloat())
            val sw = max(16, (W * k).toInt()); val sh = max(16, (H * k).toInt())
            scene.size(sw, sh, hdr)
            val gw = max(16, (sw * t.gas).toInt()); val gh = max(16, (sh * t.gas).toInt())
            gas.size(gw, gh, hdr); acc.forEach { it.size(gw, gh, hdr) }
            fresh = true
            if (hdr) {
                var bw = sw / 2; var bh = sh / 2
                for (i in 0..4) {
                    bw = max(1, bw / 2); bh = max(1, bh / 2)
                    mips[i].size(bw, bh, true); tmps[i].size(bw, bh, true)
                }
                bloomOut.size(mips[0].w, mips[0].h, true)
            }
        }

        /** The noise volume is made over the first frames, so opening the player does not stall. */
        private fun makeNoise() {
            val p = pNoise ?: return
            GLES30.glBindVertexArray(0); GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, noiseFbo); GLES30.glViewport(0, 0, NOISE, NOISE)
            p.use(); p.f("uSize", NOISE.toFloat())
            repeat(SLICES_PER_FRAME) {
                if (slice >= NOISE) return@repeat
                GLES30.glFramebufferTextureLayer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, noise, 0, slice)
                p.f("uLayer", slice.toFloat())
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
                slice++
            }
            if (slice >= NOISE) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, noise); GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_3D)
                GLES30.glDeleteFramebuffers(1, intArrayOf(noiseFbo), 0); GLES30.glDeleteProgram(p.id); pNoise = null
            }
        }

        // ------------------------------------------------------------------ frame

        override fun onDrawFrame(gl: GL10?) {
            var now = System.nanoTime()
            // Cap near 60 fps on 90/120 Hz screens.
            val since = now - last
            if (since in 1 until FRAME_NS) {
                try { Thread.sleep((FRAME_NS - since) / 1_000_000L) } catch (_: InterruptedException) {}
                now = System.nanoTime()
            }
            var dt = (now - last) / 1e9f; last = now
            if (dt <= 0f || dt > 0.25f) dt = sdt        // back from a pause: no jump in time
            sdt += (min(dt, 0.05f) - sdt) * 0.12f
            if (!ok || slice < NOISE) {
                if (ok) makeNoise()
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glViewport(0, 0, W, H)
                GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                return
            }
            // The sound follows the real clock, the motion a smoothed one.
            listen(min(dt, 0.05f), now)
            step(sdt)
            render()
            adapt(dt)
        }

        private fun listen(dt: Float, now: Long) {
            val got = playing() && SpectrumAnalyzer.read(raw, AHEAD_US)
            if (got) lastLive = now else raw.fill(0f)
            // Short gaps (seek, next track) do not count as silence.
            val live = playing() && lastLive != 0L && now - lastLive < 500_000_000L
            a.update(raw, live, oGain.mix(1f, tuning.audioGain, dt), dt)
        }

        private fun adapt(dt: Float) {
            ema += (dt - ema) * 0.05f
            cooldown -= dt
            if (cooldown > 0f) return
            when {
                ema > 1f / 50 -> { slowFor += dt; goodFor = 0f }
                ema < 1f / 57 -> { goodFor += dt; slowFor = 0f }
                else -> { slowFor = 0f; goodFor = 0f }
            }
            if (slowFor > 1.5f && ti > 0) { ti--; ceiling = ti; ema = 1f / 55; retier() }
            else if (goodFor > 5f && ti < ceiling) { ti++; retier() }
        }

        private fun retier() { slowFor = 0f; goodFor = 0f; cooldown = 2.5f; sizeTargets() }

        private fun tunnel(z: Double, o: FloatArray) {
            val k = 2 * PI / PERIOD
            o[0] = (sin(z * k * 11) * path[0] + sin(z * k * 27 + 1.3) * path[1]).toFloat()
            o[1] = (cos(z * k * 8) * path[2] + sin(z * k * 21 + 0.7) * path[3]).toFloat()
        }

        private fun step(dt: Float) {
            val tn = tuning
            time += dt
            dir.lock(tn.phase)
            dir.update(dt * oTempo.mix(1f, tn.tempo, dt), a.energy * a.presence)
            val calm = 0.72f + 0.28f * a.presence

            val lookTo = if (tn.soft) 0f else 1f
            vividRaw += (lookTo - vividRaw) * (1f - exp(-dt / 0.45f))
            if (abs(lookTo - vividRaw) < 5e-3f) vividRaw = lookTo
            vivid = vividRaw * vividRaw * (3f - 2f * vividRaw)

            // Every beat pushes the flight forward; all clocks add up rates, so nothing ever jumps.
            speed = dir[K.speed] * mixv(1f, 1.35f) * calm * (0.8f + 0.7f * a.bass + 1.3f * a.beat)
            inflow = dir[K.inflow] * (0.7f + 0.5f * a.bass + 0.7f * a.beat)
            rotRate = dir[K.twist] * speed + dir[K.spin] * calm * (1f + 1.2f * a.mid + 1.5f * a.beat)
            travel += speed * dt; flow += inflow * dt; rot += rotRate * dt
            evo += dt * dir[K.evoRate] * (0.7f + 0.3f * calm) * (1f + 1.6f * a.mid) * oDrift.mix(1f, tn.drift, dt)
            pulseClock += dt * (1f + 1.6f * a.bass + 3f * a.beat)
            frame++

            camZ = wrap(travel, PERIOD)
            val c = dir[K.curve]
            path[0] = c * 1.7f; path[1] = c * 0.55f; path[2] = c * 1.3f; path[3] = c * 0.5f
            roll = dir[K.roll] * (vnoise(time * 0.045 + 3.1) * 0.75f + vnoise(time * 0.12 + 9.7) * 0.25f) + 0.12f * sin(rot * 0.13).toFloat()
            tunnel(camZ.toDouble(), p0); tunnel(camZ + 8.0, p1)
            lookX = dir[K.lookFollow] * (p1[0] - p0[0]) / 8f + dir[K.wander] * vnoise(time * 0.06 + 21.0)
            lookY = dir[K.lookFollow] * (p1[1] - p0[1]) / 8f + dir[K.wander] * vnoise(time * 0.06 + 57.0)
            // Focal punch: the picture kicks outward on a bass hit. The panel's angle keeps the kick.
            val auto = dir[K.focal]
            val autoDeg = 2f * atan(1f / auto) * DEG
            focal = 1f / tan(oFov.mix(autoDeg, tn.fov, dt) / DEG / 2f) * (1f + 0.07f * a.beat)
            planeAngle = dir[K.planeAngle] + 0.14f * dir[K.planar] * vnoise(time * 0.035 + 91.0) - wrap(rot, 2 * PI)

            bokehSize = oBokeh.mix(1f, tn.bokehSize, dt)
            bokehOpacity = oOpac.mix(0.85f, tn.bokehOpacity, dt)
            bloomThr = oThr.mix(0.95f, tn.bloomThreshold, dt)
            bloom = oBloom.mix(dir[K.bloom] * mixv(1f, 1.3f), tn.bloomStrength, dt) * (0.85f + 0.3f * a.bass + 0.65f * a.beat)
            exposure = oExp.mix(dir[K.exposure] * mixv(1f, 1.12f), tn.exposure, dt) * (0.95f + 0.16f * a.beat)
        }

        private fun shared(p: Prog) {
            p.f("uPathA", path[0], path[1], path[2], path[3])
            p.f("uTwist", dir[K.twist]); p.f("uRot", wrap(rot, 2 * PI)); p.f("uShear", dir[K.shear])
            p.f("uFunnel", dir[K.funnel]); p.f("uFunnelLen", dir[K.funnelLen])
            p.f("uLook", lookX, lookY); p.f("uRoll", roll); p.f("uFocal", focal); p.f("uCamZ", camZ); p.f("uOut", out)
            p.f("uPlanar", dir[K.planar]); p.f("uPlaneGap", dir[K.gap]); p.f("uPlaneAngle", planeAngle); p.f("uPlaneOffset", dir[K.planeOffset])
            p.f("uBokehSize", bokehSize); p.f("uBokehOpacity", bokehOpacity); p.f("uBokehCap", 0.018f); p.f("uBokehNear", 0.25f, 1.8f)
            p.f("uBokehCeil", max(0.05f, bloomThr * 0.72f)); p.f("uVivid", vivid)
            // Gas values that dust and ribbons follow too.
            p.f("uRadius", dir[K.radius] * (1f + 0.10f * a.beat)); p.f("uXY", dir[K.xy] * mixv(1f, 1.3f))
            p.f("uHueC", dir[K.hueC] + 0.04f * vnoise(time * 0.03 + 77)); p.f("uHueS", dir[K.hueS])
            p.f("uFlowZ", wrap(flow, PERIOD)); p.f("uD0", fr(evo * 0.011), fr(-evo * 0.008), fr(evo * 0.019))
        }

        private fun full() { GLES30.glBindVertexArray(0); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) }

        private fun render() {
            val tier = TIERS[ti]
            val light = dir[K.light] * (0.6f + 0.8f * a.bass + 1.2f * a.beat)
            val lh = 0.5f + 0.5f * sin((dir[K.hueC] + 0.2f) * TAU)
            val lg = 0.78f + 0.06f * lh; val lb = 0.58f + 0.3f * lh
            val v3 = GLES30.GL_TEXTURE_3D
            GLES30.glDisable(GLES30.GL_BLEND)

            // 1. Gas, in a small buffer.
            val breath = dir[K.breath] * (vnoise(time * 0.085 + 40) * 0.8f + 0.2f * sin(time * 0.52).toFloat())
            gas.bind()
            pGas.run {
                use(); shared(this); tex("uNoise", 0, noise, v3)
                f("uRes", gas.w.toFloat(), gas.h.toFloat()); i("uSteps", tier.steps); f("uShadow", tier.shadow); f("uFrame", (frame % 10000).toFloat())
                f("uD1", fr(-evo * 0.006), fr(evo * 0.009), fr(evo * 0.013)); f("uD2", fr(evo * 0.031), fr(evo * 0.022), fr(-evo * 0.04))
                f("uShell", dir[K.shell]); f("uDensity", dir[K.density] * (1f + 0.7f * breath) * (1f + 0.2f * a.bass)); f("uThr", dir[K.thr] - 0.035f * breath)
                f("uKnee", dir[K.knee]); f("uWarpAmt", dir[K.warp] * (0.75f + 0.75f * a.mid)); f("uDetail", dir[K.detail] * (0.8f + 0.5f * a.high))
                f("uWisp", dir[K.wisp] * (0.8f + 0.5f * a.high)); f("uDust", dir[K.dust]); f("uBand", dir[K.band]); f("uBandPhase", wrap(evo * 0.35, 2 * PI))
                f("uHueR", dir[K.hueR]); f("uCoreGold", dir[K.coreGold]); f("uFog", dir[K.fog]); f("uNear", dir[K.near])
                f("uSpectrum", dir[K.spectrum]); f("uSideHue", dir[K.sideHue]); f("uVeins", dir[K.veins] * vivid * (0.7f + 0.6f * a.high + 1.1f * a.snap))
                f("uGlow", dir[K.glow] * mixv(1f, 0.7f)); f("uPulse", 0f); f("uLight", light * mixv(1f, 0.3f)); f("uLightCol", 1f, lg, lb)
                full()
            }

            // 2. Temporal filter: this frame blended with the last one, moved along with the camera.
            val write = acc[accIdx]; val read = acc[1 - accIdx]; accIdx = 1 - accIdx
            val loose = ((speed - 4f) / 10f).coerceIn(0f, 1f)
            write.bind()
            pAccum.run {
                use(); tex("uCur", 0, gas.tex); tex("uPrev", 1, read.tex)
                f("uRes", gas.w.toFloat(), gas.h.toFloat())
                f("uHist", if (fresh) 0f else (0.84f + 0.07f * loose - 0.12f * min(1f, a.beat)).pow(sdt * 60f))
                f("uApproach", ((travel - pTravel) - (flow - pFlow)).toFloat())
                f("uShellR", dir[K.radius] * (1f - 0.35f * dir[K.funnel]) * (1f - dir[K.planar]) + max(dir[K.gap], 0.8f) * dir[K.planar])
                f("uDRot", (rot - pRot).toFloat()); f("uLoose", loose); f("uTent", mixv(1f, 0.7f))
                f("uCamCur", roll, focal, lookX, lookY); f("uCamPrev", pRoll, pFocal, pLx, pLy)
                full()
            }
            fresh = false
            pRoll = roll; pFocal = focal; pLx = lookX; pLy = lookY; pTravel = travel; pFlow = flow; pRot = rot

            // 3. Scene: backdrop + gas + central light, then ribbons and particles added on top.
            val sw = scene.w.toFloat(); val sh = scene.h.toFloat()
            scene.bind()
            pComp.run {
                use(); tex("uNeb", 0, write.tex); tex("uNoise", 1, noise, v3)
                f("uRes", sw, sh); f("uNebRes", gas.w.toFloat(), gas.h.toFloat())
                val cr = cos(roll); val sr = sin(roll); val cx = -lookX * focal; val cy = -lookY * focal
                f("uCenter", cr * cx - sr * cy, sr * cx + cr * cy)
                f("uBlur", min(0.05f, dir[K.blur] * (speed / 16f))); f("uLight", light * mixv(1f, 0.35f)); f("uLightCol", 1f, lg, lb)
                f("uGasGain", 0.82f + 0.28f * a.bass + 0.6f * a.beat)
                f("uHaze", dir[K.haze] * (0.9f + 0.5f * a.beat)); f("uHazeHue", dir[K.hazeHue] + 0.05f * vnoise(time * 0.02 + 5))
                f("uHazeRot", wrap(rot * 0.5 + roll, 2 * PI)); f("uHazeZ", fr(time * 0.0021))
                f("uCoreDark", max(dir[K.coreDark], 0.3f * vividRaw)); f("uRing", dir[K.ring] * (0.7f + 0.5f * a.bass + 0.9f * a.beat))
                f("uOut", out); f("uSharpen", 0f)
                full()
            }
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            val px = min(sw, sh) / 720f
            val ribbons = dir[K.ribbons] * (0.65f + 0.45f * a.bass + 0.8f * a.beat + 0.9f * dir[K.jag] * a.snap)
            if (ribbons > 0.002f) pRibbon.run {
                use(); shared(this)
                f("uTravelMod", wrap(travel, RIBBON_WIN.toDouble())); f("uFlowMod", wrap(flow, RIBBON_WIN.toDouble())); f("uWin", RIBBON_WIN)
                f("uRes", sw, sh); f("uAmount", ribbons); f("uHelix", dir[K.helix]); f("uUndulate", dir[K.undulate] * (1f + 0.7f * a.mid))
                f("uEvo", wrap(evo * 4, 600.0)); f("uFlowPhase", wrap(pulseClock * 8, 600.0)); f("uSegH", 1f / RIBBON_SEGS)
                f("uMaxPx", max(4f, 18f * px * tier.maxPx)); f("uFar", min(42f, dir[K.ribbonFar])); f("uWidth", dir[K.ribbonWidth] * (1f + 0.35f * a.beat)); f("uJag", dir[K.jag])
                GLES30.glBindVertexArray(vaos[LAYERS.size])
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, (RIBBON_SEGS + 1) * 2, (RIBBONS * tier.ribbons).toInt())
            }
            var bound: Prog? = null
            LAYERS.forEachIndexed { i, l ->
                val p = if (l.segs == 1) pDot else pStreak
                if (p !== bound) { p.use(); shared(p); p.tex("uNoise", 0, noise, v3); p.f("uRes", sw, sh); p.f("uTime", wrap(time, 600.0)); bound = p }
                drawLayer(p, i, l, tier, px)
            }
            GLES30.glDisable(GLES30.GL_BLEND)

            // 4. Bloom.
            if (hdr) bloomPass()

            // 5. Grade, straight to the screen.
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glViewport(0, 0, W, H)
            pFinal.run {
                use(); tex("tDiffuse", 0, scene.tex); tex("tBloom", 1, if (hdr) bloomOut.tex else black)
                m3("uHue", hueMat); f("uExposure", exposure); f("uSat", dir[K.sat] * mixv(1f, 1.22f)); f("uVignette", 0.42f); f("uCA", 0.0012f + 0.004f * a.beat)
                f("uIn", 1f / out); f("uHuePreserve", mixv(0.42f, 0.55f)); f("uContrast", 0.3f * vividRaw); f("uVibrance", 0.35f * vividRaw)
                f("uRes", W.toFloat(), H.toFloat())
                full()
            }
        }

        private fun drawLayer(p: Prog, i: Int, l: Layer, tier: Tier, px: Float) {
            val dust = l.name == "dust"; val stars = l.name == "stars"; val streaks = l.name == "streaks"
            val amount = when {
                stars -> dir[K.stars] * mixv(1f, 1.6f) * (0.75f + 0.5f * a.high + 0.7f * a.snap)
                dust -> dir[K.glitter] * mixv(1f, 3f) * (0.7f + 0.5f * a.high + 0.9f * a.snap)
                streaks -> max(dir[K.streaks], 0.3f * vividRaw) * (0.55f + 0.6f * a.bass + 1.3f * a.beat)
                else -> dir[K.motes] * mixv(1f, 0.7f) * (0.9f + 0.4f * a.beat)
            }
            if (amount < 0.002f) return
            val sh = 0.03f * dir[K.trail] * l.trail * (if (dust) mixv(1f, 2.5f) else 1f)
            p.f("uLen", l.len); p.f("uTravelMod", wrap(travel, l.len.toDouble() * SPEED_QUANT)); p.f("uFlowMod", wrap(flow, l.len.toDouble()))
            p.f("uCamTrail", speed * sh); p.f("uFlowTrail", inflow * sh); p.f("uRotTrail", rotRate * sh)
            p.f("uAmount", amount); p.f("uHigh", min(1.5f, a.high + 0.6f * a.snap)); p.f("uHighGain", l.highGain)
            p.f("uMaxPx", max(2f, l.maxPx * px * tier.maxPx)); p.f("uCentre", if (dust || stars) mixv(l.centre, 0.015f) else l.centre)
            p.f("uCoreDark", dir[K.coreDark]); p.f("uFarFade", l.farFade); p.f("uAperture", dir[K.aperture] * mixv(1f, 0.6f)); p.f("uFocus", dir[K.focus])
            p.f("uMinCoc", l.minCoc); p.f("uGasGlitter", l.glitter); p.f("uColorMode", l.colorMode)
            p.f("uSizeMul", (if (dust || streaks) mixv(1f, 1.5f) else 1f) * (1f + 0.25f * (if (streaks) a.beat else a.snap)))
            val n = l.count * (if (l.name == "motes") 1f else tier.particles) * mixv(l.softFrac, 1f)
            GLES30.glBindVertexArray(vaos[i])
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, (l.segs + 1) * 2, max(1, n.toInt()))
        }

        private fun bloomPass() {
            mips[0].bind()
            pHigh.run { use(); tex("tx", 0, scene.tex); f("uTh", bloomThr); f("uKnee", 0.45f); full() }
            pBlur.use()
            for (i in 0..4) {
                val k = KERNELS[i]
                val m = mips[i]; val t = tmps[i]
                pBlur.i("uN", k.ow.size / 2); pBlur.f("uW0", k.w0); pBlur.v2("uOW", k.ow.size / 2, k.ow)
                // The first size blurs its own bright parts, each further one the size before it.
                t.bind(); pBlur.tex("tx", 0, if (i == 0) m.tex else mips[i - 1].tex); pBlur.f("uDir", 1f / m.w, 0f); full()
                m.bind(); pBlur.tex("tx", 0, t.tex); pBlur.f("uDir", 0f, 1f / m.h); full()
            }
            bloomOut.bind()
            pComb.run {
                use(); for (i in 0..4) tex(BLOOM_NAMES[i], i, mips[i].tex)
                f("uStrength", bloom); f("uRadius", 0.68f); full()
            }
        }
    }

    /** Gaussian weights, two taps per texture read. */
    internal class Kernel(radius: Int) {
        val w0: Float
        val ow: FloatArray
        init {
            val s = radius / 3f
            val g = FloatArray(radius + 1) { if (it < radius) exp(-0.5f * it * it / (s * s)) else 0f }
            val sum = g[0] + 2f * g.drop(1).sum()
            w0 = g[0] / sum
            val l = ArrayList<Float>()
            for (i in 1 until radius step 2) {
                val a = g[i]; val b = g[i + 1]
                l += (i * a + (i + 1) * b) / (a + b); l += (a + b) / sum
            }
            ow = l.toFloatArray()
        }
    }

    companion object {
        /** False on the rare phone without OpenGL ES 3. */
        fun supported(ctx: Context): Boolean =
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.deviceConfigurationInfo?.let { it.reqGlEsVersion >= 0x30000 } ?: false

        private const val TAG = "ConeNebulaV2"
        private const val TAU = 6.2831853f
        private const val DEG = 57.29578f
        private const val MAX_SHORT = 900f
        private const val FRAME_NS = 15_500_000L
        private const val AHEAD_US = 35_000L        // about two frames: drawing + display
        private const val NOISE = 128
        private const val SLICES_PER_FRAME = 8
        private const val PERIOD = 1600.0           // the world repeats seamlessly after this distance
        private const val SPEED_QUANT = 20
        private const val STREAK_SEGS = 10
        private const val RIBBONS = 40
        private const val RIBBON_SEGS = 160
        private const val RIBBON_WIN = 72f
        private val COLOR0 = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
        private val BLOOM_NAMES = arrayOf("b0", "b1", "b2", "b3", "b4")
        private val KERNELS = arrayOf(Kernel(6), Kernel(10), Kernel(14), Kernel(18), Kernel(22))

        private val TIERS = arrayOf(
            Tier(400, 0.30f, 26, 0f, 0.35f, 0.5f, 0.55f),
            Tier(480, 0.36f, 32, 0f, 0.5f, 0.65f, 0.7f),
            Tier(560, 0.42f, 38, 1f, 0.7f, 0.8f, 0.85f),
            Tier(640, 0.48f, 44, 1f, 0.85f, 1f, 1f),
            Tier(720, 0.55f, 52, 1f, 1f, 1f, 1f),
        )

        private val LAYERS = arrayOf(
            // Far stars.
            Layer("stars", 1, 9000, 160f, 9f, 85f, 0.7f, 0.05f..0.17f, 0.18f..1f, 0.05f, 1f..1f, 0.5f, 3f, 1f, 0.5f, 0f, softFrac = 0.55f),
            // Dust inside the gas.
            Layer("dust", 1, 36000, 36f, 0.9f, 6.2f, 0.9f, 0.006f..0.02f, 0.35f..1.6f, 0.07f, 0.85f..1.15f, 1.1f, 12f, 0.45f, 0.1f, 1f,
                glitter = 1f, farFade = 0.45f, softFrac = 0.5f),
            // Soft discs close to the lens.
            Layer("motes", 1, 240, 9f, 0.25f, 2.6f, 0.6f, 0.01f..0.03f, 0.14f..0.42f, 0f, 0.6f..0.9f, 0.3f, 14f, 0.2f, 0.6f, 1f, minCoc = 3f),
            // Curved light trails.
            Layer("streaks", STREAK_SEGS, 2400, 50f, 0.7f, 7f, 0.75f, 0.008f..0.022f, 1.6f..5f, 0.08f, 1f..1.8f, 0.8f, 4f, 1f, 0.12f, 2f,
                glitter = 0.4f, softFrac = 0.67f),
        )

        private fun wrap(x: Double, p: Double): Float = (x - floor(x / p) * p).toFloat()
        private fun fr(x: Double): Float = (x - floor(x)).toFloat()
    }
}
