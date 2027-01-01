package com.kona.mediadownloader.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.VisualizerStyle
import com.kona.mediadownloader.title
import java.util.Locale
import kotlin.math.roundToInt

/** One slider of a visualizer style. */
data class VizParam(
    val id: String, val label: Int, val min: Float, val max: Float, val def: Float,
    val show: (Float) -> String = { "×" + String.format(Locale.US, "%.2f", it) },
) {
    /** Name of a setting that comes with an added style; [label] otherwise. */
    var text: ((arabic: Boolean) -> String)? = null; private set
    fun named(t: (arabic: Boolean) -> String) = apply { text = t }

    @Composable
    fun title(): String = text?.invoke(com.kona.mediadownloader.isArabic()) ?: stringResource(label)
}

/** Settings of each visualizer style and the colour overlay, kept between runs. */
object VizStore {
    private const val FILE = "kona_viz_params"
    fun prefs(ctx: Context): SharedPreferences = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // Rain and thunder of an added style (see AmbiencePlayer).
    const val AMB_ON = "amb.on"
    const val AMB_RAIN = "amb.rain"
    const val AMB_THUNDER = "amb.thunder"
    const val AMB_DUCK = "amb.duck"

    fun key(style: VisualizerStyle, id: String) = "${style.key}.$id"

    /** The stored value, or null = automatic / default. */
    fun get(ctx: Context, style: VisualizerStyle, id: String): Float? =
        prefs(ctx).let { p -> key(style, id).let { k -> if (p.contains(k)) p.getFloat(k, 0f) else null } }

    fun set(ctx: Context, style: VisualizerStyle, id: String, v: Float?) {
        prefs(ctx).edit().apply { if (v == null) remove(key(style, id)) else putFloat(key(style, id), v) }.apply()
    }

    /** Phenomenon of Nebula Travel / Cone Nebula; null = automatic. */
    fun phase(ctx: Context, style: VisualizerStyle): String? = prefs(ctx).getString(key(style, "phase"), null)
    fun setPhase(ctx: Context, style: VisualizerStyle, v: String?) = prefs(ctx).edit().putString(key(style, "phase"), v).apply()

    fun reset(ctx: Context, style: VisualizerStyle) {
        val p = prefs(ctx)
        p.edit().apply { p.all.keys.filter { it.startsWith(style.key + ".") }.forEach { remove(it) } }.apply()
    }

    /** Colour overlay: 0 = off, 1 = one tone, 2 = two tones. */
    fun overlayMode(ctx: Context) = prefs(ctx).getInt("overlay.mode", 0)
    fun overlayColor(ctx: Context, i: Int) = prefs(ctx).getInt("overlay.c$i", if (i == 0) SWATCHES[0] else SWATCHES[4])
    fun overlayStrength(ctx: Context) = prefs(ctx).getFloat("overlay.strength", 0.45f)
    fun setOverlay(ctx: Context, mode: Int? = null, c0: Int? = null, c1: Int? = null, strength: Float? = null) {
        prefs(ctx).edit().apply {
            mode?.let { putInt("overlay.mode", it) }; c0?.let { putInt("overlay.c0", it) }
            c1?.let { putInt("overlay.c1", it) }; strength?.let { putFloat("overlay.strength", it) }
        }.apply()
    }

    val SWATCHES: List<Int> = listOf(
        0xFF00D4FF, 0xFF2DD4BF, 0xFF4ADE80, 0xFFFBBF24, 0xFFFF6B35, 0xFFFF5252, 0xFFF472B6, 0xFFA855F7, 0xFF6366F1, 0xFF3B82F6, 0xFFFFFFFF,
    ).map { it.toInt() }
}

/** Changes whenever any visualizer setting changes, so readers recompose. */
@Composable
fun rememberVizVersion(): Int {
    val ctx = LocalContext.current
    var v by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> v++ }
        VizStore.prefs(ctx).registerOnSharedPreferenceChangeListener(l)
        onDispose { VizStore.prefs(ctx).unregisterOnSharedPreferenceChangeListener(l) }
    }
    return v
}

/** The values the drawing code reads. */
data class VizTuning(
    val speed: Float = 1f, val reactivity: Float = 1f, val zoom: Float = 1f, val brightness: Float = 1f,
    /** Style-specific amount (number of bars, lines, stars...), 1 = as designed. */
    val detail: Float = 1f,
)

