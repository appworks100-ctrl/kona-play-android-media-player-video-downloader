package com.kona.mediadownloader.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Sleep timer: off, at a clock time, or after the current item ends. */
sealed interface SleepTimer {
    data object Off : SleepTimer
    data class At(val endsAtElapsed: Long, val totalMs: Long) : SleepTimer
    data object EndOfItem : SleepTimer
}

/** A-B repeat: play from [aMs] to [bMs] in a loop. [bMs] is null while only A is set. */
data class AbLoop(val aMs: Long, val bMs: Long?)

/**
 * Player features beyond the standard controls (sleep timer, A-B repeat, sound effects,
 * audio-only video in the background). The playback service registers its player here; the
 * player screen uses this object directly (same process) next to its MediaController.
 * All calls must be made on the main thread.
 */
@UnstableApi
object PlaybackHub {
    private const val FADE_MS = 12_000L
    private val main = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null
    lateinit var effects: AudioEffects
        private set

    private val _sleep = MutableStateFlow<SleepTimer>(SleepTimer.Off)
    val sleep: StateFlow<SleepTimer> = _sleep.asStateFlow()

    private val _ab = MutableStateFlow<AbLoop?>(null)
    val ab: StateFlow<AbLoop?> = _ab.asStateFlow()

    /** True while the current item is a live stream (no seeking, no resume position). */
    private val _live = MutableStateFlow(false)
    val live: StateFlow<Boolean> = _live.asStateFlow()

    // The player's volume has three owners: the file's own loudness value, the sleep timer and the crossfade.
    private var levelGain = 1f
    private var sleepGain = 1f
    private var crossGain = 1f
    private fun applyVolume() { player?.volume = (levelGain * sleepGain * crossGain).coerceIn(0f, 1f) }

    /** Everything except the crossfade: the level at which the ending song goes on in its own player. */
    internal val steadyGain: Float get() = levelGain * sleepGain
    /** Only the fade of the sleep timer, for the ambience of a visualizer style. */
    internal val sleepLevel: Float get() = sleepGain
    internal fun setCrossGain(g: Float) { crossGain = g; applyVolume() }

    /** "Same loudness for all songs": reads the value stored in the file; without one the file plays as it is. */
    fun applyLoudness() {
        val ctx = appContext ?: return
        val p = player ?: return
        levelGain = if (PlayerPrefs.normalize(ctx) && !_live.value) ReplayGain.of(p.currentTracks)?.let(ReplayGain::factor) ?: 1f else 1f
        applyVolume()
    }

    /** True from the moment the video effects failed until the player has been replaced. */
    internal var recovering = false
        private set

