package com.kona.mediadownloader

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Cone Nebula (GPU): a flight through a smoky cone toward a hidden core light that pulses and
 * changes colour with the music, lit dust, and a lightning filament from the core that cuts out
 * and snaps back. Port of the approved web preview (artifact "Cone Nebula").
 *
 * [feed] fills out[0..2] with bass / mids / highs (0..1) and out[3] with 1 when playing; it is
 * called once per frame on the GL thread.
 *
 * Quality is automatic: it measures 2 s windows and steps down below 48 fps (raises once if steady
 * at 60). Frames are capped near 60 fps on 90/120 Hz screens to spare the battery.
 */
class ConeNebulaGlView(
    context: Context,
    private val feed: (FloatArray) -> Unit,
) : GLSurfaceView(context) {

    init {
        setEGLContextClientVersion(2)
        setRenderer(Rend())
        renderMode = RENDERMODE_CONTINUOUSLY
        addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val vw = r - l; val vh = b - t
            if (vw <= 0 || vh <= 0) return@addOnLayoutChangeListener
            // Short side at most ~900 px: the smoke is soft anyway and the cost grows with pixels.
            val k = min(1f, MAX_SHORT / min(vw, vh).toFloat())
            val w = (vw * k).toInt(); val h = (vh * k).toInt()
            if (w != fixedW || h != fixedH) { fixedW = w; fixedH = h; holder.setFixedSize(w, h) }
        }
    }

    @Volatile private var hueMat = hueMat3(0f)

    /** Rotates the colours by [deg] degrees toward the app theme colour (0 = original design). */
    fun setHue(deg: Float) { hueMat = hueMat3(deg) }

    private var fixedW = 0
    private var fixedH = 0

    private class Quality(val steps: Int, val oct: Int, val scale: Float, val dust: Int, val detail: Boolean)

    private class Prog(val id: Int) {
        private val cache = HashMap<String, Int>()
        fun u(n: String) = cache.getOrPut(n) { GLES20.glGetUniformLocation(id, n) }
        fun a(n: String) = GLES20.glGetAttribLocation(id, n)
    }

    private inner class Rend : Renderer {
        private var qi = 2
        private var q = QUALS[qi]
        private var raised = false
        private var aT = 0f; private var aN = 0
        private var neb: Prog? = null; private var dust: Prog? = null
        private var bolt: Prog? = null; private var blit: Prog? = null
        private var dustBuf = 0; private var dustN = 0
        private var fbo = 0; private var ftex = 0; private var fw = 2; private var fh = 2
        private var stex = 0
        private var W = 1; private var H = 1
        private val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0) }
        private val spec = ByteBuffer.allocateDirect(SN)
        private val input = FloatArray(4)
        private var last = 0L

        // Audio state (same names as the preview).
        private var t = 0f; private var act = 1f; private var b = 0f; private var m = 0f; private var h = 0f
        private var travel = 0f; private var rot = 0f; private var tt = 0f; private var trG = 0f; private var bs = 0f
        private var pulse = 0f; private var core = 0f; private var rim = 0f; private var strike = 0f
        private var pk = 0f; private var fl = 0f
        private val prev = FloatArray(3)
        private val cc = floatArrayOf(0.52f, 0.48f, 1f)

        // Lightning state.
        private var lI = 0f; private var lOff = 0f; private var lPre = 0f; private var lNext = 0f
        private var lSeed = 3f; private var lAng = 0f; private var lRad = 0.5f
        private val lBr = floatArrayOf(0.5f, 0f, 0f, 1f)
        private var lHs = 0f; private var lMs = 0f; private var lCool = 0f; private var lFlash = 0f; private var lJ = 0f; private var lHush = 0f

        private fun newBolt() {
            lSeed = Random.nextFloat() * 500f; lAng = Random.nextFloat() * 6.2832f; lRad = 0.22f + Random.nextFloat() * 0.55f
            val ba = lAng + (Random.nextFloat() - 0.5f) * 1.6f
            lBr[0] = 0.3f + Random.nextFloat() * 0.45f; lBr[1] = ba; lBr[2] = 0.12f + Random.nextFloat() * 0.35f
            lBr[3] = if (Random.nextFloat() < 0.65f) 1f else 0f
        }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            val ids = IntArray(3); GLES20.glGenTextures(2, ids, 0); ftex = ids[0]; stex = ids[1]
            GLES20.glGenFramebuffers(1, ids, 2); fbo = ids[2]
            for (tx in intArrayOf(ftex, stex)) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tx)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            }
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            spec.position(0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, stex)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, SN, 1, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, spec)
            val bb = IntArray(1); GLES20.glGenBuffers(1, bb, 0); dustBuf = bb[0]
            neb = null; dust = null; bolt = null; blit = null
            bolt = link(QUAD_V, BOLT)?.let(::Prog)
            blit = link(QUAD_V, BLIT_F)?.let(::Prog)
            build()
            newBolt()
            last = System.nanoTime()
        }

        private fun defs() = "#define STEPS ${q.steps}\n#define OCT ${q.oct}\n" + (if (q.detail) "#define DETAIL 1\n" else "")

        private fun build() {
            neb?.let { GLES20.glDeleteProgram(it.id) }; dust?.let { GLES20.glDeleteProgram(it.id) }
            neb = link(QUAD_V, defs() + NEB)?.let(::Prog)
            dust = link(defs() + DUST_V, DUST_F)?.let(::Prog)
            dustN = q.dust
            val a = FloatArray(dustN * 4)
            for (i in 0 until dustN) {
                a[i * 4] = Random.nextFloat() * 6.2832f; a[i * 4 + 1] = sqrt(Random.nextFloat()) * 0.95f
                a[i * 4 + 2] = Random.nextFloat() * 18f; a[i * 4 + 3] = Random.nextFloat()
            }
            val fb = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dustBuf)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, a.size * 4, fb, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            sizeFbo()
        }

        private fun sizeFbo() {
            fw = max(2, (W * q.scale).toInt()); fh = max(2, (H * q.scale).toInt())
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ftex)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, fw, fh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, ftex, 0)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            W = max(1, width); H = max(1, height)
            sizeFbo()
        }

        override fun onDrawFrame(gl: GL10?) {
            var now = System.nanoTime()
            // Cap near 60 fps: on 90/120 Hz screens draw every other refresh.
            val since = now - last
            if (since in 1 until FRAME_NS) {
                try { Thread.sleep((FRAME_NS - since) / 1_000_000L) } catch (_: InterruptedException) {}
                now = System.nanoTime()
            }
            val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now
            input.fill(0f)
            runCatching { feed(input) }
            step(dt, input[3] > 0.5f)
            draw()
            autoTune(dt)
        }

        private fun autoTune(dt: Float) {
            aT += dt; aN++
            if (aT < 2f) return
            val f = aN / aT; aT = 0f; aN = 0
            if (f < 48f && qi > 0) { qi--; q = QUALS[qi]; build() }
            else if (f > 57f && qi < 3 && !raised) { raised = true; qi++; q = QUALS[qi]; build() }
        }

        private fun ease(cur: Float, r: Float, up: Float, dn: Float, dt: Float) =
            cur + (r - cur) * (1f - exp(-dt * (if (r > cur) up else dn)))

        private fun step(dt: Float, playing: Boolean) {
            t += dt
            val rb = if (playing) input[0] else 0f
            val rm = if (playing) input[1] else 0f
            val rh = if (playing) input[2] else 0f
            val level = max(rb, max(rm, rh))
            val target = if (playing && level > 0.04f) 1f else 0f
            act += (target - act) * (1f - exp(-dt * 3f))
            b = ease(b, rb, 22f, 5f, dt); m = ease(m, rm, 14f, 4f, dt); h = ease(h, rh, 25f, 6f, dt)
            val a = act; val k = 0.15f + 0.85f * a
            bs += (b - bs) * (1f - exp(-dt * 3f))
            if (b - bs > 0.05f) pk = max(pk, min(1.4f, (b - bs) * 3f + b * 0.6f))
            pk *= exp(-dt * 3.2f)
            val fx = abs(rb - prev[0]) + abs(rm - prev[1]) + abs(rh - prev[2])
            prev[0] = rb; prev[1] = rm; prev[2] = rh
            fl = max(fl * exp(-dt * 2.5f), min(1f, max(0f, fx * 8f - 0.25f)))
            val wB = pk * 1.4f * a; val wM = m * 0.9f * a; val wH = h * h * 1.1f * a; val wF = fl * 0.7f * a; val w0 = 0.6f
            val tw = w0 + wB + wM + wH + wF
            for (c in 0..2) {
                val tg = (C_BASE[c] * w0 + C_BASS[c] * wB + C_MID[c] * wM + C_HIGH[c] * wH + C_FLUX[c] * wF) / tw
                cc[c] += (tg - cc[c]) * (1f - exp(-dt * 5f))
            }
            travel += dt * (1.4f + 3.2f * b * a) * k
            rot += dt * 0.11f * k
            tt += dt * (0.06f + 0.35f * m * a + 0.25f * h * a) * k + dt * 0.015f
            trG += dt * (0.9f + 2.5f * b * a) * k
            val idleCore = 0.7f + 0.12f * sin(t * 1.25f)
            pulse = idleCore * 0.8f * (1f - a) + (0.55f + 0.7f * b + 3.2f * pk) * a + 0.1f
            core = idleCore * (1f - a) + (0.75f + 0.5f * b + 0.9f * pk) * a
            // Lightning: highs or a sharp mid swell cut it out, then it snaps back at a new end point.
            lHs += (h - lHs) * (1f - exp(-dt * 4f)); lMs += (m - lMs) * (1f - exp(-dt * 2f)); lCool -= dt; lJ += dt * (0.6f + 2.5f * h * a)
            if (lOff <= 0f && lPre <= 0f && lCool <= 0f && a > 0.5f && (rh - lHs > 0.2f || rm - lMs > 0.28f)) {
                lOff = 0.12f + Random.nextFloat() * 0.2f; lCool = 0.45f
            }
            lHush += ((if (lOff > 0f) 1f else 0f) - lHush) * (1f - exp(-dt * (if (lOff > 0f) 25f else 8f)))
            if (lOff > 0f) { lOff -= dt; lI = 0f; if (lOff <= 0f) lPre = 0.08f }
            else if (lPre > 0f) { lPre -= dt; lI = 0f; if (lPre <= 0f) { newBolt(); lFlash = 1f } }
            else {
                lNext -= dt
                if (lNext <= 0f) { newBolt(); lNext = (0.35f + Random.nextFloat() * 1.3f) / (0.15f + 0.85f * a) }
                lFlash *= exp(-dt * 6f)
                val base = (0.12f + 0.06f * sin(t * 0.9f)) * (1f - a) + (0.45f + 0.45f * m + 0.25f * b) * a
                lI = (base + lFlash * 0.9f) * (0.85f + 0.15f * sin(t * 37f + lSeed))
            }
            pulse = pulse * (1f - 0.55f * lHush) + lI * 0.12f + (if (lPre > 0f) (1f - lPre / 0.08f) * 1.6f else 0f)
            strike = lFlash
            rim = 0.08f * (1f - a) + (0.35f + 0.55f * m + 0.35f * h * sin(t * 2f) * 0.5f + 0.15f) * a
        }

        private fun bindQuad(p: Prog, name: String) {
            val l = p.a(name)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glEnableVertexAttribArray(l)
            GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 0, quad)
        }

        private fun draw() {
            val bex = cos(lAng + rot) * lRad; val bey = sin(lAng + rot) * lRad
            val n = neb
            if (n != null) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo); GLES20.glViewport(0, 0, fw, fh); GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glUseProgram(n.id); bindQuad(n, "p")
                GLES20.glUniform2f(n.u("uR"), fw.toFloat(), fh.toFloat()); GLES20.glUniform1f(n.u("uT"), t)
                GLES20.glUniform1f(n.u("uTravel"), travel); GLES20.glUniform1f(n.u("uRot"), rot); GLES20.glUniform1f(n.u("uTt"), tt)
                GLES20.glUniform1f(n.u("uMid"), m); GLES20.glUniform1f(n.u("uHigh"), h)
                GLES20.glUniform1f(n.u("uCore"), core); GLES20.glUniform1f(n.u("uRim"), rim); GLES20.glUniform1f(n.u("uPulse"), pulse)
                GLES20.glUniform3f(n.u("uCC"), cc[0], cc[1], cc[2]); GLES20.glUniform1f(n.u("uStrike"), strike); GLES20.glUniform2f(n.u("uBE"), bex, bey)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glViewport(0, 0, W, H)
                val bl = blit
                if (bl != null) {
                    GLES20.glUseProgram(bl.id); bindQuad(bl, "p")
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ftex)
                    GLES20.glUniform1i(bl.u("tx"), 0); GLES20.glUniformMatrix3fv(bl.u("HM"), 1, false, hueMat, 0); GLES20.glUniform2f(bl.u("uR"), W.toFloat(), H.toFloat())
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                }
            } else {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glViewport(0, 0, W, H)
                GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
            val d = dust
            if (d != null) {
                GLES20.glUseProgram(d.id)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, dustBuf)
                val l = d.a("aP"); GLES20.glEnableVertexAttribArray(l); GLES20.glVertexAttribPointer(l, 4, GLES20.GL_FLOAT, false, 0, 0)
                GLES20.glUniform2f(d.u("uR"), W.toFloat(), H.toFloat()); GLES20.glUniform1f(d.u("uT"), t)
                GLES20.glUniform1f(d.u("uTravel"), travel); GLES20.glUniform1f(d.u("uRot"), rot)
                GLES20.glUniform1f(d.u("uHigh"), h); GLES20.glUniform1f(d.u("uMid"), m)
                GLES20.glUniform1f(d.u("uCore"), core); GLES20.glUniform1f(d.u("uPulse"), pulse)
                GLES20.glUniform3f(d.u("uCC"), cc[0], cc[1], cc[2]); GLES20.glUniform1f(d.u("uStrike"), strike); GLES20.glUniform2f(d.u("uBE"), bex, bey)
                GLES20.glUniformMatrix3fv(d.u("HM"), 1, false, hueMat, 0)
                GLES20.glDrawArrays(GLES20.GL_POINTS, 0, dustN)
                GLES20.glDisableVertexAttribArray(l)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            }
            val bo = bolt
            if (bo != null && lI > 0.003f) {
                GLES20.glUseProgram(bo.id); bindQuad(bo, "p")
                val ba = lBr[1] + rot
                GLES20.glUniform2f(bo.u("uR"), W.toFloat(), H.toFloat()); GLES20.glUniform2f(bo.u("uE"), bex, bey)
                GLES20.glUniform4f(bo.u("uBr"), lBr[0], cos(ba) * lBr[2] + bex * lBr[0], sin(ba) * lBr[2] + bey * lBr[0], lBr[3])
                GLES20.glUniform1f(bo.u("uSeed"), lSeed); GLES20.glUniform1f(bo.u("uJ"), lJ); GLES20.glUniform1f(bo.u("uI"), lI)
                GLES20.glUniform1f(bo.u("uStrike"), lFlash); GLES20.glUniform3f(bo.u("uCC"), cc[0], cc[1], cc[2])
                GLES20.glUniformMatrix3fv(bo.u("HM"), 1, false, hueMat, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            }
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        private fun shader(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
            val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { android.util.Log.e(TAG, GLES20.glGetShaderInfoLog(s)); GLES20.glDeleteShader(s); return 0 }
            return s
        }

        private fun link(v: String, f: String): Int? {
            val vs = shader(GLES20.GL_VERTEX_SHADER, v); val fs = shader(GLES20.GL_FRAGMENT_SHADER, f)
            if (vs == 0 || fs == 0) return null
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, vs); GLES20.glAttachShader(p, fs); GLES20.glLinkProgram(p)
            GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
            val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) { android.util.Log.e(TAG, GLES20.glGetProgramInfoLog(p)); GLES20.glDeleteProgram(p); return null }
            return p
        }
    }

    companion object {
        /** Row-major 3x3 hue rotation by [deg] degrees (CSS hue-rotate maths, keeps brightness). */
        fun hueRows(deg: Float): FloatArray {
            val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
            return floatArrayOf(
                0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f,
                0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f,
                0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f,
            )
        }

        /** The same matrix column-major, for glUniformMatrix3fv. */
        fun hueMat3(deg: Float): FloatArray {
            val a = hueRows(deg)
            return floatArrayOf(a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8])
        }

        private const val TAG = "ConeNebulaGl"
        private const val MAX_SHORT = 900f
        private const val FRAME_NS = 15_500_000L
        private const val SN = 64
        private const val GAL_OPACITY = 0.3f

        private val QUALS = arrayOf(
            Quality(18, 3, 0.4f, 800, false),
            Quality(26, 4, 0.5f, 1600, false),
            Quality(40, 5, 0.7f, 2600, true),
            Quality(56, 6, 0.85f, 3600, true),
        )

        // Core colour palette, all inside the nebula's own range.
        private val C_BASE = floatArrayOf(0.52f, 0.48f, 1.0f)
        private val C_BASS = floatArrayOf(0.74f, 0.42f, 1.0f)
        private val C_MID = floatArrayOf(0.42f, 0.66f, 0.98f)
        private val C_HIGH = floatArrayOf(0.80f, 0.86f, 1.0f)
        private val C_FLUX = floatArrayOf(1.0f, 0.62f, 0.72f)

        private const val NOISE = """
float h13(vec3 p){p=fract(p*0.1031);p+=dot(p,p.zyx+31.32);return fract((p.x+p.y)*p.z);}
float vn(vec3 p){vec3 i=floor(p);vec3 f=fract(p);f=f*f*(3.0-2.0*f);
 return mix(mix(mix(h13(i),h13(i+vec3(1,0,0)),f.x),mix(h13(i+vec3(0,1,0)),h13(i+vec3(1,1,0)),f.x),f.y),
            mix(mix(h13(i+vec3(0,0,1)),h13(i+vec3(1,0,1)),f.x),mix(h13(i+vec3(0,1,1)),h13(i+vec3(1,1,1)),f.x),f.y),f.z);}
float fbm(vec3 p){float a=0.5,s=0.0;for(int i=0;i<OCT;i++){s+=a*vn(p);p=p*2.03+vec3(1.7,9.2,3.1);a*=0.5;}return s;}
"""

        private const val NEB = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec2 uR; uniform float uT,uTravel,uRot,uTt,uMid,uHigh,uCore,uRim,uPulse,uStrike; uniform vec3 uCC; uniform vec2 uBE;
