package com.kona.mediadownloader

import android.content.SharedPreferences
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.kona.mediadownloader.playback.PlayerPrefs
import com.kona.mediadownloader.playback.VisualizerStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/*
 * Visualizer styles of the player. Each style has a full-screen background layer and a layer around
 * the cover disc (ring). To add a style: an entry in VisualizerStyle + one branch in each `when` here.
 */

/** The chosen visualizer style; follows the setting while the player is open. */
@Composable
internal fun rememberVisualizerStyle(): VisualizerStyle {
    val ctx = LocalContext.current
    // Also follows added and deleted styles.
    val list = com.kona.mediadownloader.playback.VizLibrary.revision.intValue
    var style by remember(list) { mutableStateOf(PlayerPrefs.visualizer(ctx)) }
    DisposableEffect(list) {
        val prefs = PlayerPrefs.prefs(ctx)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PlayerPrefs.K_VISUALIZER) style = PlayerPrefs.visualizer(ctx)
        }
        prefs.registerOnSharedPreferenceChangeListener(l)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }
    return style
}

/** "Cover only" setting; follows the setting while the player is open. */
@Composable
internal fun rememberVisualizerOff(): Boolean {
    val ctx = LocalContext.current
    var off by remember { mutableStateOf(PlayerPrefs.visualizerOff(ctx)) }
    DisposableEffect(Unit) {
        val prefs = PlayerPrefs.prefs(ctx)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == PlayerPrefs.K_VIZ_OFF) off = PlayerPrefs.visualizerOff(ctx)
        }
        prefs.registerOnSharedPreferenceChangeListener(l)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }
    return off
}

/** The name of a style in the language of the app. */
@Composable
internal fun VisualizerStyle.title(): String = pack?.title(isArabic()) ?: androidx.compose.ui.res.stringResource(label)

@Composable
internal fun isArabic() = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "ar"

/** True when the style draws its own background (the classic one uses the theme colour). */
internal fun VisualizerStyle.ownBackground() = this != VisualizerStyle.CLASSIC

/** Styles that draw the whole scene, centre and text included (no cover disc, no title column). */
internal fun VisualizerStyle.fullScene() =
    this == VisualizerStyle.CONE_NEBULA || this == VisualizerStyle.NEBULA_TRAVEL || this == VisualizerStyle.CONE_NEBULA_V2 ||
        this == VisualizerStyle.COSMIC_HORIZON || pack != null

/** Styles whose ring spreads over the whole screen width instead of a 320 dp box. */
internal fun VisualizerStyle.bigRing() = false // wide Galactic variants wait for the owner's pick

/**
 * Full-screen layer behind the ring. [center] is the centre of the cover disc in this layer's
 * coordinates (null until it is laid out: the screen centre is used).
 */