val LocalVizTuning = staticCompositionLocalOf { VizTuning() }

private val pct: (Float) -> String = { "${(it * 100).roundToInt()}%" }
private val speed = VizParam("speed", R.string.vp_speed, 0.25f, 2.5f, 1f)
private val react = VizParam("reactivity", R.string.vp_reactivity, 0f, 2f, 1f)
private val zoom = VizParam("zoom", R.string.vp_size, 0.6f, 1.6f, 1f)
private val bright = VizParam("brightness", R.string.vp_brightness, 0.3f, 1f, 1f, pct)
private fun detail(label: Int, min: Float = 0.4f, max: Float = 1.6f) = VizParam("detail", label, min, max, 1f, pct)

/** The controls of each style: only what that style really uses. */
fun vizParams(style: VisualizerStyle): List<VizParam> = when (style) {
    VisualizerStyle.NEBULA_TRAVEL -> listOf(
        VizParam("bokehSize", R.string.vp_bokeh_size, 0f, 2.5f, 1f),
        VizParam("bokehOpacity", R.string.vp_bokeh_opacity, 0f, 1f, 0.35f, pct),
        VizParam("bloomStrength", R.string.vp_bloom_strength, 0f, 1.5f, 0.42f) { String.format(Locale.US, "%.2f", it) },
        VizParam("bloomThreshold", R.string.vp_bloom_threshold, 0.2f, 2f, 0.85f) { String.format(Locale.US, "%.2f", it) },
        VizParam("tempo", R.string.vp_transition, 0.25f, 3f, 1f),
        VizParam("drift", R.string.vp_gas_drift, 0f, 3f, 1f),
        VizParam("audioGain", R.string.vp_reactivity, 0f, 2f, 1f),
        VizParam("fov", R.string.vp_fov, 50f, 130f, 95f) { "${it.roundToInt()}°" },
        VizParam("exposure", R.string.vp_exposure, 0.3f, 3f, 1.45f),
    )
    VisualizerStyle.CONE_NEBULA_V2 -> listOf(
        VizParam("audioGain", R.string.vp_reactivity, 0f, 2f, 1f),
        VizParam("tempo", R.string.vp_transition, 0.25f, 3f, 1f),
        VizParam("drift", R.string.vp_gas_drift, 0f, 3f, 1f),
        VizParam("fov", R.string.vp_fov, 50f, 130f, 95f) { "${it.roundToInt()}°" },
        VizParam("exposure", R.string.vp_exposure, 0.3f, 3f, 1.6f),
        VizParam("bloomStrength", R.string.vp_bloom_strength, 0f, 1.5f, 0.55f) { String.format(Locale.US, "%.2f", it) },
        VizParam("bloomThreshold", R.string.vp_bloom_threshold, 0.2f, 2f, 0.95f) { String.format(Locale.US, "%.2f", it) },
        VizParam("bokehSize", R.string.vp_bokeh_size, 0f, 2.5f, 1f),
        VizParam("bokehOpacity", R.string.vp_bokeh_opacity, 0f, 1f, 0.85f, pct),
    )
    // Not "zoom" / "brightness": the player applies those two to the whole view.
    VisualizerStyle.COSMIC_HORIZON -> listOf(
        VizParam("audioGain", R.string.vp_reactivity, 0f, 2f, 1f, pct),
        VizParam("sway", R.string.vp_sway, 0f, 2f, 1f, pct),
        VizParam("approach", R.string.vp_approach, 0f, 2f, 1f, pct),
        VizParam("rush", R.string.vp_rush, 0f, 2f, 1f, pct),
        VizParam("glow", R.string.vp_horizon_glow, 0f, 2f, 1f, pct),
        VizParam("dust", R.string.vp_stars_dust, 0f, 2f, 1f, pct),
        VizParam("exposure", R.string.vp_brightness, 0.3f, 2f, 1f, pct),
    )
    VisualizerStyle.CLASSIC -> listOf(react, zoom, bright, detail(R.string.vp_bars))
    VisualizerStyle.GALACTIC -> listOf(speed, react, zoom, bright, detail(R.string.vp_stars, 0.2f, 1f))
    VisualizerStyle.AURORA -> listOf(speed, react, bright, detail(R.string.vp_height))
    VisualizerStyle.BLOOM -> listOf(speed, react, zoom, bright, detail(R.string.vp_petals))
    VisualizerStyle.MOUNTAINS -> listOf(react, bright, detail(R.string.vp_height))
    VisualizerStyle.BLOB -> listOf(speed, react, zoom, bright, detail(R.string.vp_shape))
    VisualizerStyle.RIDGES -> listOf(react, bright, detail(R.string.vp_height))
    VisualizerStyle.GLASS -> listOf(react, bright, detail(R.string.vp_bars))
    VisualizerStyle.WAVE -> listOf(speed, react, bright, detail(R.string.vp_height))
    VisualizerStyle.CONE_NEBULA -> listOf(react, bright)
    else -> style.pack?.params.orEmpty().map { p ->
        VizParam(p.uniform, R.string.viz_title, p.min, p.max, p.def) { String.format(Locale.US, "%.2f", it) }.named(p::title)
    } + listOf(react, bright)
}

