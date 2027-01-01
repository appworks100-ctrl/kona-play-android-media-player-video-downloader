package com.kona.mediadownloader.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.MediaEntry
import com.kona.mediadownloader.library.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The browse tree shown by Android Auto and other media browsers:
 *   root ─ audio downloads │ video downloads (played as sound in the car) │ favourite stations │ all stations
 * Media ids: a downloaded file uses its content Uri (same id the player screen uses),
 * a station uses "station:<id>".
 */
@UnstableApi
class KonaLibrary(private val context: Context) {
    companion object {
        const val ROOT = "kona_root"
        const val AUDIO = "kona_audio"
        const val VIDEO = "kona_video"
        const val FAVORITES = "kona_favorites"
        const val STATIONS = "kona_stations"
        const val RECENT = "kona_recent"
        const val MUSIC = "kona_music"
        const val SONGS = "kona_songs"
        const val ALBUMS = "kona_albums"
        const val ARTISTS = "kona_artists"
        const val MOST = "kona_most"
        const val ALBUM_PREFIX = "kalbum:"
        const val ARTIST_PREFIX = "kartist:"
        const val RADIO = "kona_radio"
        const val TV = "kona_tv"
        const val RADIO_PREFIX = "kradio:"
        const val TV_PREFIX = "ktv:"
        /** Stations from the downloaded country libraries: "station:lib.<r|t>.<cc>.<index>". */
        const val LIB_PREFIX = "lib."
    }

    /** Countries the user chose whose libraries are on the phone. */
    private fun libCountries(): List<String> = CountryLibrary.preferred(context).filter { CountryLibrary.cached(context, it) != null }

    private fun libRadio(cc: String): List<Station> = LibraryEdits.apply(CountryLibrary.cached(context, cc)?.radioStations().orEmpty().map { it.toStation() })
        .mapIndexed { i, d -> d.copy(id = "${LIB_PREFIX}r.$cc.$i", saved = false) }

    private fun libTv(cc: String): List<Station> = LibraryEdits.apply(CountryLibrary.cached(context, cc)?.tvStations().orEmpty())
        .mapIndexed { i, st -> st.copy(id = "${LIB_PREFIX}t.$cc.$i", saved = false) }

    /** A station of a country library from its media id, or null. */
    fun libStation(mediaId: String): Station? {
        val id = mediaId.removePrefix(Station.MEDIA_PREFIX)
        if (!mediaId.startsWith(Station.MEDIA_PREFIX) || !id.startsWith(LIB_PREFIX)) return null
        val parts = id.removePrefix(LIB_PREFIX).split('.')
        if (parts.size != 3) return null
        val i = parts[2].toIntOrNull() ?: return null
        return (if (parts[0] == "r") libRadio(parts[1]) else libTv(parts[1])).getOrNull(i)
    }

    private val stations get() = StationStore.get(context)

    private fun folder(id: String, title: String, type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(type).build()
        ).build()

    fun root() = folder(ROOT, context.getString(R.string.app_name))

