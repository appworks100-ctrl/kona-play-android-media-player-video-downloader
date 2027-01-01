package com.kona.mediadownloader.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.data.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where a library item comes from. Downloads and phone files share one library. */
enum class MediaSource { PHONE, DOWNLOAD }

/** One playable file in the unified library (phone files + finished downloads). */
data class MediaEntry(
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val folder: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val addedAt: Long,
    val isAudio: Boolean,
    val mime: String?,
    val artwork: String?,
    val source: MediaSource,
    /** Place in the album (disc * 1000 + track, or the place in a downloaded playlist); 0 = unknown. */
    val track: Int = 0,
) {
    val id: String get() = uri
}

/** A group of entries shown as a card or row: album, artist or folder. */
data class MediaGroup(val key: String, val title: String, val subtitle: String?, val items: List<MediaEntry>) {
    val cover: MediaEntry? get() = items.firstOrNull()
}

enum class SortKey { NAME, DATE, DURATION, SIZE }

/** How a list of songs or videos is ordered; stored as text such as "DATE:1". */
data class LibSort(val key: SortKey, val descending: Boolean) {
    fun store() = "$key:${if (descending) 1 else 0}"

    companion object {
        fun parse(s: String?, default: LibSort): LibSort {
            val key = SortKey.entries.firstOrNull { it.name == s?.substringBefore(':') } ?: return default
            return LibSort(key, s?.substringAfter(':') == "1")
        }
    }
}

/** Search results by kind. */
data class SearchGroups(val songs: List<MediaEntry>, val albums: List<MediaGroup>, val artists: List<MediaGroup>, val videos: List<MediaEntry>) {
    val isEmpty get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && videos.isEmpty()
}

/** Play counts and last-played times, keyed by media id (the file Uri). */
object PlayStats {
    private const val PREFS = "kona_play_stats"

    fun record(ctx: Context, mediaId: String?) {
        if (mediaId.isNullOrBlank() || mediaId.startsWith("station:")) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putInt("c:$mediaId", p.getInt("c:$mediaId", 0) + 1)
            .putLong("t:$mediaId", System.currentTimeMillis())
            .apply()
        LocalLibrary.statsChanged()
    }

    fun count(ctx: Context, mediaId: String): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("c:$mediaId", 0)

    fun lastPlayed(ctx: Context, mediaId: String): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("t:$mediaId", 0L)
}

/**
 * The single media library of the app. Phone files come from MediaStore (needs the read-media
 * permission); finished downloads come from the downloads database and are always present.
 * Radio and live streams stay in StationStore and are shown next to it.
 */
object LocalLibrary {
    private val _items = MutableStateFlow<List<MediaEntry>>(emptyList())
    val items: StateFlow<List<MediaEntry>> = _items
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _statsTick = MutableStateFlow(0)
    /** Changes whenever a play count changes, so "most played" lists can refresh. */
    val statsTick: StateFlow<Int> = _statsTick
    private val lock = Mutex()

    internal fun statsChanged() { _statsTick.value++ }

    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun hasPermission(ctx: Context): Boolean =
        permissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(ctx: Context) = lock.withLock {
        _loading.value = true
        try {
            val app = ctx.applicationContext
            val downloads = runCatching { downloads(app) }.getOrDefault(emptyList())
            val phone = withContext(Dispatchers.IO) {
                val audioOk = if (Build.VERSION.SDK_INT >= 33) granted(app, Manifest.permission.READ_MEDIA_AUDIO) else hasPermission(app)
                val videoOk = if (Build.VERSION.SDK_INT >= 33) granted(app, Manifest.permission.READ_MEDIA_VIDEO) else hasPermission(app)
                (if (audioOk) runCatching { queryAudio(app) }.getOrDefault(emptyList()) else emptyList()) +
                    (if (videoOk) runCatching { queryVideo(app) }.getOrDefault(emptyList()) else emptyList())
            }
            UserLists.ensure(app)
            // A finished download with no matching phone file may have been deleted outside the app: the library
            // leaves it out (it stays in the downloads history) instead of offering a file that cannot play.
            val known = phone.mapTo(HashSet()) { it.uri.let(::sameFileKey) }
            val merged = withContext(Dispatchers.IO) {
                merge(downloads, phone).filter {
                    it.source != MediaSource.DOWNLOAD || sameFileKey(it.uri) in known || MediaActions.presence(app, it.uri) != MediaActions.Presence.GONE
                }
            }
            _items.value = UserLists.applyOverrides(merged)
        } finally {
            _loading.value = false
        }
    }

