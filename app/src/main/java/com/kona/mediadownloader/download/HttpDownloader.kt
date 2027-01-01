package com.kona.mediadownloader.download

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.RangePlanner
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.HttpClients
import com.kona.mediadownloader.net.executeCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

typealias ProgressCallback = suspend (done: Long, total: Long?) -> Unit

/** Resumable HTTP download. Uses Range requests only when the server proves it supports them. */
class HttpDownloader(
    private val client: OkHttpClient = HttpClients.shared,
    private val http: Http = Http(client),
    private val chunkSize: Long = 8L * 1024 * 1024,
    private val maxRetries: Int = 4,
    private val retryDelayMs: Long = 1500,
) {
    private class Fetched(val written: Long, val finished: Boolean)

    suspend fun download(stream: StreamOption, file: File, onProgress: ProgressCallback) {
        file.parentFile?.mkdirs()
        val probe = http.probe(stream.url, stream.headers)
        if (probe.code !in 200..299 && probe.code != 416) throw ErrorMapper.fromHttp(probe.code, stream.url)
        val total = probe.totalBytes ?: stream.sizeBytes
        val ranges = probe.acceptsRanges

        var pos = if (file.exists()) file.length() else 0L
        if (pos > 0 && (!ranges || (total != null && pos > total))) { file.delete(); pos = 0 }
        if (total != null && pos == total) { onProgress(pos, total); return }
        onProgress(pos, total)

        if (!ranges) {
            val r = fetchWithRetry(stream, null, file, append = false, startAt = 0, total, onProgress)
            if (total != null && file.length() != total && r.written >= 0) {
                throw KonaError(ErrorCode.INTERRUPTED, "Download ended early (${file.length()} of $total bytes)")
            }
            return
        }
        var finished = false
        var stalls = 0
        while (!finished) {
            currentCoroutineContext().ensureActive()
            val range = RangePlanner.nextRange(pos, total, if (stream.chunked) chunkSize else null) ?: break
            val r = fetchWithRetry(stream, range, file, append = pos > 0, startAt = pos, total, onProgress)
            pos = file.length()
            if (r.written == 0L && !r.finished && ++stalls > 2) {
                throw KonaError(ErrorCode.INTERRUPTED, "Server returned no data")
            }
            finished = r.finished || (total == null && r.written == 0L)
        }
        if (total != null && file.length() != total) {
            throw KonaError(ErrorCode.INTERRUPTED, "Download ended early (${file.length()} of $total bytes)")
        }
        onProgress(file.length(), total ?: file.length())
    }

    private suspend fun fetchWithRetry(
        stream: StreamOption, range: com.kona.mediadownloader.core.ByteRange?, file: File, append: Boolean,
        startAt: Long, total: Long?, onProgress: ProgressCallback,
    ): Fetched {
        var attempt = 0
        var app = append
        var start = startAt
        while (true) {
            try {
                return fetch(stream, range?.copy(start = start), file, app, total, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: KonaError) {
                throw e
            } catch (e: IOException) {
                if (++attempt > maxRetries) throw KonaError(ErrorCode.INTERRUPTED, "Connection lost: ${e.message}", e)
                delay(retryDelayMs * attempt)
                start = file.length() // continue from what is already on disk
                app = start > 0
            }
        }
    }

    private suspend fun fetch(
        stream: StreamOption, range: com.kona.mediadownloader.core.ByteRange?, file: File, append: Boolean,
        total: Long?, onProgress: ProgressCallback,
    ): Fetched {
        val rb = Request.Builder().url(stream.url).get()
        stream.headers.forEach { (k, v) -> rb.header(k, v) }
        if (range != null) rb.header("Range", range.copy(start = range.start).header())
        return client.executeCancellable(rb.build()) { resp ->
            when {
                resp.code == 416 -> return@executeCancellable Fetched(0, true)
                resp.code >= 500 -> throw IOException("HTTP ${resp.code}")
                resp.code !in 200..299 -> throw ErrorMapper.fromHttp(resp.code, stream.url)
            }
            val partial = resp.code == 206
            if (range != null && range.start > 0 && !partial) {
                throw KonaError(ErrorCode.INTERRUPTED, "Server ignored the Range request while resuming")
            }
            val body = resp.body ?: throw IOException("Empty body")
            val append2 = append && partial
            val base = if (append2) file.length() else 0L
            var written = 0L
            var lastReport = 0L
            FileOutputStream(file, append2).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        val now = System.nanoTime()
                        if (now - lastReport > 250_000_000L) { lastReport = now; onProgress(base + written, total) }
                    }
                }
            }
            onProgress(base + written, total)
            // A 200 with no Range sent (or ignored at offset 0) means the whole file arrived.
            Fetched(written, finished = !partial || (range?.end == null))
        }
    }
}