@Composable
internal fun VisualizerBackground(style: VisualizerStyle, spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset? = null) {
    val hue = rememberThemeHueShift(style)
    val m = Modifier.fillMaxSize().hueShift(hue)
    when (style) {
        VisualizerStyle.CLASSIC -> Unit
        VisualizerStyle.GALACTIC -> GalacticSpace(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.AURORA -> AuroraWaves(spectrum, isPlaying, ambient, m)
        VisualizerStyle.BLOOM -> Unit
        VisualizerStyle.MOUNTAINS -> MirrorMountains(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.BLOB -> LiquidBlob(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.RIDGES -> RidgeLines(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.GLASS -> GlassBars(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.WAVE -> CalmWave(spectrum, isPlaying, ambient, center, m)
        VisualizerStyle.CONE_NEBULA -> ConeNebula(spectrum, isPlaying, hue, Modifier.fillMaxSize())
        VisualizerStyle.CONE_NEBULA_V2 -> ConeNebulaV2(spectrum, isPlaying, hue, Modifier.fillMaxSize())
        VisualizerStyle.COSMIC_HORIZON -> CosmicHorizon(spectrum, isPlaying, hue, Modifier.fillMaxSize())
        VisualizerStyle.NEBULA_TRAVEL -> {
            val playing by androidx.compose.runtime.rememberUpdatedState(isPlaying)
            NebulaTravel(levels = { out ->
                val p = playing
                fun band(lo: Float, hi: Float): Float { var s = 0f; for (i in 0..7) s += level(spectrum, p, lo + (hi - lo) * i / 7f, 0f); return s / 8f }
                out[0] = band(0f, 0.12f); out[1] = band(0.15f, 0.5f); out[2] = (band(0.55f, 1f) * 1.4f).coerceAtMost(1f)
                out[3] = if (p) 1f else 0f
            }, hue, Modifier.fillMaxSize())
        }
        else -> style.pack?.let { androidx.compose.runtime.key(style) { AddedStyle(style, it, isPlaying, hue, Modifier.fillMaxSize()) } }
    }
}

/**
 * Degrees to rotate a style's colours so its own main colour lands on the app theme colour (owner's
 * rule 2026-12-18: the active theme tints every visualizer). Classic already uses theme colours.
 * With the Nebula theme, Nebula lightning, Cone Nebula and Cosmic Horizon keep their original design colours.
 */
@Composable
internal fun rememberThemeHueShift(style: VisualizerStyle): Float {
    val st = com.kona.mediadownloader.ui.LocalKonaThemeState.current
    if (style == VisualizerStyle.CLASSIC || (style.pack != null && style.pack.baseHue == null)) return 0f
    val nebulaStyle = style.pack != null || style == VisualizerStyle.CONE_NEBULA || style == VisualizerStyle.CONE_NEBULA_V2 || style == VisualizerStyle.COSMIC_HORIZON
    if (nebulaStyle && st.paletteId == com.kona.mediadownloader.ui.KonaPalettes.NEBULA) return 0f
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(st.palette.primary.toInt(), hsv)
    var d = hsv[0] - style.baseHue()
    while (d > 180f) d -= 360f
    while (d < -180f) d += 360f
    return d
}

/** Hue of each style's own main colour (degrees), the point the theme tint rotates from. */
private fun VisualizerStyle.baseHue(): Float = pack?.baseHue ?: when (this) {
    VisualizerStyle.CONE_NEBULA -> 244f
    VisualizerStyle.COSMIC_HORIZON -> 222f
    VisualizerStyle.GALACTIC, VisualizerStyle.NEBULA_TRAVEL, VisualizerStyle.CONE_NEBULA_V2 -> 262f
    else -> 255f
}

/** 4x5 hue-rotation colour matrix (same maths as CSS hue-rotate). */
internal fun hueMatrix4x5(deg: Float): FloatArray {
    val a = ConeNebulaGlView.hueRows(deg)
    return floatArrayOf(a[0], a[1], a[2], 0f, 0f, a[3], a[4], a[5], 0f, 0f, a[6], a[7], a[8], 0f, 0f, 0f, 0f, 0f, 1f, 0f)
}

/** Draws the content through a hue rotation (no-op for tiny shifts). */
private fun Modifier.hueShift(deg: Float): Modifier = if (abs(deg) < 1f) this else this.drawWithContent {
    val paint = androidx.compose.ui.graphics.Paint().apply {
        colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(hueMatrix4x5(deg)))
    }
    drawIntoCanvas { c ->
        c.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), paint)
        drawContent()
        c.restore()
    }
}

/** Ring drawn around the cover disc. */
@Composable
internal fun VisualizerRing(style: VisualizerStyle, spectrum: LiveSpectrum, isPlaying: Boolean, modifier: Modifier, classic: @Composable () -> Unit) {
    val m = modifier.hueShift(rememberThemeHueShift(style))
    when (style) {
        VisualizerStyle.CLASSIC -> classic()
        VisualizerStyle.GALACTIC -> GalacticRing(spectrum, isPlaying, m)
        VisualizerStyle.BLOOM -> CircularBloom(spectrum, isPlaying, m)
        
        VisualizerStyle.CONE_NEBULA, VisualizerStyle.NEBULA_TRAVEL, VisualizerStyle.CONE_NEBULA_V2 -> Unit
        else -> SoftHalo(spectrum, isPlaying, m)
    }
}

// ---------------------------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------------------------

private val SpaceTop = Color(0xFF03040E)
private val SpaceMid = Color(0xFF0A0B26)
private val SpaceLow = Color(0xFF05040F)
private val NightBg = Color(0xFF060A14)
private val NightBg2 = Color(0xFF0A1226)
private val NebulaPurple = Color(0xFF7B4DFF)
private val NebulaTeal = Color(0xFF1FC8B4)
private val StarBlue = Color(0xFFA8DBFF)
private val StarViolet = Color(0xFFD2C2FF)
private val RingTeal = Color(0xFF2DE0C8)
private val RingBlue = Color(0xFF4E8BFF)
private val RingPurple = Color(0xFFA46BFF)

/** Seconds since the style appeared; ticks every frame so canvases that read it redraw. */
@Composable
private fun rememberClock(onFrame: (dt: Float) -> Unit = {}): () -> Float {
    var time by remember { mutableFloatStateOf(0f) }
    val tune by androidx.compose.runtime.rememberUpdatedState(com.kona.mediadownloader.ui.LocalVizTuning.current)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            onFrame(dt * tune.speed)
            time += dt * tune.speed
        }
    }
    return { time }
}

