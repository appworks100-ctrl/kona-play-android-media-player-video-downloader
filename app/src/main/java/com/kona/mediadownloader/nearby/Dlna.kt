package com.kona.mediadownloader.nearby

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** A TV or network speaker that plays links it is given (UPnP / DLNA "media renderer"). */
data class TvDevice(
    val id: String, val name: String, val model: String,
    val transport: HttpUrl, val transportType: String, val volume: HttpUrl?, val volumeType: String?,
)

/** The Wi-Fi (or cable) network the phone is on, with its own address there. */
class LocalNet(val network: Network, val address: Inet4Address) {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().socketFactory(network.socketFactory)
            .connectTimeout(4, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).followRedirects(false).build()
    }

    companion object {
        @Suppress("DEPRECATION")
        fun find(ctx: Context): LocalNet? {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            for (n in cm.allNetworks) {
                val c = cm.getNetworkCapabilities(n) ?: continue
                if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
                val a = cm.getLinkProperties(n)?.linkAddresses?.firstNotNullOfOrNull { it.address as? Inet4Address } ?: continue
                return LocalNet(n, a)
            }
            return null
        }
    }
}

object Dlna {
    private const val AV = "urn:schemas-upnp-org:service:AVTransport:"
    private const val RC = "urn:schemas-upnp-org:service:RenderingControl:"

    /** Asks the network who can play media, and calls [onFound] for each answer. Takes about 5 seconds. */
    suspend fun search(ctx: Context, net: LocalNet, onFound: (TvDevice) -> Unit) = withContext(Dispatchers.IO) {
        val lock = ctx.applicationContext.getSystemService(WifiManager::class.java).createMulticastLock("kona-ssdp").apply { setReferenceCounted(false) }
        runCatching { lock.acquire() }
        try {
            coroutineScope {
                DatagramSocket().use { s ->
                    net.network.bindSocket(s)
                    s.soTimeout = 400
                    val group = InetAddress.getByName("239.255.255.250")
                    val seen = HashSet<String>()
                    val start = System.nanoTime()
                    var sent = 0
                    val buf = ByteArray(4096)
                    while (true) {
                        val ms = (System.nanoTime() - start) / 1_000_000
                        if (ms > 5_000) break
                        // UDP may lose packets, so the question is asked three times.
                        if (sent < 3 && ms >= sent * 900L) {
                            sent++
                            for (st in listOf("urn:schemas-upnp-org:device:MediaRenderer:1", AV + "1")) {
                                val q = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                                runCatching { s.send(DatagramPacket(q, q.size, group, 1900)) }
                            }
                        }
                        val p = DatagramPacket(buf, buf.size)
                        try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                        val text = String(p.data, 0, p.length, Charsets.UTF_8)
                        val loc = text.lineSequence().firstOrNull { it.startsWith("location:", true) }
                            ?.substringAfter(':')?.trim()?.toHttpUrlOrNull() ?: continue
                        // Only the device that answered may describe itself, so an answer cannot point the app elsewhere.
                        if (loc.host != p.address.hostAddress || !seen.add(loc.toString())) continue
                        async {
                            val d = runCatching { describe(net, loc) }.getOrNull()
                            if (d != null) withContext(Dispatchers.Main) { onFound(d) }
                        }
                    }
                }
            }
        } finally { runCatching { lock.release() } }
    }

    private fun describe(net: LocalNet, location: HttpUrl): TvDevice? {
        val xml = net.client.newCall(Request.Builder().url(location).build()).execute().use { r ->
            if (!r.isSuccessful) return null
            r.peekBody(512L * 1024).string()
        }
        return parse(xml, location)
    }

    internal fun parse(xml: String, location: HttpUrl): TvDevice? {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val services = doc.select("service")
        fun service(type: String): Pair<HttpUrl, String>? {
            val s = services.firstOrNull { it.selectFirst("serviceType")?.text().orEmpty().trim().startsWith(type) } ?: return null
            val url = location.resolve(s.selectFirst("controlURL")?.text()?.trim().orEmpty())?.takeIf { it.host == location.host } ?: return null
            return url to s.selectFirst("serviceType")!!.text().trim()
        }
        val av = service(AV) ?: return null
        val rc = service(RC)
        return TvDevice(
            id = doc.selectFirst("UDN")?.text()?.trim()?.ifBlank { null } ?: location.toString(),
            name = doc.selectFirst("friendlyName")?.text()?.trim().orEmpty(),
            model = listOfNotNull(doc.selectFirst("manufacturer")?.text(), doc.selectFirst("modelName")?.text()).joinToString(" ").take(60),
            transport = av.first, transportType = av.second, volume = rc?.first, volumeType = rc?.second,
        )
    }