""" + NOISE + """
void main(){
 vec2 uv=(gl_FragCoord.xy-0.5*uR)/min(uR.x,uR.y);
 vec3 rd=normalize(vec3(uv,1.1));
 float cr=cos(uRot),sr=sin(uRot); mat2 rot=mat2(cr,-sr,sr,cr);
 const float ZM=18.0;
 float dt=ZM/float(STEPS);
 float jit=h13(vec3(gl_FragCoord.xy,fract(uT*7.0)*61.0));
 float bt=clamp(dot(uv,uBE)/max(dot(uBE,uBE),1e-4),0.0,1.0);
 float bd=length(uv-uBE*bt);
 vec2 be=uv-uBE;
 float sl=uStrike*(exp(-bd*11.0)*0.9+exp(-dot(be,be)*90.0)*1.4);
 vec3 sCol=mix(uCC,vec3(0.62,0.8,1.0),bt*0.6);
 vec3 col=vec3(0.0); float Tm=1.0;
 vec3 coreCol=uCC;
 for(int i=0;i<STEPS;i++){
  float t=0.4+(float(i)+jit)*dt;
  vec3 p=rd*t; float z=p.z; float q=length(p.xy);
  float Rw=1.9*exp(-z*0.10)+0.22;
  vec2 xy=rot*p.xy;
  vec3 np=vec3(xy*1.2,(z+uTravel)*0.32);
  float wa=0.55+uMid*1.3+uHigh*0.6;
  vec3 w=vec3(vn(np*0.6+vec3(0.0,0.0,uTt)),vn(np*0.6+vec3(5.2,1.3,uTt*1.3)),vn(np*0.6+vec3(2.1,7.7,-uTt)));
  np+=(w-0.5)*wa+vec3(sin(uT*61.0),cos(uT*53.0),0.0)*uStrike*0.06;
  float n=fbm(np);
#ifdef DETAIL
  n+=(fbm(np*2.7+vec3(4.0,1.0,uTt*0.5))-0.5)*0.22;
#endif
  float wall=smoothstep(Rw*0.30,Rw*1.05,q);
  float cloud=smoothstep(0.40,0.66,n);
  float veil=smoothstep(10.0,16.5,z)*smoothstep(0.42,0.68,n)*0.9;
  float dens=wall*cloud*2.2+0.03*n*wall+0.004+veil;
  float edge=smoothstep(0.38,0.48,n)*(1.0-smoothstep(0.48,0.6,n));
  float dz=ZM+1.5-z;
  float light=uCore*exp(-dz*0.12)*(0.2+0.8*exp(-q*1.1));
  float layer=vn(np*0.33+vec3(3.0,7.0,uTt*0.4));
  vec3 fog=mix(vec3(0.50,0.56,0.66),vec3(0.60,0.52,0.53),smoothstep(0.6,0.8,layer));
  vec3 c=vec3(0.018,0.018,0.022)
        +coreCol*uPulse*veil*(0.15+0.9*edge)*0.35+fog*(0.03+0.2*light)*(0.5+0.5*n)
        +coreCol*light*(0.10+0.6*edge)
        +vec3(0.85,0.2,0.15)*edge*uRim*(0.16+0.4*light)*wall
        +sCol*sl*(0.12+1.1*edge);
  float a=dens*dt*0.5;
  float e=exp(-a);
  col+=Tm*(1.0-e)*c;
  col+=Tm*coreCol*(uCore*0.012*exp(-dz*0.09)+uPulse*0.02*exp(-dz*0.25))*dt*exp(-q*1.6);
  Tm*=e;
  if(Tm<0.02)break;
 }
 float r=length(uv);
 float pulse=uPulse; float sz=0.75+0.35*pulse;
 vec3 core=coreCol*(0.0035/(r*r+0.003)*0.5+exp(-r*r*70.0/(sz*sz))*1.1+exp(-r*5.0/sz)*0.14)*pulse
          +vec3(0.95,0.95,1.0)*exp(-r*r*1400.0)*pulse;
 col+=Tm*core;
 col*=1.0-0.35*dot(uv,uv);
 col=1.0-exp(-col*1.5);
 col=pow(max(col,0.0),vec3(0.9));
 col+=(jit-0.5)/255.0;
 gl_FragColor=vec4(col,1.0);
}"""

        private const val DUST_V = """
