package com.kona.mediadownloader.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.kona.mediadownloader.PlayItem
import com.kona.mediadownloader.PlaybackPositions
import com.kona.mediadownloader.PlaybackService
import com.kona.mediadownloader.R
import com.kona.mediadownloader.library.LocalLibrary

/**
 * Files another app handed over to be played ("Open with"): a voice note, a recording from a chat. They only play.
 * They are not counted in "recently / most played" and do not come back on standby at the next start.
 * Kept in memory only: nothing about such a file is stored.
 */
object ExternalPlays {
    private val ids = java.util.Collections.synchronizedSet(HashSet<String>())
    fun mark(id: String) { ids += id }
    fun unmark(all: Collection<String>) { ids -= all.toSet() }
    fun has(id: String?): Boolean = id != null && id in ids
}

/**
 * Starts sound (songs, radio) without leaving the screen: the bar at the bottom shows and controls it, and a tap
 * on that bar opens the full player. Video still opens the player itself. Call on the main thread.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object QuickPlay {
    fun items(ctx: Context, list: List<PlayItem>, index: Int) {
        if (list.isEmpty()) return
        val at = index.coerceIn(0, list.lastIndex)
        ExternalPlays.unmark(list.map { it.uri })
        start(ctx, list[at].uri, at, PlaybackPositions.get(ctx, list[at].uri)) { list.map(::mediaItem) }
    }

    /** Only the ids are passed on: the playback service looks the stations up and opens their links. */
    fun stations(ctx: Context, ids: List<String>, index: Int) {
        val store = StationStore.get(ctx)
        val chosen = ids.getOrNull(index) ?: return
        val list = ids.mapNotNull { store.get(it) }
        val at = list.indexOfFirst { it.id == chosen }
        if (at < 0) return
        start(ctx, list[at].mediaId, at, C.TIME_UNSET) { list.map(::stationItem) }
    }

    /**
     * Puts [list] after what plays now ([next]) or at the end of the queue, without interrupting it.
     * [ifEmpty] runs instead when nothing is loaded.
     */
    fun enqueue(ctx: Context, list: List<PlayItem>, next: Boolean, ifEmpty: () -> Unit) {
        if (list.isEmpty()) return
        val app = ctx.applicationContext
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            ExternalPlays.unmark(list.map { it.uri })
            if (PlaybackHub.enqueue(list.map(::mediaItem), next)) {
                val text = if (!next) app.getString(R.string.queue_added, list.size)
                    else if (list.size == 1) app.getString(R.string.queue_next_one, list[0].title) else app.getString(R.string.queue_next_many, list.size)
                android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_SHORT).show()
            } else ifEmpty()
            Handler(Looper.getMainLooper()).postDelayed({ c.release() }, 1_000)
        }, ContextCompat.getMainExecutor(app))
    }

    fun mediaItem(it: PlayItem): MediaItem = MediaItem.Builder().setUri(it.uri).setMediaId(it.uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(it.title).apply { it.thumb?.let { t -> setArtworkUri(Uri.parse(t)) } }.build()
        ).build()

    fun stationItem(s: Station): MediaItem = MediaItem.Builder().setMediaId(s.mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(s.name).apply { s.logo?.let { l -> setArtworkUri(Uri.parse(l)) } }.build()
        ).build()

    private fun start(ctx: Context, id: String, index: Int, positionMs: Long, items: () -> List<MediaItem>) {
        val app = ctx.applicationContext
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            val same = c.currentMediaItem?.mediaId?.let { LocalLibrary.sameFileKey(it) } == LocalLibrary.sameFileKey(id)
            if (same) {
                // Tapping what is already loaded goes on with it instead of starting it again.
                LastPlayed.wake(c)
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            } else {
                c.setMediaItems(items(), index, positionMs)
                c.prepare()
            }
            c.play()
            // The connection is kept until the sound runs: the service drops what a closed connection still asked for.
            val main = Handler(Looper.getMainLooper())
            var closed = false
            val close = Runnable { if (!closed) { closed = true; c.release() } }
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (player.isPlaying || player.playerError != null) main.post(close)
                }
            })
            main.postDelayed(close, if (c.isPlaying) 1_000 else 30_000)
        }, ContextCompat.getMainExecutor(app))
    }
}
