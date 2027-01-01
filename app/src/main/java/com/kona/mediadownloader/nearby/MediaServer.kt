package com.kona.mediadownloader.nearby

import android.content.Context
import android.net.Uri
import com.kona.mediadownloader.net.HttpClients
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.FileInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Hands the one file being cast to the TV over Wi-Fi. It listens only on the phone's local address,
 * only while casting, and only under a random link that changes with every file.
 */
class MediaServer(private val ctx: Context, address: InetAddress) {
    private class Shared(val path: String, val uri: Uri, val mime: String)

    private val socket = ServerSocket(0, 16, address)
    private val pool = Executors.newCachedThreadPool()
    private val base = "http://${address.hostAddress}:${socket.localPort}"
    @Volatile private var shared: Shared? = null

    init {
        thread(name = "kona-cast-server", isDaemon = true) {
            while (!socket.isClosed) {
                val s = runCatching { socket.accept() }.getOrNull() ?: continue
                runCatching { pool.execute { runCatching { s.use { serve(it) } } } }.onFailure { runCatching { s.close() } }
            }
        }
    }

    /** Makes [uri] the only file that can be fetched, and returns its link. */
    fun share(uri: Uri, mime: String): String {
        val path = "/" + UUID.randomUUID().toString().replace("-", "")
        shared = Shared(path, uri, mime)
        return base + path
    }

    fun close() { shared = null; runCatching { socket.close() }; pool.shutdownNow() }

    private fun serve(s: Socket) {
        s.soTimeout = 15_000
        val input = s.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val c = input.read()
            if (c < 0 || head.length > 16_384) return
            head.append(c.toChar())
        }
        val lines = head.split("\r\n")
        val first = lines[0].split(' ')
        if (first.size < 2) return
        val method = first[0]
        val range = lines.firstOrNull { it.startsWith("range:", true) }?.substringAfter(':')?.trim()
        val out = BufferedOutputStream(s.getOutputStream(), 64 * 1024)
        fun refuse(status: String, extra: String = "") {
            out.write("HTTP/1.1 $status\r\n${extra}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
        }
        val f = shared
        if (f == null || first[1] != f.path) return refuse("404 Not Found")
        if (method != "GET" && method != "HEAD") return refuse("405 Method Not Allowed")
        val send = method == "GET"
        fun header(status: String, length: Long, contentRange: String?) = out.write(buildString {
            append("HTTP/1.1 ").append(status).append("\r\nContent-Type: ").append(f.mime).append("\r\nAccept-Ranges: bytes\r\n")
            if (length >= 0) append("Content-Length: ").append(length).append("\r\n")
            if (contentRange != null) append("Content-Range: ").append(contentRange).append("\r\n")
            append("contentFeatures.dlna.org: ").append(Dlna.FEATURES).append("\r\ntransferMode.dlna.org: Streaming\r\nConnection: close\r\n\r\n")
        }.toByteArray())

        if (f.uri.scheme == "http" || f.uri.scheme == "https") {
            // Many TVs cannot open secure links themselves, so the phone passes the data on.
            val rq = Request.Builder().url(f.uri.toString()).apply { if (range != null) header("Range", range) }.build()
            HttpClients.shared.newCall(rq).execute().use { r ->
                val word = if (r.code == 206) "Partial Content" else if (r.isSuccessful) "OK" else "Error"
                header("${r.code} $word", r.body?.contentLength() ?: 0L, r.header("Content-Range"))
                if (send) r.body?.byteStream()?.let { pump(it, out, Long.MAX_VALUE) }
            }
            out.flush()
            return
        }
        val fd = ctx.contentResolver.openFileDescriptor(f.uri, "r") ?: return refuse("404 Not Found")
        fd.use {
            val size = fd.statSize
            val r = range?.let { h -> parseRange(h, size) }
            if (range != null && r == null && size > 0) return refuse("416 Range Not Satisfiable", "Content-Range: bytes */$size\r\n")
            FileInputStream(fd.fileDescriptor).use { file ->
                if (r != null) {
                    val n = r.last - r.first + 1
                    header("206 Partial Content", n, "bytes ${r.first}-${r.last}/$size")
                    if (send) { file.channel.position(r.first); pump(file, out, n) }
                } else {
                    header("200 OK", size, null)
                    if (send) pump(file, out, Long.MAX_VALUE)
                }
            }
        }
        out.flush()
    }

    private fun pump(from: InputStream, to: BufferedOutputStream, count: Long) {
        val buf = ByteArray(64 * 1024)
        var left = count
        while (left > 0) {
            val n = from.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) break
            to.write(buf, 0, n)
            left -= n
        }
    }

    companion object {
        /** "bytes=a-b", "bytes=a-" or "bytes=-n" for a file of [size] bytes; null when it does not fit. */
        internal fun parseRange(h: String, size: Long): LongRange? {
            if (size <= 0 || !h.startsWith("bytes=")) return null
            val parts = h.removePrefix("bytes=").substringBefore(',').split('-').map { it.trim() }
            if (parts.size != 2) return null
            val a = parts[0].toLongOrNull()
            val b = parts[1].toLongOrNull()
            val from: Long
            val to: Long
            if (parts[0].isEmpty()) {
                if (b == null || b <= 0) return null
                from = (size - b).coerceAtLeast(0); to = size - 1
            } else {
                from = a ?: return null
                to = minOf(b ?: (size - 1), size - 1)
            }
            return if (from in 0..to) from..to else null
        }
    }
}
