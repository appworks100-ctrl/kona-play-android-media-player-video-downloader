package com.kona.mediadownloader

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.kona.mediadownloader.playback.PlayerPrefs
import com.kona.mediadownloader.playback.LiveArt
import android.os.PowerManager
import android.graphics.Bitmap
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.kona.mediadownloader.playback.KonaSessionCallback
import com.kona.mediadownloader.playback.LastPlayed
import com.kona.mediadownloader.playback.PlaybackHub
import com.kona.mediadownloader.playback.Crossfader
import com.kona.mediadownloader.playback.QueueErrors
import com.kona.mediadownloader.playback.ExternalPlays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Owns the player so playback keeps going (with notification, lock-screen and control-centre
 * controls) after the player screen is left. It is also the media library that Android Auto and
 * other media browsers use (downloads, favourite stations, radio and live streams).
 * Audio focus is handled (calls, other apps) and playback pauses when headphones are unplugged.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var exo: ExoPlayer? = null
    private var cover: Bitmap? = null
    private var coverOf: Any? = null
    // Length of the item that plays, needed to save its position after the player has moved on.
    private var knownId: String? = null
    private var knownMs = 0L
    private var knownVideo: Boolean? = null
    /** Files in a row that could not be played (see [skipBroken]). */
    private var broken = 0
    private var fader: Crossfader? = null
    private var ambience: com.kona.mediadownloader.playback.AmbiencePlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun newPlayer(): ExoPlayer {
        val player = ExoPlayer.Builder(this, SpectrumRenderersFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        PlaybackHub.attach(this, player)
        player.repeatMode = com.kona.mediadownloader.playback.PlayerPrefs.repeatMode(this)
        player.shuffleModeEnabled = com.kona.mediadownloader.playback.PlayerPrefs.shuffle(this)
        return player
    }

    /** Replaces a player whose picture pipeline froze; the queue, the place and the controls stay. */
    private fun replacePlayer() {
        val old = exo ?: return
        val s = session ?: return
        val items = (0 until old.mediaItemCount).map { old.getMediaItemAt(it) }
        val index = old.currentMediaItemIndex
        val pos = old.currentPosition
        val live = old.isCurrentMediaItemLive || PlaybackHub.live.value
        val play = old.playWhenReady
        val speed = old.playbackParameters
        val fresh = newPlayer()
        exo = fresh
        listen(fresh)
        s.player = fresh
        runCatching { old.release() }
        fresh.playbackParameters = speed
        if (items.isEmpty()) return
        fresh.setMediaItems(items, index.coerceIn(0, items.size - 1), if (live) C.TIME_UNSET else pos)
        fresh.playWhenReady = play
        fresh.prepare()
    }

    /** True while the last queue is put back: that is not a new play for the statistics. */
    private var restoring = false
    /** The loaded file came from another app: closing it does not forget what the user played before. */
    private var external = false

    /** Loads what played last, paused where it stopped. The file is opened only when play is pressed. */
    private fun standby() {
        scope.launch {
            val last = LastPlayed.load(this@PlaybackService) ?: return@launch
            val p = exo ?: return@launch
            if (p.mediaItemCount > 0) return@launch
            restoring = true
            p.playWhenReady = false
            p.setMediaItems(last.items, last.index, last.positionMs)
            restoring = false
        }
    }

    private lateinit var callback: KonaSessionCallback

    override fun onCreate() {
        super.onCreate()
        val player = newPlayer()
        val open = PendingIntent.getActivity(
            this, 7,
            Intent(this, PlayerActivity::class.java)
                .setAction(PlayerActivity.ACTION_RESUME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        callback = KonaSessionCallback(this, scope)
        exo = player
        session = MediaLibrarySession.Builder(this, player, callback).setSessionActivity(open).build()
        listen(player)
        PlaybackHub.onBroken = { replacePlayer() }
        PlaybackHub.onStandby = { standby() }
        scope.launch {
            while (true) {
                delay(5_000)
                val p = exo ?: continue
                if (!p.isPlaying) continue
                PlaybackPositions.saveFrom(this@PlaybackService, p)
                LastPlayed.savePlace(this@PlaybackService, p)
                // The progress line of the widget; not needed while the screen is off.
                if (getSystemService(PowerManager::class.java).isInteractive) runCatching { draw() }
            }
        }
    }

    /**
     * A file of a queue that cannot be played (deleted, damaged, unknown format) is passed over with a short notice.
     * After [QueueErrors.MAX_IN_A_ROW] of them the player stops at the error, so a missing memory card does not run through a whole list.
     */
    private fun skipBroken(player: ExoPlayer, error: androidx.media3.common.PlaybackException) {
        if (!player.playWhenReady || PlaybackHub.recovering || PlaybackHub.live.value) return
        val here = player.currentMediaItemIndex
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next == here || !QueueErrors.isFileProblem(error.errorCode)) return
        broken++
        if (broken > QueueErrors.MAX_IN_A_ROW) {
            broken = 0
            android.widget.Toast.makeText(this, R.string.queue_too_many_errors, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        scope.launch {
            delay(50) // the screens first see the error, then the next file
            if (exo !== player || player.playerError == null || player.currentMediaItemIndex != here) return@launch
            android.widget.Toast.makeText(this@PlaybackService, getString(R.string.queue_skipped, title), android.widget.Toast.LENGTH_SHORT).show()
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    private fun listen(player: ExoPlayer) {
        fader?.release()
        fader = Crossfader(this, player)
        ambience?.release()
        ambience = com.kona.mediadownloader.playback.AmbiencePlayer(this, player, scope)
        // Keep the shuffle / repeat buttons of the notification and the car in step with the player.
        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                com.kona.mediadownloader.playback.PlayerPrefs.setShuffle(this@PlaybackService, shuffleModeEnabled)
                session?.setCustomLayout(callback.buttons(player))
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                com.kona.mediadownloader.playback.PlayerPrefs.setRepeatMode(this@PlaybackService, repeatMode)
                session?.setCustomLayout(callback.buttons(player))
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (restoring || reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
                // Emptied only by the X of the bar: then nothing comes back at the next start.
                if (timeline.isEmpty) { if (!external) LastPlayed.clear(this@PlaybackService) }
                else {
                    external = ExternalPlays.has(player.currentMediaItem?.mediaId)
                    LastPlayed.saveQueue(this@PlaybackService, player)
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) = skipBroken(player, error)
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) broken = 0 }
            // Keeps the home screen widget in step.
            override fun onEvents(p: Player, events: Player.Events) {
                if (!restoring && events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) LastPlayed.savePlace(this@PlaybackService, p)
                val id = p.currentMediaItem?.mediaId
                if (id != knownId) { knownId = id; knownMs = 0L; knownVideo = null }
                if (p.duration > 0) knownMs = p.duration
                PlaybackPositions.isVideo(p)?.let { knownVideo = it }
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) {
                    scope.launch { draw() }
                }
            }
            // Leaving an item keeps its position, also inside a queue.
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                val id = old.mediaItem?.mediaId ?: return
                if (id == new.mediaItem?.mediaId) return
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || fader?.switching == true) PlaybackPositions.clear(this@PlaybackService, id)
                else PlaybackPositions.save(this@PlaybackService, id, old.positionMs, if (id == knownId) knownMs else 0L, if (id == knownId) knownVideo else null)
            }
            // Feeds "most played" and "recently played" in the library.
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (restoring) return
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    if (!ExternalPlays.has(mediaItem?.mediaId)) com.kona.mediadownloader.library.PlayStats.record(this@PlaybackService, mediaItem?.mediaId)
                    // Videos and long recordings go on from where they stopped, whatever started it (queue, car, widget).
                    val at = PlaybackPositions.get(this@PlaybackService, mediaItem?.mediaId)
                    if (at > 0 && player.currentPosition < 1_500 && !player.isCurrentMediaItemLive) player.seekTo(at)
                }
            }
        })
    }

    /** Renews the widget. Neither it nor the notification shows a visualizer (Ahmed, 2026-12-21): the plain cover only. */
    private suspend fun draw() {
        val p = exo ?: return
        if (!PlayerWidget.exists(this)) return
        val item = p.currentMediaItem
        val meta = p.mediaMetadata
        val key = artworkOf(item, meta)
        if (key != coverOf) { cover = LiveArt.cover(this, item, meta, 280); coverOf = key }
        if (exo == null) return
        PlayerWidget.show(this, PlayerWidget.Companion.State(
            title = meta.title?.toString(), artist = meta.artist?.toString(),
            playing = p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED,
            progress = if (p.duration > 0) (p.currentPosition * 1000 / p.duration).toInt().coerceIn(0, 1000) else 0,
            cover = cover,
        ))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Swiping the app away from recents stops playback unless it is playing (music keeps going). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            p?.let { PlaybackPositions.saveFrom(this, it); LastPlayed.savePlace(this, it); it.stop() }
            stopSelf()
        }
    }

    override fun onDestroy() {
        fader?.release(); fader = null
        ambience?.release(); ambience = null
        PlaybackHub.onBroken = null
        PlaybackHub.onStandby = null
        session?.run {
            PlaybackPositions.saveFrom(this@PlaybackService, player)
            LastPlayed.savePlace(this@PlaybackService, player)
            exo?.let { PlaybackHub.detach(it) }
            player.release()
            release()
        }
        session = null
        exo = null
        scope.cancel()
        PlayerWidget.show(this, PlayerWidget.Companion.State())
        super.onDestroy()
    }
}