/** Level 0..1 at position [f] (0 = bass, 1 = treble); a gentle made-up motion when no live data. */
private fun level(spectrum: LiveSpectrum, isPlaying: Boolean, f: Float, t: Float): Float {
    val ff = f.coerceIn(0f, 1f)
    return when {
        isPlaying && spectrum.live -> {
            val x = ff * (SpectrumAnalyzer.BANDS - 1)
            val i = x.toInt(); val frac = x - i
            val a = spectrum.bars[i]; val b = spectrum.bars[min(i + 1, SpectrumAnalyzer.BANDS - 1)]
            (a + (b - a) * frac).coerceIn(0f, 1f).pow(1.3f)
        }
        isPlaying -> (0.35f + 0.25f * sin(t * 2.1f + ff * 9f) + 0.15f * sin(t * 3.3f + ff * 21f)) * (1f - ff * 0.4f)
        else -> 0.04f
    }.coerceIn(0f, 1f)
}

private fun DrawScope.centerOr(c: Offset?) = c ?: Offset(size.width / 2f, size.height * 0.42f)

// ---------------------------------------------------------------------------------------------
// Galactic Journey: deep space, a starfield flying out from the cover (faster with bass /
// loudness), soft nebulae, a wide ring of rays across the screen and an orbit of light dots.
// ---------------------------------------------------------------------------------------------

private const val STARS = 220

private class Starfield {
    val x = FloatArray(STARS) { Random.nextFloat() * 2f - 1f }
    val y = FloatArray(STARS) { Random.nextFloat() * 2f - 1f }
    val z = FloatArray(STARS) { Random.nextFloat() }
    val pz = z.copyOf()

    fun step(dz: Float) {
        for (i in 0 until STARS) {
            pz[i] = z[i]
            z[i] -= dz
            if (z[i] <= 0.03f) {
                x[i] = Random.nextFloat() * 2f - 1f
                y[i] = Random.nextFloat() * 2f - 1f
                z[i] = 1f; pz[i] = 1f
            }
        }
    }
}

