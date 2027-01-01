package com.kona.mediadownloader.playback

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.kona.mediadownloader.PlaybackPositions
import com.kona.mediadownloader.SpectrumAnalyzer
import com.kona.mediadownloader.ui.VizStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.random.Random

/** Lowers the rain while the main sound is louder than a threshold; comes back slowly, so short pauses between words do not count. */
class SpeechDuck {
    var gain = 1f; private set
    private var quietFor = 0f

    /** [db]: loudness heard now, null = nothing measured. [dt] in seconds. */
    fun step(db: Float?, dt: Float): Float {
        quietFor = if (db != null && db > THRESHOLD_DB) 0f else quietFor + dt
        gain = if (quietFor < HOLD_S) (gain - dt * (1f - LOW) / 0.3f).coerceAtLeast(LOW) else (gain + dt * (1f - LOW) / 2.5f).coerceAtMost(1f)
        return gain
    }
    fun reset() { gain = 1f; quietFor = HOLD_S }
    init { reset() }

    companion object { const val THRESHOLD_DB = -40f; const val LOW = 0.5f; const val HOLD_S = 0.6f }
}

/** Which thunder comes next: any of [n], but not the one before. */
fun nextThunder(n: Int, last: Int, random: Random = Random): Int =
    if (n < 2 || last !in 0 until n) random.nextInt(n.coerceAtLeast(1)) else (last + 1 + random.nextInt(n - 1)) % n

/**
 * The rain and thunder of the selected visualizer style (format version 2), next to the main player. It exists only
 * while it is heard: off by default, only with sound (no video), not in the car. The rain is one file played by two
 * small players in turn, the last two seconds of one under the first two of the other, so no seam is heard.
 * The main player knows nothing of it: audio focus, analyzer and recordings stay as they are.
 */
@UnstableApi
class AmbiencePlayer(private val ctx: Context, private val main: Player, private val scope: CoroutineScope) {
    private class Setup(val pack: VizPack, val rain: Float, val thunder: Float, val duck: Boolean) { val key = pack.id + "@" + pack.stamp }
    private class Flash(val shape: FloatArray, val atMs: Long, val nanos: Long)

    private val handler = Handler(Looper.getMainLooper())
    private var setup: Setup? = null
    private var released = false
    private var level = 0f
    private var last = 0L
    private var sound = false
    /** Null until the first look. */
    private var car: Boolean? = null
    private var carAt = 0L
    private var carAsking = false

    private var rain: ExoPlayer? = null
    private var rainNext: ExoPlayer? = null
    private var rainFailed = false
    private val duck = SpeechDuck()