    /** Downloads win over the same file found in MediaStore (they carry the real title and artwork). */
    fun merge(downloads: List<MediaEntry>, phone: List<MediaEntry>): List<MediaEntry> {
        val byKey = phone.associateBy { sameFileKey(it.uri) }
        // Files saved to a chosen folder have a different Uri: match them by exact size instead.
        val bySize = phone.filter { it.sizeBytes > 0 }.groupBy { it.isAudio to it.sizeBytes }.filterValues { it.size == 1 }
        val used = HashSet<String>()
        val dl = downloads.map { d ->
            val p = byKey[sameFileKey(d.uri)]
                ?: if (d.sizeBytes > 0) bySize[d.isAudio to d.sizeBytes]?.single() else null
            if (p == null) d else {
                used += sameFileKey(p.uri)
                // Keep the download's title and artwork, take the real folder / album / length from the phone.
                // A MediaStore id that no longer exists (the file was indexed again) is replaced by the current one.
                val uri = if (d.uri.startsWith("content://media/") && sameFileKey(d.uri) != sameFileKey(p.uri)) p.uri else d.uri
                d.copy(uri = uri, track = d.track.takeIf { it > 0 } ?: p.track, folder = p.folder ?: d.folder, album = d.album ?: p.album, durationMs = p.durationMs.takeIf { it > 0 } ?: d.durationMs)
            }
        }
        return (dl + phone.filter { sameFileKey(it.uri) !in used }).sortedByDescending { it.addedAt }
    }

    /**
     * One key for one file: MediaStore ids are unique across its collections, so
     * content://media/external/audio/media/12 and content://media/external_primary/downloads/12 match.
     */
    fun sameFileKey(uri: String): String =
        Regex("^content://media/[^/]+/.*?/(\\d+)$").find(uri)?.groupValues?.get(1)?.let { "ms:$it" } ?: uri

    private val planJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** Name of the playlist a download came with (stored in its plan), or null. */
    fun playlistOf(plan: String): String? = if ("\"album\":\"" !in plan) null else runCatching {
        planJson.decodeFromString(com.kona.mediadownloader.core.DownloadPlan.serializer(), plan).selection.album?.ifBlank { null }
    }.getOrNull()

    private fun placeOf(plan: String): Int = if ("\"position\":" !in plan) 0 else runCatching {
        planJson.decodeFromString(com.kona.mediadownloader.core.DownloadPlan.serializer(), plan).selection.position ?: 0
    }.getOrDefault(0)

    /**
     * Places for downloaded playlists from before the place was stored: they were queued in the playlist's order,
     * so the download order ([order]) gives it. A playlist that has stored places is left alone.
     */
    internal fun fillPlaces(list: List<MediaEntry>, order: Map<String, Long>): List<MediaEntry> {
        val places = list.filter { it.album != null }.groupBy { it.album }.values.filter { g -> g.none { it.track > 0 } }
            .flatMap { g -> g.sortedBy { order[it.uri] ?: 0L }.mapIndexed { i, e -> e.uri to i + 1 } }.toMap()
        return if (places.isEmpty()) list else list.map { e -> places[e.uri]?.let { e.copy(track = it) } ?: e }
    }

    private suspend fun downloads(ctx: Context): List<MediaEntry> =
        KonaApp.container(ctx).dao.observeAll().first()
            .filter { it.state == DownloadStatus.COMPLETED && !it.outputUri.isNullOrBlank() }
            .map { e ->
                MediaEntry(
                    uri = e.outputUri!!, title = e.title, artist = e.uploader, album = playlistOf(e.planJson),
                    folder = playlistOf(e.planJson) ?: "KONA", durationMs = 0, sizeBytes = e.totalBytes.coerceAtLeast(0),
                    addedAt = e.completedAt ?: e.updatedAt, isAudio = e.mimeType.startsWith("audio"),
                    mime = e.mimeType, artwork = e.thumbnailUrl, source = MediaSource.DOWNLOAD, track = placeOf(e.planJson),
                ) to e.id
            }.let { l -> fillPlaces(l.map { it.first }, l.associate { it.first.uri to it.second }) }

    /** Voice notes and audio of chat apps, and recorded calls: played when opened, never part of the music library. */
    fun isChatAudio(relativePath: String?): Boolean = relativePath.orEmpty().lowercase().split('/').any { s ->
        chatFolders.any { s.startsWith(it) } || s in chatNames || "voice note" in s || s.startsWith("call record") || s.startsWith("callrecord")
    } || relativePath.orEmpty().startsWith("Recordings/Call", ignoreCase = true)

    private val chatFolders = listOf("whatsapp", "telegram", "com.whatsapp", "org.telegram")
    private val chatNames = setOf("viber", "messenger", "signal", "imo", "wechat", "weixin", "line_audio")

