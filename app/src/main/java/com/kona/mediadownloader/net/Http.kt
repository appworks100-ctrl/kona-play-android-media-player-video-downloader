package com.kona.mediadownloader.net

import com.kona.mediadownloader.core.ErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

// Do not bump these versions without the live tests (KONA_LIVE=1): TikTok stops serving its data block
// to newer Firefox versions (checked 2026-12-12, Firefox 162 failed, 128 works).
object UserAgents {
    const val DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    const val MOBILE = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0.0.0 Mobile Safari/537.36"
    /** Chromium desktop UA: Facebook serves the public video data to it, but a login wall to Firefox. */
    const val CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0.0.0 Safari/537.36"
    const val CRAWLER = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uweb.php)"
}

class MemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, CopyOnWriteArrayList<Cookie>>()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { CopyOnWriteArrayList() }
        cookies.forEach { c -> list.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }; list.add(c) }
    }
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return store.values.flatten().filter { it.expiresAt > now && it.matches(url) }
    }
}

object HttpClients {
    /** Shared client (cookie jar so TikTok-style session cookies survive from page fetch to media fetch). */
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .cookieJar(MemoryCookieJar())
            .addInterceptor { chain ->
                val r = chain.request()
                chain.proceed(if (r.header("User-Agent") == null) r.newBuilder().header("User-Agent", UserAgents.DESKTOP).build() else r)
            }
            .build()
    }

    /** Client for NewPipeExtractor, which manages its own cookies/headers. */
    val newPipe: OkHttpClient by lazy { shared.newBuilder().cookieJar(CookieJar.NO_COOKIES).build() }
}

/**
 * Runs a blocking OkHttp call off the main thread; coroutine cancellation cancels the call
 * (also while the response body is being read inside [block]).
 */
suspend fun <T> OkHttpClient.executeCancellable(request: Request, block: suspend (Response) -> T): T =
    withContext(Dispatchers.IO) {
        val call = newCall(request)
        val handle = coroutineContext[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { block(it) }
        } catch (e: IOException) {
            if (!isActive) throw CancellationException("Cancelled").also { it.initCause(e) }
            throw e
        } finally {
            handle?.dispose()
        }
    }

data class HttpResult(val code: Int, val finalUrl: String, val body: String)

/** Result of a 1-byte ranged probe (the body is never read). */
data class Probe(
    val code: Int,
    val finalUrl: String,
    val contentType: String?,
    val totalBytes: Long?,
    val acceptsRanges: Boolean,
)

class Http(val client: OkHttpClient = HttpClients.shared) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResult {
        val rb = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> rb.header(k, v) }
        return client.executeCancellable(rb.build()) { r ->
            HttpResult(r.code, r.request.url.toString(), r.body?.string().orEmpty())
        }
    }

    /** Cheap probe: size, type and Range support without downloading the body. */
    suspend fun probe(url: String, headers: Map<String, String> = emptyMap()): Probe {
        val rb = Request.Builder().url(url).get().header("Range", "bytes=0-0")
        headers.forEach { (k, v) -> rb.header(k, v) }
        return try {
            client.executeCancellable(rb.build()) { r ->
                val ranged = r.code == 206
                val total = if (ranged) com.kona.mediadownloader.core.RangePlanner.totalFromContentRange(r.header("Content-Range"))
                else r.header("Content-Length")?.toLongOrNull()
                Probe(r.code, r.request.url.toString(), r.header("Content-Type"), total, ranged)
            }
        } catch (e: IOException) {
            throw ErrorMapper.fromThrowable(e)
        }
    }

    /** GET that throws a typed [com.kona.mediadownloader.core.KonaError] for non-2xx statuses. */
    suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String {
        val r = try { get(url, headers) } catch (e: IOException) { throw ErrorMapper.fromThrowable(e) }
        if (r.code !in 200..299) throw ErrorMapper.fromHttp(r.code, url)
        return r.body
    }

    suspend fun getJson(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
        json.parseToJsonElement(getText(url, headers))

    /** True when a 1-byte ranged GET for [url] succeeds . */
    suspend fun exists(url: String, headers: Map<String, String> = emptyMap()): Boolean = try {
        val rb = Request.Builder().url(url).get().header("Range", "bytes=0-0")
        headers.forEach { (k, v) -> rb.header(k, v) }
        client.executeCancellable(rb.build()) { it.code == 200 || it.code == 206 }
    } catch (e: IOException) { false }
}
