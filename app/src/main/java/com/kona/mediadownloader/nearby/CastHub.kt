package com.kona.mediadownloader.nearby

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.kona.mediadownloader.MainActivity
import com.kona.mediadownloader.PlaybackPositions
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.PlaybackHub
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the TV is doing. */
data class CastState(
    val device: TvDevice, val title: String, val connecting: Boolean = true, val playing: Boolean = false,
    val positionMs: Long = 0, val durationMs: Long = 0, val volume: Int? = null,
)

/**
 * Plays the app's queue on a TV or network speaker. The phone's own player stays paused and keeps
 * the queue; its play, seek and track keys are passed on to the TV. Main thread only.
 */
@UnstableApi
object CastHub {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<CastState?>(null)
    val state: StateFlow<CastState?> = _state.asStateFlow()
    /** Last problem, as a text resource. */
    private val _error = MutableStateFlow<Int?>(null)
    val error: StateFlow<Int?> = _error.asStateFlow()

    private lateinit var app: Context
    private var net: LocalNet? = null
    private var server: MediaServer? = null
    private var player: Player? = null
    private var itemId: String? = null
    private var loop: Job? = null
    // Set while this object moves the phone's player itself, so that is not taken for a key press.
    private var own = false

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val p = player ?: return
            if (!playWhenReady || own) return
            p.pause()
            if (p.currentMediaItem?.mediaId == itemId) toggle() else open()
        }
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (own || reason != Player.DISCONTINUITY_REASON_SEEK) return
            if (new.mediaItem?.mediaId == itemId) seek(new.positionMs) else if (new.mediaItem != null) open()
        }
    }

    private inline fun quietly(block: () -> Unit) { own = true; try { block() } finally { own = false } }

    fun start(ctx: Context, device: TvDevice) {
        app = ctx.applicationContext
        val p = PlaybackHub.videoPlayer()
        if (p?.currentMediaItem == null) { _error.value = R.string.near_nothing; return }
        val n = LocalNet.find(app)
        val srv = n?.let { runCatching { MediaServer(app, it.address) }.getOrNull() }
        if (n == null || srv == null) { _error.value = R.string.near_no_wifi; return }
        release(stopDevice = _state.value?.device?.id != device.id)
        _error.value = null
        net = n
        server = srv
        player = p
        quietly { p.pause() }
        p.addListener(listener)
        _state.value = CastState(device, p.mediaMetadata.title?.toString().orEmpty())
        ContextCompat.startForegroundService(app, Intent(app, CastService::class.java))
        open()
    }

    /** Sends the current item of the queue to the TV and follows it until it ends. */
    private fun open() {
        loop?.cancel()
        loop = scope.launch {
            try { follow() } catch (e: CancellationException) { throw e } catch (_: Exception) { fail(R.string.near_failed) }
        }
    }

    private suspend fun follow() {
        val p = player ?: return
        val n = net ?: return
        val d = _state.value?.device ?: return
        // A saved position is applied by the player right after an item change.
        delay(300)
        val item = p.currentMediaItem ?: return stop()
        itemId = item.mediaId
        val live = p.isCurrentMediaItemLive || PlaybackHub.live.value
        val startAt = if (live) 0L else p.currentPosition
        val title = (p.mediaMetadata.title ?: item.mediaMetadata.title)?.toString().orEmpty().ifBlank { app.getString(R.string.app_name) }
        val knownMs = p.duration.takeIf { it != C.TIME_UNSET && !live } ?: 0L
        _state.update { it?.copy(title = title, connecting = true, playing = false, positionMs = startAt, durationMs = knownMs) }

        val uri = uriOf(item) ?: return fail(R.string.near_failed)
        val mime = withContext(Dispatchers.IO) { Dlna.mimeOf(app, uri, item.localConfiguration?.mimeType) }
        val playlist = "mpegurl" in mime.lowercase() || uri.path.orEmpty().endsWith(".m3u8", true)
        val link = if (uri.scheme == "http" || playlist) uri.toString() else (server ?: return).share(uri, mime)
        runCatching { Dlna.stop(n, d) }
        Dlna.load(n, d, link, title, p.mediaMetadata.artist?.toString(), mime)
        Dlna.play(n, d)
        val vol = runCatching { Dlna.volume(n, d) }.getOrNull()
        _state.update { it?.copy(volume = vol) }

        var started = false
        var waited = 0
        var stopped = 0
        var lost = 0
        var ticks = 0
        while (true) {
            delay(1_000)
            val st = try { Dlna.state(n, d) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (st == null) { if (++lost >= 6) return fail(R.string.near_lost) else continue }
            lost = 0
            when (st) {
                "PLAYING" -> {
                    stopped = 0
                    if (!started) { started = true; if (startAt > 5_000) runCatching { Dlna.seek(n, d, startAt) } }
                    val (pos, dur) = runCatching { Dlna.position(n, d) }.getOrDefault(0L to 0L)
                    _state.update {
                        it?.copy(connecting = false, playing = true, positionMs = if (pos > 0) pos else it.positionMs, durationMs = if (dur > 0) dur else it.durationMs)
                    }
                    if (!live && ++ticks % 5 == 0) _state.value?.let { PlaybackPositions.save(app, itemId, it.positionMs, it.durationMs, player?.let { p -> PlaybackPositions.isVideo(p) }) }
                }
                "PAUSED_PLAYBACK" -> { stopped = 0; _state.update { it?.copy(connecting = false, playing = false) } }
                "STOPPED", "NO_MEDIA_PRESENT" -> {
                    if (!started) { if (++waited > 15) return fail(R.string.near_failed) }
                    else if (++stopped >= 2) {
                        val s = _state.value ?: return
                        // Stopped near the end: the next one. Stopped earlier: someone used the TV's remote.
                        if (s.durationMs > 0 && s.positionMs < s.durationMs - 12_000) return stop(stopDevice = false)
                        itemId?.let { PlaybackPositions.clear(app, it) }
                        return if (!live && advance()) open() else stop(stopDevice = false, keepPosition = false)
                    }
                }
                else -> if (!started && ++waited > 40) return fail(R.string.near_failed)
            }
        }
    }

    private fun advance(repeatOne: Boolean = true): Boolean {
        val p = player ?: return false
        if (repeatOne && p.repeatMode == Player.REPEAT_MODE_ONE) { quietly { p.seekTo(0L) }; return true }
        val next = p.nextMediaItemIndex
        if (next == C.INDEX_UNSET) return false
        quietly { p.seekTo(next, 0L) }
        return true
    }

    private fun uriOf(item: MediaItem): Uri? {
        val u = item.localConfiguration?.uri ?: return null
        return if (u.scheme == null) Uri.fromFile(java.io.File(u.path ?: return null)) else u
    }

    private fun command(block: suspend (LocalNet, TvDevice) -> Unit) {
        val n = net ?: return
        val d = _state.value?.device ?: return
        scope.launch { runCatching { block(n, d) } }
    }

    fun toggle() {
        val playing = _state.value?.playing ?: return
        _state.update { it?.copy(playing = !playing) }
        command { n, d -> if (playing) Dlna.pause(n, d) else Dlna.play(n, d) }
    }
    fun seek(ms: Long) { _state.update { it?.copy(positionMs = ms) }; command { n, d -> Dlna.seek(n, d, ms) } }
    fun setVolume(v: Int) { _state.update { it?.copy(volume = v) }; command { n, d -> Dlna.setVolume(n, d, v) } }
    fun next() { if (_state.value != null && advance(repeatOne = false)) open() }
    fun previous() {
        val p = player ?: return
        val i = p.previousMediaItemIndex
        if (i == C.INDEX_UNSET) seek(0) else { quietly { p.seekTo(i, 0L) }; open() }
    }

    private fun fail(text: Int) { _error.value = text; stop() }
    fun clearError() { _error.value = null }

    /** Ends casting; the phone stays paused at the place the TV had reached. */
    fun stop(stopDevice: Boolean = true, keepPosition: Boolean = true) {
        val s = _state.value ?: return
        val p = player
        if (p != null && keepPosition && s.positionMs > 0 && s.durationMs > 0 && p.currentMediaItem?.mediaId == itemId) quietly { p.seekTo(s.positionMs) }
        release(stopDevice)
        _state.value = null
        app.stopService(Intent(app, CastService::class.java))
    }

    private fun release(stopDevice: Boolean) {
        if (stopDevice) command { n, d -> Dlna.stop(n, d) }
        player?.removeListener(listener)
        player = null
        server?.close(); server = null
        net = null
        itemId = null
        // Last: this may be running inside that very job.
        loop?.cancel(); loop = null
    }
}

