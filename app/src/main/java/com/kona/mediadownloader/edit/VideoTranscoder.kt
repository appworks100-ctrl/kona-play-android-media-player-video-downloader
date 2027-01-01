package com.kona.mediadownloader.edit

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Re-encodes the picture of a video to H.264 with the phone's own decoder and encoder: cropped, turned, made
 * smaller and cut at the exact frame. Frames stay on the graphics chip all the way. Writes a video-only MP4.
 * Must run on one thread from start to end (the drawing context belongs to it).
 */
internal object VideoTranscoder {
    private const val STALL_MS = 15_000L

    fun run(
        ctx: Context, uri: Uri, out: File, startUs: Long, endUs: Long,
        crop: CropRect, rotate: Int, maxShort: Int, tick: (Float) -> Unit,
    ) {
        val track = TrackReader(ctx, uri, "video/")
        val frames = HandlerThread("kona-edit-frames").apply { start() }
        var enc: MediaCodec? = null
        var dec: MediaCodec? = null
        var gl: FrameDrawer? = null
        var input: Surface? = null
        var muxer: MediaMuxer? = null
        var muxing = false
        try {
            val f = track.format
            val w = if (f.containsKey("crop-right")) f.int("crop-right", 0) - f.int("crop-left", 0) + 1 else f.int(MediaFormat.KEY_WIDTH, 0)
            val h = if (f.containsKey("crop-bottom")) f.int("crop-bottom", 0) - f.int("crop-top", 0) + 1 else f.int(MediaFormat.KEY_HEIGHT, 0)
            if (w <= 0 || h <= 0) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Unknown picture size")
            val turn = (f.int(MediaFormat.KEY_ROTATION, 0) + rotate + 360) % 360
            // The turn is done while drawing, so the decoder must not do it as well.
            f.setInteger(MediaFormat.KEY_ROTATION, 0)
            val transfer = f.int(MediaFormat.KEY_COLOR_TRANSFER, 0)
            if (Build.VERSION.SDK_INT >= 31 && (transfer == MediaFormat.COLOR_TRANSFER_HLG || transfer == MediaFormat.COLOR_TRANSFER_ST2084)) {
                f.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }
            val fps = f.int(MediaFormat.KEY_FRAME_RATE, 30).coerceIn(10, 60)

            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val (ow, oh) = supported(enc, if (turn % 180 == 0) w else h, if (turn % 180 == 0) h else w, crop, maxShort)
            enc.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ow, oh).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, EditMath.videoBitrate(ow, oh, fps))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            input = enc.createInputSurface()
            enc.start()
            gl = FrameDrawer(input, ow, oh, EditMath.texCoords(crop, turn), Handler(frames.looper))

            val name = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f) }.getOrNull()
            dec = if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createDecoderByType(f.mime())
            dec.configure(f, gl.surface, null, 0)
            dec.start()
            track.ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val di = MediaCodec.BufferInfo()
            val ei = MediaCodec.BufferInfo()
            var fedAll = false
            var drawnAll = false
            var drawn = 0
            var trackId = -1
            var last = SystemClock.elapsedRealtime()
            while (true) {
                if (!fedAll) {
                    val i = dec.dequeueInputBuffer(0)
                    if (i >= 0) {
                        val n = track.ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                        val t = track.ex.sampleTime
                        // Half a second more than needed: frames are stored in a different order than shown.
                        if (n < 0 || t > endUs + 500_000) { dec.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fedAll = true }
                        else { dec.queueInputBuffer(i, 0, n, t, 0); track.ex.advance() }
                        last = SystemClock.elapsedRealtime()
                    }
                }
                if (!drawnAll) {
                    val i = dec.dequeueOutputBuffer(di, 4_000)
                    if (i >= 0) {
                        val t = di.presentationTimeUs
                        val eos = di.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        val show = di.size > 0 && t in startUs..endUs
                        dec.releaseOutputBuffer(i, show)
                        if (show) {
                            gl.draw((t - startUs) * 1000)
                            drawn++
                            tick(((t - startUs).toFloat() / (endUs - startUs).coerceAtLeast(1)).coerceIn(0f, 1f))
                        }
                        if (eos || t > endUs) { enc.signalEndOfInputStream(); drawnAll = true }
                        last = SystemClock.elapsedRealtime()
                    }
                }
                var ended = false
                while (true) {
                    val i = enc.dequeueOutputBuffer(ei, if (drawnAll) 4_000 else 0)
                    if (i == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    last = SystemClock.elapsedRealtime()
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { trackId = muxer.addTrack(enc.outputFormat); muxer.start(); muxing = true; continue }
                    if (i < 0) continue
                    val b = enc.getOutputBuffer(i)
                    if (b != null && ei.size > 0 && muxing && ei.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        b.position(ei.offset); b.limit(ei.offset + ei.size)
                        muxer.writeSampleData(trackId, b, ei)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (ei.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { ended = true; break }
                }
                if (ended) break
                tick(-1f)
                if (SystemClock.elapsedRealtime() - last > STALL_MS) stuck("video encoder")
            }
            if (drawn == 0) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No picture in the chosen part")
            muxing = false
            muxer.stop()
        } finally {
            runCatching { dec?.stop() }; runCatching { dec?.release() }
            runCatching { gl?.release() }
            runCatching { enc?.stop() }; runCatching { enc?.release() }
            runCatching { input?.release() }
            if (muxing) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            track.close()
            frames.quitSafely()
        }
    }

    /** The wanted size, made smaller step by step until the encoder of this phone accepts it. */
    private fun supported(enc: MediaCodec, w: Int, h: Int, crop: CropRect, maxShort: Int): Pair<Int, Int> {
        val caps = enc.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
        val align = maxOf(2, caps.widthAlignment, caps.heightAlignment)
        var limit = maxShort
        repeat(8) {
            val s = EditMath.outputSize(w, h, crop, limit, align)
            if (runCatching { caps.isSizeSupported(s.first, s.second) }.getOrDefault(false)) return s
            limit = minOf(s.first, s.second) * 4 / 5
        }
        return EditMath.outputSize(w, h, crop, 480, 16)
    }
}

