package com.kona.mediadownloader.playback

import android.content.Context
import com.kona.mediadownloader.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.util.UUID

/** A saved radio station or live stream link. */
@Serializable
data class Station(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    /** "radio" (audio) or "live" (video / TV stream). */
    val kind: String = KIND_RADIO,
    val logo: String? = null,
    val tags: String? = null,
    val country: String? = null,
    val favorite: Boolean = false,
    /** False for a directory station that was only played, not added to "My stations". */
    val saved: Boolean = true,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0,
    /** The user's own grouping, e.g. "Quran", "News", "Kids". */
    val category: String? = null,
    /** For a library channel the user edited: its link in the library (the key of its [LibEdit]). */
    val origin: String? = null,
) {
    val mediaId: String get() = MEDIA_PREFIX + id

    companion object {
        const val KIND_RADIO = "radio"
        const val KIND_LIVE = "live"
        const val MEDIA_PREFIX = "station:"
    }
}

/** Stations that are part of the app: always in "My stations", whatever country is chosen (Ahmed, 2026-12-29). */
object BuiltInStations {
    val all = listOf(
        Station(id = "kona.minshawi.mojawwad", name = "المنشاوي مجوّد", url = "https://backup.qurango.net/radio/mohammed_siddiq_alminshawi_mojawwad",
            tags = "quran", country = "EG", category = "قرآن", addedAt = 1),
        Station(id = "kona.minshawi.murattal", name = "المنشاوي مرتّل", url = "https://backup.qurango.net/radio/mohammed_siddiq_alminshawi",
            tags = "quran", country = "EG", category = "قرآن", addedAt = 0),
    )

    private fun Station.isCopyOf(b: Station) = id == b.id || url == b.url
    fun isBuiltIn(s: Station) = all.any { s.isCopyOf(it) }

    /** [list] with every built-in station in it. One the user added by the same link or edited stays as it is. */
    fun ensure(list: List<Station>): List<Station> =
        list.map { if (!it.saved && isBuiltIn(it)) it.copy(saved = true) else it } + all.filter { b -> list.none { it.isCopyOf(b) } }

    /** They are listed under the user's home country, and under Egypt. */
    fun listedUnder(cc: String, home: String?) = cc.equals("EG", true) || cc.equals(home, true)

    /** The user's versions of them for the radio list of [cc]; empty for other countries. */
    fun stored(list: List<Station>, cc: String, home: String?): List<Station> =
        if (!listedUnder(cc, home)) emptyList() else all.mapNotNull { b -> list.firstOrNull { it.isCopyOf(b) } }
}

/**
 * Saved stations, kept as a small JSON file in app storage. Process-wide, so the player screen,
 * the radio screen and the car browse tree all see the same list.
 */
class StationStore private constructor(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val ser = ListSerializer(Station.serializer())
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<Station>> = _items.asStateFlow()

    private fun read(): List<Station> = BuiltInStations.ensure(
        if (!file.exists()) emptyList() else runCatching { json.decodeFromString(ser, file.readText()) }.getOrDefault(emptyList())
    )

    @Synchronized
    private fun write(changed: List<Station>) {
        val list = BuiltInStations.ensure(changed)
        _items.value = list
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(ser, list))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    fun get(id: String): Station? = _items.value.firstOrNull { it.id == id }
    fun byMediaId(mediaId: String): Station? =
        if (mediaId.startsWith(Station.MEDIA_PREFIX)) get(mediaId.removePrefix(Station.MEDIA_PREFIX)) else null

    /** Adds [s], or updates the saved station with the same link. Returns the stored one. */
    fun save(s: Station): Station {
        val list = _items.value.toMutableList()
        val i = list.indexOfFirst { it.id == s.id || it.url == s.url }
        val stored = if (i >= 0) s.copy(
            id = list[i].id, addedAt = list[i].addedAt,
            favorite = s.favorite || list[i].favorite, saved = s.saved || list[i].saved,
            lastPlayedAt = maxOf(s.lastPlayedAt, list[i].lastPlayedAt),
        ) else s
        if (i >= 0) list[i] = stored else list.add(0, stored)
        write(list)
        return stored
    }

    fun delete(id: String) = write(_items.value.filterNot { it.id == id })
    fun toggleFavorite(id: String) = write(_items.value.map { if (it.id == id) it.copy(favorite = !it.favorite, saved = true) else it })
    fun setSaved(id: String, saved: Boolean) = write(_items.value.map { if (it.id == id) it.copy(saved = saved, favorite = it.favorite && saved) else it })
    fun markPlayed(id: String) = write(_items.value.map { if (it.id == id) it.copy(lastPlayedAt = System.currentTimeMillis()) else it })

    fun deleteAll(ids: Set<String>) = write(_items.value.filterNot { it.id in ids })
    fun setFavorite(ids: Set<String>, favorite: Boolean) =
        write(_items.value.map { if (it.id in ids) it.copy(favorite = favorite, saved = it.saved || favorite) else it })
    /** Moves stations to another kind (radio / live TV) and / or category; null leaves that part unchanged. */
    fun recategorize(ids: Set<String>, kind: String?, category: String?, clearCategory: Boolean = false) =
        write(_items.value.map {
            if (it.id !in ids) it else it.copy(
                kind = kind ?: it.kind,
                category = if (clearCategory) null else category?.trim()?.ifBlank { null } ?: it.category,
            )
        })
    fun categories(): List<String> = _items.value.filter { it.saved }.mapNotNull { it.category }.distinct().sorted()

    fun favorites() = _items.value.filter { it.favorite }
    fun saved() = _items.value.filter { it.saved }
    fun recent(limit: Int = 20) = _items.value.filter { it.lastPlayedAt > 0 }.sortedByDescending { it.lastPlayedAt }.take(limit)

    companion object {
        @Volatile private var instance: StationStore? = null
        fun get(ctx: Context): StationStore = instance ?: synchronized(this) {
            instance ?: StationStore(File(ctx.applicationContext.filesDir, "stations.json")).also { instance = it }
        }
    }
}