/** Keeps the phone awake enough to feed the TV, and shows the controls in the notification area. */
@UnstableApi
class CastService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION", "WakelockTimeout")
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.near_channel), NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, ID, build(CastHub.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kona:cast").apply { acquire() }
        wifi = applicationContext.getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "kona:cast").apply { acquire() }
        scope.launch {
            var shown: Any? = null
            CastHub.state.collect { s ->
                if (s == null) stopSelf()
                else {
                    val key = listOf(s.title, s.playing, s.connecting)
                    if (key != shown) { shown = key; nm.notify(ID, build(s)) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            TOGGLE -> CastHub.toggle()
            NEXT -> CastHub.next()
            STOP -> CastHub.stop()
        }
        if (CastHub.state.value == null) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { wake?.release() }
        runCatching { wifi?.release() }
        super.onDestroy()
    }

    private fun build(s: CastState?): Notification {
        fun act(a: String, code: Int) =
            PendingIntent.getService(this, code, Intent(this, CastService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val name = s?.device?.name?.ifBlank { null } ?: getString(R.string.near_unknown)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(s?.title ?: getString(R.string.app_name))
            .setContentText(getString(if (s?.connecting != false) R.string.near_connecting else R.string.near_casting, name))
            .setContentIntent(PendingIntent.getActivity(this, 40, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(if (s?.playing == true) R.drawable.ic_widget_pause else R.drawable.ic_widget_play, getString(R.string.player_play_pause), act(TOGGLE, 41))
            .addAction(R.drawable.ic_widget_next, getString(R.string.player_next), act(NEXT, 42))
            .addAction(0, getString(R.string.near_stop), act(STOP, 43))
            .build()
    }

    private companion object {
        const val CHANNEL = "kona_cast"
        const val ID = 7301
        const val TOGGLE = "com.kona.mediadownloader.cast.TOGGLE"
        const val NEXT = "com.kona.mediadownloader.cast.NEXT"
        const val STOP = "com.kona.mediadownloader.cast.STOP"
    }
}
