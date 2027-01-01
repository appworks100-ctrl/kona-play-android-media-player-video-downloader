package com.kona.mediadownloader

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.kona.mediadownloader.ConeNebulaV2GlView.Kernel
import com.kona.mediadownloader.ConeNebulaV2GlView.Prog
import com.kona.mediadownloader.ConeNebulaV2GlView.Target
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * "Cosmic Horizon" (GPU): an endless flight toward a glowing horizon, between a sky of stars and a plane
 * of golden dust. Native OpenGL ES 3.0 version of the owner's Cosmic-Horizon v1.0 (no three.js, no WebView,
 * no new library). The horizon line is the spectrum, beats push the ship and send waves over the plane.
 *
 * Sound is read on the GL thread from [SpectrumAnalyzer], a little ahead of the speaker to make up for the
 * time a frame needs to reach the screen. Quality is automatic: five steps, lowered when frames take too
 * long; a step that failed is not tried again. Frames are capped near 60 a second.
 */
@SuppressLint("ViewConstructor")
class CosmicHorizonGlView(context: Context, private val playing: () -> Boolean) : GLSurfaceView(context) {

    /** Values of the parameter panel, 1 = as designed. */
    data class Tuning(
        val audioGain: Float = 1f, val sway: Float = 1f, val approach: Float = 1f, val rush: Float = 1f,
        val glow: Float = 1f, val dust: Float = 1f, val exposure: Float = 1f,
    )

    @Volatile var tuning = Tuning()
    @Volatile private var hueMat = ConeNebulaGlView.hueMat3(0f)

    /** Rotates the blue and violet light by [deg] degrees toward the app theme colour (0 = original design). */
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

    /** One quality step. [short]: short side of the scene in px; [aniso]: sharpness of the star field into the distance. */
    private class Tier(val short: Int, val particles: Float, val aniso: Float)

    private class Loader { @Volatile var field: CosmicField? = null }

