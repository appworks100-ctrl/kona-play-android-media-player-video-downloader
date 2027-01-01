package com.kona.mediadownloader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.kona.mediadownloader.ConeNebulaV2GlView.Prog
import com.kona.mediadownloader.ConeNebulaV2GlView.Target
import com.kona.mediadownloader.playback.VizPack
import java.nio.ByteBuffer
import javax.microedition.khronos.opengles.GL10
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Draws a visualizer style added from a file ([VizPack]): its fragment shader into a texture, then that
 * texture to the screen with the theme tint. The shader gets the inputs listed in docs/VISUALIZER_FORMAT.md
 * (the names of the Shadertoy convention, plus ready-made sound values). GL thread only.
 */
internal class VizPackRenderer(private val pack: VizPack, shader: String) {
    private val prog: Prog
    private val copy: Prog
    private val sound: Int
    private val bars: Int
    private val picture: Int
    private var pictureW = 1
    private var pictureH = 1
    private val scene = Target()
    private val soundBytes = ByteBuffer.allocateDirect(SpectrumAnalyzer.WAVE * 2)
    private val barBytes = ByteBuffer.allocateDirect(SpectrumAnalyzer.BANDS)
    private var time = 0.0
    private var flow = 0.0
    private var frame = 0

    init {
        prog = link(ConeNebulaV2Shaders.FULL_V, HEAD + (if (pack.format >= 2) HEAD2 else "") + pack.params.joinToString("") { "uniform float ${it.uniform};\n" } + "#line 1\n" + shader + TAIL)
        copy = link(ConeNebulaV2Shaders.FULL_V, COPY)
        val t = IntArray(2); GLES30.glGenTextures(2, t, 0)
        sound = t[0]; bars = t[1]
        line(sound, SpectrumAnalyzer.WAVE, 2); line(bars, SpectrumAnalyzer.BANDS, 1)
        picture = if (pack.format >= 2) loadPicture() else 0
    }

    /** The background picture with its smaller copies, first row at the bottom as in GL; one black point when there is none. */
    private fun loadPicture(): Int {
        val bmp = if (pack.background == null) null else runCatching {
            android.graphics.BitmapFactory.decodeFile(pack.backgroundFile.path, android.graphics.BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
                inPremultiplied = false // transparency is ignored, so it must not darken the colours
            })
        }.getOrNull()
        val px: ByteBuffer
        if (bmp != null) {
            pictureW = bmp.width; pictureH = bmp.height
            px = ByteBuffer.allocateDirect(pictureW * pictureH * 4)
            bmp.copyPixelsToBuffer(px); bmp.recycle()
            val row = pictureW * 4; val a = ByteArray(row); val b = ByteArray(row)
            for (y in 0 until pictureH / 2) {
                val top = y * row; val low = (pictureH - 1 - y) * row
                px.position(top); px.get(a); px.position(low); px.get(b)
                px.position(top); px.put(b); px.position(low); px.put(a)
            }
        } else px = ByteBuffer.allocateDirect(4)
        px.position(0)
        val t = IntArray(1); GLES30.glGenTextures(1, t, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, pictureW, pictureH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
        return t[0]
    }

