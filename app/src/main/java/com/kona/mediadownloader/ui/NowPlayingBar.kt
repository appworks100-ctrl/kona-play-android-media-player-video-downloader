package com.kona.mediadownloader.ui

import android.content.ComponentName
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.kona.mediadownloader.ui.skin.neuOr
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.kona.mediadownloader.PlaybackService
import com.kona.mediadownloader.PlayerActivity
import com.kona.mediadownloader.R
import com.kona.mediadownloader.clockText
import com.kona.mediadownloader.playback.LastPlayed
import com.kona.mediadownloader.playback.PlaybackHub
import kotlinx.coroutines.delay

/**
 * The bar above the tabs: what plays in the background (audio, radio, or video sound), or, after the app
 * was closed, what played last, paused where it stopped. Seek bar and buttons; tap it to open the full player.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun NowPlayingBar(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var meta by remember { mutableStateOf<MediaMetadata?>(null) }
    var playing by remember { mutableStateOf(false) }
    /** What the bar says instead of the artist while a link is opening or could not be opened. */
    var notice by remember { mutableStateOf<Int?>(null) }
    var hasItem by remember { mutableStateOf(false) }
    var hasNext by remember { mutableStateOf(false) }
    var mediaId by remember { mutableStateOf<String?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    /** Where the finger holds the seek bar, or null. */
    var held by remember { mutableStateOf<Float?>(null) }
    val live by PlaybackHub.live.collectAsState()

    /** What the X closed, for a few seconds. */
    var closed by remember { mutableStateOf<ClosedQueue?>(null) }
    LaunchedEffect(closed) { if (closed != null) { delay(6_000); closed = null } }

    fun read(p: Player) {
        meta = p.mediaMetadata; playing = p.isPlaying
        notice = when {
            p.playerError != null -> R.string.player_playback_error
            p.playWhenReady && p.playbackState == Player.STATE_BUFFERING -> R.string.bar_connecting
            else -> null
        }
        hasItem = p.mediaItemCount > 0; if (hasItem) closed = null
        hasNext = p.hasNextMediaItem()
        mediaId = p.currentMediaItem?.mediaId
        position = p.currentPosition
        // On standby the file is not open yet, so its length is the stored one.
        duration = p.duration.takeIf { it > 0 } ?: LastPlayed.durationOf(ctx, mediaId)
    }

    // Connected only while the screen is visible, so it never starts the service by itself in the background.
    DisposableEffect(owner) {
        var future: ListenableFuture<MediaController>? = null
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                read(player)
            }
        }
        fun connect() {
            if (future != null) return
            val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
            future = f
            f.addListener({
                val c = runCatching { f.get() }.getOrNull() ?: return@addListener
                c.addListener(listener)
                read(c)
                controller = c
                if (c.mediaItemCount == 0) PlaybackHub.onStandby?.invoke()
            }, ContextCompat.getMainExecutor(ctx))
        }
        fun disconnect() {
            controller?.removeListener(listener)
            future?.let { MediaController.releaseFuture(it) }
            future = null; controller = null; hasItem = false
        }
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) connect() else if (e == Lifecycle.Event.ON_STOP) disconnect()
        }
        owner.lifecycle.addObserver(obs)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) connect()
        onDispose { owner.lifecycle.removeObserver(obs); disconnect() }
    }

    val c = controller
    LaunchedEffect(c, playing) {
        while (c != null && playing) { position = c.currentPosition; delay(500) }
    }
    AnimatedVisibility(
        visible = c != null && !hasItem && closed != null,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = KonaSpacing.sm, vertical = 6.dp)
                .neuOr(RoundedCornerShape(14.dp), depth = 4.dp) { clip(RoundedCornerShape(14.dp)).background(KonaColors.IndigoCardHighlight) }
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.queue_closed), color = KonaColors.TextPrimary, style = KonaTypography.bodyMedium, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = { closed?.let { q -> c?.let(q::restore) }; closed = null }) {
                Text(stringResource(R.string.undo), color = KonaColors.Lavender, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    AnimatedVisibility(
        visible = c != null && hasItem,
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = KonaSpacing.sm, vertical = 6.dp)
                .neuOr(RoundedCornerShape(14.dp), depth = 4.dp) { clip(RoundedCornerShape(14.dp)).background(KonaColors.IndigoCardHighlight) }
                .clickable {
                    ctx.startActivity(Intent(ctx, PlayerActivity::class.java).setAction(PlayerActivity.ACTION_RESUME))
                }
                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(KonaColors.IndigoCard), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.GraphicEq, null, tint = KonaColors.Mauve)
                meta?.artworkUri?.let { coil.compose.AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(42.dp)) }
            }
            Spacer(Modifier.width(KonaSpacing.sm))
            Column(Modifier.weight(1f)) {
                Text(meta?.title?.toString().orEmpty(), color = KonaColors.TextPrimary, fontWeight = FontWeight.SemiBold,
                    style = KonaTypography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(notice?.let { stringResource(it) } ?: meta?.artist?.toString() ?: stringResource(if (playing) R.string.now_playing else R.string.bar_paused), color = KonaColors.TextSecondary,
                    style = KonaTypography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Media buttons keep their order in Arabic too.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row {
                IconButton(onClick = { c?.seekToPrevious() }, Modifier.size(40.dp)) {
                    Icon(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), tint = KonaColors.TextPrimary)
                }
                IconButton(onClick = {
                    c?.let { if (it.isPlaying) it.pause() else { LastPlayed.wake(it); if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() } }
                }, Modifier.size(40.dp)) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.player_play_pause), tint = KonaColors.TextPrimary)
                }
                if (hasNext) IconButton(onClick = { c?.seekToNextMediaItem() }, Modifier.size(40.dp)) {
                    Icon(Icons.Filled.SkipNext, stringResource(R.string.player_next), tint = KonaColors.TextPrimary)
                }
            } }
            IconButton(modifier = Modifier.size(40.dp), onClick = { c?.let { com.kona.mediadownloader.PlaybackPositions.saveFrom(ctx, it); val q = ClosedQueue.of(it); it.stop(); it.clearMediaItems(); closed = q } }) {
                Icon(Icons.Filled.Close, stringResource(R.string.close), tint = KonaColors.TextSecondary)
            }
        }
        if (!live && duration > 0) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val at = held?.let { (it * duration).toLong() } ?: position.coerceIn(0L, duration)
                Text(clockText(at), color = KonaColors.TextSecondary, style = KonaTypography.bodySmall)
                ThinSlider(at.toFloat() / duration, { held = it }, Modifier.weight(1f).padding(horizontal = 8.dp),
                    onDone = { held?.let { h -> position = (h * duration).toLong(); c?.seekTo(position) }; held = null }, color = KonaColors.Lavender)
                Text(clockText(duration), color = KonaColors.TextSecondary, style = KonaTypography.bodySmall)
            }
        }
        }
    }
}

/** A queue that was just closed with the X, so that "Undo" can bring it back to the same place. */
private class ClosedQueue(private val items: List<androidx.media3.common.MediaItem>, private val index: Int, private val positionMs: Long, private val play: Boolean) {
    fun restore(p: Player) {
        p.setMediaItems(items, index, positionMs)
        p.prepare()
        p.playWhenReady = play
    }

    companion object {
        fun of(p: Player): ClosedQueue? {
            if (p.mediaItemCount == 0) return null
            val live = p.isCurrentMediaItemLive || PlaybackHub.live.value
            // The controller only knows the ids; for a file that is its address. Stations are looked up by the service.
            val items = (0 until p.mediaItemCount).map { i ->
                p.getMediaItemAt(i).let { if (it.localConfiguration != null || it.mediaId.startsWith(com.kona.mediadownloader.playback.Station.MEDIA_PREFIX)) it else it.buildUpon().setUri(it.mediaId).build() }
            }
            return ClosedQueue(items, p.currentMediaItemIndex, if (live) androidx.media3.common.C.TIME_UNSET else p.currentPosition, p.isPlaying)
        }
    }
}