precision highp float;
attribute vec4 aP;
uniform vec2 uR; uniform float uT,uTravel,uRot,uHigh,uMid,uCore,uPulse,uStrike; uniform vec3 uCC; uniform vec2 uBE;
varying vec3 vC;
void main(){
 const float L=18.0;
 float z=mod(aP.z-uTravel,L)+0.35;
 float Rw=1.9*exp(-z*0.10)+0.22;
 float ang=aP.x+uRot+uMid*0.08*sin(uT*1.7+aP.w*40.0);
 float rad=aP.y*Rw*(0.95+uMid*0.06*sin(uT*2.3+aP.w*90.0));
 vec3 p=vec3(cos(ang)*rad,sin(ang)*rad,z);
 vec2 s=p.xy/p.z*1.1;
 float m=min(uR.x,uR.y);
 gl_Position=vec4(s*2.0*m/uR,0.0,1.0);
 gl_PointSize=clamp((2.4/z)*(0.5+aP.w)*m/420.0,1.0,9.0);
 float fade=smoothstep(0.35,1.6,z)*smoothstep(L+0.35,L-5.0,z);
 float light=uCore*exp(-(L+1.5-z)*0.11)*(0.4+0.6*exp(-rad*1.2));
 vec3 toL=normalize(vec3(0.0,0.0,L+1.5)-p); vec3 toC=normalize(-p);
 float ct=dot(-toL,toC); const float g=0.65;
 float hg=(1.0-g*g)/pow(1.0+g*g-2.0*g*ct,1.5)*0.25;
 light=light*(0.5+hg)+uPulse*hg*exp(-(L+1.5-z)*0.2)*0.6;
 float gw=pow(0.5+0.5*sin(uT*(5.0+aP.w*17.0)+aP.w*311.0),14.0)*(0.4+uHigh*4.0);
 float bt=clamp(dot(s,uBE)/max(dot(uBE,uBE),1e-4),0.0,1.0); vec2 bv=s-uBE*bt;
 float sk=uStrike*exp(-length(bv)*14.0)*3.0;
 vC=mix(vec3(0.62,0.64,0.74),uCC,0.6)*(0.18+light*1.6+gw*light*2.0+gw*0.4+sk)*fade;
}"""

        private const val DUST_F = """
