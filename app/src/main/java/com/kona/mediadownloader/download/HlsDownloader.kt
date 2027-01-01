package com.kona.mediadownloader.download

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.HttpClients
import com.kona.mediadownloader.net.executeCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/**
 * HLS audio downloader for unencrypted media playlists. The optional init segment (#EXT-X-MAP, fMP4) and all
 * media segments are concatenated into one file; the caller then remuxes AAC to .m4a (MP3 is used as-is).
 * Resume works at segment granularity using a sidecar "<file>.idx" ("segmentsDone:fileLength").
 * Unsupported variants (encryption, byte ranges) fail with a clear UNSUPPORTED_STREAM error.
 */
class HlsDownloader(private val http: Http = Http()) {

    internal class Playlist(val init: String?, val segments: List<String>)

    suspend fun download(stream: StreamOption, file: File, onProgress: ProgressCallback) {
        file.parentFile?.mkdirs()
        val pl = resolvePlaylist(stream.url, stream.headers)
        val idx = File(file.path + ".idx")

        var done = 0
        var resumed = false
        if (file.exists() && idx.exists()) {
            val parts = idx.readText().split(':')
            val c = parts[0].toIntOrNull()
            val len = parts.getOrNull(1)?.toLongOrNull()
            if (c != null && len != null && len <= file.length() && c <= pl.segments.size) {
                RandomAccessFile(file, "rw").use { it.setLength(len) }
                done = c; resumed = true
            }
        }
        if (!resumed) {
            file.delete(); idx.delete()
            if (pl.init != null) {
                fetchAppend(pl.init, stream.headers, file, idx)
                idx.writeText("0:${file.length()}")
            }
        }

        for (i in done until pl.segments.size) {
            currentCoroutineContext().ensureActive()
            fetchAppend(pl.segments[i], stream.headers, file, idx)
            idx.writeText("${i + 1}:${file.length()}")
            val bytes = file.length()
            onProgress(bytes, bytes * pl.segments.size / (i + 1))
        }
        onProgress(file.length(), file.length())
    }

    private suspend fun fetchAppend(url: String, headers: Map<String, String>, file: File, idx: File) {
        var attempt = 0
        while (true) {
            try {
                fetchSegment(url, headers, file)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: KonaError) {
                throw e
            } catch (e: IOException) {
                if (++attempt > 3) throw KonaError(ErrorCode.INTERRUPTED, "Connection lost: ${e.message}", e)
                // roll back a partially written segment, then retry
                val ok = idx.takeIf { it.exists() }?.readText()?.split(':')?.getOrNull(1)?.toLongOrNull() ?: 0L
                RandomAccessFile(file, "rw").use { it.setLength(ok) }
                delay(1000L * attempt)
            }
        }
    }

    private suspend fun fetchSegment(url: String, headers: Map<String, String>, file: File) {
        val rb = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> rb.header(k, v) }
        HttpClients.shared.executeCancellable(rb.build()) { resp ->
            if (!resp.isSuccessful) {
                throw if (resp.code >= 500) IOException("HTTP ${resp.code}") else ErrorMapper.fromHttp(resp.code, url)
            }
            FileOutputStream(file, true).use { out ->
                resp.body!!.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
        }
    }

    internal suspend fun resolvePlaylist(playlistUrl: String, headers: Map<String, String>): Playlist {
        var url = playlistUrl
        var text = http.getText(url, headers)
        if (text.contains("#EXT-X-STREAM-INF")) {
            // Master playlist: take the highest-bandwidth variant.
            val lines = text.lines()
            var best: Pair<Long, String>? = null
            for ((i, l) in lines.withIndex()) {
                if (l.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
                    if (best == null || bw > best.first) best = bw to uri
                }
            }
            val variant = best?.second ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Empty HLS master playlist")
            url = url.toHttpUrl().resolve(variant)?.toString() ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Bad HLS variant URL")
            text = http.getText(url, headers)
        }
        val base = url.toHttpUrl()
        if (text.contains("#EXT-X-BYTERANGE")) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "HLS byte-range segments are not supported")
        val key = Regex("#EXT-X-KEY:([^\\n]*)").find(text)?.groupValues?.get(1)
        if (key != null && !key.contains("METHOD=NONE")) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Encrypted HLS streams are not supported")

        var init: String? = null
        Regex("#EXT-X-MAP:([^\\n]*)").find(text)?.groupValues?.get(1)?.let { attrs ->
            if (attrs.contains("BYTERANGE")) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "HLS byte-range init segments are not supported")
            val uri = Regex("URI=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
                ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "HLS init segment has no URI")
            init = base.resolve(uri)?.toString() ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Bad HLS init segment URL")
        }
        val segs = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { base.resolve(it)?.toString() ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "Bad segment URL") }
        if (segs.isEmpty()) throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "HLS playlist has no segments")
        return Playlist(init, segs)
    }
}