/** M3U export of stations (readable by VLC, Kodi, IPTV apps and KONA Play). */
object StationM3u {
    fun export(list: List<Station>): String = buildString {
        append("#EXTM3U\n")
        list.forEach { st ->
            append("#EXTINF:-1")
            st.logo?.takeIf { it.startsWith("http") }?.let { append(" tvg-logo=\"").append(it.replace("\"", "")).append('"') }
            (st.category ?: if (st.kind == Station.KIND_LIVE) "TV" else "Radio").let { append(" group-title=\"").append(it.replace("\"", "")).append('"') }
            append(',').append(st.name.replace('\n', ' ')).append('\n')
            append(st.url).append('\n')
        }
    }

    /** Reads an M3U list into stations of [kind]. Skips entries without a valid link. */
    fun parse(text: String, kind: String, country: String? = null): List<Station> {
        val out = ArrayList<Station>()
        var name: String? = null
        var logo: String? = null
        var group: String? = null
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    name = line.substringAfterLast(',').trim().ifBlank { null }
                    logo = Regex("tvg-logo=\"([^\"]*)\"").find(line)?.groupValues?.get(1)?.takeIf { it.startsWith("http") }
                    group = Regex("group-title=\"([^\"]*)\"").find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
                }
                line.isEmpty() || line.startsWith("#") -> Unit
                StreamLinks.isValid(line) -> {
                    out += Station(
                        name = name ?: StreamLinks.defaultName(line), url = line, kind = kind, logo = logo,
                        tags = group, country = country,
                    )
                    name = null; logo = null; group = null
                }
            }
        }
        return out
    }
}

/**
 * Free-to-air TV channels from the public iptv-org list (only links the channels publish openly).
 * Links on bare IP addresses are dropped: those are usually re-broadcasts, not the channel's own stream.
 */
object TvDirectory {
    /** Arab countries first; codes are ISO 3166 alpha-2. */
    val arabCountries = listOf("AE", "SA", "EG", "KW", "QA", "BH", "OM", "JO", "LB", "IQ", "SY", "PS", "YE", "SD", "LY", "TN", "DZ", "MA")

    suspend fun byCountry(code: String): List<Station> = withContext(Dispatchers.IO) {
        val cc = code.lowercase()
        val urls = listOf(
            "https://iptv-org.github.io/iptv/countries/$cc.m3u",
            "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/$cc.m3u",
        )
        var last: Exception? = null
        for (u in urls) {
            try {
                val req = Request.Builder().url(u).header("User-Agent", "KonaMedia/1.0").build()
                HttpClients.shared.newCall(req).execute().use { r ->
                    if (r.isSuccessful) return@withContext clean(StationM3u.parse(r.body!!.string(), Station.KIND_LIVE, code.uppercase()))
                }
            } catch (e: Exception) { last = e }
        }
        throw last ?: java.io.IOException("TV directory unavailable")
    }

    fun clean(list: List<Station>): List<Station> = list
        .filterNot { st -> st.url.toHttpUrlOrNull()?.host?.let { h -> h.matches(Regex("^[0-9.]+$")) || h.contains(':') } ?: false }
        .map { it.copy(name = it.name.replace(Regex("\\s*\\[(Not 24/7|Geo-blocked)\\]"), "").trim()) }
        .distinctBy { it.url }
        .let(ContentFilter::stations)
}