fun tuningFor(ctx: Context, style: VisualizerStyle): VizTuning {
    fun v(id: String) = VizStore.get(ctx, style, id) ?: 1f
    return VizTuning(v("speed"), v("reactivity"), v("zoom"), v("brightness"), v("detail"))
}

/** Unified colour overlay over the visualizer: one tone, or two tones from top to bottom. */
@Composable
fun VizColorOverlay() {
    val ctx = LocalContext.current
    val ver = rememberVizVersion()
    val mode = remember(ver) { VizStore.overlayMode(ctx) }
    if (mode == 0) return
    val a = remember(ver) { Color(VizStore.overlayColor(ctx, 0)) }
    val b = remember(ver) { Color(VizStore.overlayColor(ctx, 1)) }
    val k = remember(ver) { VizStore.overlayStrength(ctx) }
    Canvas(Modifier.fillMaxSize()) {
        val brush = Brush.verticalGradient(listOf(a, if (mode == 2) b else a))
        drawRect(brush, alpha = k, blendMode = BlendMode.Color)
        drawRect(brush, alpha = k * 0.2f)
    }
}

@Composable
private fun Swatches(selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VizStore.SWATCHES.forEach { c ->
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                .border(if (c == selected) 3.dp else 1.dp, if (c == selected) Color.White else Glass.edge, CircleShape)
                .clickable { onPick(c) })
        }
    }
}

/** Rain and thunder of an added style: off until the user turns it on, kept for each style. */
@Composable
private fun AmbienceControls(style: VisualizerStyle, a: com.kona.mediadownloader.playback.VizPack.Ambience, ver: Int) {
    val ctx = LocalContext.current
    val on = remember(ver, style) { VizStore.get(ctx, style, VizStore.AMB_ON) == 1f }
    @Composable fun switch(text: Int, value: Boolean, change: (Boolean) -> Unit) =
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(text), color = Glass.text, fontSize = 12.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
            GlassSwitch(value, change)
        }
    @Composable fun level(text: Int, id: String, def: Float) {
        val v = remember(ver, style) { VizStore.get(ctx, style, id) ?: def }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(stringResource(text), color = Glass.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(pct(v), color = Glass.textDim, fontSize = 12.sp)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            ThinSlider(v, { VizStore.set(ctx, style, id, it) }, Modifier.fillMaxWidth(), 0f..1f, solo = stringResource(text) to pct(v))
        }
    }
    switch(R.string.amb_title, on) { VizStore.set(ctx, style, VizStore.AMB_ON, if (it) 1f else null) }
    if (on) {
        if (a.rain != null) level(R.string.amb_rain, VizStore.AMB_RAIN, a.rainLevel)
        if (a.thunder.isNotEmpty()) level(R.string.amb_thunder, VizStore.AMB_THUNDER, a.thunderLevel)
        if (a.rain != null) switch(R.string.amb_duck, remember(ver, style) { VizStore.get(ctx, style, VizStore.AMB_DUCK) != 0f }) { VizStore.set(ctx, style, VizStore.AMB_DUCK, if (it) null else 0f) }
        Text(stringResource(R.string.amb_note), color = Glass.textDim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
    }
}

