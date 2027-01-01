package com.kona.mediadownloader.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.kona.mediadownloader.library.LocalLibrary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Volume of the ending and of the starting song; together they stay equally loud. [p] runs from 0 to 1. */
object FadeCurve {
    fun ending(p: Float): Float = cos(p.coerceIn(0f, 1f) * PI / 2).toFloat()
    fun starting(p: Float): Float = sin(p.coerceIn(0f, 1f) * PI / 2).toFloat()
}

/**
 * Lets the end of a song and the start of the next one overlap. A second player exists only around the change:
 * it is made a few seconds before, plays the last seconds of the ending song while it gets quieter, and is
 * released again. The main player moves on to the next song and gets louder, so the queue, the notification and
 * the car see an ordinary change. Off by default; then this does nothing at all.
 *
 * Only between two audio files of the phone: never for video, radio, "repeat one" or the sleep timer's last song.
 */
@UnstableApi
class Crossfader(private val ctx: Context, private val main: ExoPlayer) {
    private val handler = Handler(Looper.getMainLooper())
    private var tail: ExoPlayer? = null
    private var tailOf: String? = null
    private var fadeStart = 0L
    private var fadeMs = 0L
    private var tailLevel = 1f
    private var released = false

    /** True while this class itself moves the player to the next song. */
    var switching = false
        private set

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (playWhenReady) wake() else drop() }
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) wake() }
        // Another song was picked, or the place was changed, while the tail was ready or playing.
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (!switching) drop() }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) { drop() }
    }


    private val tick = object : Runnable {
        override fun run() {
            if (released) return
            val wait = step()
            if (wait > 0) handler.postDelayed(this, wait)
        }
    }

    fun wake() { handler.removeCallbacks(tick); if (!released) handler.post(tick) }

    init { main.addListener(listener); wake() }

    /** One look at the player; returns the time until the next one, 0 = wait for [wake]. */
    private fun step(): Long {
        val t = tail
        if (fadeStart > 0L && t != null) {
            val p = (SystemClock.elapsedRealtime() - fadeStart).toFloat() / fadeMs
            if (p >= 1f || t.playbackState == Player.STATE_ENDED || t.playerError != null) { drop(); return 500 }
            t.volume = tailLevel * FadeCurve.ending(p)
            PlaybackHub.setCrossGain(FadeCurve.starting(p))
            return 40
        }
        val length = PlayerPrefs.crossfade(ctx) * 1000L
        if (length <= 0L || !main.playWhenReady) { drop(); return if (main.isPlaying) 3_000 else 0 }
        if (!main.isPlaying) return 0
        val left = main.duration - main.currentPosition
        if (main.duration == C.TIME_UNSET || main.duration < length * 3) return 1_000
        val real = (left / main.playbackParameters.speed).toLong()
        if (real > length + PREPARE_MS) return (real - length - PREPARE_MS).coerceIn(50L, 1_000L)
        if (!fits()) { drop(); return 500 }
        val id = main.currentMediaItem?.mediaId
        if (t == null || tailOf != id) {
            // Reached too late (the user moved close to the end): the songs just follow each other.
            if (real < length / 2) return 500
            prepareTail(id, length)
            return 50
        }
        if (real > length) return (real - length).coerceIn(10L, 50L)
        if (t.playbackState != Player.STATE_READY) return 50
        if (!t.isPlaying) {
            // It starts silently, so the short time an audio output needs to open is not heard.
            t.volume = 0f
            if (kotlin.math.abs(t.currentPosition - main.currentPosition) > 300) t.seekTo(main.currentPosition + LEAD_MS)
            t.play()
            return 30
        }
        begin(t, minOf(length, ((t.duration - t.currentPosition) / t.playbackParameters.speed).toLong().coerceAtLeast(500L)))
        return 40
    }

    /** Both songs are files of the library and nothing asks for a clean end. */
    private fun fits(): Boolean {
        val next = main.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next == main.currentMediaItemIndex || main.repeatMode == Player.REPEAT_MODE_ONE) return false
        if (PlaybackHub.live.value || PlaybackHub.sleep.value == SleepTimer.EndOfItem || PlaybackHub.ab.value != null || Recorder.active) return false
        return isSong(main.currentMediaItem) && isSong(main.getMediaItemAt(next))
    }

    private fun isSong(item: MediaItem?): Boolean {
        val scheme = item?.localConfiguration?.uri?.scheme
        return (scheme == "content" || scheme == "file") && LocalLibrary.entry(item.mediaId)?.isAudio == true
    }

    private fun prepareTail(id: String?, length: Long) {
        drop()
        val item = main.currentMediaItem ?: return
        tailOf = id
        tail = ExoPlayer.Builder(ctx, TailRenderers(ctx))
            // The main player already holds the audio focus for both.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build().apply {
                // Same session: the phone's equalizer and bass work on it too.
                if (main.audioSessionId != C.AUDIO_SESSION_ID_UNSET) setAudioSessionId(main.audioSessionId)
                playbackParameters = main.playbackParameters
                volume = 0f
                setMediaItem(item, (main.duration - (length * main.playbackParameters.speed).toLong() + LEAD_MS).coerceAtLeast(0L))
                prepare()
            }
    }

    private fun begin(t: ExoPlayer, length: Long) {
        tailLevel = PlaybackHub.steadyGain
        fadeMs = length
        fadeStart = SystemClock.elapsedRealtime()
        t.volume = tailLevel
        PlaybackHub.setCrossGain(0f)
        switching = true
        try { main.seekToNextMediaItem() } finally {
            // The listeners of the player are told right after this call.
            handler.post { switching = false }
        }
    }

    private fun drop() {
        val t = tail
        if (fadeStart > 0L) PlaybackHub.setCrossGain(1f)
        fadeStart = 0L
        tail = null; tailOf = null
        t?.release()
    }

    fun release() {
        released = true
        handler.removeCallbacks(tick)
        main.removeListener(listener)
        drop()
    }

    /** The app's own sound effects, without the analysis for the visualizer. */
    private class TailRenderers(context: Context) : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf(KonaDspProcessor())).build()
    }

    private companion object {
        const val PREPARE_MS = 3_000L
        const val LEAD_MS = 80L
    }
}