    private val listener = object : Player.Listener {
        override fun onRenderedFirstFrame() { rendered = true }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            // Network and file errors have nothing to do with the effects.
            val picture = error.errorCode in 4000..4999 || error.errorCode in 7000..7999 || error.errorCode in 1003..1004 || error.errorCode == 1000
            if (videoFxOn && picture) recover()
        }
        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) { applyLoudness() }
        override fun onAudioSessionIdChanged(audioSessionId: Int) { effects.attach(audioSessionId) }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _ab.value = null
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) Recorder.stop()
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) resetSync()
            val p = player ?: return
            if (_sleep.value == SleepTimer.EndOfItem && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                p.pause(); cancelSleep()
            }
        }
        override fun onEvents(player: Player, events: Player.Events) {
            _live.value = player.isCurrentMediaItemLive || player.currentMediaItem?.mediaId?.startsWith(Station.MEDIA_PREFIX) == true
            NowPlaying.set(player.currentMediaItem?.mediaId, player.isPlaying)
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // A pause by the user during the fade-out restores the volume for next time.
            if (!playWhenReady) { sleepGain = 1f; applyVolume() }
        }
    }

    private var appContext: Context? = null
    private var videoFxOn = false

    fun attach(context: Context, exo: ExoPlayer) {
        if (!::effects.isInitialized) effects = AudioEffects(context)
        appContext = context.applicationContext
        player?.removeListener(listener)
        main.removeCallbacks(pictureWatch)
        Recorder.stop()
        lockedGroup = null
        player = exo
        crossGain = 1f; applyVolume()
        exo.addListener(listener)
        NowPlaying.set(exo.currentMediaItem?.mediaId, exo.isPlaying)
        effects.attach(exo.audioSessionId)
        videoFxOn = false
        val v = VideoFx.load(context)
        if (v.any) runCatching { exo.setVideoEffects(VideoFx.effects(v)); videoFxOn = true; watchPicture() }
        _generation.value++
    }

    /** Grows when the player is replaced, so the video view can move to the new one. */
    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation.asStateFlow()

    /** Set by the service: replaces a player whose picture pipeline has stopped working. */
    var onBroken: (() -> Unit)? = null

    /** Set by the service: with nothing loaded, puts what played last on standby (paused, not opened yet). */
    var onStandby: (() -> Unit)? = null

    private var rendered = false
    private var stalls = 0
    private val pictureWatch = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!videoFxOn) return
            val visible = p.surfaceSize.width > 0 && p.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
            // Data is there but the picture does not move on: the effects are stuck, not the network.
            val stuck = visible && p.playWhenReady && p.playerError == null &&
                ((p.playbackState == Player.STATE_BUFFERING && p.totalBufferedDuration > 2_500) || (p.playbackState == Player.STATE_READY && !rendered))
            stalls = if (stuck) stalls + 1 else 0
            if (stalls >= 4) { recover(); return }
            main.postDelayed(this, 2_000)
        }
    }

    private fun watchPicture() { rendered = false; stalls = 0; main.removeCallbacks(pictureWatch); main.postDelayed(pictureWatch, 2_000) }

    /** Turns the effects off and continues with a fresh player, without the user having to restart the app. */
    private fun recover() {
        val ctx = appContext ?: return
        main.removeCallbacks(pictureWatch)
        videoFxOn = false
        recovering = true
        VideoFx.reset(ctx)
        main.post {
            onBroken?.invoke()
            recovering = false
            android.widget.Toast.makeText(ctx, com.kona.mediadownloader.R.string.fxv_recovered, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** The real player, for the video view (the effects need to know the size of the surface). */
    fun videoPlayer(): Player? = player

    private var nudge = 1L
    private var nudgedAt = 0L

    /** Switches the effects on the first time one is used; after that the running effect reads the values itself. */
    fun applyVideoEffects(state: VideoFxState, turned: Boolean = false) {
        val p = player ?: return
        if (!videoFxOn && !state.any) return
        if (!videoFxOn || turned) {
            videoFxOn = true
            val idle = p.playbackState == Player.STATE_IDLE
            val pos = p.currentPosition
            val index = p.currentMediaItemIndex
            val live = p.isCurrentMediaItemLive
            // The player is stopped first: changing the effect list while it runs can freeze it.
            if (!idle) p.stop()
            p.setVideoEffects(VideoFx.effects(state))
            if (!idle) { if (live) p.seekToDefaultPosition(index) else p.seekTo(index, pos); p.prepare() }
            watchPicture()
        } else if (!p.isPlaying && p.playbackState == Player.STATE_READY && !p.isCurrentMediaItemLive && SystemClock.elapsedRealtime() - nudgedAt > 150) {
            // Paused: the same picture is drawn again so the change can be seen.
            nudgedAt = SystemClock.elapsedRealtime()
            nudge = -nudge
            p.seekTo((p.currentPosition + nudge).coerceAtLeast(0L))
        }
    }

    // ---- TV recording: keeps one picture quality for the whole file ----

    private var lockedGroup: androidx.media3.common.TrackGroup? = null

    /** Returns true when the player now reads the stream again to stay with the current quality. */
    fun lockVideoQuality(): Boolean {
        val p = player ?: return false
        val now = p.videoFormat ?: return false
        for (g in p.currentTracks.groups) {
            if (g.type != C.TRACK_TYPE_VIDEO || !g.isSelected) continue
            if (g.length < 2) return false
            if (p.trackSelectionParameters.overrides.containsKey(g.mediaTrackGroup)) return false
            val i = (0 until g.length).firstOrNull { g.getTrackFormat(it).id == now.id && g.getTrackFormat(it).bitrate == now.bitrate } ?: return false
            lockedGroup = g.mediaTrackGroup
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .addOverride(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, i)).build()
            return true
        }
        return false
    }

    fun unlockVideoQuality() {
        val g = lockedGroup ?: return
        lockedGroup = null
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverride(g).build()
    }

    fun videoFormat(): androidx.media3.common.Format? =
        player?.takeIf { it.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO) }?.videoFormat

    fun detach(exo: ExoPlayer) {
        if (player !== exo) return
        exo.removeListener(listener)
        cancelSleep(); clearAb(); Recorder.stop()
        main.removeCallbacks(pictureWatch)
        effects.release()
        player = null
        NowPlaying.set(null, false)
    }

    fun effectsOrNull(context: Context): AudioEffects {
        if (!::effects.isInitialized) effects = AudioEffects(context)
        return effects
    }

    // ---- Queue ----

    /**
     * Adds [items] right after what plays ([next]) or at the end. With shuffle on, "next" really is next:
     * the player alone would put them at a random place. False when nothing is loaded.
     */
    fun enqueue(items: List<MediaItem>, next: Boolean): Boolean {
        val p = player ?: return false
        if (p.mediaItemCount == 0 || items.isEmpty()) return false
        val current = p.currentMediaItemIndex
        val at = if (next) current + 1 else p.mediaItemCount
        val ended = p.playbackState == Player.STATE_ENDED
        val old = if (!p.shuffleModeEnabled) null else buildList<Int> {
            val t = p.currentTimeline
            var i = t.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET) { add(i); i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true) }
        }
        p.addMediaItems(at, items)
        if (old != null) p.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
            QueueOrder.insert(old, at, items.size, if (next) current else null).toIntArray(), SystemClock.elapsedRealtime()))
        // The queue had run out: it goes on with what was added.
        if (ended) p.seekTo(at, 0L)
        return true
    }

    // ---- Sleep timer ----

    private val sleepTick = object : Runnable {
        override fun run() {
            val t = _sleep.value as? SleepTimer.At ?: return
            val p = player ?: return
            val left = t.endsAtElapsed - SystemClock.elapsedRealtime()
            if (left <= 0) {
                p.pause(); sleepGain = 1f; applyVolume(); _sleep.value = SleepTimer.Off
                return
            }
            if (left < FADE_MS && p.isPlaying) { sleepGain = (left.toFloat() / FADE_MS).coerceIn(0.05f, 1f); applyVolume() }
            main.postDelayed(this, if (left < FADE_MS) 250 else 1000)
        }
    }

    fun startSleep(minutes: Int) {
        cancelSleep()
        val ms = minutes * 60_000L
        _sleep.value = SleepTimer.At(SystemClock.elapsedRealtime() + ms, ms)
        main.post(sleepTick)
    }

    fun extendSleep(minutes: Int) {
        val t = _sleep.value as? SleepTimer.At ?: return startSleep(minutes)
        sleepGain = 1f; applyVolume()
        _sleep.value = t.copy(endsAtElapsed = t.endsAtElapsed + minutes * 60_000L, totalMs = t.totalMs + minutes * 60_000L)
    }

    fun sleepAtEndOfItem() { cancelSleep(); _sleep.value = SleepTimer.EndOfItem }

    fun cancelSleep() {
        main.removeCallbacks(sleepTick)
        if (_sleep.value is SleepTimer.At) { sleepGain = 1f; applyVolume() }
        _sleep.value = SleepTimer.Off
    }

    /** Milliseconds left on a timed sleep, or null. */
    fun sleepLeftMs(): Long? = (_sleep.value as? SleepTimer.At)?.let { (it.endsAtElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0) }

    // ---- A-B repeat ----

    private val abTick = object : Runnable {
        override fun run() {
            val loop = _ab.value ?: return
            val p = player ?: return
            val b = loop.bMs
            if (b != null && p.currentPosition >= b) p.seekTo(loop.aMs)
            main.postDelayed(this, 40)
        }
    }

    /** First press sets A, second sets B (and starts looping), third clears. */
    fun cycleAb() {
        val p = player ?: return
        val cur = _ab.value
        when {
            cur == null -> _ab.value = AbLoop(p.currentPosition, null)
            cur.bMs == null -> {
                val pos = p.currentPosition
                if (pos <= cur.aMs + 500) { clearAb(); return }
                _ab.value = cur.copy(bMs = pos)
                p.seekTo(cur.aMs)
                main.removeCallbacks(abTick); main.post(abTick)
            }
            else -> clearAb()
        }
    }

    fun clearAb() { main.removeCallbacks(abTick); _ab.value = null }

    // ---- Video in the background ----

    /** Turns video decoding off (audio keeps playing) while the screen is in the background, and back on. */
    fun setVideoEnabled(enabled: Boolean) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled)
            .build()
    }

    // ---- External subtitles and synchronisation ----

    private val _subDelay = MutableStateFlow(0L)
    val subtitleDelayMs: StateFlow<Long> = _subDelay.asStateFlow()
    private val _subSpeed = MutableStateFlow(1f)
    val subtitleSpeed: StateFlow<Float> = _subSpeed.asStateFlow()

    /** The subtitle file the user loaded, kept so its timing can be rewritten. */
    private var external: Triple<String, android.net.Uri, String>? = null // media id, file, name

    val hasExternalSubtitle: Boolean get() = external?.first == player?.currentMediaItem?.mediaId && external != null

    /** Adds a subtitle file to the current item and turns subtitles on; playback continues where it was. */
    fun addSubtitle(uri: android.net.Uri, fileName: String?) {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val name = (fileName ?: uri.lastPathSegment ?: "").lowercase()
        external = Triple(item.mediaId, uri, name)
        showSubtitle(uri, name, fileName)
    }

    private fun showSubtitle(uri: android.net.Uri, name: String, label: String?) {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val mime = when {
            name.endsWith(".vtt") -> androidx.media3.common.MimeTypes.TEXT_VTT
            name.endsWith(".ass") || name.endsWith(".ssa") -> androidx.media3.common.MimeTypes.TEXT_SSA
            name.endsWith(".ttml") || name.endsWith(".xml") -> androidx.media3.common.MimeTypes.APPLICATION_TTML
            else -> androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
        }
        val sub = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLabel(label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val updated = item.buildUpon().setSubtitleConfigurations(listOf(sub)).build()
        val index = p.currentMediaItemIndex
        val pos = p.currentPosition
        val playing = p.playWhenReady
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        p.replaceMediaItem(index, updated)
        p.seekTo(index, pos)
        p.playWhenReady = playing
    }

    /**
     * Subtitle delay and speed. A loaded subtitle file is re-timed (both directions); subtitles inside
     * the video can only be delayed, the player screen does that with [subtitleDelayMs].
     */
    fun setSubtitleSync(delayMs: Long, speed: Float) {
        _subDelay.value = delayMs
        _subSpeed.value = speed
        main.removeCallbacks(resync)
        if (hasExternalSubtitle) main.postDelayed(resync, 500)
    }

    private val resync = Runnable {
        val (_, uri, name) = external ?: return@Runnable
        val ctx = appContext ?: return@Runnable
        if (!hasExternalSubtitle) return@Runnable
        runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.decodeToString()
            val out = java.io.File(ctx.cacheDir, "subtitle_sync_${System.currentTimeMillis()}." + name.substringAfterLast('.', "srt"))
            ctx.cacheDir.listFiles { f -> f.name.startsWith("subtitle_sync_") }?.forEach { it.delete() }
            out.writeText(SubtitleShift.shift(text, _subDelay.value, _subSpeed.value))
            showSubtitle(android.net.Uri.fromFile(out), name, name)
        }
    }

    fun resetSync() {
        _subDelay.value = 0L; _subSpeed.value = 1f; AvSync.audioDelayUs = 0L
    }

    // ---- Pitch ----

    fun setSpeedAndPitch(speed: Float, pitch: Float) {
        player?.playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch)
    }
}