    // ── Commands ──

    private fun call(net: LocalNet, url: HttpUrl, type: String, action: String, args: List<Pair<String, String>>): Document {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:$action xmlns:u=\"$type\"><InstanceID>0</InstanceID>" +
            args.joinToString("") { (k, v) -> "<$k>${esc(v)}</$k>" } + "</u:$action></s:Body></s:Envelope>"
        val req = Request.Builder().url(url).header("SOAPACTION", "\"$type#$action\"")
            .post(body.toByteArray().toRequestBody("text/xml; charset=\"utf-8\"".toMediaType())).build()
        return net.client.newCall(req).execute().use { r ->
            val text = r.peekBody(256L * 1024).string()
            if (!r.isSuccessful) throw IOException("$action: HTTP ${r.code}")
            Jsoup.parse(text, "", Parser.xmlParser())
        }
    }

    private suspend fun av(net: LocalNet, d: TvDevice, action: String, vararg args: Pair<String, String>): Document =
        withContext(Dispatchers.IO) { call(net, d.transport, d.transportType, action, args.toList()) }

    suspend fun load(net: LocalNet, d: TvDevice, url: String, title: String, artist: String?, mime: String) {
        av(net, d, "SetAVTransportURI", "CurrentURI" to url, "CurrentURIMetaData" to didl(url, title, artist, mime))
    }
    suspend fun play(net: LocalNet, d: TvDevice) { av(net, d, "Play", "Speed" to "1") }
    suspend fun pause(net: LocalNet, d: TvDevice) { av(net, d, "Pause") }
    suspend fun stop(net: LocalNet, d: TvDevice) { av(net, d, "Stop") }
    suspend fun seek(net: LocalNet, d: TvDevice, ms: Long) { av(net, d, "Seek", "Unit" to "REL_TIME", "Target" to clock(ms)) }
    suspend fun state(net: LocalNet, d: TvDevice): String =
        av(net, d, "GetTransportInfo").selectFirst("CurrentTransportState")?.text()?.trim().orEmpty()

    /** Position and length in milliseconds; length 0 when unknown. */
    suspend fun position(net: LocalNet, d: TvDevice): Pair<Long, Long> {
        val x = av(net, d, "GetPositionInfo")
        return millis(x.selectFirst("RelTime")?.text()) to millis(x.selectFirst("TrackDuration")?.text())
    }

    suspend fun volume(net: LocalNet, d: TvDevice): Int? {
        val u = d.volume ?: return null
        return withContext(Dispatchers.IO) {
            call(net, u, d.volumeType!!, "GetVolume", listOf("Channel" to "Master")).selectFirst("CurrentVolume")?.text()?.trim()?.toIntOrNull()
        }
    }

    suspend fun setVolume(net: LocalNet, d: TvDevice, v: Int) {
        val u = d.volume ?: return
        withContext(Dispatchers.IO) {
            call(net, u, d.volumeType!!, "SetVolume", listOf("Channel" to "Master", "DesiredVolume" to v.coerceIn(0, 100).toString()))
        }
    }

    const val FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

    private fun didl(url: String, title: String, artist: String?, mime: String): String {
        val cls = if (mime.startsWith("video") || "mpegurl" in mime.lowercase()) "object.item.videoItem" else "object.item.audioItem.musicTrack"
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${esc(title)}</dc:title>" +
            (if (artist.isNullOrBlank()) "" else "<upnp:artist>${esc(artist)}</upnp:artist>") +
            "<upnp:class>$cls</upnp:class><res protocolInfo=\"http-get:*:$mime:$FEATURES\">${esc(url)}</res></item></DIDL-Lite>"
    }

    internal fun esc(s: String) = s.filter { it >= ' ' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    internal fun clock(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return "%02d:%02d:%02d".format(java.util.Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
    }

    internal fun millis(t: String?): Long {
        val p = t?.trim()?.substringBefore('.')?.split(':')?.map { it.toLongOrNull() ?: return 0L } ?: return 0L
        return if (p.size == 3) (p[0] * 3600 + p[1] * 60 + p[2]) * 1000 else 0L
    }

    fun mimeOf(ctx: Context, uri: Uri, declared: String?): String {
        declared?.takeIf { '/' in it }?.let { return it }
        if (uri.scheme == "content") ctx.contentResolver.getType(uri)?.let { return it }
        return when (uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()) {
            "m4a", "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg", "opus", "oga" -> "audio/ogg"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            "m3u8" -> "application/vnd.apple.mpegurl"
            else -> "audio/mpeg"
        }
    }
}
