package com.kona.mediadownloader.edit

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.download.MediaProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/** What the editor knows about the file it opened. */
data class EditSource(
    val uri: Uri, val durationMs: Long, val fileMime: String?,
    val videoMime: String?, val audioMime: String?,
    /** Size as displayed (after the turn stored in the file). */
    val width: Int, val height: Int,
) {
    val hasVideo get() = videoMime != null && width > 0 && height > 0
    val hasAudio get() = audioMime != null
    val sameAudio: OutFormat? get() = EditMath.sameAudio(audioMime, fileMime)
}

data class EditRequest(
    val startMs: Long, val endMs: Long, val format: OutFormat,
    val kbps: Int = 192, val volume: Float = 1f, val mute: Boolean = false,
    val crop: CropRect = CropRect(), val rotate: Int = 0, val maxShort: Int = 0, val exact: Boolean = false,
)

/**
 * Cuts, crops and converts with the codecs of the phone only (nothing was added to the app for it).
 * Whatever can be copied is copied without loss; only what really changes is encoded again.
 */
object MediaEditor {
    suspend fun open(ctx: Context, uri: Uri): EditSource = withContext(Dispatchers.IO) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            val formats = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            val v = formats.firstOrNull { it.mime().startsWith("video/") }
            val a = formats.firstOrNull { it.mime().startsWith("audio/") }
            if (v == null && a == null) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No sound or picture found")
            val us = formats.maxOf { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) else 0L }
            val ms = if (us > 0) us / 1000 else retrieverDuration(ctx, uri)
            if (ms <= 0) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "The length of this file is unknown")
            val turned = v != null && v.int(MediaFormat.KEY_ROTATION, 0) % 180 != 0
            val w = v?.int(MediaFormat.KEY_WIDTH, 0) ?: 0
            val h = v?.int(MediaFormat.KEY_HEIGHT, 0) ?: 0
            val mime = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
                ?: if (uri.toString().endsWith(".flac", true)) "audio/flac" else null
            EditSource(uri, ms, mime, v?.mime(), a?.mime(), if (turned) h else w, if (turned) w else h)
        } finally { ex.release() }
    }

    private fun retrieverDuration(ctx: Context, uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) { 0L } finally { runCatching { r.release() } }
    }

    /** True when the picture has to be encoded again (slower), false when it is copied as it is. */
    fun encodesVideo(s: EditSource, q: EditRequest): Boolean =
        q.format.isVideo && (q.exact || !q.crop.isFull || q.maxShort in 1 until minOf(s.width, s.height) ||
            !(if (q.format == OutFormat.MP4) EditMath.videoCopiesToMp4(s.videoMime) else EditMath.copyVideoTo(s.videoMime, s.audioMime.takeIf { !q.mute }) == q.format) ||
            // WebM has no place for a turn.
            (q.format == OutFormat.WEBM && q.rotate != 0))

    /** Makes the new file in [dir]; the original is never touched. */
    suspend fun run(ctx: Context, s: EditSource, q: EditRequest, dir: File, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val scope = this
        dir.deleteRecursively()
        dir.mkdirs()
        val start = q.startMs * 1000
        val end = q.endMs * 1000
        val out = File(dir, "result.${q.format.ext}")
        /** Reports progress within a part of the whole and stops when the user cancels; -1 = no news. */
        fun part(from: Float, to: Float): (Float) -> Unit = { p -> scope.ensureActive(); if (p >= 0f) onProgress(from + (to - from) * p) }
        if (q.format.isVideo) {
            val sound = s.hasAudio && !q.mute
            val copyAudio = if (q.format == OutFormat.WEBM) q.volume == 1f else EditMath.copiesAudio(s.audioMime, OutFormat.MP4, q.volume)
            val encode = encodesVideo(s, q)
            if (!encode && (!sound || copyAudio)) copy(ctx, s.uri, out, start, end, true, sound, q.rotate, q.format, part(0f, 1f))
            else {
                // Picture and sound are made one after the other, then joined.
                val v = File(dir, "video.mp4")
                val a = File(dir, "audio.m4a")
                var from = start
                if (encode) VideoTranscoder.run(ctx, s.uri, v, start, end, q.crop, q.rotate, q.maxShort, part(0f, if (sound) 0.85f else 1f))
                else from = copy(ctx, s.uri, v, start, end, true, false, q.rotate, OutFormat.MP4, part(0f, 0.5f))
                if (!sound) v.renameTo(out)
                else {
                    audio(ctx, s, a, from, end, OutFormat.M4A, q.kbps, q.volume, part(if (encode) 0.85f else 0.5f, 0.97f))
                    MediaProcessor.mux(v, a, out, mp4 = true)
                }
                v.delete(); a.delete()
            }
        } else audio(ctx, s, out, start, end, q.format, q.kbps, q.volume, part(0f, 1f))
        ensureActive()
        MediaProcessor.verify(out, expectVideo = q.format.isVideo)
        out
    }

    private fun audio(ctx: Context, s: EditSource, out: File, start: Long, end: Long, format: OutFormat, kbps: Int, volume: Float, tick: (Float) -> Unit) {
        if (EditMath.copiesAudio(s.audioMime, format, volume)) {
            if (format == OutFormat.MP3) copyMp3(ctx, s.uri, out, start, end, tick)
            else copy(ctx, s.uri, out, start, end, false, true, 0, format, tick)
            return
        }
        val target = if (format == OutFormat.MP3 || format == OutFormat.OGG) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "This phone cannot write ${format.ext}") else format
        PcmReader(ctx, s.uri, start, end, volume, if (target == OutFormat.M4A) 48_000 else Int.MAX_VALUE).use { pcm ->
            val total = ((end - start) / 1_000_000f * pcm.rate).coerceAtLeast(1f)
            var frames = 0L
            fun each(write: (ShortArray) -> Unit) {
                while (true) {
                    val p = pcm.read() ?: break
                    write(p)
                    frames += p.size / pcm.channels
                    tick((frames / total).coerceIn(0f, 1f))
                }
            }
            when (target) {
                OutFormat.WAV -> WavWriter(out, pcm.rate, pcm.channels).use { w -> each(w::write) }
                OutFormat.FLAC -> FlacWriter(out).use { w ->
                    PcmEncoder(MediaFormat.MIMETYPE_AUDIO_FLAC, pcm.rate, pcm.channels, 0,
                        onFormat = { f -> w.header(f.getByteBuffer("csd-0")?.let { b -> ByteArray(b.remaining()).also { b.duplicate().get(it) } }) },
                        onConfig = { w.header(it) }) { b, _ -> w.frame(b) }.use { e -> each(e::write); e.finish(); w.finish(e.frames) }
                }
                else -> {
                    val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    var id = -1
                    try {
                        PcmEncoder(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.rate, pcm.channels, kbps,
                            onFormat = { f -> if (id < 0) { id = muxer.addTrack(f); muxer.start() } }) { b, i -> muxer.writeSampleData(id, b, i) }
                            .use { e -> each(e::write); e.finish() }
                        muxer.stop()
                    } finally { runCatching { muxer.release() } }
                }
            }
        }
    }

    /**
     * Copies the tracks between two moments without encoding. A picture can only start at a key frame, so the real
     * start may be a little earlier; it is returned (microseconds).
     */
    private fun copy(
        ctx: Context, uri: Uri, out: File, start: Long, end: Long, video: Boolean, audio: Boolean,
        rotate: Int, format: OutFormat, tick: (Float) -> Unit,
    ): Long {
        val v = if (video) TrackReader(ctx, uri, "video/") else null
        val a = try { if (audio) TrackReader(ctx, uri, "audio/") else null } catch (t: Throwable) { v?.close(); throw t }
        var muxer: MediaMuxer? = null
        try {
            v?.ex?.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val t0 = v?.ex?.sampleTime?.takeIf { it >= 0 } ?: start
            a?.ex?.seekTo(t0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            muxer = MediaMuxer(out.path, when (format) {
                OutFormat.WEBM -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                OutFormat.OGG -> MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            })
            if (v != null && format == OutFormat.MP4) muxer.setOrientationHint((v.format.int(MediaFormat.KEY_ROTATION, 0) + rotate + 360) % 360)
            val vId = v?.let { muxer.addTrack(it.format) } ?: -1
            val aId = a?.let { muxer.addTrack(it.format) } ?: -1
            muxer.start()
            val vBuf = v?.buffer()
            val aBuf = a?.buffer()
            val info = MediaCodec.BufferInfo()
            var vEnd = v == null
            var aEnd = a == null
            var past = -1L
            var written = 0
            var n = 0
            while (!vEnd || !aEnd) {
                val vt = if (vEnd) -1L else v!!.ex.sampleTime
                val at = if (aEnd) -1L else a!!.ex.sampleTime
                if (vt < 0) vEnd = true
                if (at < 0) aEnd = true
                if (vEnd && aEnd) break
                val pickVideo = !vEnd && (aEnd || vt <= at)
                val t = if (pickVideo) vt else at
                if (pickVideo && t > end) {
                    // The first frame after the end is kept with the earlier frames that depend on it.
                    if (past < 0) past = t else if (t > past) { vEnd = true; continue }
                } else if (!pickVideo && t > end) { aEnd = true; continue }
                val r = if (pickVideo) v!! else a!!
                val b = if (pickVideo) vBuf!! else aBuf!!
                b.clear()
                val size = r.ex.readSampleData(b, 0)
                if (size < 0) { if (pickVideo) vEnd = true else aEnd = true; continue }
                if (t >= t0) {
                    val key = if (r.ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    info.set(0, size, t - t0, key)
                    muxer.writeSampleData(if (pickVideo) vId else aId, b, info)
                    written++
                }
                r.ex.advance()
                if (n++ % 64 == 0) tick(((t - t0).toFloat() / (end - t0).coerceAtLeast(1)).coerceIn(0f, 1f))
            }
            if (written == 0) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Nothing in the chosen part")
            muxer.stop()
            return t0
        } finally {
            runCatching { muxer?.release() }
            v?.close(); a?.close()
        }
    }

    /** Copies MP3 frames as they are, with the original tags (title, cover) and a correct length. */
    private fun copyMp3(ctx: Context, uri: Uri, out: File, start: Long, end: Long, tick: (Float) -> Unit) {
        TrackReader(ctx, uri, "audio/").use { r ->
            RandomAccessFile(out, "rw").use { f ->
                f.setLength(0)
                runCatching { id3(ctx, uri) }.getOrNull()?.let { f.write(it) }
                val infoAt = f.filePointer
                var header: Int? = null
                val sizes = ArrayList<Int>()
                val b = r.buffer()
                val bytes = ByteArray(b.capacity())
                r.ex.seekTo(start, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    b.clear()
                    val n = r.ex.readSampleData(b, 0)
                    val t = r.ex.sampleTime
                    if (n < 0 || t > end) break
                    b.position(0); b.limit(n); b.get(bytes, 0, n)
                    if (sizes.isEmpty() && n >= 4) {
                        header = Mp3Info.infoHeader((bytes[0].toInt() and 255 shl 24) or (bytes[1].toInt() and 255 shl 16) or (bytes[2].toInt() and 255 shl 8) or (bytes[3].toInt() and 255))
                        header?.let { f.write(ByteArray(Mp3Info.frameSize(it))) }
                    }
                    f.write(bytes, 0, n)
                    sizes += n
                    if (sizes.size % 256 == 0) tick(((t - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f))
                    r.ex.advance()
                }
                if (sizes.isEmpty()) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Nothing in the chosen part")
                header?.let { f.seek(infoAt); f.write(Mp3Info.build(it, sizes.toIntArray())) }
            }
        }
    }

    /** The ID3v2 block at the start of an MP3 file, or null. */
    private fun id3(ctx: Context, uri: Uri): ByteArray? = ctx.contentResolver.openInputStream(uri)?.use { s ->
        val d = java.io.DataInputStream(s.buffered())
        val h = ByteArray(10)
        d.readFully(h)
        if (h[0] != 'I'.code.toByte() || h[1] != 'D'.code.toByte() || h[2] != '3'.code.toByte()) return@use null
        val size = (6..9).fold(0) { acc, i -> (acc shl 7) or (h[i].toInt() and 0x7F) } + if (h[5].toInt() and 0x10 != 0) 10 else 0
        if (size > 8 shl 20) return@use null
        ByteArray(10 + size).also { h.copyInto(it); d.readFully(it, 10, size) }
    }
}