    private var bolt: ExoPlayer? = null
    private var boltIndex = -1
    private var boltOn = false
    private var boltGain = 1f
    private var shapes: List<FloatArray> = emptyList()
    private var waitMs = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) wake()
        }
    }
    private val prefs = listOf(VizStore.prefs(ctx), PlayerPrefs.prefs(ctx))
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> read() }

    /** Reads the style and its settings. */
    private fun read() {
        if (released) return
        val style = PlayerPrefs.visualizer(ctx)
        val a = style.pack?.ambience
        val on = a != null && !PlayerPrefs.visualizerOff(ctx) && VizStore.get(ctx, style, VizStore.AMB_ON) == 1f
        val new = if (!on) null else Setup(style.pack!!,
            if (a!!.rain == null) 0f else (VizStore.get(ctx, style, VizStore.AMB_RAIN) ?: a.rainLevel).coerceIn(0f, 1f),
            if (a.thunder.isEmpty()) 0f else (VizStore.get(ctx, style, VizStore.AMB_THUNDER) ?: a.thunderLevel).coerceIn(0f, 1f),
            VizStore.get(ctx, style, VizStore.AMB_DUCK) != 0f)
        // Turned off: the old one still fades out. Another style: it starts anew.
        if (new != null && new.key != setup?.key) {
            stop()
            shapes = List(new.pack.ambience!!.thunder.size) { ThunderShape.read(new.pack.thunderShape(it)) }
            rainFailed = false; waitMs = 0L; boltIndex = -1
        }
        wanted = new != null
        if (new != null) setup = new
        wake()
    }
    private var wanted = false

    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            val wait = step()
            if (wait > 0) handler.postDelayed(this, wait)
        }
    }
    private fun wake() { handler.removeCallbacks(tick); if (!released) handler.post(tick) }

    // After every property, which it uses.
    init {
        main.addListener(listener)
        prefs.forEach { it.registerOnSharedPreferenceChangeListener(prefsListener) }
        current = this
        read()
    }

    private fun mainPlays(): Boolean {
        if (!main.playWhenReady || main.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) return false
        if (main.playbackState != Player.STATE_READY && main.playbackState != Player.STATE_BUFFERING) return false
        // Not known for a moment between two items: it stays as it was.
        PlaybackPositions.isVideo(main)?.let { sound = !it }
        return sound
    }

    private fun askCar(now: Long) {
        if (carAsking || (car != null && now - carAt < 3_000)) return
        carAsking = true
        scope.launch {
            val c = withContext(Dispatchers.IO) { DrivingGuard.carConnected(ctx) }
            val first = car == null
            car = c; carAt = SystemClock.elapsedRealtime(); carAsking = false
            if (first) wake()
        }
    }

    /** One look; returns the time until the next one, 0 = wait for [wake]. */
    private fun step(): Long {
        val s = setup ?: return 0
        val now = SystemClock.elapsedRealtime()
        val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(1f)
        last = now
        val ready = wanted && mainPlays()
        if (ready) askCar(now) else if (level == 0f) car = null
        val on = ready && car == false
        level = (level + (if (on) dt else -dt) / FADE_S).coerceIn(0f, 1f)
        if (!on && level == 0f) {
            stop(); last = 0L
            if (!wanted) setup = null
            // In the car: looked at again now and then. Otherwise an event of the player comes.
            return if (ready && car == true) 3_000 else 0
        }
        val gain = level * PlaybackHub.sleepLevel
        SpectrumAnalyzer.metering = s.duck && s.rain > 0f
        val low = if (s.duck) duck.step(SpectrumAnalyzer.heardDb(), dt) else 1f
        val rainWait = rain(s, gain * low)
        thunder(s, gain, dt)
        return when {
            level < 1f || rainWait == 0L -> 40
            s.duck && s.rain > 0f || boltOn -> 100
            else -> rainWait.coerceIn(40, 500)
        }
    }

    /** Volume follows the square of the slider, closer to how loud it is heard. */
    private fun volume(slider: Float) = slider * slider

    /** Returns the time until the two rain players overlap; 0 while they do. */
    private fun rain(s: Setup, gain: Float): Long {
        if (s.rain <= 0f || rainFailed) { rain?.pause(); rainNext?.pause(); return 500 }
        val a = rain ?: player(s.pack.rainFile).also { rain = it }
        val b = rainNext ?: player(s.pack.rainFile).also { rainNext = it }
        if (a.playerError != null || b.playerError != null) { rainFailed = true; return 500 }
        val v = volume(s.rain) * gain
        a.play()
        if (a.playbackState == Player.STATE_ENDED) {
            a.pause(); a.seekTo(0); a.volume = 0f
            rain = b; rainNext = a
            b.volume = v; b.play()
            return 100
        }
        val left = if (a.duration > 0) a.duration - a.currentPosition else Long.MAX_VALUE
        if (left > OVERLAP_MS) {
            a.volume = v
            return if (left == Long.MAX_VALUE) 100 else left - OVERLAP_MS
        }
        val p = 1f - left / OVERLAP_MS.toFloat()
        a.volume = v * FadeCurve.ending(p); b.volume = v * FadeCurve.starting(p)
        b.play()
        return 0
    }

    private fun thunder(s: Setup, gain: Float, dt: Float) {
        val a = s.pack.ambience ?: return
        if (s.thunder <= 0f) { endBolt(); return }
        val b = bolt
        if (boltOn && b != null) {
            b.volume = volume(s.thunder) * gain * boltGain
            if (b.playbackState == Player.STATE_ENDED || b.playerError != null) {
                endBolt()
                waitMs = Random.nextLong(a.minGap * 1000L, a.maxGap * 1000L + 1)
            } else flash = if (b.isPlaying) Flash(shapes.getOrElse(boltIndex) { FloatArray(0) }, b.currentPosition, System.nanoTime()) else null
            return
        }
        // The first one comes soon, so it is clear that it works.
        if (waitMs <= 0L) waitMs = Random.nextLong(8_000L, 20_000L)
        waitMs -= (dt * 1000).toLong()
        if (waitMs > 0L) return
        boltIndex = nextThunder(a.thunder.size, boltIndex)
        boltGain = 0.75f + 0.25f * Random.nextFloat()
        boltOn = true
        bolt?.release()
        bolt = player(s.pack.thunderFile(boltIndex)).apply { volume = volume(s.thunder) * gain * boltGain; play() }
    }

    private fun endBolt() {
        flash = null; boltOn = false
        bolt?.release(); bolt = null
    }

    private fun player(f: File): ExoPlayer = ExoPlayer.Builder(ctx)
        // The main player holds the audio focus; this one never asks for it.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        .build().apply { volume = 0f; setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); prepare() }

    private fun stop() {
        val cut = boltOn
        endBolt()
        // A pause in the middle of a thunder does not bring the next one at once.
        if (cut) setup?.pack?.ambience?.let { waitMs = it.minGap * 1000L }
        rain?.release(); rain = null
        rainNext?.release(); rainNext = null
        duck.reset(); level = 0f
        SpectrumAnalyzer.metering = false
    }

    fun release() {
        stop()
        released = true
        handler.removeCallbacks(tick)
        main.removeListener(listener)
        prefs.forEach { it.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        if (current === this) current = null
    }

    companion object {
        private const val OVERLAP_MS = 2_000L
        private const val FADE_S = 0.8f
        @Volatile private var flash: Flash? = null
        @Volatile private var current: AmbiencePlayer? = null

        /** Strength of the thunder being heard now, 0-1. Any thread. */
        fun thunderNow(): Float = flash?.let { f -> ThunderShape.at(f.shape, f.atMs + ((System.nanoTime() - f.nanos) / 1_000_000L).coerceAtMost(300L)) } ?: 0f

        /** A style was added, replaced or deleted. Any thread. */
        fun styleChanged() { current?.let { a -> a.handler.post { a.read() } } }
    }
}