/** Draws decoded frames on the encoder's surface through a small OpenGL program. */
private class FrameDrawer(target: Surface, private val w: Int, private val h: Int, tex: FloatArray, handler: Handler) {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE
    private val program: Int
    private val texture: Int
    private val source: SurfaceTexture
    val surface: Surface
    private val arrived = Semaphore(0)
    private val matrix = FloatArray(16)
    private val points = floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val coords = floats(tex)

    init {
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        EGL14.eglChooseConfig(display, intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142 /* EGL_RECORDABLE_ANDROID */, 1, EGL14.EGL_NONE,
        ), 0, configs, 0, 1, n, 0)
        check(n[0] > 0) { "EGL config" }
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        window = EGL14.eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, window, window, context)) { "EGL surface" }
        program = link(VERTEX, FRAGMENT)
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        texture = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        for ((k, value) in listOf(
            GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR,
            GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE,
        )) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, value)
        source = SurfaceTexture(texture)
        source.setOnFrameAvailableListener({ arrived.release() }, handler)
        surface = Surface(source)
    }

    /** Waits for the frame just released by the decoder, draws it and hands it to the encoder. */
    fun draw(timeNs: Long) {
        if (!arrived.tryAcquire(5, TimeUnit.SECONDS)) stuck("video decoder")
        source.updateTexImage()
        source.getTransformMatrix(matrix)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTex"), 1, false, matrix, 0)
        attribute("aPos", points)
        attribute("aTex", coords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(display, window, timeNs)
        EGL14.eglSwapBuffers(display, window)
    }

    private fun attribute(name: String, data: java.nio.FloatBuffer) {
        val a = GLES20.glGetAttribLocation(program, name)
        data.position(0)
        GLES20.glEnableVertexAttribArray(a)
        GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 8, data)
    }

    fun release() {
        surface.release()
        source.release()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, window)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        // eglTerminate is left out: the display is shared with the rest of the app.
    }

    private fun link(vertex: String, fragment: String): Int {
        fun compile(type: Int, code: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, code); GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "Shader: " + GLES20.glGetShaderInfoLog(s) }
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(p)
        return p
    }

    private fun floats(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

    private companion object {
        const val VERTEX = "attribute vec4 aPos; attribute vec4 aTex; uniform mat4 uTex; varying vec2 vTex;" +
            "void main() { gl_Position = aPos; vTex = (uTex * vec4(aTex.xy, 0.0, 1.0)).xy; }"
        const val FRAGMENT = "#extension GL_OES_EGL_image_external : require\nprecision highp float; varying vec2 vTex;" +
            "uniform samplerExternalOES uImage; void main() { gl_FragColor = texture2D(uImage, vTex); }"
    }
}