    private fun line(tex: Int, w: Int, h: Int) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_R8, w, h)
        for (p in intArrayOf(GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_TEXTURE_MAG_FILTER)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_LINEAR)
        for (p in intArrayOf(GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_TEXTURE_WRAP_T)) GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, p, GLES30.GL_CLAMP_TO_EDGE)
    }

    fun size(w: Int, h: Int) = scene.size(w, h, false)

    /**
     * One picture. [db]: levels of the analyzer; [wave]: the last samples (null = silence). [values]: one per
     * pack parameter. The result goes to the framebuffer [fbo] of [w] x [h].
     */
    fun draw(dt: Float, a: CosmicAudio, db: FloatArray?, wave: ByteArray?, values: FloatArray, hue: FloatArray, fade: Float, fbo: Int, w: Int, h: Int, thunder: Float = 0f) {
        time += dt; flow += dt * (0.5 + a.bass + 2.0 * a.thrust)
        for (i in 0 until SpectrumAnalyzer.WAVE) {
            // Even steps in Hz up to 12 kHz, from bands with even steps in pitch.
            var v = 0f
            if (db != null) {
                val x = POS[i]; val b = x.toInt().coerceIn(0, SpectrumAnalyzer.BANDS - 2); val f = (x - b).coerceIn(0f, 1f)
                v = (db[b] + (db[b + 1] - db[b]) * f - TILT[i] + 86f) / 70f
            }
            soundBytes.put(i, (v.coerceIn(0f, 1f) * 255f).toInt().toByte())
            soundBytes.put(SpectrumAnalyzer.WAVE + i, if (wave != null) wave[i] else 128.toByte())
        }
        for (i in 0 until SpectrumAnalyzer.BANDS) barBytes.put(i, (min(1f, a.spectrum[i] / 1.5f) * 255f).toInt().toByte())
        soundBytes.position(0); barBytes.position(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sound)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, SpectrumAnalyzer.WAVE, 2, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, soundBytes)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bars)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, SpectrumAnalyzer.BANDS, 1, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, barBytes)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)

        GLES30.glDisable(GLES30.GL_BLEND); GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_DITHER)
        GLES30.glBindVertexArray(0)
        scene.bind()
        prog.run {
            use(); f("iResolution", scene.w.toFloat(), scene.h.toFloat(), 1f)
            f("iTime", (time % 3600.0).toFloat()); f("iTimeDelta", dt); i("iFrame", frame++)
            f("uBass", a.bass); f("uMid", a.mid); f("uHigh", a.high); f("uBeat", a.beat); f("uEnergy", a.energy); f("uFlow", (flow % 3600.0).toFloat())
            pack.params.forEachIndexed { i, p -> f(p.uniform, values[i]) }
            tex("iChannel0", 0, sound); tex("iChannel1", 1, bars)
            if (pack.format >= 2) {
                tex("iChannel2", 2, picture); f("uThunder", thunder)
                f("iChannelResolution[0]", SpectrumAnalyzer.WAVE.toFloat(), 2f, 1f); f("iChannelResolution[1]", SpectrumAnalyzer.BANDS.toFloat(), 1f, 1f)
                f("iChannelResolution[2]", pictureW.toFloat(), pictureH.toFloat(), 1f)
            }
        }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo); GLES30.glViewport(0, 0, w, h)
        copy.run { use(); tex("t", 0, scene.tex); m3("hue", hue); f("fade", fade) }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    companion object {
        private const val HEAD = """out vec4 konaOut_;
uniform vec3 iResolution;
uniform float iTime, iTimeDelta;
uniform int iFrame;
uniform sampler2D iChannel0, iChannel1;
uniform float uBass, uMid, uHigh, uBeat, uEnergy, uFlow;
"""
        /** What format version 2 adds. */
        private const val HEAD2 = """uniform sampler2D iChannel2;
uniform vec3 iChannelResolution[3];
uniform float uThunder;
"""
        private const val TAIL = """
void main(){
  vec4 konaC_ = vec4(0.0, 0.0, 0.0, 1.0);
  mainImage(konaC_, gl_FragCoord.xy);
  konaOut_ = vec4(clamp(konaC_.rgb, 0.0, 1.0), 1.0);
}
"""
        private const val COPY = """in vec2 vUv; out vec4 o; uniform sampler2D t; uniform mat3 hue; uniform float fade;
void main(){ o = vec4(clamp(hue * texture(t, vUv).rgb, 0.0, 1.0) * fade, 1.0); }
"""
        /** For each of the 512 columns: its place in the band list, and the treble lift to take out again. */
        private val POS = FloatArray(SpectrumAnalyzer.WAVE) { i -> (log2(hz(i) / 40f) / log2(400f) * SpectrumAnalyzer.BANDS - 0.5f).coerceIn(0f, SpectrumAnalyzer.BANDS - 1f) }
        private val TILT = FloatArray(SpectrumAnalyzer.WAVE) { i -> 3f * log2(hz(i) / 40f) }
        private fun hz(i: Int) = max(40f, (i + 0.5f) * 12_000f / SpectrumAnalyzer.WAVE)

        private fun link(v: String, f: String): Prog {
            fun sh(type: Int, src: String): Int {
                val s = GLES30.glCreateShader(type)
                GLES30.glShaderSource(s, "#version 300 es\n" + ConeNebulaV2Shaders.PRE + src); GLES30.glCompileShader(s)
                val r = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, r, 0)
                if (r[0] == 0) throw VizPack.Refused(VizPack.Problem.BAD_SHADER, GLES30.glGetShaderInfoLog(s).trim())
                return s
            }
            val vs = sh(GLES30.GL_VERTEX_SHADER, v); val fs = sh(GLES30.GL_FRAGMENT_SHADER, f)
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, vs); GLES30.glAttachShader(p, fs); GLES30.glLinkProgram(p)
            GLES30.glDeleteShader(vs); GLES30.glDeleteShader(fs)
            val r = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, r, 0)
            if (r[0] == 0) throw VizPack.Refused(VizPack.Problem.BAD_SHADER, GLES30.glGetProgramInfoLog(p).trim())
            return Prog(p)
        }

        private const val SHOT_W = 360
        private const val SHOT_H = 300

        /** Draws the style out of sight with a made-up beat. Returns the picture; throws [VizPack.Refused] when the shader does not work. */
        fun tryOut(pack: VizPack, shader: String): Bitmap {
            val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val v = IntArray(2); EGL14.eglInitialize(d, v, 0, v, 1)
            val cfg = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, cfg, 0, 1, n, 0)
            fun none(): Nothing = throw VizPack.Refused(VizPack.Problem.BAD_SHADER, "OpenGL ES 3 is not available")
            if (n[0] == 0) none()
            val c = EGL14.eglCreateContext(d, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            if (c == EGL14.EGL_NO_CONTEXT) none()
            val s = EGL14.eglCreatePbufferSurface(d, cfg[0], intArrayOf(EGL14.EGL_WIDTH, SHOT_W, EGL14.EGL_HEIGHT, SHOT_H, EGL14.EGL_NONE), 0)
            try {
                if (!EGL14.eglMakeCurrent(d, s, s, c)) none()
                val r = VizPackRenderer(pack, shader); r.size(SHOT_W, SHOT_H)
                val a = CosmicAudio(); val db = FloatArray(SpectrumAnalyzer.BANDS + 1)
                val wave = ByteArray(SpectrumAnalyzer.WAVE) { (128 + 70 * sin(it * 0.06f) * sin(it * 0.011f)).toInt().toByte() }
                val values = FloatArray(pack.params.size) { pack.params[it].def }
                val px = ByteBuffer.allocateDirect(SHOT_W * SHOT_H * 4)
                // Three seconds of sound; only the last pictures are drawn.
                for (i in 0 until 90) {
                    val beat = exp(-(i % 15) / 30f / 0.12f)
                    for (b in 0 until SpectrumAnalyzer.BANDS) db[b] = -22f - b * 0.3f + 6f * sin(b * 0.9f + i * 0.2f) + (if (b < 5) 18f * beat else 5f * beat)
                    db[SpectrumAnalyzer.BANDS] = -16f + 4f * beat
                    a.update(db, true, 1f, 1f / 30)
                    if (i >= 86 || i == 0) r.draw(1f / 30, a, db, wave, values, ConeNebulaGlView.hueMat3(0f), 1f, 0, SHOT_W, SHOT_H)
                    else { r.time += 1.0 / 30; r.flow += (0.5 + a.bass + 2.0 * a.thrust) / 30 }
                }
                GLES30.glReadPixels(0, 0, SHOT_W, SHOT_H, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
                val e = GLES30.glGetError()
                if (e != GLES30.GL_NO_ERROR) throw VizPack.Refused(VizPack.Problem.BAD_SHADER, "GL error 0x" + Integer.toHexString(e))
                val up = Bitmap.createBitmap(SHOT_W, SHOT_H, Bitmap.Config.ARGB_8888).apply { px.position(0); copyPixelsFromBuffer(px) }
                return Bitmap.createBitmap(up, 0, 0, SHOT_W, SHOT_H, Matrix().apply { setScale(1f, -1f) }, false)
            } finally {
                // The display itself is shared with the rest of the app and stays.
                EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(d, s); EGL14.eglDestroyContext(d, c)
            }
        }
    }
}