    fun rootChildren(): List<MediaItem> = listOf(
        folder(MUSIC, context.getString(R.string.tab_music), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(VIDEO, context.getString(R.string.lib_video), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(FAVORITES, context.getString(R.string.lib_favorites), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
        folder(RADIO, context.getString(R.string.auto_radio), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
        folder(TV, context.getString(R.string.auto_tv), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
        folder(STATIONS, context.getString(R.string.lib_stations), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
    )

    /** Music sub-folders: phone songs, albums, artists, most played, downloaded audio. */
    fun musicChildren(): List<MediaItem> = listOf(
        folder(SONGS, context.getString(R.string.lib_tracks), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(ALBUMS, context.getString(R.string.lib_albums), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
        folder(ARTISTS, context.getString(R.string.lib_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
        folder(MOST, context.getString(R.string.home_most_played), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(AUDIO, context.getString(R.string.card_downloads), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
    )

    /** Phone audio from the shared library (MediaStore); empty without the read-media permission. */
    private suspend fun phoneAudio(): List<MediaEntry> {
        if (LocalLibrary.items.value.isEmpty()) LocalLibrary.refresh(context)
        return LocalLibrary.items.value.filter { it.isAudio && it.source == MediaSource.PHONE }.sortedBy { it.title.lowercase() }
    }

    /** Phone songs and downloads: a downloaded playlist is an album in the car too. */
    private suspend fun albumAudio(): List<MediaEntry> {
        if (LocalLibrary.items.value.isEmpty()) LocalLibrary.refresh(context)
        return LocalLibrary.items.value.filter { it.isAudio && it.album != null }.sortedBy { it.title.lowercase() }
    }

    /** Every video on the phone (MediaStore) plus downloaded videos, newest first. */
    private suspend fun allVideos(): List<MediaEntry> {
        if (LocalLibrary.items.value.isEmpty()) LocalLibrary.refresh(context)
        return LocalLibrary.items.value.filter { !it.isAudio }
    }

    /** The app icon, shown in the car when an item has no picture of its own. */
    private val fallbackArt: Uri by lazy {
        Uri.parse("android.resource://${context.packageName}/mipmap/ic_launcher_fg")
    }

    fun entryItem(e: MediaEntry): MediaItem = MediaItem.Builder()
        .setMediaId(e.uri)
        .setUri(e.uri)
        .setMimeType(e.mime)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(e.title).setDisplayTitle(e.title)
                .setArtist(e.artist).setAlbumTitle(e.album)
                .setArtworkUri(e.artwork?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: fallbackArt)
                .apply { if (e.durationMs > 0) setDurationMs(e.durationMs) }
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(if (e.isAudio) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
                .build()
        ).build()

    /** The queue a single phone song plays with: its album, or all phone songs. */
    suspend fun contextQueue(mediaId: String): List<MediaItem>? {
        val all = phoneAudio()
        val e = all.firstOrNull { it.uri == mediaId } ?: return null
        val list = e.album?.let { a -> all.filter { it.album == a }.sortedWith(LocalLibrary.albumOrder) }?.takeIf { it.size > 1 } ?: all
        return list.map(::entryItem)
    }

    private suspend fun downloads(): List<DownloadEntity> =
        KonaApp.container(context).dao.observeAll().first()
            .filter { it.state == DownloadStatus.COMPLETED && !it.outputUri.isNullOrBlank() }

    private fun DownloadEntity.isAudio() = mimeType.startsWith("audio")

    fun fileItem(e: DownloadEntity): MediaItem = MediaItem.Builder()
        .setMediaId(e.outputUri!!)
        .setUri(e.outputUri)
        .setMimeType(e.mimeType.takeIf { it.isNotBlank() })
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(e.title)
                .setArtist(e.uploader)
                .setDisplayTitle(e.title)
                .apply { e.thumbnailUrl?.let { setArtworkUri(Uri.parse(it)) } }
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(if (e.isAudio()) MediaMetadata.MEDIA_TYPE_MUSIC else MediaMetadata.MEDIA_TYPE_VIDEO)
                .build()
        ).build()

    fun stationItem(s: Station, resolvedUrl: String = s.url): MediaItem = MediaItem.Builder()
        .setMediaId(s.mediaId)
        .setUri(resolvedUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(s.name)
                .setDisplayTitle(s.name)
                .setArtist(listOfNotNull(s.country, s.tags?.split(',')?.take(2)?.joinToString(", ")).joinToString(" · ").ifBlank { null })
                .setArtworkUri(s.logo?.takeIf { it.isNotBlank() }?.let(Uri::parse) ?: fallbackArt)
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(if (s.kind == Station.KIND_LIVE) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .build()
        ).build()

    suspend fun children(parentId: String): List<MediaItem> = when (parentId) {
        ROOT -> rootChildren()
        MUSIC -> musicChildren()
        SONGS -> phoneAudio().map(::entryItem)
        ALBUMS -> LocalLibrary.albums(albumAudio()).map { folder(ALBUM_PREFIX + it.title, it.title, MediaMetadata.MEDIA_TYPE_ALBUM) }
        ARTISTS -> LocalLibrary.artists(phoneAudio()).map { folder(ARTIST_PREFIX + it.title, it.title, MediaMetadata.MEDIA_TYPE_ARTIST) }
        MOST -> LocalLibrary.mostPlayed(context, LocalLibrary.items.value.filter { it.isAudio }, 50).map(::entryItem)
        AUDIO -> downloads().filter { it.isAudio() }.map(::fileItem)
        VIDEO -> allVideos().map(::entryItem)
        FAVORITES -> stations.favorites().map { stationItem(it) }
        STATIONS -> stations.saved().map { stationItem(it) }
        RECENT -> stations.recent().map { stationItem(it) }
        RADIO -> libCountries().map { folder(RADIO_PREFIX + it, CountryLibrary.flag(it) + " " + CountryLibrary.displayName(it), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS) }
        TV -> libCountries().map { folder(TV_PREFIX + it, CountryLibrary.flag(it) + " " + CountryLibrary.displayName(it), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS) }
        else -> when {
            parentId.startsWith(RADIO_PREFIX) -> parentId.removePrefix(RADIO_PREFIX).let { cc ->
                val own = BuiltInStations.stored(stations.items.value, cc, CountryLibrary.home(context))
                (own + libRadio(cc).filterNot { s -> own.any { it.url == s.url } }).map { stationItem(it) }
            }
            parentId.startsWith(TV_PREFIX) -> libTv(parentId.removePrefix(TV_PREFIX)).map { stationItem(it) }
            parentId.startsWith(ALBUM_PREFIX) -> albumAudio().filter { it.album == parentId.removePrefix(ALBUM_PREFIX) }.sortedWith(LocalLibrary.albumOrder).map(::entryItem)
            parentId.startsWith(ARTIST_PREFIX) -> phoneAudio().filter { it.artist == parentId.removePrefix(ARTIST_PREFIX) }.map(::entryItem)
            else -> emptyList()
        }
    }

    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return root()
        (rootChildren() + musicChildren()).firstOrNull { it.mediaId == mediaId }?.let { return it }
        if (mediaId.startsWith(ALBUM_PREFIX)) return folder(mediaId, mediaId.removePrefix(ALBUM_PREFIX), MediaMetadata.MEDIA_TYPE_ALBUM)
        if (mediaId.startsWith(ARTIST_PREFIX)) return folder(mediaId, mediaId.removePrefix(ARTIST_PREFIX), MediaMetadata.MEDIA_TYPE_ARTIST)
        phoneAudio().firstOrNull { it.uri == mediaId }?.let { return entryItem(it) }
        allVideos().firstOrNull { it.uri == mediaId }?.let { return entryItem(it) }
        stations.byMediaId(mediaId)?.let { return stationItem(it) }
        libStation(mediaId)?.let { return stationItem(it) }
        if (mediaId.startsWith(RADIO_PREFIX) || mediaId.startsWith(TV_PREFIX)) {
            val cc = mediaId.substringAfter(':')
            return folder(mediaId, CountryLibrary.flag(cc) + " " + CountryLibrary.displayName(cc), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
        }
        return downloads().firstOrNull { it.outputUri == mediaId }?.let(::fileItem)
    }

    suspend fun search(query: String): List<MediaItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val files = downloads().filter { it.title.lowercase().contains(q) || it.uploader?.lowercase()?.contains(q) == true }.map(::fileItem)
        val st = stations.items.value.filter { it.name.lowercase().contains(q) || it.tags?.lowercase()?.contains(q) == true }.map { stationItem(it) }
        val phone = LocalLibrary.search(phoneAudio() + allVideos().filter { it.source == MediaSource.PHONE }, q).map(::entryItem)
        val lib = libCountries().flatMap { libRadio(it) + libTv(it) }
            .filter { it.name.lowercase().contains(q) || it.tags?.lowercase()?.contains(q) == true }.take(40).map { stationItem(it) }
        return st + lib + files + phone
    }

    /**
     * Makes items sent by a controller playable: an item that came with only an id (car, voice,
     * other apps) gets its link, and a station link that points to a .pls/.m3u list is opened.
     */
    suspend fun resolve(items: List<MediaItem>): List<MediaItem> = items.mapNotNull { mi ->
        val st = stations.byMediaId(mi.mediaId)
        when {
            st != null -> { stations.markPlayed(st.id); stationItem(st, StreamLinks.resolve(st.url)) }
            libStation(mi.mediaId) != null -> libStation(mi.mediaId)!!.let { stationItem(it, StreamLinks.resolve(it.url)) }
            mi.localConfiguration != null -> mi
            mi.requestMetadata.searchQuery != null -> search(mi.requestMetadata.searchQuery!!).firstOrNull()
            else -> item(mi.mediaId)?.takeIf { it.mediaMetadata.isPlayable == true }
        }
    }
}

/** Session callback: browse tree, id resolution, shuffle / repeat buttons, playback resumption. */
@UnstableApi
class KonaSessionCallback(
    private val context: Context,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {
    private val library = KonaLibrary(context)

    companion object {
        const val CMD_SHUFFLE = "kona.shuffle"
        const val CMD_REPEAT = "kona.repeat"
        private const val PREFS = "kona_last_queue"
    }

    private val shuffleCmd = SessionCommand(CMD_SHUFFLE, Bundle.EMPTY)
    private val repeatCmd = SessionCommand(CMD_REPEAT, Bundle.EMPTY)

    fun buttons(player: Player): ImmutableList<CommandButton> {
        val repeatIcon = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
            else -> CommandButton.ICON_REPEAT_OFF
        }
        return ImmutableList.of(
            CommandButton.Builder(if (player.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(context.getString(R.string.player_shuffle))
                .setSessionCommand(shuffleCmd).build(),
            CommandButton.Builder(repeatIcon)
                .setDisplayName(context.getString(R.string.player_repeat))
                .setSessionCommand(repeatCmd).build(),
        )
    }

    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val f = SettableFuture.create<T>()
        scope.launch { runCatching { block() }.onSuccess { f.set(it) }.onFailure { f.setException(it) } }
        return f
    }

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(shuffleCmd).add(repeatCmd).build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(cmds)
            .setCustomLayout(buttons(session.player))
            .build()
    }

    override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
        val p = session.player
        when (customCommand.customAction) {
            CMD_SHUFFLE -> p.shuffleModeEnabled = !p.shuffleModeEnabled
            CMD_REPEAT -> p.repeatMode = when (p.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            else -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
        }
        session.setCustomLayout(buttons(p))
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?) =
        Futures.immediateFuture(LibraryResult.ofItem(library.root(), params))

    override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String) = future {
        library.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
    }

    override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?) = future {
        val all = library.children(parentId)
        val from = (page * pageSize).coerceAtMost(all.size)
        val to = (from + pageSize).coerceAtMost(all.size)
        LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, to)), params)
    }

    override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: MediaLibraryService.LibraryParams?) = future {
        session.notifySearchResultChanged(browser, query, library.search(query).size, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?) = future {
        val all = library.search(query)
        val from = (page * pageSize).coerceAtMost(all.size)
        LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, (from + pageSize).coerceAtMost(all.size))), params)
    }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>) =
        future<MutableList<MediaItem>> { library.resolve(mediaItems).toMutableList() }

    override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) =
        future {
            // A single file picked in the car plays with the rest of its folder as the queue.
            val single = mediaItems.singleOrNull()
            val resolved = library.resolve(mediaItems)
            if (single != null && single.localConfiguration == null && resolved.size == 1 && !single.mediaId.startsWith(Station.MEDIA_PREFIX)) {
                val folder = listOf(KonaLibrary.AUDIO, KonaLibrary.VIDEO).map { library.children(it) }
                    .firstOrNull { list -> list.any { it.mediaId == single.mediaId } }
                    ?: library.contextQueue(single.mediaId)
                if (folder != null) {
                    saveQueue(folder.map { it.mediaId }, folder.indexOfFirst { it.mediaId == single.mediaId })
                    return@future MediaSession.MediaItemsWithStartPosition(folder, folder.indexOfFirst { it.mediaId == single.mediaId }, C_TIME_UNSET)
                }
            }
            saveQueue(resolved.map { it.mediaId }, startIndex.coerceAtLeast(0))
            MediaSession.MediaItemsWithStartPosition(resolved, if (startIndex < 0) 0 else startIndex.coerceAtMost((resolved.size - 1).coerceAtLeast(0)), startPositionMs)
        }

    /** "Play" in the car or on a headset with nothing loaded continues the last queue. */
    override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo) = future {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = p.getString("ids", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        val items = ids.mapNotNull { library.item(it) }.let { library.resolve(it) }
        if (items.isEmpty()) throw IllegalStateException("Nothing to resume")
        val idx = p.getInt("index", 0).coerceIn(0, items.size - 1)
        val id = items[idx].mediaId
        val at = com.kona.mediadownloader.PlaybackPositions.get(context, id).coerceAtLeast(LastPlayed.placeOf(context, id))
        MediaSession.MediaItemsWithStartPosition(items, idx, if (at > 0) at else C_TIME_UNSET)
    }

    private fun saveQueue(ids: List<String>, index: Int) {
        if (ids.any(ExternalPlays::has)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ids", ids.take(500).joinToString("\n")).putInt("index", index).apply()
    }
}

private const val C_TIME_UNSET = androidx.media3.common.C.TIME_UNSET