@Composable
private fun GalacticSpace(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, @Suppress("UNUSED_PARAMETER") center: Offset?, modifier: Modifier) {
    val stars = remember { Starfield() }
    var tick by remember { mutableLongStateOf(0L) }
    var time by remember { mutableStateOf(0f) }
    val tune by androidx.compose.runtime.rememberUpdatedState(com.kona.mediadownloader.ui.LocalVizTuning.current)
    LaunchedEffect(isPlaying) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                // Gentle cruise; bass and loudness push the stars faster, smoothly (bars are already smoothed).
                val level = if (spectrum.live) spectrum.bass else 0f
                val speed = if (isPlaying) 0.10f + level * 0.95f else 0.025f
                stars.step(speed * dt * tune.speed)
                time += dt * tune.speed
                tick = now
            }
        }
    }
    Canvas(modifier) {
        tick // redraw every frame
        val w = size.width; val h = size.height
        val cx = w / 2f; val cy = h / 2f
        val bass = if (spectrum.live) spectrum.bass else 0f
        val dim = if (ambient) 0.55f else 1f
        drawRect(Brush.verticalGradient(listOf(SpaceTop, SpaceMid, SpaceLow)))
        // Two slow nebula clouds; the purple one swells with the bass.
        val r = maxOf(w, h)
        val nx = cx + sin(time * 0.05f) * w * 0.12f
        val ny = cy + cos(time * 0.04f) * h * 0.08f
        drawCircle(
            Brush.radialGradient(
                listOf(NebulaPurple.copy(alpha = (0.20f + bass * 0.22f) * dim), Color.Transparent),
                center = Offset(nx, ny), radius = r * (0.45f + bass * 0.08f)
            ), radius = r * (0.45f + bass * 0.08f), center = Offset(nx, ny)
        )
        val tx = cx - sin(time * 0.03f) * w * 0.2f
        val ty = cy + h * 0.22f
        drawCircle(
            Brush.radialGradient(listOf(NebulaTeal.copy(alpha = 0.11f * dim), Color.Transparent), center = Offset(tx, ty), radius = r * 0.38f),
            radius = r * 0.38f, center = Offset(tx, ty)
        )
        // Stars as short streaks from their last position: longer when flying faster.
        val k = min(w, h) * 0.55f
        val px = density * 2.2f
        for (i in 0 until (STARS * tune.detail).toInt().coerceIn(20, STARS)) {
            val z = stars.z[i]; val pz = stars.pz[i]
            val sx = cx + stars.x[i] / z * k
            val sy = cy + stars.y[i] / z * k
            if (sx < -20f || sx > w + 20f || sy < -20f || sy > h + 20f) continue
            val ox = cx + stars.x[i] / pz * k
            val oy = cy + stars.y[i] / pz * k
            val near = 1f - z
            val c = lerp(StarBlue, StarViolet, (i % 7) / 6f).copy(alpha = (near * 0.95f).coerceIn(0.08f, 0.95f) * dim)
            drawLine(c, Offset(ox, oy), Offset(sx, sy), strokeWidth = (0.35f + near * 1.3f) * px, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun GalacticRing(spectrum: LiveSpectrum, isPlaying: Boolean, modifier: Modifier) {
    val spin = rememberInfiniteTransition(label = "galacticSpin")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val wave by spin.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    Canvas(modifier) {
        spectrum.frame
        val c = Offset(size.width / 2f, size.height / 2f)
        val half = size.minDimension / 2f
        val live = isPlaying && spectrum.live
        val bass = if (live) spectrum.bass else 0f
        val r0 = half * 0.56f
        // Soft glow ring that breathes with the bass.
        val glowR = half * (0.80f + bass * 0.12f)
        drawCircle(
            Brush.radialGradient(
                0.55f to Color.Transparent,
                0.70f to RingPurple.copy(alpha = 0.22f + bass * 0.35f),
                0.85f to RingBlue.copy(alpha = 0.10f + bass * 0.15f),
                1f to Color.Transparent,
                center = c, radius = glowR
            ), radius = glowR, center = c
        )
        drawCircle(RingTeal.copy(alpha = 0.55f), radius = r0, center = c, style = Stroke(width = 1.5f * density))
        val n = 72
        val maxLen = half * 0.40f
        val stroke = 3.2f * density
        rotate(angle, c) {
            for (i in 0 until n) {
                val a = i.toFloat() / n * 2f * Math.PI.toFloat()
                val amp = when {
                    live -> {
                        // Mirrored: bass at the bottom, treble at the top.
                        val half2 = n / 2
                        val band = if (i < half2) i else n - 1 - i
                        spectrum.bars[band * SpectrumAnalyzer.BANDS / half2].coerceIn(0f, 1f).pow(1.4f)
                    }
                    isPlaying -> ((sin(a * 5 + wave) + cos(a * 3 - wave * 1.3f)) * 0.25f + 0.5f) * 0.5f
                    else -> 0.04f
                }
                val len = 4f * density + amp * maxLen
                val dir = Offset(cos(a), sin(a))
                val start = c + dir * (r0 + 3f * density)
                val end = c + dir * (r0 + 3f * density + len)
                // Teal -> blue -> purple around the circle.
                val f = i.toFloat() / n
                val col = if (f < 0.5f) lerp(RingTeal, RingBlue, f * 2f) else lerp(RingBlue, RingPurple, (f - 0.5f) * 2f)
                drawLine(
                    Brush.linearGradient(listOf(col.copy(alpha = 0.95f), col.copy(alpha = 0.15f)), start, end),
                    start, end, strokeWidth = stroke, cap = StrokeCap.Round
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Soft halo around the cover, used by the band styles (ridges, glass bars, wave).
// ---------------------------------------------------------------------------------------------

@Composable
private fun SoftHalo(spectrum: LiveSpectrum, isPlaying: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        spectrum.frame
        val c = Offset(size.width / 2f, size.height / 2f)
        val bass = if (isPlaying && spectrum.live) spectrum.bass else 0f
        val r = 84f * density * (1.25f + bass * 0.25f)
        drawCircle(Brush.radialGradient(0.6f to RingTeal.copy(alpha = 0.28f + bass * 0.35f), 1f to Color.Transparent, center = c, radius = r), r, c)
        drawCircle(RingTeal.copy(alpha = 0.5f), radius = 90f * density, center = c, style = Stroke(1.5f * density))
    }
}

// ---------------------------------------------------------------------------------------------
// Ridge Lines: spectrum lines receding to the horizon like a mountain range.
// ---------------------------------------------------------------------------------------------

private const val RIDGE_ROWS = 26
private const val RIDGE_POINTS = 48

@Composable
private fun RidgeLines(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset?, modifier: Modifier) {
    val rows = remember { Array(RIDGE_ROWS) { FloatArray(RIDGE_POINTS) } }
    var acc by remember { mutableFloatStateOf(0f) }
    var tick by remember { mutableLongStateOf(0L) }
    val clock = rememberClock { dt ->
        acc += dt
        if (acc >= 0.07f) {
            acc = 0f
            // Shift history one row back and take a new profile at the front.
            for (r in RIDGE_ROWS - 1 downTo 1) rows[r - 1].copyInto(rows[r])
            val t = tick / 10f
            for (p in 0 until RIDGE_POINTS) {
                val f = p.toFloat() / (RIDGE_POINTS - 1)
                val mirrored = abs(f - 0.5f) * 2f // bass in the middle, treble at the sides
                rows[0][p] = level(spectrum, isPlaying, mirrored, t)
            }
            tick++
        }
    }
    val path = remember { Path() }
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        clock()
        val w = size.width; val h = size.height
        val c = centerOr(center)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Brush.verticalGradient(listOf(NightBg, NightBg2, NightBg)))
        val front = h * 0.97f
        val horizon = c.y + h * 0.02f
        for (r in RIDGE_ROWS - 1 downTo 0) {
            val depth = r.toFloat() / (RIDGE_ROWS - 1)
            val y0 = front - (front - horizon) * depth.pow(0.8f)
            val sc = 1f - depth * 0.55f
            val x0 = w * (1f - sc) / 2f
            val amp = h * 0.20f * sc * tuned.detail
            path.reset()
            path.moveTo(x0, y0)
            for (p in 0 until RIDGE_POINTS) {
                val f = p.toFloat() / (RIDGE_POINTS - 1)
                val taper = sin(f * PI.toFloat()).coerceAtLeast(0f).pow(0.6f)
                path.lineTo(x0 + f * w * sc, y0 - rows[r][p] * amp * taper)
            }
            path.lineTo(x0 + w * sc, y0)
            path.close()
            drawPath(path, NightBg, style = Fill)
            val col = lerp(RingTeal, RingPurple, depth)
            drawPath(path, col.copy(alpha = (1f - depth * 0.85f) * dim), style = Stroke(width = (2.2f - depth * 1.2f) * density))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Glass Bars: rounded spectrum bars across the screen, standing on a line through the cover,
// with a soft reflection under the line.
// ---------------------------------------------------------------------------------------------

@Composable
private fun GlassBars(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset?, modifier: Modifier) {
    val clock = rememberClock()
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val w = size.width; val h = size.height
        val c = centerOr(center)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Brush.verticalGradient(listOf(NightBg, NightBg2, NightBg)))
        val n = (28 * tuned.detail).toInt()
        val slot = w / n
        val bw = slot * 0.62f
        val base = c.y + 40f * density
        val maxH = base - h * 0.08f
        for (i in 0 until n) {
            // Bass in the middle, treble at the edges.
            val f = abs(i - (n - 1) / 2f) / ((n - 1) / 2f)
            val v = level(spectrum, isPlaying, f, t)
            val bh = (6f * density + v * maxH * 0.85f)
            val x = i * slot + (slot - bw) / 2f
            val top = lerp(RingTeal, RingPurple, f)
            drawRoundRect(
                Brush.verticalGradient(listOf(top.copy(alpha = 0.95f * dim), RingBlue.copy(alpha = 0.75f * dim)), startY = base - bh, endY = base),
                topLeft = Offset(x, base - bh), size = Size(bw, bh), cornerRadius = CornerRadius(bw / 2f)
            )
            // Glass highlight along the left edge.
            drawRoundRect(Color.White.copy(alpha = 0.18f * dim), Offset(x + bw * 0.15f, base - bh + bw * 0.3f),
                Size(bw * 0.18f, (bh - bw * 0.6f).coerceAtLeast(0f)), CornerRadius(bw))
            val rh = bh * 0.45f
            drawRoundRect(
                Brush.verticalGradient(listOf(RingBlue.copy(alpha = 0.30f * dim), Color.Transparent), startY = base + 4f * density, endY = base + 4f * density + rh),
                topLeft = Offset(x, base + 4f * density), size = Size(bw, rh), cornerRadius = CornerRadius(bw / 2f)
            )
        }
        drawLine(RingTeal.copy(alpha = 0.35f * dim), Offset(0f, base + 2f * density), Offset(w, base + 2f * density), strokeWidth = 1f * density)
    }
}

// ---------------------------------------------------------------------------------------------
// Calm Wave: one glowing mirrored wave across the full width, through the cover.
// ---------------------------------------------------------------------------------------------

@Composable
private fun CalmWave(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset?, modifier: Modifier) {
    val clock = rememberClock()
    val path = remember { Path() }
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val w = size.width; val h = size.height
        val c = centerOr(center)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Brush.verticalGradient(listOf(NightBg, NightBg2, NightBg)))
        val amp = h * 0.22f * tuned.detail
        val steps = 120
        for ((k, sign) in listOf(1f, -1f).withIndex()) {
            for (layer in 0..1) {
                path.reset()
                for (s in 0..steps) {
                    val f = s.toFloat() / steps
                    val env = sin(f * PI.toFloat())
                    val v = level(spectrum, isPlaying, abs(f - 0.5f) * 2f, t)
                    val phase = t * (1.6f + layer * 0.7f) + layer * 1.3f
                    val y = c.y + sign * (2f * density + env * v * amp * sin(f * (14f + layer * 6f) + phase))
                    if (s == 0) path.moveTo(f * w, y) else path.lineTo(f * w, y)
                }
                val col = (if (k == 0) RingTeal else RingPurple).let { if (layer == 1) lerp(it, RingBlue, 0.5f) else it }
                val a = if (layer == 0) 1f else 0.55f
                drawPath(path, col.copy(alpha = 0.10f * a * dim), style = Stroke(12f * density, cap = StrokeCap.Round))
                drawPath(path, col.copy(alpha = 0.25f * a * dim), style = Stroke(6f * density, cap = StrokeCap.Round))
                drawPath(path, col.copy(alpha = 0.95f * a * dim), style = Stroke(2.2f * density, cap = StrokeCap.Round))
            }
        }
    }
}


// ---------------------------------------------------------------------------------------------
// Band helpers for the ported styles: b[i] in 0..1 (bass first) and a beat value 0..1.
// ---------------------------------------------------------------------------------------------

private fun bands(spectrum: LiveSpectrum, isPlaying: Boolean, n: Int, t: Float, out: FloatArray = FloatArray(n)): FloatArray {
    for (i in 0 until n) out[i] = level(spectrum, isPlaying, i.toFloat() / (n - 1), t)
    return out
}

private fun beat(spectrum: LiveSpectrum, isPlaying: Boolean, t: Float): Float = when {
    isPlaying && spectrum.live -> spectrum.bass.coerceIn(0f, 1f)
    isPlaying -> sin(t * 4.2f).coerceAtLeast(0f).pow(6)
    else -> 0f
}

// ---------------------------------------------------------------------------------------------
// Aurora Waves: three soft curtains of light rising from the bottom.
// ---------------------------------------------------------------------------------------------

@Composable
private fun AuroraWaves(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, modifier: Modifier) {
    val clock = rememberClock()
    val path = remember { Path() }
    val cols = listOf(Color(0xFF2DD4BF), Color(0xFF60A5FA), Color(0xFFA78BFA))
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val w = size.width; val h = size.height
        val s = min(w, h) / 200f
        val b = bands(spectrum, isPlaying, 8, t)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Color(0xFF040B16))
        for (k in 0 until 3) {
            path.reset(); path.moveTo(0f, h)
            var x = 0f
            while (x <= w + 1f) {
                val xs = x / s
                val y = h * (0.62f - k * 0.08f) - sin(xs * 0.012f + t * (0.6f + k * 0.3f)) * (30f + b[k * 2] * 80f) * s * tuned.detail - sin(xs * 0.03f - t) * 12f * s
                path.lineTo(x, y); x += 8f * s
            }
            path.lineTo(w, h); path.close()
            drawPath(path, Brush.verticalGradient(listOf(cols[k].copy(alpha = 0.55f * dim), cols[k].copy(alpha = 0f)), startY = h * 0.2f, endY = h), blendMode = BlendMode.Plus)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Circular Bloom: 72 coloured petals around the cover, on a teal-to-indigo disc.
// ---------------------------------------------------------------------------------------------

@Composable
private fun CircularBloom(spectrum: LiveSpectrum, isPlaying: Boolean, modifier: Modifier) {
    val clock = rememberClock()
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val s = size.minDimension / 260f
        val c = Offset(size.width / 2f, size.height / 2f)
        val b = bands(spectrum, isPlaying, 36, t)
        val bt = beat(spectrum, isPlaying, t)
        val r = (70f + bt * 6f) * s
        val petals = (36 * tuned.detail).toInt() * 2
        for (i in 0 until petals) {
            val a = i / petals.toFloat() * 2f * PI.toFloat() + t * 0.15f
            val v = b[(if (i < petals / 2) i else petals - 1 - i) * 36 / (petals / 2)]
            val l = (10f + v * 90f) * s
            val col = Color.hsl((170f + i * 2f) % 360f, 0.7f, (0.55f + v * 0.15f).coerceAtMost(0.9f))
            val d = Offset(cos(a), sin(a))
            drawLine(col, c + d * r, c + d * (r + l), strokeWidth = 5f * s, cap = StrokeCap.Round)
        }
        drawCircle(Brush.linearGradient(listOf(Color(0xFF134E4A), Color(0xFF312E81)), c - Offset(r, r), c + Offset(r, r)), radius = r - 8f * s, center = c)
    }
}

// ---------------------------------------------------------------------------------------------
// Mirror Mountains: the spectrum as a mountain range mirrored around a line through the cover.
// ---------------------------------------------------------------------------------------------

@Composable
private fun MirrorMountains(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset?, modifier: Modifier) {
    val clock = rememberClock()
    val path = remember { Path() }
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val w = size.width; val h = size.height
        val mid = centerOr(center).y
        val amp = min(w, h) * 0.42f * tuned.detail
        val b = bands(spectrum, isPlaying, 24, t)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Color(0xFF05101A))
        fun v(x: Float, k: Int): Float {
            val f = x / w * 23f; val i = f.toInt().coerceIn(0, 23); val fr = f - i
            return (b[i] * (1 - fr) + b[min(23, i + 1)] * fr) * (if (k == 1) 0.7f else 1f)
        }
        val step = w / 120f
        for (k in 0..1) {
            path.reset(); path.moveTo(0f, mid)
            var x = 0f
            while (x <= w) { path.lineTo(x, mid - v(x, k) * amp); x += step }
            x = w
            while (x >= 0f) { path.lineTo(x, mid + v(x, k) * amp); x -= step }
            path.close()
            val cols = if (k == 1) listOf(Color(0xE65EEAD4), Color(0xE6818CF8)) else listOf(Color(0x5938BDF8), Color(0x59A78BFA))
            drawPath(path, Brush.horizontalGradient(cols.map { it.copy(alpha = it.alpha * dim) }))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Liquid Blob: three soft overlapping shapes breathing with the bass.
// ---------------------------------------------------------------------------------------------

@Composable
private fun LiquidBlob(spectrum: LiveSpectrum, isPlaying: Boolean, ambient: Boolean, center: Offset?, modifier: Modifier) {
    val clock = rememberClock()
    val path = remember { Path() }
    val cols = listOf(Color(0xFF5EEAD4), Color(0xFF60A5FA), Color(0xFFA78BFA))
    val tuned = com.kona.mediadownloader.ui.LocalVizTuning.current
    Canvas(modifier) {
        val t = clock()
        val s = min(size.width, size.height) / 200f * 0.8f
        val c = centerOr(center)
        val b = bands(spectrum, isPlaying, 12, t)
        val bt = beat(spectrum, isPlaying, t)
        val dim = if (ambient) 0.6f else 1f
        drawRect(Color(0xFF050A12))
        for (k in 2 downTo 0) {
            path.reset()
            for (i in 0..120) {
                val a = i / 120f * 2f * PI.toFloat()
                val r = ((80f + k * 22f) + sin(a * 3 + t * 0.8f + k) * (10f + b[1] * 25f) * tuned.detail + sin(a * 5 - t * 0.6f) * (6f + b[5] * 15f) + bt * 8f) * s
                val x = c.x + cos(a) * r; val y = c.y + sin(a) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, Brush.radialGradient(listOf(cols[k], Color.Transparent), c, 160f * s), alpha = 0.55f * dim)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Cone Nebula (GPU): ConeNebulaGlView, paused with the screen.
// ---------------------------------------------------------------------------------------------

@Composable
private fun ConeNebula(spectrum: LiveSpectrum, isPlaying: Boolean, hue: Float, modifier: Modifier) {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<ConeNebulaGlView?>(null) }
    val playing by androidx.compose.runtime.rememberUpdatedState(isPlaying)
    DisposableEffect(lifecycle, view) {
        val v = view
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) v?.onPause()
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) v?.onResume()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    run {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx -> ConeNebulaGlView(ctx) { out ->
                // Bass / mids / highs for the renderer thread (made-up motion when no live data).
                val p = playing
                fun band(lo: Float, hi: Float): Float { var s = 0f; for (i in 0..7) s += level(spectrum, p, lo + (hi - lo) * i / 7f, 0f); return s / 8f }
                out[0] = band(0f, 0.12f)
                out[1] = band(0.15f, 0.5f)
                out[2] = (band(0.55f, 1f) * 1.4f).coerceAtMost(1f)
                out[3] = if (p) 1f else 0f
            }.also { view = it } },
            update = { it.setHue(hue) },
            onRelease = { it.onPause() },
            modifier = modifier,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Cosmic Horizon (GPU): CosmicHorizonGlView, paused with the screen. Reads the sound by itself.
// ---------------------------------------------------------------------------------------------

@Composable
private fun CosmicHorizon(spectrum: LiveSpectrum, isPlaying: Boolean, hue: Float, modifier: Modifier) {
    val ctx = LocalContext.current
    if (!remember { ConeNebulaV2GlView.supported(ctx) }) { ConeNebula(spectrum, isPlaying, hue, modifier); return }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<CosmicHorizonGlView?>(null) }
    val playing by androidx.compose.runtime.rememberUpdatedState(isPlaying)
    val ver = com.kona.mediadownloader.ui.rememberVizVersion()
    val tuning = remember(ver) {
        fun v(id: String) = com.kona.mediadownloader.ui.VizStore.get(ctx, VisualizerStyle.COSMIC_HORIZON, id) ?: 1f
        CosmicHorizonGlView.Tuning(v("audioGain"), v("sway"), v("approach"), v("rush"), v("glow"), v("dust"), v("exposure"))
    }
    DisposableEffect(lifecycle, view) {
        val v = view
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) v?.onPause()
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) v?.onResume()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { c -> CosmicHorizonGlView(c) { playing }.also { view = it } },
        update = { it.setHue(hue); it.tuning = tuning },
        onRelease = { it.onPause() },
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------------------------
// Styles added from a file (GPU): VizPackGlView, paused with the screen. Reads the sound by itself.
// ---------------------------------------------------------------------------------------------

@Composable
private fun AddedStyle(style: VisualizerStyle, pack: com.kona.mediadownloader.playback.VizPack, isPlaying: Boolean, hue: Float, modifier: Modifier) {
    val ctx = LocalContext.current
    val library = com.kona.mediadownloader.playback.VizLibrary
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<VizPackGlView?>(null) }
    val playing by androidx.compose.runtime.rememberUpdatedState(isPlaying)
    val ver = com.kona.mediadownloader.ui.rememberVizVersion()
    val values = remember(ver) { FloatArray(pack.params.size) { i -> pack.params[i].let { (com.kona.mediadownloader.ui.VizStore.get(ctx, style, it.uniform) ?: it.def).coerceIn(it.min, it.max) } } }
    val gain = com.kona.mediadownloader.ui.LocalVizTuning.current.reactivity
    DisposableEffect(lifecycle, view) {
        val v = view
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { v?.onPause(); library.clearCrashes(ctx, style) }
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) v?.onResume()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { c ->
            library.noteStart(ctx, style)
            VizPackGlView(c, pack, { playing }) { library.clearCrashes(ctx, style) }.also { view = it }
        },
        update = { it.setHue(hue); it.values = values; it.gain = gain },
        onRelease = { it.onPause(); library.clearCrashes(ctx, style) },
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------------------------
// Cone Nebula v2 (GPU): ConeNebulaV2GlView, paused with the screen. Reads the sound by itself.
// ---------------------------------------------------------------------------------------------

@Composable
private fun ConeNebulaV2(spectrum: LiveSpectrum, isPlaying: Boolean, hue: Float, modifier: Modifier) {
    val ctx = LocalContext.current
    if (!remember { ConeNebulaV2GlView.supported(ctx) }) { ConeNebula(spectrum, isPlaying, hue, modifier); return }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var view by remember { mutableStateOf<ConeNebulaV2GlView?>(null) }
    val playing by androidx.compose.runtime.rememberUpdatedState(isPlaying)
    val ver = com.kona.mediadownloader.ui.rememberVizVersion()
    val tuning = remember(ver) {
        val s = VisualizerStyle.CONE_NEBULA_V2
        fun v(id: String) = com.kona.mediadownloader.ui.VizStore.get(ctx, s, id)
        ConeNebulaV2GlView.Tuning(
            phase = com.kona.mediadownloader.ui.VizStore.phase(ctx, s), soft = v("soft") == 1f,
            bokehSize = v("bokehSize"), bokehOpacity = v("bokehOpacity"), bloomStrength = v("bloomStrength"), bloomThreshold = v("bloomThreshold"),
            tempo = v("tempo"), drift = v("drift"), audioGain = v("audioGain"), fov = v("fov"), exposure = v("exposure"),
        )
    }
    DisposableEffect(lifecycle, view) {
        val v = view
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) v?.onPause()
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) v?.onResume()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { c -> ConeNebulaV2GlView(c) { playing }.also { view = it } },
        update = { it.setHue(hue); it.tuning = tuning },
        onRelease = { it.onPause() },
        modifier = modifier,
    )
}