    private fun queryAudio(ctx: Context): List<MediaEntry> {
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.TRACK,
        )
        val out = ArrayList<MediaEntry>()
        ctx.contentResolver.query(base, cols, "${MediaStore.Audio.Media.DURATION} >= ?", arrayOf("5000"), null)?.use { c ->
            while (c.moveToNext()) {
                if (isChatAudio(c.getString(9))) continue
                val id = c.getLong(0)
                val artist = c.getString(2)?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING }
                out += MediaEntry(
                    uri = ContentUris.withAppendedId(base, id).toString(),
                    title = c.getString(1) ?: "?", artist = artist,
                    album = c.getString(3)?.takeUnless { it.isBlank() },
                    folder = c.getString(8), durationMs = c.getLong(4), sizeBytes = c.getLong(5),
                    addedAt = c.getLong(6) * 1000, isAudio = true, mime = c.getString(7), artwork = null,
                    source = MediaSource.PHONE, track = c.getInt(10).coerceAtLeast(0),
                )
            }
        }
        return out
    }

    private fun queryVideo(ctx: Context): List<MediaEntry> {
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DISPLAY_NAME,
        )
        val out = ArrayList<MediaEntry>()
        ctx.contentResolver.query(base, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                out += MediaEntry(
                    uri = ContentUris.withAppendedId(base, id).toString(),
                    title = c.getString(1) ?: c.getString(7) ?: "?", artist = null, album = null,
                    folder = c.getString(6), durationMs = c.getLong(2), sizeBytes = c.getLong(3),
                    addedAt = c.getLong(4) * 1000, isAudio = false, mime = c.getString(5), artwork = null,
                    source = MediaSource.PHONE,
                )
            }
        }
        return out
    }

    // ── Groupings ──

    /** The order on the record: disc and track number, files without one after them by name. */
    val albumOrder: Comparator<MediaEntry> = compareBy({ if (it.track > 0) it.track else Int.MAX_VALUE }, { it.title.lowercase() })

    fun sorted(items: List<MediaEntry>, by: LibSort): List<MediaEntry> {
        val c: Comparator<MediaEntry> = when (by.key) {
            SortKey.NAME -> compareBy { it.title.lowercase() }
            SortKey.DATE -> compareBy { it.addedAt }
            SortKey.DURATION -> compareBy { it.durationMs }
            SortKey.SIZE -> compareBy { it.sizeBytes }
        }
        return items.sortedWith(if (by.descending) c.reversed() else c)
    }

    /** The entry with this address, or null (a file from another app, a station, or the library is not read yet). */
    fun entry(uri: String?): MediaEntry? = if (uri == null) null else items.value.firstOrNull { it.uri == uri }

    fun searchGroups(items: List<MediaEntry>, q: String): SearchGroups {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return SearchGroups(emptyList(), emptyList(), emptyList(), emptyList())
        // A match in the title comes before a match in the artist, album or folder name.
        val (audio, video) = search(items, q).sortedBy { if (t in it.title.lowercase()) 0 else 1 }.partition { it.isAudio }
        return SearchGroups(audio, albums(items).filter { t in it.title.lowercase() }, artists(items).filter { t in it.title.lowercase() }, video)
    }

    fun albums(items: List<MediaEntry>): List<MediaGroup> = items.filter { it.isAudio && it.album != null }
        .groupBy { it.album!! }.map { (k, v) -> MediaGroup("album:$k", k, v.mapNotNull { it.artist }.distinct().joinToString(", ").ifBlank { null }, v.sortedWith(albumOrder)) }
        .sortedBy { it.title.lowercase() }

    fun artists(items: List<MediaEntry>): List<MediaGroup> = items.filter { it.isAudio && it.artist != null }
        .groupBy { it.artist!! }.map { (k, v) -> MediaGroup("artist:$k", k, null, v.sortedBy { it.title }) }
        .sortedBy { it.title.lowercase() }

    fun folders(items: List<MediaEntry>): List<MediaGroup> = items
        .groupBy { it.folder ?: "?" }.map { (k, v) -> MediaGroup("folder:$k", k, null,
            // A folder that holds one album (or one downloaded playlist) keeps that order.
            if (v.first().album != null && v.all { it.isAudio && it.album == v.first().album }) v.sortedWith(albumOrder) else v.sortedBy { it.title }) }
        .sortedBy { it.title.lowercase() }

    fun recent(items: List<MediaEntry>, limit: Int = 100): List<MediaEntry> = items.sortedByDescending { it.addedAt }.take(limit)

    fun mostPlayed(ctx: Context, items: List<MediaEntry>, limit: Int = 100): List<MediaEntry> =
        items.map { it to PlayStats.count(ctx, it.uri) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(limit).map { it.first }

    fun recentlyPlayed(ctx: Context, items: List<MediaEntry>, limit: Int = 30): List<MediaEntry> =
        items.map { it to PlayStats.lastPlayed(ctx, it.uri) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(limit).map { it.first }

    fun search(items: List<MediaEntry>, q: String): List<MediaEntry> {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return items
        return items.filter { e -> listOfNotNull(e.title, e.artist, e.album, e.folder).any { it.lowercase().contains(t) } }
    }

    // ── Thumbnails (embedded album art / video frame) ──

    private val thumbs by lazy {
        object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }
    }
    private val missing = HashSet<String>()

    suspend fun thumbnail(ctx: Context, uri: String, px: Int = 256): Bitmap? {
        thumbs.get(uri)?.let { return it }
        if (synchronized(missing) { uri in missing }) return null
        return withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(Uri.parse(uri), Size(px, px), null) }.getOrNull()
                ?.also { thumbs.put(uri, it) }
                ?: run { synchronized(missing) { missing += uri }; null }
        }
    }
}
