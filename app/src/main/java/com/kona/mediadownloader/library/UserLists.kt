package com.kona.mediadownloader.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A playlist made by the user. [items] are file Uris, in play order. [cover] is an image Uri, or null for the first track's art. */
@Serializable
data class UserPlaylist(
    val id: String,
    val name: String,
    val cover: String? = null,
    val items: List<String> = emptyList(),
    val created: Long = 0,
)

/** Title / artist / album set by the user; shown in the library even for files whose tags cannot be written. */
@Serializable
data class TagOverride(val title: String? = null, val artist: String? = null, val album: String? = null, /** Place in the album. */ val track: Int? = null)

@Serializable
data class UserListsState(
    val playlists: List<UserPlaylist> = emptyList(),
    val favorites: List<String> = emptyList(),
    /** Group key (folder:..., album:...) -> cover image Uri. */
    val covers: Map<String, String> = emptyMap(),
    val overrides: Map<String, TagOverride> = emptyMap(),
)

/** Playlists, favourites, custom covers and tag edits, kept in SharedPreferences as JSON. */
object UserLists {
    private const val PREFS = "kona_user_lists"
    private const val KEY = "state"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    private val _state = MutableStateFlow(UserListsState())
    val state: StateFlow<UserListsState> = _state.asStateFlow()
    private var loaded = false
    private var appCtx: Context? = null

    @Synchronized
    fun ensure(ctx: Context) {
        if (loaded) return
        appCtx = ctx.applicationContext
        _state.value = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.let { runCatching { json.decodeFromString(UserListsState.serializer(), it) }.getOrNull() }
            ?: UserListsState()
        loaded = true
    }

    /** For tests: start from a given state without storage. */
    internal fun resetForTest(s: UserListsState = UserListsState()) { _state.value = s; loaded = true; appCtx = null }

    @Synchronized
    private fun update(f: (UserListsState) -> UserListsState) {
        val next = f(_state.value)
        _state.value = next
        appCtx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString(KEY, json.encodeToString(UserListsState.serializer(), next))?.apply()
    }

    // ── Playlists ──

    fun playlist(id: String): UserPlaylist? = _state.value.playlists.firstOrNull { it.id == id }

    fun create(name: String, uris: List<String> = emptyList()): String {
        val id = "pl" + System.currentTimeMillis().toString(36) + (0..999).random()
        update { s -> s.copy(playlists = s.playlists + UserPlaylist(id, name.trim().ifBlank { "Playlist" }, null, uris.distinct(), System.currentTimeMillis())) }
        return id
    }

    private fun edit(id: String, f: (UserPlaylist) -> UserPlaylist) =
        update { s -> s.copy(playlists = s.playlists.map { if (it.id == id) f(it) else it }) }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = name.trim().ifBlank { it.name }) }
    fun delete(id: String) = update { s -> s.copy(playlists = s.playlists.filterNot { it.id == id }) }
    fun setCover(id: String, cover: String?) = edit(id) { it.copy(cover = cover) }
    fun add(id: String, uris: List<String>) = edit(id) { p -> p.copy(items = (p.items + uris).distinct()) }
    fun remove(id: String, uris: Collection<String>) = edit(id) { p -> p.copy(items = p.items.filterNot { it in uris }) }

    /** Moves the item at [from] to [to] (indexes in the playlist). */
    fun move(id: String, from: Int, to: Int) = edit(id) { p ->
        if (from !in p.items.indices || to !in p.items.indices || from == to) p
        else p.copy(items = p.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Copy of a playlist under a new name. */
    fun duplicate(id: String, name: String): String? = playlist(id)?.let { create(name, it.items) }

    /** Puts the items in title order (or reverse). */
    fun sort(id: String, titleOf: (String) -> String, descending: Boolean = false) = edit(id) { p ->
        val sorted = p.items.sortedBy { titleOf(it).lowercase() }
        p.copy(items = if (descending) sorted.reversed() else sorted)
    }

    /** M3U text of a playlist, for sharing or backup. */
    fun toM3u(p: UserPlaylist, titleOf: (String) -> String): String = buildString {
        append("#EXTM3U\n#PLAYLIST:").append(p.name).append('\n')
        p.items.forEach { append("#EXTINF:-1,").append(titleOf(it)).append('\n').append(it).append('\n') }
    }

    // ── Favourites ──

    fun isFavorite(uri: String) = uri in _state.value.favorites

    /** Adds all when any of them is not a favourite yet, otherwise removes all. */
    fun toggleFavorite(uris: List<String>) = update { s ->
        val allFav = uris.all { it in s.favorites }
        s.copy(favorites = if (allFav) s.favorites.filterNot { it in uris } else (s.favorites + uris).distinct())
    }

    // ── Covers and tag edits ──

    fun groupCover(key: String): String? = _state.value.covers[key]
    fun setGroupCover(key: String, uri: String?) = update { s ->
        s.copy(covers = if (uri == null) s.covers - key else s.covers + (key to uri))
    }

    fun setOverride(uri: String, o: TagOverride) = update { s -> s.copy(overrides = s.overrides + (uri to o)) }

    /** Library entries with the user's title / artist / album edits applied. */
    fun applyOverrides(items: List<MediaEntry>): List<MediaEntry> {
        val o = _state.value.overrides
        if (o.isEmpty() && _state.value.covers.keys.none { it.startsWith(ART_PREFIX) }) return items
        return items.map { e ->
            val tagged = o[e.uri]?.let { t ->
                e.copy(title = t.title?.ifBlank { null } ?: e.title, artist = t.artist?.ifBlank { null } ?: e.artist, album = t.album?.ifBlank { null } ?: e.album, track = t.track ?: e.track)
            } ?: e
            artFor(e.uri)?.let { tagged.copy(artwork = it) } ?: tagged
        }
    }

    /** The user's own artwork for one file (image Uri), or null. Stored with the covers as "art:<file uri>". */
    fun artFor(uri: String): String? = _state.value.covers[ART_PREFIX + uri]

    fun setArt(uri: String, image: String?) = setGroupCover(ART_PREFIX + uri, image)

    const val ART_PREFIX = "art:"

    /** Forgets deleted files everywhere. */
    fun forget(uris: Collection<String>) = update { s ->
        s.copy(
            playlists = s.playlists.map { p -> p.copy(items = p.items.filterNot { it in uris }) },
            favorites = s.favorites.filterNot { it in uris },
            overrides = s.overrides - uris.toSet(),
        )
    }
}