/** Remembers where playback stopped for each file, so a video or a long recording continues from there next time. Songs start from the beginning. */
object PlaybackPositions {
    private const val PREFS = "kona_playback_positions"
    private const val MIN_MS = 5_000L
    /** Sound shorter than this is a song and has no place to come back to (Ahmed, 2026-12-31). */
    const val LONG_AUDIO_MS = 15 * 60_000L

    /** Null when the kind or the length is not known: then nothing stored is changed. */
    fun remembers(video: Boolean?, durationMs: Long): Boolean? = when {
        video == true || durationMs >= LONG_AUDIO_MS -> true
        video == null || durationMs <= 0 -> null
        else -> false
    }

    /** Null while the file is not open and not in the library. */
    fun isVideo(player: androidx.media3.common.Player): Boolean? {
        val groups = player.currentTracks.groups
        return if (groups.isEmpty()) com.kona.mediadownloader.library.LocalLibrary.entry(player.currentMediaItem?.mediaId)?.let { !it.isAudio }
        else groups.any { it.type == C.TRACK_TYPE_VIDEO }
    }

    fun get(ctx: Context, key: String?): Long =
        if (key == null || com.kona.mediadownloader.library.LocalLibrary.entry(key)?.let { remembers(!it.isAudio, it.durationMs) } == false) 0L
        else ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key, 0L)

    fun clear(ctx: Context, key: String) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).apply()

    fun save(ctx: Context, key: String?, positionMs: Long, durationMs: Long, video: Boolean?) {
        // Radio and live channels have no position to come back to.
        if (key == null || key.startsWith(com.kona.mediadownloader.playback.Station.MEDIA_PREFIX)) return
        val keep = remembers(video, durationMs) ?: return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        // Nothing worth resuming near the start or the end of the file.
        if (!keep || positionMs < MIN_MS || (durationMs > 0 && positionMs > durationMs - MIN_MS)) p.remove(key) else p.putLong(key, positionMs)
        p.apply()
    }

    fun saveFrom(ctx: Context, player: androidx.media3.common.Player) {
        save(ctx, player.currentMediaItem?.mediaId, player.currentPosition, player.duration, isVideo(player))
    }
}
