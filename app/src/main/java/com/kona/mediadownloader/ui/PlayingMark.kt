package com.kona.mediadownloader.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.ui.skin.neu
import com.kona.mediadownloader.ui.skin.neuOn
import androidx.compose.foundation.layout.padding
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.playback.NowPlaying
import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.playback.StationStore

/** The mark of the current file or station in the lists. */
enum class PlayMark { NONE, PAUSED, PLAYING }

private fun NowPlaying.State.mark(same: Boolean) = if (!same) PlayMark.NONE else if (playing) PlayMark.PLAYING else PlayMark.PAUSED

@Composable
fun playMarkOf(uri: String?): PlayMark {
    val now by NowPlaying.state.collectAsState()
    val key = remember(uri) { uri?.let { LocalLibrary.sameFileKey(it) } }
    return now.mark(key != null && key == now.key)
}

/** Library channels get their own id once played, so a station is also recognised by its link. */
@Composable
fun playMarkOf(s: Station): PlayMark {
    val now by NowPlaying.state.collectAsState()
    val ctx = LocalContext.current
    val current = remember(now.mediaId) { now.mediaId?.takeIf { it.startsWith(Station.MEDIA_PREFIX) }?.let { StationStore.get(ctx).byMediaId(it) } }
    return now.mark(current != null && (current.id == s.id || current.url == s.url))
}

/** Tint behind the row that is playing. */
@Composable
fun PlayMark.rowColor(selected: Boolean): Color = when {
    selected -> KonaColors.PurplePrimary.copy(alpha = 0.16f)
    this != PlayMark.NONE -> KonaColors.PurplePrimary.copy(alpha = 0.12f)
    else -> Color.Transparent
}

/** Background of a list row: a tint while it plays or is selected; in the neumorphic look it is pressed in as well. */
@Composable
fun Modifier.rowMark(mark: PlayMark, selected: Boolean): Modifier {
    if (!neuOn()) return background(mark.rowColor(selected))
    val shape = RoundedCornerShape(14.dp)
    val row = padding(horizontal = 6.dp)
    return if (selected || mark != PlayMark.NONE) row.neu(shape, pressed = true, depth = 3.dp).clip(shape).background(mark.rowColor(selected)) else row
}

@Composable
fun PlayMark.titleColor(): Color = if (this == PlayMark.NONE) KonaColors.TextPrimary else KonaColors.Lavender

private val still: State<Float> = mutableStateOf(0.45f)

/** Three small bars: moving while it plays, standing still on pause. */
@Composable
fun PlayingBars(mark: PlayMark, color: Color, size: Dp = 20.dp) {
    val label = stringResource(if (mark == PlayMark.PLAYING) R.string.now_playing else R.string.bar_paused)
    val bars: List<State<Float>> = if (mark == PlayMark.PLAYING) {
        val t = rememberInfiniteTransition(label = "playing")
        listOf(420, 610, 510).mapIndexed { i, ms ->
            t.animateFloat(if (i == 1) 0.95f else 0.3f, if (i == 1) 0.35f else 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "bar$i")
        }
    } else listOf(still, still, still)
    Canvas(Modifier.size(size).semantics { contentDescription = label }) {
        val w = this.size.width / 5f
        bars.forEachIndexed { i, b ->
            val h = this.size.height * b.value
            drawRoundRect(color, Offset(i * 2 * w, this.size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Covers the artwork of the current item with the bars. */
@Composable
fun BoxScope.PlayingOverlay(mark: PlayMark, corner: Dp = 0.dp, size: Dp = 22.dp) {
    if (mark == PlayMark.NONE) return
    Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(corner)).background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) { PlayingBars(mark, Color.White, size) }
}
