package com.kona.mediadownloader.download

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/** Lossless muxing / demuxing with the platform's MediaMuxer (no re-encoding, no extra native libraries). */
object MediaProcessor {
    private const val DEFAULT_BUFFER = 8 * 1024 * 1024

    private fun firstTrack(ex: MediaExtractor, prefix: String): Int {
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(prefix)) return i
        }
        throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No $prefix track found in the downloaded stream")
    }

    private fun bufferSize(f: MediaFormat) =
        if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxOf(f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 1 shl 20) else DEFAULT_BUFFER

    /** Combines a video-only and an audio-only file into [out] (MP4 or WebM). */
    suspend fun mux(video: File, audio: File, out: File, mp4: Boolean) = withContext(Dispatchers.IO) {
        out.delete()
        val vEx = MediaExtractor()
        val aEx = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            vEx.setDataSource(video.path)
            aEx.setDataSource(audio.path)
            val vTrack = firstTrack(vEx, "video/")
            val aTrack = firstTrack(aEx, "audio/")
            val vFmt = vEx.getTrackFormat(vTrack)
            val aFmt = aEx.getTrackFormat(aTrack)
            muxer = MediaMuxer(out.path, if (mp4) MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 else MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
            if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) muxer.setOrientationHint(vFmt.getInteger(MediaFormat.KEY_ROTATION))
            val vIdx = muxer.addTrack(vFmt)
            val aIdx = muxer.addTrack(aFmt)
            muxer.start(); started = true
            vEx.selectTrack(vTrack); aEx.selectTrack(aTrack)
            val vBuf = ByteBuffer.allocate(bufferSize(vFmt))
            val aBuf = ByteBuffer.allocate(bufferSize(aFmt))
            val info = android.media.MediaCodec.BufferInfo()
            var n = 0
            while (true) {
                if (n++ % 256 == 0) currentCoroutineContext().ensureActive()
                val vt = vEx.sampleTime
                val at = aEx.sampleTime
                if (vt < 0 && at < 0) break
                val useVideo = at < 0 || (vt in 0..at)
                val (ex, buf, idx) = if (useVideo) Triple(vEx, vBuf, vIdx) else Triple(aEx, aBuf, aIdx)
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                if (size < 0) { ex.advance(); continue }
                info.set(0, size, ex.sampleTime, ex.sampleFlags)
                muxer.writeSampleData(idx, buf, info)
                ex.advance()
            }
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            vEx.release(); aEx.release()
        }
    }

    /** Copies the AAC audio track of an MP4 into a standalone .m4a (no re-encode). */
    suspend fun extractAudio(src: File, out: File) = withContext(Dispatchers.IO) {
        out.delete()
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ex.setDataSource(src.path)
            val track = firstTrack(ex, "audio/")
            val fmt = ex.getTrackFormat(track)
            if (fmt.getString(MediaFormat.KEY_MIME) != "audio/mp4a-latm") {
                throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "The audio track is not AAC and cannot be copied without re-encoding")
            }
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val idx = muxer.addTrack(fmt)
            muxer.start(); started = true
            ex.selectTrack(track)
            val buf = ByteBuffer.allocate(bufferSize(fmt))
            val info = android.media.MediaCodec.BufferInfo()
            val t0 = ex.sampleTime.coerceAtLeast(0L) // HLS/TS sources start at a non-zero PTS
            var n = 0
            while (true) {
                if (n++ % 256 == 0) currentCoroutineContext().ensureActive()
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                info.set(0, size, (ex.sampleTime - t0).coerceAtLeast(0L), ex.sampleFlags)
                muxer.writeSampleData(idx, buf, info)
                ex.advance()
            }
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            ex.release()
        }
    }

    /** Opens the finished file with the platform parser: it must have a duration and the expected track. */
    fun verify(file: File, expectVideo: Boolean) {
        if (!file.exists() || file.length() == 0L) throw KonaError(ErrorCode.VERIFICATION_FAILED, "Output file is missing or empty")
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (dur == null || dur <= 0) throw KonaError(ErrorCode.VERIFICATION_FAILED, "File has no readable duration")
            if (expectVideo && r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                throw KonaError(ErrorCode.VERIFICATION_FAILED, "File contains no video track")
            }
            if (!expectVideo && r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "yes") {
                throw KonaError(ErrorCode.VERIFICATION_FAILED, "File contains no audio track")
            }
        } catch (e: KonaError) {
            throw e
        } catch (e: Exception) {
            throw KonaError(ErrorCode.VERIFICATION_FAILED, "File could not be parsed as media: ${e.message}", e)
        } finally {
            runCatching { r.release() }
        }
    }
}
