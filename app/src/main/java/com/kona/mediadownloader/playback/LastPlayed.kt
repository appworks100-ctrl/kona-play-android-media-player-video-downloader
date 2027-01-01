package com.kona.mediadownloader.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * What played last (queue, place, length), so the app opens with it on standby: paused in the bar at the
 * bottom, with its seek bar and buttons. The playback service saves it and loads it back; nothing is opened
 * or decoded until the user presses play. Closing the bar with X forgets it.
 */
object LastPlayed {
    private const val PREFS = "kona_last_played"
    private const val MAX_QUEUE = 200

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    class Saved(val items: List<MediaItem>, val index: Int, val positionMs: Long)

    fun clear(ctx: Context) = p(ctx).edit().clear().apply()

    /** The list itself; long lists keep the part around the current item. */
    fun saveQueue(ctx: Context, player: Player) {
        val n = player.mediaItemCount
        if (n == 0 || ExternalPlays.has(player.currentMediaItem?.mediaId)) return
        val from = (player.currentMediaItemIndex - MAX_QUEUE / 2).coerceIn(0, (n - MAX_QUEUE).coerceAtLeast(0))
        val list = JSONArray()
        for (i in from until minOf(n, from + MAX_QUEUE)) {
            val it = player.getMediaItemAt(i)
            list.put(JSONObject().put("id", it.mediaId)
                .putOpt("uri", it.localConfiguration?.uri?.toString())
                .putOpt("title", it.mediaMetadata.title?.toString())
                .putOpt("artist", it.mediaMetadata.artist?.toString())
                .putOpt("art", it.mediaMetadata.artworkUri?.toString()))
        }
        p(ctx).edit().putString("queue", list.toString()).putInt("from", from).apply()
        savePlace(ctx, player)
    }

    /** Current item, position and length. */
    fun savePlace(ctx: Context, player: Player) {
        val item = player.currentMediaItem ?: return
        if (ExternalPlays.has(item.mediaId)) return
        val e = p(ctx).edit()
        if (player.playbackState != Player.STATE_IDLE || p(ctx).getString("id", null) != item.mediaId) {
            // Known only once the file is open; on standby the stored values stay.
            e.putLong("duration", player.duration.takeIf { it != C.TIME_UNSET && !player.isCurrentMediaItemLive } ?: 0L)
                .putString("title", player.mediaMetadata.title?.toString())
                .putString("artist", player.mediaMetadata.artist?.toString())
        }
        e.putString("id", item.mediaId).putInt("index", player.currentMediaItemIndex)
            .putLong("position", if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition.coerceAtLeast(0L))
            .apply()
    }

    /** Length of [mediaId] when it is the item saved last, else 0. */
    fun durationOf(ctx: Context, mediaId: String?): Long =
        if (mediaId != null && p(ctx).getString("id", null) == mediaId) p(ctx).getLong("duration", 0L) else 0L

    /** Where [mediaId] stopped when it is the item saved last, else 0 (songs keep their place only this way). */
    fun placeOf(ctx: Context, mediaId: String?): Long =
        if (mediaId != null && p(ctx).getString("id", null) == mediaId) p(ctx).getLong("position", 0L) else 0L

    /** The saved list, or null when there is none or its current file can no longer be opened. */
    suspend fun load(ctx: Context): Saved? = withContext(Dispatchers.IO) {
        val s = p(ctx)
        val list = runCatching { JSONArray(s.getString("queue", null) ?: return@withContext null) }.getOrNull() ?: return@withContext null
        val index = s.getInt("index", 0) - s.getInt("from", 0)
        if (index !in 0 until list.length()) return@withContext null
        val items = (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            fun text(k: String) = if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotBlank() }
            val id = o.optString("id")
            val here = i == index && s.getString("id", null) == id
            MediaItem.Builder().setMediaId(id).setUri(text("uri") ?: id).setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(text("title") ?: if (here) s.getString("title", null) else null)
                    .setArtist(text("artist") ?: if (here) s.getString("artist", null) else null)
                    .setArtworkUri(text("art")?.let(Uri::parse))
                    .build()
            ).build()
        }
        val uri = items[index].localConfiguration!!.uri
        if (uri.scheme == "content" || uri.scheme == "file") {
            // Deleted since, or lent by another app only for that one time.
            val there = runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } }.getOrNull() ?: false
            if (!there) return@withContext null
        }
        Saved(items, index, s.getLong("position", 0L))
    }

    /**
     * Opens an item that is on standby (or stopped), without starting it. A radio or TV link is looked up
     * again by its station, since the address of the stream may have changed.
     */
    fun wake(c: Player) {
        if (c.playbackState != Player.STATE_IDLE || c.mediaItemCount == 0) return
        if (c.currentMediaItem?.mediaId?.startsWith(Station.MEDIA_PREFIX) == true) {
            val items = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
                .map { MediaItem.Builder().setMediaId(it.mediaId).setMediaMetadata(it.mediaMetadata).build() }
            c.setMediaItems(items, c.currentMediaItemIndex, C.TIME_UNSET)
        }
        c.prepare()
    }
}