/** The view of an added style. Quality is automatic, frames are capped near 60 a second. */
@SuppressLint("ViewConstructor")
class VizPackGlView(context: Context, private val pack: VizPack, private val playing: () -> Boolean, private val onWorks: () -> Unit) : GLSurfaceView(context) {
    /** One value per parameter of the pack, in its order. */
    @Volatile var values = FloatArray(pack.params.size) { pack.params[it].def }
    @Volatile var gain = 1f
    @Volatile private var hueMat = ConeNebulaGlView.hueMat3(0f)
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
            val k = min(1f, SHORT.last() / min(vw, vh).toFloat())
            val w = (vw * k).toInt(); val h = (vh * k).toInt()
            if (w != fixedW || h != fixedH) { fixedW = w; fixedH = h; holder.setFixedSize(w, h) }
        }
    }

    private inner class Rend : Renderer {
        private var r: VizPackRenderer? = null
        private var a = CosmicAudio()
        private val db = FloatArray(SpectrumAnalyzer.BANDS + 1)
        private val wave = ByteArray(SpectrumAnalyzer.WAVE)
        private var W = 1; private var H = 1
        private var last = 0L; private var lastLive = 0L; private var sdt = 1f / 60; private var appear = 0f; private var frames = 0
        private var now = pack.params.map { it.def }.toFloatArray()
        private var ti = if (pack.heavy) 1 else 2
        private var ceiling = SHORT.lastIndex
        private var ema = 1f / 60; private var slowFor = 0f; private var goodFor = 0f; private var cooldown = 3f

        override fun onSurfaceCreated(gl: GL10?, config: javax.microedition.khronos.egl.EGLConfig?) {
            appear = 0f; now = values.copyOf()
            r = runCatching { VizPackRenderer(pack, pack.shader()) }.onFailure { Log.e("VizPack", "${pack.id}: setup failed", it) }.getOrNull()
            last = System.nanoTime()
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { W = max(1, width); H = max(1, height); resize() }

        private fun resize() {
            val k = min(1f, SHORT[ti] / min(W, H).toFloat())
            r?.size(max(16, (W * k).toInt()), max(16, (H * k).toInt()))
        }

        override fun onDrawFrame(gl: GL10?) {
            var t = System.nanoTime()
            if (t - last in 1 until FRAME_NS) {
                try { Thread.sleep((FRAME_NS - (t - last)) / 1_000_000L) } catch (_: InterruptedException) {}
                t = System.nanoTime()
            }
            var dt = (t - last) / 1e9f; last = t
            if (dt <= 0f || dt > 0.25f) dt = if (frames > 0 && dt > 0.25f) 0.25f else sdt
            val d = min(dt, 0.05f)
            sdt += (d - sdt) * 0.12f
            val rr = r
            if (rr == null) {
                GLES30.glClearColor(0f, 0f, 0f, 1f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT); return
            }
            val on = playing()
            if (on && SpectrumAnalyzer.readDb(db, AHEAD_US)) { lastLive = t; SpectrumAnalyzer.readWave(wave, AHEAD_US) }
            val live = on && lastLive != 0L && t - lastLive < 250_000_000L
            a.update(db, live, gain, d)
            val to = values
            for (i in now.indices) now[i] += (to[i] - now[i]) * min(1f, d * 6f)
            appear = min(1f, appear + d / 0.6f)
            rr.draw(sdt, a, if (live) db else null, if (live) wave else null, now, hueMat, appear, 0, W, H, if (pack.ambience != null) com.kona.mediadownloader.playback.AmbiencePlayer.thunderNow() else 0f)
            if (++frames == 90) onWorks()
            adapt(dt)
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
            val step = if (slowFor > 1.2f && ti > 0) -1 else if (goodFor > 5f && ti < ceiling) 1 else return
            ti += step
            if (step < 0) { ceiling = ti; ema = 1f / 55 }
            slowFor = 0f; goodFor = 0f; cooldown = 2.5f; resize()
        }
    }

    private companion object {
        /** Short side of the picture for each quality step. */
        val SHORT = intArrayOf(200, 300, 420, 560, 720)
        const val FRAME_NS = 15_500_000L
        const val AHEAD_US = 35_000L
    }
}
