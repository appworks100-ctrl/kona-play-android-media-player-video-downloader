package com.kona.mediadownloader.playback

import android.content.Context
import android.telephony.TelephonyManager
import com.kona.mediadownloader.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.util.Locale

/** One radio or TV entry of a country library file. */
@Serializable
data class LibEntry(val name: String, val url: String, val logo: String? = null, val tags: String? = null)

/**
 * A country's stations, as served from the KONA library host:
 * `https://nilex.work/kona/lib/v1/<cc>.json` (cc = ISO 3166 alpha-2, lower case).
 */
@Serializable
data class CountryLib(
    val v: Int = 1,
    val country: String,
    val updated: String = "",
    val tv: List<LibEntry> = emptyList(),
    val radio: List<LibEntry> = emptyList(),
) {
    // Libraries stored before the content filter existed are filtered when read, too.
    fun tvStations(): List<Station> = tv.filterNot { ContentFilter.blocked(it.name, it.tags) }.map {
        Station(name = it.name, url = it.url, kind = Station.KIND_LIVE, logo = it.logo, tags = it.tags, country = country.uppercase())
    }

    fun radioStations(): List<DirectoryStation> = radio.filterNot { ContentFilter.blocked(it.name, it.tags) }.map {
        DirectoryStation(uuid = "", name = it.name, url = it.url, favicon = it.logo.orEmpty(), tags = it.tags.orEmpty(), countryCode = country.uppercase())
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        fun parse(text: String): CountryLib = json.decodeFromString(serializer(), text)
        fun encode(lib: CountryLib): String = json.encodeToString(serializer(), lib)
    }
}

/**
 * The user's country, extra countries and the station libraries downloaded for them.
 * Libraries are downloaded on request only, so the app itself stays small.
 */
object CountryLibrary {
    const val BASE_URL = "https://nilex.work/kona/lib/v1/"

    private const val PREFS = "kona_countries"
    private const val K_DONE = "onboarded"
    private const val K_HOME = "home"
    private const val K_EXTRA = "extra"

    private val _downloaded = MutableStateFlow<Set<String>>(emptySet())
    /** Country codes (upper case) whose library is stored on the phone. */
    val downloaded: StateFlow<Set<String>> = _downloaded.asStateFlow()

    private val _version = MutableStateFlow(0)
    /** Bumps when the home / extra countries change, so screens can re-read them. */
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.applicationContext.filesDir, "country_libs").apply { mkdirs() }
    private fun file(ctx: Context, cc: String) = File(dir(ctx), cc.lowercase() + ".json")

    fun refreshDownloaded(ctx: Context) {
        _downloaded.value = dir(ctx).listFiles()?.filter { it.extension == "json" }?.map { it.nameWithoutExtension.uppercase() }?.toSet() ?: emptySet()
    }

    fun isOnboarded(ctx: Context) = prefs(ctx).getBoolean(K_DONE, false)
    fun home(ctx: Context): String? = prefs(ctx).getString(K_HOME, null)
    fun extras(ctx: Context): List<String> =
        prefs(ctx).getString(K_EXTRA, "")!!.split(',').map { it.trim().uppercase() }.filter { it.length == 2 }

    /** Home country first, then the extra ones. */
    fun preferred(ctx: Context): List<String> = (listOfNotNull(home(ctx)) + extras(ctx)).distinct()

    fun save(ctx: Context, home: String, extras: List<String>, onboarded: Boolean = true) {
        prefs(ctx).edit()
            .putString(K_HOME, home.uppercase())
            .putString(K_EXTRA, extras.map { it.uppercase() }.filter { it != home.uppercase() }.distinct().joinToString(","))
            .putBoolean(K_DONE, onboarded)
            .apply()
        _version.value++
    }

    /** Best guess of where the user lives: SIM, then mobile network, then the phone's region. */
    fun detectCountry(ctx: Context): String {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val guesses = listOf(
            runCatching { tm?.simCountryIso }.getOrNull(),
            runCatching { tm?.networkCountryIso }.getOrNull(),
            Locale.getDefault().country,
        )
        return guesses.firstOrNull { !it.isNullOrBlank() && it.length == 2 }?.uppercase() ?: "AE"
    }

    /** All ISO countries, sorted by their name in the current language. */
    fun allCountries(): List<String> {
        val loc = Locale.getDefault()
        return Locale.getISOCountries().sortedBy { Locale("", it).getDisplayCountry(loc) }
    }

    fun displayName(cc: String): String = Locale("", cc).getDisplayCountry(Locale.getDefault()).ifBlank { cc }

    /** The flag emoji of a two-letter code. */
    fun flag(cc: String): String {
        if (cc.length != 2) return ""
        val base = 0x1F1E6 - 'A'.code
        return String(Character.toChars(base + cc[0].uppercaseChar().code)) + String(Character.toChars(base + cc[1].uppercaseChar().code))
    }

    fun cached(ctx: Context, cc: String): CountryLib? {
        val f = file(ctx, cc)
        if (!f.exists()) return null
        return runCatching { CountryLib.parse(f.readText()) }.getOrNull()
    }

    fun delete(ctx: Context, cc: String) {
        file(ctx, cc).delete()
        refreshDownloaded(ctx)
    }

    /**
     * Downloads (or refreshes) a country's library: first from the KONA library host, and if that is not
     * reachable, it is built from the public directories (iptv-org for TV, radio-browser for radio).
     */
    suspend fun download(ctx: Context, cc: String): CountryLib = withContext(Dispatchers.IO) {
        val code = cc.uppercase()
        val lib = runCatching { fromHost(code) }.getOrNull()?.takeIf { it.tv.isNotEmpty() || it.radio.isNotEmpty() }
            ?: fromPublicSources(code)
        file(ctx, code).writeText(CountryLib.encode(lib))
        refreshDownloaded(ctx)
        lib
    }

    private fun fromHost(code: String): CountryLib {
        val req = Request.Builder().url(BASE_URL + code.lowercase() + ".json").header("User-Agent", "KonaMedia/1.0").build()
        HttpClients.shared.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return CountryLib.parse(r.body!!.string())
        }
    }

    private suspend fun fromPublicSources(code: String): CountryLib {
        val tv = runCatching { TvDirectory.byCountry(code) }.getOrDefault(emptyList())
        val radio = runCatching { RadioDirectory.byCountry(code, limit = 300) }.getOrDefault(emptyList())
        if (tv.isEmpty() && radio.isEmpty()) throw java.io.IOException("No library for $code")
        return CountryLib(
            country = code,
            tv = tv.map { LibEntry(it.name, it.url, it.logo, it.tags) },
            radio = radio.map { d ->
                LibEntry(d.name.trim(), d.urlResolved.ifBlank { d.url }, d.favicon.ifBlank { null }, d.tags.ifBlank { null })
            },
        )
    }

    /** TV channels of a country: the stored library, otherwise downloaded now. */
    suspend fun tv(ctx: Context, cc: String): List<Station> = (cached(ctx, cc) ?: download(ctx, cc)).tvStations()

    /** Radio stations of a country: the stored library, otherwise downloaded now. */
    suspend fun radio(ctx: Context, cc: String): List<DirectoryStation> = (cached(ctx, cc) ?: download(ctx, cc)).radioStations()
}
