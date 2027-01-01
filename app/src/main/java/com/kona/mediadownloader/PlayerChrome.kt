package com.kona.mediadownloader

import com.kona.mediadownloader.ui.Wordmark
import com.kona.mediadownloader.ui.ThinFont
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Cast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.kona.mediadownloader.playback.PlayerPrefs
import com.kona.mediadownloader.playback.Recorder
import com.kona.mediadownloader.playback.StationStore
import com.kona.mediadownloader.ui.Glass
import com.kona.mediadownloader.ui.GlassKey
import com.kona.mediadownloader.ui.KonaColors
import com.kona.mediadownloader.ui.PlayerSheet
import com.kona.mediadownloader.ui.StationGroupDialog
import com.kona.mediadownloader.ui.ThinSlider
import com.kona.mediadownloader.ui.glass
import com.kona.mediadownloader.ui.orientationLabel
import java.util.Locale

internal fun clockText(ms: Long): String {
    val sec = (ms.coerceAtLeast(0L)) / 1000
    return if (sec >= 3600) String.format(Locale.US, "%d:%02d:%02d", sec / 3600, sec % 3600 / 60, sec % 60)
    else String.format(Locale.US, "%d:%02d", sec / 60, sec % 60)
}

/** The overlay of every audio visualizer: a large thin timer, the style name between two hairlines, and the wordmark. */
@Composable
internal fun VizInfo(styleName: String, elapsedMs: () -> Long, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { now = elapsedMs(); kotlinx.coroutines.delay(250) } }
    val glow = Shadow(Color(0xB3000000), blurRadius = 18f)
    val arabic = styleName.any { it in '\u0600'..'\u06FF' }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(clockText(now), maxLines = 1, style = TextStyle(
                fontFamily = ThinFont, fontWeight = FontWeight.Thin, fontSize = 50.sp, lineHeight = 54.sp, letterSpacing = 1.sp,
                color = Color.White, shadow = glow, fontFeatureSettings = "tnum"))
            Row(Modifier.padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(26.dp).height(1.dp).background(Color(0x66FFFFFF)))
                Text(styleName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 12.dp),
                    // Arabic letters are joined, so they are never spaced out.
                    style = TextStyle(fontFamily = if (arabic) com.kona.mediadownloader.ui.KonaFont else ThinFont, fontWeight = if (arabic) FontWeight.Normal else FontWeight.Light,
                        fontSize = if (arabic) 14.sp else 13.sp, letterSpacing = if (arabic) 0.sp else 1.5.sp, color = Color(0xE6FFFFFF), shadow = glow))
                Box(Modifier.width(26.dp).height(1.dp).background(Color(0x66FFFFFF)))
            }
            com.kona.mediadownloader.ui.GlassDark { Wordmark(13.sp, shadow = glow, soft = true) }
        }
    }
}

/** One block of the track information: text on its own dark label, like SoundCloud's player. */
@Composable
private fun InfoLabel(text: String, size: Int, color: Color, weight: FontWeight, lines: Int = 1) = Text(
    text, color = color, fontFamily = ThinFont, fontSize = size.sp, lineHeight = (size * 1.35f).sp, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.background(Color(0xD9101012)).padding(horizontal = 10.dp, vertical = 5.dp),
)

@Composable
private fun RoundKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) = Box(
    Modifier.size(42.dp).background(Color(0xEBF4F4F6), androidx.compose.foundation.shape.CircleShape)
        .clip(androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel = label, onClick = onClick),
    contentAlignment = Alignment.Center,
) { androidx.compose.material3.Icon(icon, label, tint = Color(0xFF141518), modifier = Modifier.size(24.dp)) }

