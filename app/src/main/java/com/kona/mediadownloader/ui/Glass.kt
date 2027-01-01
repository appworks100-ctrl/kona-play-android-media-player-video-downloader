package com.kona.mediadownloader.ui

import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.focusable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kona.mediadownloader.ui.skin.neuOr

/**
 * The semi-transparent "crystal glass" look of the control windows: a dark see-through tint, a thin
 * light edge and a soft highlight, laid directly over the visualizer or the playing video.
 */
object Glass {
    /** Panels over moving pictures. */
    val panel = Color(0xA8080614)
    /** Sheets and dialogs that carry much text. */
    val sheet = Color(0xD1090716)
    val button = Color(0x17FFFFFF)
    val active = Color(0x4D8FD3FF)
    val edge = Color(0x24FFFFFF)
    val line = Color(0x14FFFFFF)
    val text = Color(0xEBFFFFFF)
    val textDim = Color(0x9EFFFFFF)
    val accent = Color(0xFF8FD3FF)
    val accent2 = Color(0xFFF0B8FF)
}

fun Modifier.glass(shape: Shape = RoundedCornerShape(16.dp), color: Color = Glass.panel): Modifier = this
    .clip(shape)
    .background(color)
    .background(Brush.verticalGradient(0f to Color(0x14FFFFFF), 0.35f to Color.Transparent))
    .border(BorderStroke(1.dp, Glass.edge), shape)

/** A bottom window in glass that leaves the picture behind it undimmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = if (SoloSlider.now != null) Color.Transparent else Glass.sheet,
    dragHandle = { Box(Modifier.alpha(if (SoloSlider.now != null) 0f else 1f)) { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = Glass.textDim) } },
    scrimColor = Color.Transparent,
    contentColor = Glass.text,
    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
) {
    // The window is dark glass in every theme, so its text uses the dark palette of the chosen colours.
    val theme = LocalKonaThemeState.current
    CompositionLocalProvider(LocalKonaThemeState provides theme.copy(isDark = true, neu = false, palette = KonaPalettes.of(theme.paletteId, true))) {
        // This window receives the volume keys itself, so it shows the app's volume bar too.
        val ctx = LocalContext.current
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(
            Modifier.onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                if (e.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) VolumeHud.onKey(ctx, code)
                else VolumeHud.visible && (code == android.view.KeyEvent.KEYCODE_VOLUME_UP || code == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)
            }.focusRequester(focus).focusable(),
        ) {
            VolumeStrip()
            var origin by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
                // Invisible, not removed: the finger is still on the slider in here.
                Column(Modifier.graphicsLayer { alpha = if (SoloSlider.now != null) 0f else 1f }) { content() }
                SoloSliderOverlay(origin)
            }
        }
    }
}

/** Small round glass key. */
@Composable
fun GlassKey(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    on: Boolean = false,
    tint: Color = Glass.text,
) = Box(
    modifier.size(size).clip(CircleShape).background(if (on) Glass.active else Glass.button)
        .border(BorderStroke(1.dp, Glass.line), CircleShape).clickable(onClickLabel = label, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(icon, label, tint = tint, modifier = Modifier.size(size * 0.55f)) }

/** Compact glass tab / segment button. */
@Composable
fun GlassChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // Also used in dialogs of the light theme, where white on glass could not be read.
    val dark = LocalKonaThemeState.current.isDark
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.neuOr(shape, pressed = selected, depth = 3.dp) {
            clip(shape).background(when { selected && dark -> Glass.active; selected -> KonaColors.PurplePrimary.copy(alpha = 0.22f); dark -> Glass.button; else -> Color(0x0F000000) })
        }.clickable(onClick = onClick).padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = when { !dark -> KonaColors.TextPrimary; selected -> Color.White; else -> Glass.text }, fontSize = 12.sp, maxLines = 1) }
}

/** A slim, sharp slider (3 dp line, small round knob); runs left to right. */
@Composable
fun ThinSlider(
    value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true,
    onDone: (() -> Unit)? = null, color: Color = Glass.accent,
    /** Name and value: with them, the window hides while this slider is held (see [SoloSlider]). */
    solo: Pair<String, String>? = null,
) {
    val dark = LocalKonaThemeState.current.isDark
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val span = range.endInclusive - range.start
    fun at(x: Float, width: Int) = range.start + (x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * span
    var held by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val holding = held && solo != null
    if (holding) SideEffect {
        SoloSlider.now = SoloSlider.Shown(solo!!.first, solo.second, if (span > 0f) ((value - range.start) / span).coerceIn(0f, 1f) else 0f, bounds, color)
    }
    DisposableEffect(holding) { onDispose { if (holding) SoloSlider.now = null } }
    // A slider that hides its window keeps the finger until it lifts: without this, a small up or down movement
    // gave the touch to the list behind and the window came back in the middle of the adjustment.
    val limits by rememberUpdatedState(range)
    val usable by rememberUpdatedState(enabled)
    fun valueAt(x: Float, width: Int) = limits.start + (x / width.coerceAtLeast(1)).coerceIn(0f, 1f) * (limits.endInclusive - limits.start)
    val watch = if (solo == null) Modifier else Modifier
        .onGloballyPositioned { bounds = it.boundsInRoot() }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!usable) return@awaitEachGesture
                // First decide: a quick vertical swipe scrolls the list, anything else belongs to the slider.
                var last = down.position
                var scrolls = false
                var lifted = false
                withTimeoutOrNull(130) {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) { lifted = true; break }
                        last = c.position
                        val m = c.position - down.position
                        if (kotlin.math.abs(m.x) > viewConfiguration.touchSlop / 2) { c.consume(); break }
                        if (kotlin.math.abs(m.y) > viewConfiguration.touchSlop / 2) { scrolls = true; break }
                    }
                }
                if (scrolls) return@awaitEachGesture
                try {
                    held = true
                    change(valueAt(last.x, size.width))
                    while (!lifted) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (!c.pressed) break
                        change(valueAt(c.position.x, size.width))
                    }
                } finally { held = false; done?.invoke() }
            }
        }
    Canvas(
        modifier.height(24.dp).then(watch)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(value, range) ; setProgress { change(it); done?.invoke(); true } }
            .pointerInput(enabled, range, solo == null) { if (enabled && solo == null) detectTapGestures { change(at(it.x, size.width)); done?.invoke() } }
            .pointerInput(enabled, range, solo == null) {
                if (enabled && solo == null) detectHorizontalDragGestures(
                    onDragStart = { change(at(it.x, size.width)) },
                    onDragEnd = { done?.invoke() }, onDragCancel = { done?.invoke() },
                ) { c, _ -> c.consume(); change(at(c.position.x, size.width)) }
            },
    ) {
        val f = if (span > 0f) ((value - range.start) / span).coerceIn(0f, 1f) else 0f
        val y = center.y
        val w = 3.dp.toPx()
        drawLine(if (dark) Color(0x33FFFFFF) else Color(0x2B000000), Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
        drawLine(if (enabled) color else Glass.textDim, Offset(0f, y), Offset(size.width * f, y), w, StrokeCap.Round)
        if (enabled) drawCircle(if (dark) Color.White else color, 6.dp.toPx(), Offset(size.width * f, y))
    }
}
