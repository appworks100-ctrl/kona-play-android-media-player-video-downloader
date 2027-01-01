package com.kona.mediadownloader.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.opengl.GLES20
import android.opengl.GLUtils
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * All video effects in one shader that reads the current values for every frame.
 *
 * Moving a slider therefore changes numbers only. Handing the player a new effect list instead rebuilds
 * its whole picture pipeline, and doing that several times a second is what froze playback in 1.0.6.
 */
@UnstableApi
class LiveVideoEffect : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = Program(useHdr)

    private class Program(hdr: Boolean) : BaseGlShaderProgram(hdr, 1) {
        private val program = GlProgram(VERTEX, FRAGMENT)
        private var w = 1
        private var h = 1
        private var overlayTex = 0
        private var overlayKey: Any? = null
        private var overlayOn = false

        init {
            program.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            w = inputWidth; h = inputHeight; overlayKey = null
            return Size(inputWidth, inputHeight)
        }

        private fun f(name: String, vararg v: Float) = program.setFloatsUniformIfPresent(name, v)

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            val s = VideoFx.state.value
            updateOverlay(s)
            program.use()
            program.setSamplerTexIdUniform("uTex", inputTexId, 0)
            program.setSamplerTexIdUniform("uOverlay", if (overlayOn) overlayTex else inputTexId, 1)
            val a = s.adjust
            val aspect = w.toFloat() / h
            val rad = ((s.rotation - VideoFx.appliedQuarter) * PI / 180).toFloat()
            val c = cos(rad); val n = sin(rad)
            // A turned picture is made just small enough to stay whole.
            val fit = max(abs(c) + abs(n) / aspect, abs(c) + abs(n) * aspect)
            f("uTexel", 1f / w, 1f / h)
            f("uTime", (presentationTimeUs % 600_000_000L) / 1_000_000f)
            f("uRot", c, n, fit, aspect)
            f("uScale", (if (s.flipH) -1f else 1f) / s.zoom.coerceAtLeast(0.1f), (if (s.flipV) -1f else 1f) / s.zoom.coerceAtLeast(0.1f))
            f("uCrop", s.cropLeft / 100f, s.cropBottom / 100f, 1f - s.cropRight / 100f, 1f - s.cropTop / 100f)
            f("uErase", s.eraseLeft / 100f, 1f - (s.eraseTop + s.eraseHeight) / 100f, (s.eraseLeft + s.eraseWidth) / 100f, 1f - s.eraseTop / 100f)
            f("uDetail", if (a) s.sharpen else 0f, if (a) s.deband else 0f, s.blur, if (a) s.grain else 0f)
            val con = if (a) s.contrast.coerceIn(-1f, 0.98f) else 0f
            f("uTone", if (a) s.brightness else 0f, (1f + con) / (1f - con), if (a) 1f / s.gamma.coerceIn(0.2f, 3f) else 1f)
            val sat = if (a) s.saturation / 100f else 0f
            f("uColor", if (a) (s.hue * PI / 180).toFloat() else 0f, 1f + (if (sat > 0) sat * 1.5f else sat), if (s.grayscale) 1f else 0f, s.sepia)
            f("uLook", if (s.posterize >= 2) s.posterize - 1f else 0f, if (s.invert) 1f else 0f, if (s.keepColor) s.keepHue / 360f else -1f, s.vignette)
            f("uFun", s.waves, if (s.psychedelic) 1f else 0f, if (s.mirror) 1f else 0f, if (s.erase) 1f else 0f)
            f("uOverlayOn", if (overlayOn) 1f else 0f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        /** Text and logo are drawn on one transparent picture, uploaded only when they change. */
        private fun updateOverlay(s: VideoFxState) {
            val key = listOf(s.text, s.textPos, s.textSize, s.textColor, s.textOpacity, s.logo, s.logoLeft, s.logoTop, s.logoOpacity)
            if (key == overlayKey) return
            overlayKey = key
            overlayOn = false
            if (s.text.isBlank() && s.logo.isEmpty()) return
            runCatching {
                val k = minOf(1f, 960f / max(w, h))
                val bw = (w * k).toInt().coerceAtLeast(2); val bh = (h * k).toInt().coerceAtLeast(2)
                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                if (s.logo.isNotEmpty()) VideoFx.logo(s.logo)?.let { l ->
                    val x = bw * s.logoLeft / 100f; val y = bh * s.logoTop / 100f
                    val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (s.logoOpacity.coerceIn(0f, 1f) * 255).toInt() }
                    canvas.drawBitmap(l, null, RectF(x, y, x + l.width * k, y + l.height * k), p)
                }
                if (s.text.isNotBlank()) {
                    val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = s.textColor; textSize = s.textSize * 3 * k
                        alpha = (s.textOpacity.coerceIn(0f, 1f) * 255).toInt()
                        setShadowLayer(4f * k, 0f, 1f, 0x99000000.toInt())
                    }
                    val m = bw * 0.04f
                    val width = minOf(android.text.Layout.getDesiredWidth(s.text, p) + 1f, bw - 2 * m).toInt().coerceAtLeast(1)
                    val t = StaticLayout.Builder.obtain(s.text, 0, s.text.length, p, width).build()
                    // 0 top left, 1 top right, 2 bottom left, 3 bottom right, 4 centre
                    val x = when (s.textPos) { 1, 3 -> bw - m - width; 4 -> (bw - width) / 2f; else -> m }
                    val y = when (s.textPos) { 2, 3 -> bh - m - t.height; 4 -> (bh - t.height) / 2f; else -> m }
                    canvas.translate(x, y); t.draw(canvas)
                }
                if (overlayTex == 0) {
                    val id = IntArray(1); GLES20.glGenTextures(1, id, 0); overlayTex = id[0]
                }
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                bmp.recycle()
                overlayOn = true
            }
        }

        override fun release() {
            super.release()
            runCatching { program.delete() }
            if (overlayTex != 0) runCatching { GLES20.glDeleteTextures(1, intArrayOf(overlayTex), 0) }
        }
    }

    private companion object {
        const val VERTEX = "attribute vec4 aFramePosition;\nvarying vec2 vTex;\nvoid main(){ gl_Position = aFramePosition; vTex = (aFramePosition.xy + 1.0) * 0.5; }"
        const val FRAGMENT = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform sampler2D uTex;
uniform sampler2D uOverlay;
uniform vec2 uTexel;
uniform float uTime;
uniform vec4 uRot;
uniform vec2 uScale;
uniform vec4 uCrop;
uniform vec4 uErase;
uniform vec4 uDetail;
uniform vec3 uTone;
uniform vec4 uColor;
uniform vec4 uLook;
uniform vec4 uFun;
uniform float uOverlayOn;
varying vec2 vTex;
float rnd(vec2 p){ return fract(sin(dot(p, vec2(12.9898,78.233))) * 43758.5453); }
float luma(vec3 c){ return dot(c, vec3(0.299,0.587,0.114)); }
vec3 at(vec2 p){ return texture2D(uTex, clamp(p, 0.0, 1.0)).rgb; }
vec3 turn(vec3 c, float a){ vec3 k = vec3(0.57735); float ca = cos(a); return c*ca + cross(k,c)*sin(a) + k*dot(k,c)*(1.0-ca); }
vec2 hs(vec3 c){
  float mx = max(c.r, max(c.g, c.b)); float mn = min(c.r, min(c.g, c.b)); float d = mx - mn;
  if (d < 0.0001) return vec2(0.0);
  float h = mx == c.r ? (c.g - c.b) / d : (mx == c.g ? 2.0 + (c.b - c.r) / d : 4.0 + (c.r - c.g) / d);
  return vec2(fract(h / 6.0 + 1.0), d / mx);
}
void main(){
  vec2 t = vTex;
  if (uFun.z > 0.5 && t.x > 0.5) t.x = 1.0 - t.x;
  if (uFun.x > 0.0) t += vec2(sin(t.y * 25.0 + uTime * 3.0), cos(t.x * 25.0 + uTime * 2.0)) * 0.008 * uFun.x;
  vec2 p = (t - 0.5) * vec2(uRot.w, 1.0) * uRot.z;
  p = vec2(uRot.x * p.x - uRot.y * p.y, uRot.y * p.x + uRot.x * p.y) * uScale / vec2(uRot.w, 1.0);
  vec2 cs = uCrop.zw - uCrop.xy;
  vec2 q = (uCrop.xy + uCrop.zw) * 0.5 + p * max(cs.x, cs.y);
  float inside = step(uCrop.x - 0.0005, q.x) * step(q.x, uCrop.z + 0.0005) * step(uCrop.y - 0.0005, q.y) * step(q.y, uCrop.w + 0.0005);
  vec3 c;
  if (uDetail.z > 0.0) {
    c = vec3(0.0); float r = 1.0 + uDetail.z * 6.0;
    for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) c += at(q + vec2(float(x), float(y)) * uTexel * r);
    c /= 25.0;
  } else c = at(q);
  if (uDetail.y > 0.0) {
    vec2 o = uTexel * 3.0;
    vec3 m = (at(q + o) + at(q - o) + at(q + vec2(o.x, -o.y)) + at(q + vec2(-o.x, o.y))) * 0.25;
    if (length(m - c) < 0.04 * uDetail.y + 0.01) c = m;
    c += (rnd(vTex * 913.0) - 0.5) / 128.0;
  }
  if (uDetail.x > 0.0) {
    vec3 m = at(q + vec2(uTexel.x, 0.0)) + at(q - vec2(uTexel.x, 0.0)) + at(q + vec2(0.0, uTexel.y)) + at(q - vec2(0.0, uTexel.y));
    c = clamp(c + (c * 4.0 - m) * uDetail.x * 0.5, 0.0, 1.0);
  }
  if (uFun.w > 0.5 && q.x > uErase.x && q.x < uErase.z && q.y > uErase.y && q.y < uErase.w) {
    vec2 e = (q - uErase.xy) / max(uErase.zw - uErase.xy, vec2(0.001));
    vec3 a = mix(at(vec2(uErase.x - uTexel.x * 2.0, q.y)), at(vec2(uErase.z + uTexel.x * 2.0, q.y)), e.x);
    vec3 b = mix(at(vec2(q.x, uErase.y - uTexel.y * 2.0)), at(vec2(q.x, uErase.w + uTexel.y * 2.0)), e.y);
    c = (a + b) * 0.5;
  }
  c = clamp((c + uTone.x - 0.5) * uTone.y + 0.5, 0.0, 1.0);
  if (uColor.x != 0.0) c = clamp(turn(c, uColor.x), 0.0, 1.0);
  c = clamp(mix(vec3(luma(c)), c, uColor.y), 0.0, 1.0);
  if (uTone.z != 1.0) c = pow(c, vec3(uTone.z));
  if (uLook.z >= 0.0) {
    vec2 k = hs(c); float d = abs(k.x - uLook.z); d = min(d, 1.0 - d);
    if (d > 0.07 || k.y < 0.25) c = vec3(luma(c));
  }
  c = mix(c, vec3(luma(c)), uColor.z);
  vec3 sep = min(vec3(dot(c, vec3(0.393,0.769,0.189)), dot(c, vec3(0.349,0.686,0.168)), dot(c, vec3(0.272,0.534,0.131))), 1.0);
  c = mix(c, sep, uColor.w);
  if (uLook.x > 0.0) c = floor(c * uLook.x + 0.5) / uLook.x;
  c = mix(c, 1.0 - c, uLook.y);
  if (uFun.y > 0.5) c = clamp(turn(c, uTime * 1.5 + vTex.x * 3.0), 0.0, 1.0);
  c *= 1.0 - smoothstep(0.3, 0.75, distance(vTex, vec2(0.5))) * uLook.w;
  if (uDetail.w > 0.0) c = clamp(c + (rnd(vTex * 100.0 + fract(uTime) * 9.7) - 0.5) * uDetail.w * 0.35, 0.0, 1.0);
  c *= inside;
  if (uOverlayOn > 0.5) { vec4 o = texture2D(uOverlay, vec2(vTex.x, 1.0 - vTex.y)); c = c * (1.0 - o.a) + o.rgb; }
  gl_FragColor = vec4(c, 1.0);
}"""
    }
}