/** The idle progress line: about 2 mm high, on the very bottom edge; touch or drag it to seek. */
@Composable
internal fun EdgeSeekBar(player: Player, live: Boolean, modifier: Modifier = Modifier) {
    val metrics = LocalContext.current.resources.displayMetrics
    val bar = with(LocalDensity.current) { (metrics.ydpi * 2f / 25.4f).coerceIn(6f, 40f).toDp() }
    var fraction by remember { mutableStateOf(0f) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val isLive by rememberUpdatedState(live)
    LaunchedEffect(player) {
        while (true) {
            val d = player.duration
            fraction = if (d > 0L) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            kotlinx.coroutines.delay(500)
        }
    }
    fun seek(f: Float) {
        val d = player.duration
        if (!isLive && d > 0L) { player.seekTo((f * d).toLong()); fraction = f }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier.fillMaxWidth().height(bar + 14.dp)
                .pointerInput(player) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(player) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { seek(it) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.BottomStart,
        ) {
            Box(Modifier.fillMaxWidth().height(bar).background(Color(0x40FFFFFF)))
            Box(Modifier.fillMaxWidth(if (isLive) 1f else drag ?: fraction).height(bar).background(if (isLive) KonaColors.Error else KonaColors.PurplePrimary))
        }
    }
}

/**
 * The controls shown on tap: file information at the top; at the bottom a compact glass bar with the
 * seek line and the keys, and a second row of extra keys that the arrow key shows and hides.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PlayerControlsOverlay(
    player: Player,
    title: String,
    isPlaying: Boolean,
    ended: Boolean,
    currentPosition: Long,
    duration: Long,
    currentSpeed: Float,
    isLive: Boolean,
    audioOnly: Boolean,
    onSheet: (PlayerSheet) -> Unit,
    onVizControls: () -> Unit,
    onResizeToggle: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onInteraction: () -> Unit,
    external: Boolean = false,
    onLock: () -> Unit = {},
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val top = maxOf(insets.calculateTopPadding(), 24.dp)
    // The keys stay above the phone's own buttons: the space of the navigation bar is read from the window
    // itself too, because right after the bars come back the layout may still report no bar at all.
    val density = LocalDensity.current
    val bars = androidx.core.view.ViewCompat.getRootWindowInsets(androidx.compose.ui.platform.LocalView.current)
        ?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
    val bottom = with(density) { maxOf(insets.calculateBottomPadding(), (bars?.bottom ?: 0).toDp()) } + 12.dp
    val side = with(density) { maxOf(bars?.left ?: 0, bars?.right ?: 0).toDp() } + 8.dp
    var more by remember { mutableStateOf(PlayerPrefs.prefs(ctx).getBoolean("player_more_keys", false)) }
    var repeat by remember { mutableStateOf(player.repeatMode) }
    var shuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    val store = remember { StationStore.get(ctx) }
    val stations by store.items.collectAsState()
    val mediaId = player.currentMediaItem?.mediaId.orEmpty()
    val station = remember(mediaId, stations) { store.byMediaId(mediaId) }
    val radio = isLive || station != null
    val recorded by Recorder.recordedMs.collectAsState()
    var groupDialog by remember { mutableStateOf(false) }

    val meta = player.mediaMetadata
    val fileName = remember(mediaId) {
        if (mediaId.startsWith("content:") || mediaId.startsWith("file:") || mediaId.startsWith("http"))
            runCatching { PlayerActivity.resolveMediaTitle(ctx, android.net.Uri.parse(mediaId)) }.getOrNull()
        else null
    }

    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = top + 6.dp, start = side + 6.dp, end = side + 6.dp).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            val artist = meta.artist?.toString()?.takeIf { it.isNotBlank() }
            val album = meta.albumTitle?.toString()?.takeIf { it.isNotBlank() }
            // A file opened from another app: the usual back arrow, leading to the app's own screens.
            if (external) {
                RoundKey(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.player_back_to_app), onBack)
                Box(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                InfoLabel(title, 17, Color.White, FontWeight.Light, 2)
                if (artist != null) InfoLabel(artist, 15, Color(0xFFC9CACE), FontWeight.Light)
                if (album != null) {
                    Box(Modifier.height(5.dp))
                    InfoLabel(album, 12, Color(0xFFB4B6BC), FontWeight.Light)
                }
                if (artist == null && album == null && !fileName.isNullOrBlank() && fileName != title) InfoLabel(fileName, 11, Color(0xFFB4B6BC), FontWeight.Light)
                if (isLive) InfoLabel("● " + stringResource(R.string.live_badge), 11, KonaColors.Error, FontWeight.Light)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!external) RoundKey(Icons.Filled.ExpandMore, stringResource(R.string.close), onBack)
                RoundKey(Icons.Filled.Cast, stringResource(R.string.near_title)) { onSheet(PlayerSheet.DEVICES) }
                if (!audioOnly) RoundKey(Icons.Filled.Lock, stringResource(R.string.lock_touch), onLock)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottom, start = side, end = side).fillMaxWidth()
                .glass().padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Media controls and the timeline keep left-to-right order in Arabic too.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                AnimatedVisibility(more) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        fun key(): Modifier = Modifier
                        if (radio) {
                            val on = recorded != null
                            GlassKey(if (on) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, stringResource(if (on) R.string.rec_stop else R.string.rec_start), {
                                onInteraction()
                                if (on) Recorder.stop { name -> Recorder.announce(ctx, name) } else Recorder.start(ctx, station?.name ?: title)
                            }, key(), on = on, tint = KonaColors.Error)
                        }
                        if (station != null) {
                            GlassKey(if (station.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                stringResource(if (station.favorite) R.string.favorite_remove else R.string.favorite_add),
                                { onInteraction(); store.toggleFavorite(station.id) }, on = station.favorite)
                            GlassKey(Icons.Filled.PlaylistAdd, stringResource(R.string.group_add), { groupDialog = true })
                        }
                        if (!isLive) GlassKey(Icons.Filled.Speed, stringResource(R.string.pitch_label) + " ${currentSpeed}x", { onSheet(PlayerSheet.SPEED) }, on = currentSpeed != 1f)
                        GlassKey(Icons.Filled.Shuffle, stringResource(R.string.player_shuffle), {
                            player.shuffleModeEnabled = !shuffle; shuffle = !shuffle; onInteraction()
                        }, on = shuffle)
                        GlassKey(Icons.Filled.Tune, stringResource(R.string.fxt_audio), { onSheet(PlayerSheet.EFFECTS) })
                        if (audioOnly) GlassKey(Icons.Filled.Palette, stringResource(R.string.viz_title), onVizControls)
                        else GlassKey(Icons.Filled.AspectRatio, stringResource(R.string.player_resize_fit), onResizeToggle)
                        GlassKey(Icons.AutoMirrored.Filled.QueueMusic, stringResource(R.string.up_next), { onSheet(PlayerSheet.QUEUE) })
                        GlassKey(Icons.Filled.Bedtime, stringResource(R.string.player_more), { onSheet(PlayerSheet.SLEEP) })
                        var orient by remember(audioOnly) { mutableStateOf(PlayerPrefs.orientation(ctx, !audioOnly)) }
                        GlassKey(if (orient == PlayerPrefs.ORIENT_AUTO) Icons.Filled.ScreenRotation else Icons.Filled.ScreenLockRotation,
                            orientationLabel(orient, !audioOnly), {
                                orient = PlayerPrefs.next(orient); PlayerPrefs.setOrientation(ctx, orient, !audioOnly)
                                (ctx as? android.app.Activity)?.let { PlayerPrefs.applyPlayerOrientation(it, !audioOnly) }
                                onInteraction()
                            }, on = orient != PlayerPrefs.ORIENT_AUTO)
                        GlassKey(Icons.Filled.MoreVert, stringResource(R.string.player_more), { onSheet(PlayerSheet.MENU) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clockText(currentPosition), color = Glass.text, fontSize = 11.sp)
                    ThinSlider(
                        value = if (duration > 0L) (currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onChange = { if (duration > 0L) onScrub((it * duration).toLong()) },
                        onDone = onScrubFinished,
                        enabled = !isLive && duration > 0L,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                    Text(recorded?.let { "● " + clockText(it) } ?: if (isLive) "LIVE" else clockText(duration),
                        color = if (recorded != null || isLive) KonaColors.Error else Glass.textDim, fontSize = 11.sp)
                }
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassKey(
                        if (repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        stringResource(when (repeat) {
                            Player.REPEAT_MODE_ONE -> R.string.repeat_one
                            Player.REPEAT_MODE_ALL -> R.string.repeat_all
                            else -> R.string.player_repeat
                        }),
                        {
                            val next = when (repeat) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                            player.repeatMode = next; repeat = next; onInteraction()
                        },
                        size = 34.dp, on = repeat != Player.REPEAT_MODE_OFF,
                    )
                    GlassKey(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), onPrevious)
                    GlassKey(Icons.Filled.Replay10, stringResource(R.string.player_rewind_10s), { onSeekBy(-10_000L) })
                    GlassKey(
                        when { ended -> Icons.Filled.Replay; isPlaying -> Icons.Filled.Pause; else -> Icons.Filled.PlayArrow },
                        stringResource(R.string.player_play_pause), onPlayPause, size = 50.dp, on = true,
                    )
                    GlassKey(Icons.Filled.Forward10, stringResource(R.string.player_forward_10s), { onSeekBy(10_000L) })
                    GlassKey(Icons.Filled.SkipNext, stringResource(R.string.player_next), onNext)
                    GlassKey(
                        if (more) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, stringResource(R.string.player_more),
                        { more = !more; PlayerPrefs.prefs(ctx).edit().putBoolean("player_more_keys", more).apply(); onInteraction() },
                        size = 34.dp, on = more,
                    )
                }
            }
        }
    }
    if (groupDialog && station != null) StationGroupDialog(store, station) { groupDialog = false }
}