object StreamLinks {
    /** True for links the player can open directly (http, https, rtsp, rtmp...). */
    fun isValid(url: String): Boolean {
        val u = url.trim()
        if (u.startsWith("rtsp://") || u.startsWith("rtmp://")) return true
        val parsed = u.toHttpUrlOrNull() ?: return false
        return parsed.host.isNotBlank()
    }

    fun looksLikeVideo(url: String): Boolean {
        val u = url.lowercase().substringBefore('?')
        return u.endsWith(".m3u8") || u.endsWith(".mpd") || u.endsWith(".mp4") || u.endsWith(".ts") || u.endsWith(".mkv")
    }

    /** Name for a link without one: the host, e.g. "stream.example.com". */
    fun defaultName(url: String): String = url.trim().toHttpUrlOrNull()?.host ?: url.take(40)

    /**
     * Radio links often point to a small playlist (.pls / .m3u) that lists the real stream.
     * Returns the stream link inside it, or [url] unchanged. HLS (.m3u8) is left to the player.
     */
    suspend fun resolve(url: String): String = withContext(Dispatchers.IO) {
        val path = url.lowercase().substringBefore('?')
        if (!(path.endsWith(".pls") || path.endsWith(".m3u") || path.endsWith(".asx"))) return@withContext url
        runCatching {
            HttpClients.shared.newCall(Request.Builder().url(url).build()).execute().use { r ->
                val body = r.body?.string()?.take(64_000).orEmpty()
                parsePlaylist(body) ?: url
            }
        }.getOrDefault(url)
    }

    /** First stream link in a PLS / M3U / ASX playlist text, or null. */
    fun parsePlaylist(text: String): String? {
        text.lineSequence().map { it.trim() }.forEach { line ->
            if (line.startsWith("File", ignoreCase = true) && line.contains('=')) {
                val v = line.substringAfter('=').trim(); if (isValid(v)) return v
            }
            if (!line.startsWith("#") && isValid(line)) return line
            Regex("href\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.let { if (isValid(it)) return it }
        }
        return null
    }
}

/** One result from the public Radio Browser directory (radio-browser.info, community-run, free). */
@Serializable
data class DirectoryStation(
    @SerialName("stationuuid") val uuid: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    val favicon: String = "",
    val tags: String = "",
    val country: String = "",
    @SerialName("countrycode") val countryCode: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
    val votes: Int = 0,
) {
    fun toStation() = Station(
        name = name.trim().ifBlank { StreamLinks.defaultName(url) },
        url = urlResolved.ifBlank { url },
        kind = Station.KIND_RADIO,
        logo = favicon.takeIf { it.startsWith("http") },
        tags = tags.takeIf { it.isNotBlank() },
        country = country.takeIf { it.isNotBlank() },
    )
}

/** Searches radio-browser.info. Several mirrors are tried because single servers go offline. */
object RadioDirectory {
    private val hosts = listOf("all.api.radio-browser.info", "de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val ser = ListSerializer(DirectoryStation.serializer())

    suspend fun search(query: String, limit: Int = 60): List<DirectoryStation> =
        fetch("/json/stations/search?name=${enc(query)}&limit=$limit&hidebroken=true&order=clickcount&reverse=true")

    suspend fun byCountry(code: String, limit: Int = 60): List<DirectoryStation> =
        fetch("/json/stations/search?countrycode=${enc(code)}&limit=$limit&hidebroken=true&order=clickcount&reverse=true")

    suspend fun byTag(tag: String, limit: Int = 60): List<DirectoryStation> =
        fetch("/json/stations/search?tag=${enc(tag)}&limit=$limit&hidebroken=true&order=clickcount&reverse=true")

    suspend fun top(limit: Int = 60): List<DirectoryStation> = fetch("/json/stations/topclick/$limit?hidebroken=true")

    private fun enc(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")

    private suspend fun fetch(path: String): List<DirectoryStation> = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (h in hosts) {
            try {
                val req = Request.Builder().url("https://$h$path").header("User-Agent", "KonaMedia/1.0").build()
                HttpClients.shared.newCall(req).execute().use { r ->
                    if (r.isSuccessful) return@withContext ContentFilter.directory(json.decodeFromString(ser, r.body!!.string()).filter { it.url.isNotBlank() })
                }
            } catch (e: Exception) { last = e }
        }
        throw last ?: java.io.IOException("Radio directory unavailable")
    }
}