/** The controls of the current visualizer style, in a glass window over the picture. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VizControlsSheet(style: VisualizerStyle, onPickStyle: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val ver = rememberVizVersion()
    GlassSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(style.title(), color = Glass.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                GlassChip(stringResource(R.string.vp_change_style), false, onClick = onPickStyle)
            }
            Spacer(Modifier.height(8.dp))
            val off = com.kona.mediadownloader.rememberVisualizerOff()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip(stringResource(R.string.viz_show), !off) { com.kona.mediadownloader.playback.PlayerPrefs.setVisualizerOff(ctx, false) }
                GlassChip(stringResource(R.string.viz_cover_only), off) { com.kona.mediadownloader.playback.PlayerPrefs.setVisualizerOff(ctx, true) }
            }
            if (off) {
                Text(stringResource(R.string.viz_cover_only_note), color = Glass.textDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Spacer(Modifier.height(8.dp))
                // Styles whose "automatic" value changes all the time: no number is shown for it.
                val directed = style == VisualizerStyle.NEBULA_TRAVEL || style == VisualizerStyle.CONE_NEBULA_V2
                if (directed) {
                    Text(stringResource(R.string.vp_phenomenon), color = Glass.textDim, fontSize = 12.sp)
                    val phase = remember(ver) { VizStore.phase(ctx, style) }
                    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (listOf(null to "Auto", "drift" to "Drift", "warp" to "Warp", "corridor" to "Corridor", "vortex" to "Vortex", "exhale" to "Exhale") +
                            if (style == VisualizerStyle.CONE_NEBULA_V2) listOf("plane" to "Spectrum", "twin" to "Twin planes", "storm" to "Storm", "ink" to "Ink") else emptyList())
                            .forEach { (id, name) -> GlassChip(name, phase == id) { VizStore.setPhase(ctx, style, id) } }
                    }
                    if (style == VisualizerStyle.CONE_NEBULA_V2) {
                        val soft = remember(ver) { VizStore.get(ctx, style, "soft") == 1f }
                        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassChip(stringResource(R.string.vp_look_vivid), !soft) { VizStore.set(ctx, style, "soft", null) }
                            GlassChip(stringResource(R.string.vp_look_soft), soft) { VizStore.set(ctx, style, "soft", 1f) }
                        }
                    }
                }
                style.pack?.ambience?.let { AmbienceControls(style, it, ver) }
                CompositionLocalProvider(LocalLayoutDirection provides LocalLayoutDirection.current) {
                    vizParams(style).forEach { p ->
                        val stored = remember(ver, style) { VizStore.get(ctx, style, p.id) }
                        val value = stored ?: p.def
                        HorizontalDivider(color = Glass.line)
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.title(), color = Glass.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(if (stored == null && directed) "" else p.show(value), color = Glass.textDim, fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            GlassChip(stringResource(R.string.vp_auto), stored == null) { VizStore.set(ctx, style, p.id, null) }
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            ThinSlider(value, { VizStore.set(ctx, style, p.id, it) }, Modifier.fillMaxWidth(), p.min..p.max,
                                color = if (stored != null) Glass.accent2 else Glass.accent,
                                solo = p.title() to p.show(value))
                        }
                    }
                }
                HorizontalDivider(color = Glass.line, modifier = Modifier.padding(top = 6.dp))
                Text(stringResource(R.string.vp_overlay), color = Glass.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
                val mode = remember(ver) { VizStore.overlayMode(ctx) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassChip(stringResource(R.string.state_off), mode == 0) { VizStore.setOverlay(ctx, mode = 0) }
                    GlassChip(stringResource(R.string.vp_one_tone), mode == 1) { VizStore.setOverlay(ctx, mode = 1) }
                    GlassChip(stringResource(R.string.vp_two_tone), mode == 2) { VizStore.setOverlay(ctx, mode = 2) }
                }
                if (mode >= 1) Swatches(remember(ver) { VizStore.overlayColor(ctx, 0) }) { VizStore.setOverlay(ctx, c0 = it) }
                if (mode == 2) Swatches(remember(ver) { VizStore.overlayColor(ctx, 1) }) { VizStore.setOverlay(ctx, c1 = it) }
                if (mode >= 1) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ThinSlider(remember(ver) { VizStore.overlayStrength(ctx) }, { VizStore.setOverlay(ctx, strength = it) }, Modifier.fillMaxWidth(), 0.1f..0.9f,
                        solo = stringResource(R.string.vp_overlay) to pct(remember(ver) { VizStore.overlayStrength(ctx) }))
                }
                TextButton(onClick = { VizStore.reset(ctx, style) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.vp_reset_all), color = Glass.accent, fontSize = 13.sp)
                }
            }
        }
    }
}
