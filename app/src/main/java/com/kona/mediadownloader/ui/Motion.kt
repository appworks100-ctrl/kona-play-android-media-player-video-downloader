package com.kona.mediadownloader.ui

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * KONA motion helpers. Every animation here is short (150-350 ms) and is switched off when the
 * phone's "Remove animations" accessibility setting is on.
 */

/** True when the user turned animations off in Android settings. */
@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/** Remembers when a screen first appeared, so list items animate in only when the screen opens. */
@Composable
fun rememberScreenStart(): Long = remember { SystemClock.uptimeMillis() }

/**
 * Slide-up + fade entrance, staggered by [index]. Only runs during the first ~600 ms after
 * [screenStart]; items scrolled into view later appear without animation.
 */
fun Modifier.staggerIn(index: Int, screenStart: Long): Modifier = composed {
    val reduced = reducedMotion()
    val animate = !reduced && index < 10 && SystemClock.uptimeMillis() - screenStart < 600
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            kotlinx.coroutines.delay(index * 45L)
            progress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        }
    }
    val dy = with(LocalDensity.current) { 18.dp.toPx() }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * dy
    }
}

/** Slight shrink while pressed. Pass the same [source] to the clickable/Button it belongs to. */
fun Modifier.pressScale(source: MutableInteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by source.collectIsPressedAsState()
    val reduced = reducedMotion()
    val scale by animateFloatAsState(
        if (isPressed && !reduced) pressed else 1f,
        spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "pressScale"
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Gentle opacity pulse for "live" markers such as the running-download dot. */
fun Modifier.pulse(): Modifier = composed {
    if (reducedMotion()) return@composed this
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulseAlpha")
    graphicsLayer { alpha = a }
}

/** Moving highlight used by skeleton placeholders while a link is being read. */
fun Modifier.shimmer(base: Color, highlight: Color): Modifier = composed {
    if (reducedMotion()) return@composed background(base)
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing)), label = "shimmerX")
    background(
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(x * 600f - 300f, 0f),
            end = Offset(x * 600f + 300f, 0f),
        )
    )
}

/** Grey block for skeleton screens. */
@Composable
fun SkeletonBlock(modifier: Modifier) {
    Box(modifier.shimmer(KonaColors.IndigoBorder.copy(alpha = 0.55f), KonaColors.IndigoCardHighlight))
}

/**
 * Short opening animation: the app icon scales in over the theme colour, then everything fades away
 * (under one second). It never blocks touches and is skipped when animations are turned off.
 */
@Composable
fun KonaSplashOverlay() {
    if (reducedMotion()) return
    var visible by remember { mutableStateOf(true) }
    val scale = remember { Animatable(0.7f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f))
        alpha.animateTo(0f, tween(260))
        visible = false
    }
    if (!visible) return
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(KonaColors.DeepIndigo),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(112.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(RoundedCornerShape(28.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF101C2E)),
            contentAlignment = Alignment.Center
        ) {
            // The current KONA Play icon (same layers as the launcher icon).
            androidx.compose.foundation.Image(
                painter = painterResource(com.kona.mediadownloader.R.mipmap.ic_launcher_fg),
                contentDescription = null,
                modifier = Modifier.size(112.dp)
            )
        }
    }
}