    private inner class Rend : Renderer {
        private lateinit var pBack: Prog
        private lateinit var pStreak: Prog
        private lateinit var pHigh: Prog
        private lateinit var pBlur: Prog
        private lateinit var pComb: Prog
        private lateinit var pFinal: Prog
        private var ok = false
        private var loader = Loader()
        private var loaded = false
        private var hdr = true
        private var out = 1f                       // brightness pre-scale of 8-bit targets
        private var maxAniso = 1f
        private var noise = 0; private var stars = 0; private var spectrum = 0; private var wave = 0; private var black = 0
        private val vaos = IntArray(CosmicField.LAYERS.size)
        private var scene = Target()
        private var mips = Array(5) { Target() }
        private var tmps = Array(5) { Target() }
        private var bloomOut = Target()
        private var W = 1; private var H = 1

        // Quality
        private var ti = 2
        private var ceiling = TIERS.lastIndex
        private var ema = 1f / 60; private var slowFor = 0f; private var goodFor = 0f; private var cooldown = 3f

        // Motion
        private val a = CosmicAudio()
        private val ship = CosmicShip(Random(System.nanoTime()))
        private val db = FloatArray(SpectrumAnalyzer.BANDS + 1)
        private var lastLive = 0L
        private var last = 0L
        private var sdt = 1f / 60
        private var time = 0.0
        private var appear = 0f
        private var glow = 1f; private var dust = 1f; private var exposure = 1f; private var gain = 1f
        private val waveLog = FloatArray(WAVE)
        private var waveClock = 0f
        private val waveBytes = ByteBuffer.allocateDirect(WAVE)
        private val specBytes = ByteBuffer.allocateDirect(SpectrumAnalyzer.BANDS)
        private val cam = FloatArray(9)
        private var baseFocal = 1f; private var basePitch = 0.13f; private var focal = 1f

        // ------------------------------------------------------------------ setup

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // A new context: everything of the old one is gone.
            scene = Target(); bloomOut = Target(); mips = Array(5) { Target() }; tmps = Array(5) { Target() }
            GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_CULL_FACE); GLES30.glDisable(GLES30.GL_DITHER)
            loaded = false; appear = 0f
            ok = runCatching { build() }.onFailure { Log.e(TAG, "setup failed", it) }.isSuccess
            if (ok) {
                val l = Loader(); loader = l
                thread(name = "cosmic-field", priority = Thread.NORM_PRIORITY - 1) {
                    runCatching { l.field = CosmicField() }.onFailure { Log.e(TAG, "star field failed", it) }
                }
            }
            last = System.nanoTime()
        }

        private fun build() {
            val s = CosmicHorizonShaders; val c = ConeNebulaV2Shaders
            pBack = link(c.FULL_V, s.COMMON + s.BACK_F)
            pStreak = link(s.COMMON + s.STREAK_V, s.STREAK_F)
            pHigh = link(c.FULL_V, c.HIGH_F)
            pBlur = link(c.FULL_V, c.BLUR_F)
            pComb = link(c.FULL_V, s.COMBINE_F)
            pFinal = link(c.FULL_V, s.FINAL_F)

            // Half-float targets need a (nearly universal) extension; without it: 8 bits and no bloom.
            val probe = Target().apply { size(4, 4, true) }
            hdr = probe.complete(); probe.delete()
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
            out = if (hdr) 1f else 0.4f
            maxAniso = 1f
            if (GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().contains("texture_filter_anisotropic")) {
                val f = FloatArray(1); GLES30.glGetFloatv(GLES11Ext.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, f, 0); maxAniso = max(1f, f[0])
            }

            val t = IntArray(5)
            GLES30.glGenTextures(5, t, 0)
            noise = t[0]; stars = t[1]; spectrum = t[2]; wave = t[3]; black = t[4]
            line(spectrum, SpectrumAnalyzer.BANDS); line(wave, WAVE)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, black)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4))
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        }

        private fun link(v: String, f: String): Prog {
            fun sh(type: Int, src: String): Int {
                val s = GLES30.glCreateShader(type)
                GLES30.glShaderSource(s, "#version 300 es\n" + ConeNebulaV2Shaders.PRE + src); GLES30.glCompileShader(s)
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

        /** One row of single-byte values, refreshed every frame. */
        private fun line(tex: Int, width: Int) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_R8, width, 1)
            for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_LINEAR)
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
        }

        private fun tile(tex: Int, size: Int, data: ByteBuffer) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, size, size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_REPEAT)
        }

        private fun attrib(loc: Int, comps: Int, data: FloatBuffer, perInstance: Boolean) {
            val b = IntArray(1); GLES30.glGenBuffers(1, b, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, b[0])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.capacity() * 4, data, GLES30.GL_STATIC_DRAW)
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, comps, GLES30.GL_FLOAT, false, 0, 0)
            if (perInstance) GLES30.glVertexAttribDivisor(loc, 1)
        }

        private fun upload(f: CosmicField) {
            tile(noise, CosmicField.NOISE, f.noise); tile(stars, CosmicField.STARS, f.stars)
            GLES30.glGenVertexArrays(vaos.size, vaos, 0)
            val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
                .apply { put(floatArrayOf(0f, -1f, 1f, -1f, 0f, 1f, 1f, 1f)); position(0) }
            for (i in vaos.indices) {
                GLES30.glBindVertexArray(vaos[i])
                attrib(0, 2, corners, false); attrib(1, 4, f.seedA[i], true); attrib(2, 3, f.seedB[i], true)
            }
            GLES30.glBindVertexArray(0)
            sharpness()
        }

        private fun sharpness() {
            if (maxAniso <= 1f) return
            for (t in intArrayOf(noise, stars)) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t)
                GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, GLES11Ext.GL_TEXTURE_MAX_ANISOTROPY_EXT, min(maxAniso, TIERS[ti].aniso))
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            W = max(1, width); H = max(1, height)
            // Upright phone: a longer lens, so the horizon and its glow keep their weight.
            val tall = ((H.toFloat() / W - 0.8f) / 0.9f).coerceIn(0f, 1f)
            baseFocal = 1f + 0.35f * tall
            basePitch = 0.13f - 0.05f * tall
            if (ok) sizeTargets()
        }

        private fun sizeTargets() {
            val k = min(1f, TIERS[ti].short / min(W, H).toFloat())
            scene.size(max(16, (W * k).toInt()), max(16, (H * k).toInt()), hdr)
            if (hdr) {
                var bw = scene.w; var bh = scene.h
                for (i in 0..4) {
                    bw = max(1, bw / 2); bh = max(1, bh / 2)
                    mips[i].size(bw, bh, true); tmps[i].size(bw, bh, true)
                }
                bloomOut.size(mips[0].w, mips[0].h, true)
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
            if (ok && !loaded) loader.field?.let { f ->
                ok = runCatching { upload(f) }.onFailure { Log.e(TAG, "upload failed", it) }.isSuccess
                loaded = ok; loader = Loader()
            }
            if (!ok || !loaded) {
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
            val on = playing()
            if (on && SpectrumAnalyzer.readDb(db, AHEAD_US)) lastLive = now
            // Short gaps (seek, next track) keep the last sound for a moment.
            val live = on && lastLive != 0L && now - lastLive < 250_000_000L
            gain += (tuning.audioGain - gain) * (1f - exp(-dt / 0.2f))
            a.update(db, live, gain, dt)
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

        private fun retier() { slowFor = 0f; goodFor = 0f; cooldown = 2.5f; sizeTargets(); sharpness() }

        private fun step(dt: Float) {
            val tn = tuning
            time += dt
            appear = min(1f, appear + dt / 0.9f)
            ship.sway = tn.sway; ship.approach = tn.approach; ship.rush = tn.rush
            ship.update(dt, a)
            val k = min(1f, dt * 5f)
            glow += (tn.glow - glow) * k; dust += (tn.dust - dust) * k; exposure += (tn.exposure - exposure) * k

            // Beats travel over the plane, from the horizon to the ship in 1.9 s.
            val pulse = ((a.beat - 0.12f) * 0.95f).coerceIn(0f, 1f)
            waveClock += dt
            while (waveClock >= WAVE_STEP) {
                waveClock -= WAVE_STEP
                System.arraycopy(waveLog, 0, waveLog, 1, WAVE - 1)
                waveLog[0] += (pulse - waveLog[0]) * 0.35f
            }
            for (i in 0 until WAVE) waveBytes.put(i, (waveLog[i] * 255f).toInt().toByte())
            for (i in 0 until SpectrumAnalyzer.BANDS) specBytes.put(i, (min(1f, a.spectrum[i] / 1.5f) * 255f).toInt().toByte())

            // Camera: columns are right, up, forward (turn, then tilt, then roll).
            focal = baseFocal * ship.focalMul
            val rx = -(ship.pitch + basePitch / focal)
            val ca = cos(rx); val sa = sin(rx); val cb = cos(ship.yaw); val sb = sin(ship.yaw); val cr = cos(ship.roll); val sr = sin(ship.roll)
            cam[0] = cb * cr + sb * sr * sa; cam[1] = ca * sr; cam[2] = cb * sr * sa - sb * cr
            cam[3] = sb * cr * sa - cb * sr; cam[4] = ca * cr; cam[5] = sb * sr + cb * cr * sa
            cam[6] = ca * sb; cam[7] = -sa; cam[8] = ca * cb
        }

        private fun shared(p: Prog) {
            p.use()
            p.m3("uCam", cam); p.m3("uHue", hueMat); p.f("uShip", ship.x, ship.y); p.f("uFocal", focal)
            p.f("uTravel", wrap(ship.travel, PERIOD)); p.f("uTime", wrap(time, 4000.0))
            p.f("uBass", a.bass); p.f("uMid", a.mid); p.f("uHigh", a.high); p.f("uBeat", a.beat); p.f("uEnergy", a.energy)
            p.f("uMood", vnoise(time * 0.022 + 4.5)); p.f("uRes", scene.w.toFloat(), scene.h.toFloat()); p.f("uOut", out)
            p.tex("uNoise", 0, noise); p.tex("uWave", 1, wave)
        }

        private fun row(tex: Int, width: Int, data: ByteBuffer) {
            data.position(0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, width, 1, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, data)
        }

        private fun full() { GLES30.glBindVertexArray(0); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) }

        private fun render() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            row(spectrum, SpectrumAnalyzer.BANDS, specBytes); row(wave, WAVE, waveBytes)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)

            // 1. Sky, plane, horizon and glow.
            GLES30.glDisable(GLES30.GL_BLEND)
            scene.bind()
            shared(pBack)
            pBack.tex("uStars", 2, stars); pBack.tex("uSpectrum", 3, spectrum)
            pBack.f("uBlurZ", ship.speed * 0.009f); pBack.f("uGlow", glow); pBack.f("uDust", dust)
            full()

            // 2. Streaks, added on top.
            GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            shared(pStreak)
            CosmicField.LAYERS.forEachIndexed { i, l ->
                pStreak.f("uLen", l.len); pStreak.f("uLayerTravel", wrap(ship.travel, l.len.toDouble()))
                pStreak.f("uTrail", ship.speed * (if (l.kind == 2) 0.022f else 0.018f)); pStreak.f("uKind", l.kind.toFloat())
                GLES30.glBindVertexArray(vaos[i])
                GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, (l.count * TIERS[ti].particles).toInt())
            }
            GLES30.glDisable(GLES30.GL_BLEND)

            // 3. Bloom, then the grade straight to the screen.
            if (hdr) bloomPass()
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glViewport(0, 0, W, H)
            pFinal.run {
                use(); tex("tDiffuse", 0, scene.tex); tex("tBloom", 1, if (hdr) bloomOut.tex else black)
                f("uExposure", exposure * (1f + 0.06f * a.energy) * appear * appear)
                f("uSat", 1.14f); f("uVignette", 0.35f); f("uCA", 0.0012f); f("uIn", 1f / out)
                f("uHuePreserve", 0.42f); f("uContrast", 0.18f); f("uVibrance", 0f); f("uRes", W.toFloat(), H.toFloat())
                full()
            }
        }

        private fun bloomPass() {
            mips[0].bind()
            pHigh.run { use(); tex("tx", 0, scene.tex); f("uTh", 1.1f); f("uKnee", 0.5f); full() }
            pBlur.use()
            for (i in 0..4) {
                val k = KERNELS[i]; val m = mips[i]; val t = tmps[i]
                pBlur.i("uN", k.ow.size / 2); pBlur.f("uW0", k.w0); pBlur.v2("uOW", k.ow.size / 2, k.ow)
                t.bind(); pBlur.tex("tx", 0, if (i == 0) m.tex else mips[i - 1].tex); pBlur.f("uDir", 1f / m.w, 0f); full()
                m.bind(); pBlur.tex("tx", 0, t.tex); pBlur.f("uDir", 0f, 1f / m.h); full()
            }
            bloomOut.bind()
            pComb.run {
                use(); for (i in 0..4) tex(BLOOM_NAMES[i], i, mips[i].tex)
                f("uStrength", 0.24f + 0.06f * a.beat); f("uRadius", 0.5f); full()
            }
        }
    }

    private companion object {
        const val TAG = "CosmicHorizon"
        const val MAX_SHORT = 900f
        const val FRAME_NS = 15_500_000L
        const val AHEAD_US = 35_000L        // about two frames: drawing + display
        const val PERIOD = 1536.0           // the world repeats seamlessly after this distance
        const val WAVE = 256
        const val WAVE_STEP = 1.9f / WAVE
        val BLOOM_NAMES = arrayOf("b0", "b1", "b2", "b3", "b4")
        val KERNELS = arrayOf(Kernel(6), Kernel(10), Kernel(14), Kernel(18), Kernel(22))
        val TIERS = arrayOf(
            Tier(400, 0.45f, 4f),
            Tier(500, 0.6f, 8f),
            Tier(600, 0.8f, 8f),
            Tier(720, 1f, 16f),
            Tier(900, 1f, 16f),
        )

        fun wrap(x: Double, p: Double): Float = (x - floor(x / p) * p).toFloat()
    }
}