precision mediump float;
varying vec3 vC; uniform mat3 HM;
void main(){vec2 d=gl_PointCoord-0.5;float a=exp(-dot(d,d)*18.0);gl_FragColor=vec4(max(HM*vC,0.0)*a,1.0);}"""

        private const val BOLT = """
precision highp float;
uniform vec2 uR; uniform vec2 uE; uniform vec4 uBr; uniform float uSeed,uJ,uI,uStrike; uniform vec3 uCC; uniform mat3 HM;
float h11(float p){p=fract(p*0.1031);p*=p+33.33;p*=p+p;return fract(p);}
float ln(float x){float i=floor(x);return mix(h11(i),h11(i+1.0),fract(x));}
float off(float t,float s){
 float o=(ln(t*7.0+s+uJ*0.7)-0.5)*0.55+(ln(t*19.0+s*1.7-uJ*1.3)-0.5)*0.25+(ln(t*53.0+s*2.3+uJ*2.1)-0.5)*0.09;
 return o*smoothstep(0.0,0.06,t);}
vec3 bolt(vec2 p,vec2 a,vec2 b,float s,float amp,float w){
 vec2 ab=b-a; float L=length(ab); vec2 dr=ab/L; vec2 nr=vec2(-dr.y,dr.x);
 vec2 ap=p-a; float t=dot(ap,dr)/L; float tc=clamp(t,0.0,1.0);
 float d=dot(ap,nr)-off(tc,s)*L*amp;
 float ex=max(max(-t,t-1.0),0.0)*L;
 float dist=sqrt(d*d+ex*ex);
 float fade=mix(1.0,0.35,tc);
 float core=exp(-(dist*dist)/(w*w));
 float glow=0.006/(dist+0.006)*0.24+0.03/(dist+0.03)*0.045;
 vec2 e=p-b; float tip=exp(-dot(e,e)/(w*w*9.0))*0.8;
 return vec3(core*1.3,glow,tip)*fade;}
float bpos(vec2 p,vec2 b){float L2=dot(b,b);return clamp(dot(p,b)/max(L2,1e-4),0.0,1.0);}
void main(){
 float m=min(uR.x,uR.y);
 vec2 p=(gl_FragCoord.xy-0.5*uR)/m;
 float w=1.15/m;
 vec3 A=bolt(p,vec2(0.0),uE,uSeed,0.28,w);
 vec2 dr=normalize(uE); vec2 nr=vec2(-dr.y,dr.x); float L=length(uE);
 vec2 bs=dr*L*uBr.x+nr*off(uBr.x,uSeed)*L*0.28;
 vec3 B=bolt(p,bs,uBr.yz,uSeed+17.0,0.32,w*0.8)*uBr.w;
 vec3 hot=vec3(0.92,0.95,1.0);
 float tt=bpos(p,uE);
 vec3 ice=vec3(0.55,0.78,1.0);
 vec3 tint=mix(uCC,ice,smoothstep(0.35,1.0,tt));
 vec3 red=vec3(1.0,0.38,0.32);
 vec3 col=hot*(A.x+B.x*0.8)+tint*(A.y+B.y*0.7)*2.0+mix(ice,red,0.55)*(A.z*(0.6+2.2*uStrike)+B.z*0.6);
 col*=uI;
 gl_FragColor=vec4(clamp(HM*(1.0-exp(-col)),0.0,1.0),1.0);
}"""

        private const val QUAD_V = "attribute vec2 p;void main(){gl_Position=vec4(p,0.0,1.0);}"
        private const val BLIT_F = "precision mediump float;uniform sampler2D tx;uniform vec2 uR;uniform mat3 HM;void main(){gl_FragColor=vec4(clamp(HM*texture2D(tx,gl_FragCoord.xy/uR).rgb,0.0,1.0),1.0);}"
    }
}
