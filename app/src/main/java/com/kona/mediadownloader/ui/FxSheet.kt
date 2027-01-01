package com.kona.mediadownloader.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.WarningAmber
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.AudioEffects
import com.kona.mediadownloader.playback.AvSync
import com.kona.mediadownloader.playback.PlaybackHub
import com.kona.mediadownloader.playback.VideoFx
import com.kona.mediadownloader.playback.VideoFxState
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun Tabs(titles: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        titles.forEachIndexed { i, t -> GlassChip(stringResource(t), i == selected) { onSelect(i) } }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Glass.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        GlassSwitch(on, onChange)
    }
}


/** Compact "label  value" line with a slider; sliders run left to right also in Arabic. */
@Composable
private fun Line(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String,
    onChange: (Float) -> Unit, onDone: (() -> Unit)? = null, solo: Boolean = false,
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row {
            Text(label, color = Glass.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(text, color = Glass.textDim, fontSize = 12.sp)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            ThinSlider(value, onChange, Modifier.fillMaxWidth(), range, onDone = onDone, solo = if (solo) label to text else null)
        }
    }
}

private fun f1(v: Float) = String.format(Locale.US, "%.1f", v)
private fun f2(v: Float) = String.format(Locale.US, "%.2f", v)
private fun pct(v: Float) = "${(v * 100).roundToInt()}%"
private fun whole(v: Float) = "${v.roundToInt()}%"
private fun degrees(v: Float) = "${v.roundToInt()}°"

/** "Adjustments and effects": audio, video and synchronisation, like VLC's window. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun EffectsSheet(player: Player, onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    GlassSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            Tabs(listOf(R.string.fxt_audio, R.string.fxt_video, R.string.fxt_sync), tab) { tab = it }
            HorizontalDivider(color = Glass.line, modifier = Modifier.padding(vertical = 4.dp))
            // While timing is adjusted, the subtitles are shown above this window.
            val view = LocalView.current
            DisposableEffect(tab) { onDispose { SyncLift.topPx = null } }
            Column(Modifier.onGloballyPositioned {
                if (tab == 2) {
                    val loc = IntArray(2); view.getLocationOnScreen(loc)
                    SyncLift.topPx = (loc[1] + it.positionInRoot().y - 90 * view.resources.displayMetrics.density).roundToInt()
                }
            }.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                when (tab) {
                    0 -> AudioTab(player)
                    1 -> VideoTab()
                    else -> SyncTab()
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AudioTab(player: Player) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    val fx = PlaybackHub.effectsOrNull(LocalContext.current)
    val s by fx.state.collectAsState()
    val bands by fx.bands.collectAsState()
    Tabs(listOf(R.string.fxs_equalizer, R.string.fxs_compressor, R.string.fxs_spatializer, R.string.fxs_widener, R.string.fxs_advanced), sub) { sub = it }
    when (sub) {
        0 -> {
            val gains = fx.currentGains(s, bands)
            var hint by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassSwitch(s.enabled, { fx.setEnabled(it) })
                Spacer(Modifier.width(8.dp))
                GlassChip(stringResource(R.string.fx_two_pass), s.twoPass) { fx.setTwoPass(!s.twoPass) }
                Spacer(Modifier.width(6.dp))
                GlassKey(androidx.compose.material.icons.Icons.Filled.WarningAmber, stringResource(R.string.fx_two_pass_hint), { hint = !hint }, size = 26.dp, on = hint, tint = KonaColors.Warning)
                Spacer(Modifier.weight(1f))
                PresetDropdown(s.preset, s.enabled) { fx.selectPreset(it) }
            }
            if (s.twoPass || hint) Text(stringResource(R.string.fx_two_pass_hint), color = KonaColors.Warning, fontSize = 11.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Text(String.format(Locale.US, "%+.0f", s.preamp), color = Glass.text, fontSize = 10.sp, maxLines = 1)
                        VerticalBandSlider(s.preamp, -20f, 20f, s.enabled) { fx.setPreamp(it) }
                        Text(stringResource(R.string.fx_preamp_short), color = Glass.textDim, fontSize = 10.sp, maxLines = 1)
                    }
                    bands.centersHz.forEachIndexed { i, hz ->
                        val g = gains.getOrElse(i) { 0f }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(String.format(Locale.US, "%+.0f", g), color = Glass.text, fontSize = 10.sp, maxLines = 1)
                            VerticalBandSlider(g, bands.minDb, bands.maxDb, s.enabled) { fx.setBand(i, it) }
                            Text(if (hz >= 1000) "${hz / 1000}k" else "$hz", color = Glass.textDim, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
            // Bass, instruments / vocal, surround and volume wheels under the bars.
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                EffectKnob(stringResource(R.string.fx_k_bass), s.bass / 100f, "${s.bass}%", s.enabled, knob = 60.dp) { fx.setBass((it * 100).roundToInt()) }
                EffectKnob(
                    stringResource(R.string.fx_k_vocal), (s.vocal + 100) / 200f, if (s.vocal > 0) "+${s.vocal}" else "${s.vocal}", s.enabled, bipolar = true,
                    leftLabel = stringResource(R.string.fx_instruments), rightLabel = stringResource(R.string.fx_vocal), knob = 60.dp,
                ) { fx.setVocal((it * 200 - 100).roundToInt().let { v -> if (kotlin.math.abs(v) < 4) 0 else v }) }
                EffectKnob(stringResource(R.string.fx_k_surround), s.virtualizer / 100f, "${s.virtualizer}%", s.enabled, knob = 60.dp) { fx.setVirtualizer((it * 100).roundToInt()) }
                EffectKnob(stringResource(R.string.fx_k_boost), s.boostDb / AudioEffects.MAX_BOOST_DB, "+${s.boostDb.roundToInt()} dB", s.enabled, knob = 60.dp) {
                    fx.setBoost((it * AudioEffects.MAX_BOOST_DB).roundToInt().toFloat())
                }
            }
            if (s.boostDb > 6f) Text(stringResource(R.string.fx_boost_warning), color = KonaColors.Warning, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp))
        }
        1 -> {
            val c = s.comp
            Toggle(stringResource(R.string.fx_enable), c.enabled) { fx.setCompressor(c.copy(enabled = it)) }
            Line("RMS / peak", c.rmsPeak, 0f..1f, f2(c.rmsPeak), { fx.setCompressor(c.copy(rmsPeak = it)) })
            Line("Attack", c.attackMs, 1.5f..400f, "${c.attackMs.roundToInt()} ms", { fx.setCompressor(c.copy(attackMs = it)) })
            Line("Release", c.releaseMs, 2f..800f, "${c.releaseMs.roundToInt()} ms", { fx.setCompressor(c.copy(releaseMs = it)) })
            Line("Threshold", c.thresholdDb, -30f..0f, f1(c.thresholdDb) + " dB", { fx.setCompressor(c.copy(thresholdDb = it)) })
            Line("Ratio", c.ratio, 1f..20f, f1(c.ratio) + ":1", { fx.setCompressor(c.copy(ratio = it)) })
            Line("Knee radius", c.kneeDb, 1f..10f, f1(c.kneeDb) + " dB", { fx.setCompressor(c.copy(kneeDb = it)) })
            Line("Makeup gain", c.makeupDb, 0f..24f, f1(c.makeupDb) + " dB", { fx.setCompressor(c.copy(makeupDb = it)) })
        }
        2 -> {
            val c = s.space
            Toggle(stringResource(R.string.fx_enable), c.enabled) { fx.setSpatializer(c.copy(enabled = it)) }
            Line("Size", c.size, 0f..11f, f1(c.size), { fx.setSpatializer(c.copy(size = it)) })
            Line("Width", c.width, 0f..10f, f1(c.width), { fx.setSpatializer(c.copy(width = it)) })
            Line("Wet", c.wet, 0f..10f, f1(c.wet), { fx.setSpatializer(c.copy(wet = it)) })
            Line("Dry", c.dry, 0f..10f, f1(c.dry), { fx.setSpatializer(c.copy(dry = it)) })
            Line("Damp", c.damp, 0f..10f, f1(c.damp), { fx.setSpatializer(c.copy(damp = it)) })
        }
        3 -> {
            val c = s.widen
            Toggle(stringResource(R.string.fx_enable), c.enabled) { fx.setWidener(c.copy(enabled = it)) }
            Line("Delay time", c.delayMs, 1f..100f, f1(c.delayMs) + " ms", { fx.setWidener(c.copy(delayMs = it)) })
            Line("Feedback gain", c.feedback, 0f..0.9f, f2(c.feedback), { fx.setWidener(c.copy(feedback = it)) })
            Line("Crossfeed", c.crossfeed, 0f..0.8f, f2(c.crossfeed), { fx.setWidener(c.copy(crossfeed = it)) })
            Line("Dry mix", c.dryMix, 0f..1f, f2(c.dryMix), { fx.setWidener(c.copy(dryMix = it)) })
        }
        else -> {
            var pitch by remember { mutableFloatStateOf(player.playbackParameters.pitch) }
            Line(stringResource(R.string.pitch_label), pitch, 0.5f..2f, f2(pitch), {
                pitch = (it * 20).roundToInt() / 20f
                player.playbackParameters = PlaybackParameters(player.playbackParameters.speed, pitch)
            })
        }
    }
    TextButton(onClick = { fx.reset() }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.fx_reset), color = Glass.accent, fontSize = 13.sp)
    }
}

/** A video slider: the picture follows the finger; the value is stored when it lifts. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VLine(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String,
    apply: (VideoFxState, Float) -> VideoFxState,
) {
    val ctx = LocalContext.current
    var local by remember { mutableFloatStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value, dragging) { if (!dragging) local = value }
    Line(label, local, range, show(local), { v -> dragging = true; local = v; VideoFx.update(ctx, final = false) { apply(it, v) } }, { VideoFx.update(ctx) { apply(it, local) }; dragging = false }, solo = true)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoTab() {
    val ctx = LocalContext.current
    var sub by rememberSaveable { mutableIntStateOf(0) }
    remember { VideoFx.load(ctx) }
    val v by VideoFx.state.collectAsState()
    fun set(t: (VideoFxState) -> VideoFxState) = VideoFx.update(ctx, transform = t)
    Tabs(listOf(R.string.fxv_essential, R.string.fxv_crop, R.string.fxv_colors, R.string.fxv_geometry, R.string.fxv_overlay, R.string.fxs_advanced), sub) { sub = it }
    when (sub) {
        0 -> {
            Toggle(stringResource(R.string.fxv_adjust), v.adjust) { on -> set { it.copy(adjust = on) } }
            VLine(stringResource(R.string.fxv_hue), v.hue, -180f..180f, ::degrees) { s, x -> s.copy(hue = x, adjust = true) }
            VLine(stringResource(R.string.vp_brightness), v.brightness, -0.8f..0.8f, ::f2) { s, x -> s.copy(brightness = x, adjust = true) }
            VLine(stringResource(R.string.fxv_contrast), v.contrast, -0.8f..0.8f, ::f2) { s, x -> s.copy(contrast = x, adjust = true) }
            VLine(stringResource(R.string.fxv_saturation), v.saturation, -100f..100f, { "${it.roundToInt()}" }) { s, x -> s.copy(saturation = x, adjust = true) }
            VLine("Gamma", v.gamma, 0.2f..3f, ::f2) { s, x -> s.copy(gamma = x, adjust = true) }
            VLine(stringResource(R.string.fxv_sharpen), v.sharpen, 0f..2f, ::f2) { s, x -> s.copy(sharpen = x, adjust = true) }
            VLine(stringResource(R.string.fxv_deband), v.deband, 0f..1f, ::pct) { s, x -> s.copy(deband = x, adjust = true) }
            VLine(stringResource(R.string.fxv_grain), v.grain, 0f..1f, ::pct) { s, x -> s.copy(grain = x, adjust = true) }
        }
        1 -> {
            VLine(stringResource(R.string.fxv_top), v.cropTop, 0f..45f, ::whole) { s, x -> s.copy(cropTop = x) }
            VLine(stringResource(R.string.fxv_bottom), v.cropBottom, 0f..45f, ::whole) { s, x -> s.copy(cropBottom = x) }
            VLine(stringResource(R.string.fxv_left), v.cropLeft, 0f..45f, ::whole) { s, x -> s.copy(cropLeft = x) }
            VLine(stringResource(R.string.fxv_right), v.cropRight, 0f..45f, ::whole) { s, x -> s.copy(cropRight = x) }
        }
        2 -> {
            Toggle(stringResource(R.string.fxv_grayscale), v.grayscale) { on -> set { it.copy(grayscale = on) } }
            Toggle(stringResource(R.string.fxv_negative), v.invert) { on -> set { it.copy(invert = on) } }
            VLine("Sepia", v.sepia, 0f..1f, ::pct) { s, x -> s.copy(sepia = x) }
            VLine(stringResource(R.string.fxv_posterize), v.posterize.toFloat(), 0f..16f, { if (it < 2f) "—" else "${it.roundToInt()}" }) { s, x ->
                s.copy(posterize = if (x < 2f) 0 else x.roundToInt())
            }
            Toggle(stringResource(R.string.fxv_keep_color), v.keepColor) { on -> set { it.copy(keepColor = on) } }
            if (v.keepColor) VLine(stringResource(R.string.fxv_hue), v.keepHue, 0f..360f, ::degrees) { s, x -> s.copy(keepHue = x) }
        }
        3 -> {
            VLine(stringResource(R.string.fxv_rotate), v.rotation, -180f..180f, ::degrees) { s, x -> s.copy(rotation = x.roundToInt().toFloat()) }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 90, 180, -90).forEach { a -> GlassChip("$a°", v.rotation.roundToInt() == a) { set { it.copy(rotation = a.toFloat()) } } }
            }
            VLine(stringResource(R.string.fxv_zoom), v.zoom, 1f..3f, { "×" + f2(it) }) { s, x -> s.copy(zoom = x) }
            Toggle(stringResource(R.string.fxv_flip_h), v.flipH) { on -> set { it.copy(flipH = on) } }
            Toggle(stringResource(R.string.fxv_flip_v), v.flipV) { on -> set { it.copy(flipV = on) } }
        }
        4 -> OverlayTab(v)
        else -> {
            VLine(stringResource(R.string.fxv_blur), v.blur, 0f..1f, ::pct) { s, x -> s.copy(blur = x) }
            VLine(stringResource(R.string.fxv_vignette), v.vignette, 0f..1f, ::pct) { s, x -> s.copy(vignette = x) }
            VLine(stringResource(R.string.fxv_waves), v.waves, 0f..1f, ::pct) { s, x -> s.copy(waves = x) }
            Toggle(stringResource(R.string.fxv_psychedelic), v.psychedelic) { on -> set { it.copy(psychedelic = on) } }
            Toggle(stringResource(R.string.fxv_mirror), v.mirror) { on -> set { it.copy(mirror = on) } }
        }
    }
    TextButton(onClick = { VideoFx.reset(ctx) }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.fx_reset), color = Glass.accent, fontSize = 13.sp)
    }
}

/** Text, logo and logo erase. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun OverlayTab(v: VideoFxState) {
    val ctx = LocalContext.current
    fun set(t: (VideoFxState) -> VideoFxState) = VideoFx.update(ctx, transform = t)
    var text by remember { mutableStateOf(v.text) }
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it.take(80) }, singleLine = true, label = { Text(stringResource(R.string.fxv_text)) }, modifier = Modifier.weight(1f))
        TextButton(onClick = { set { it.copy(text = text.trim()) } }) { Text(stringResource(android.R.string.ok), color = Glass.accent) }
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("↖" to 0, "↗" to 3, "◎" to 4, "↙" to 2, "↘" to 1).forEach { (n, i) -> GlassChip(n, v.textPos == i) { set { it.copy(textPos = i) } } }
    }
    VLine(stringResource(R.string.vp_size), v.textSize.toFloat(), 14f..60f, { "${it.roundToInt()}" }) { s, x -> s.copy(textSize = x.roundToInt()) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VizStore.SWATCHES.forEach { c ->
            Box(Modifier.size(26.dp).clip(CircleShape).background(Color(c)).clickable { set { it.copy(textColor = c) } })
        }
    }
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            ctx.filesDir.listFiles { x -> x.name.startsWith("video_logo_") }?.forEach { it.delete() }
            val f = java.io.File(ctx.filesDir, "video_logo_${System.currentTimeMillis()}.img")
            ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            set { it.copy(logo = f.absolutePath) }
        }
    }
    HorizontalDivider(color = Glass.line, modifier = Modifier.padding(vertical = 6.dp))
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlassChip(stringResource(R.string.fxv_add_logo), v.logo.isNotEmpty()) { pickLogo.launch(arrayOf("image/*")) }
        if (v.logo.isNotEmpty()) GlassChip(stringResource(R.string.fxv_remove_logo), false) { set { it.copy(logo = "") } }
    }
    if (v.logo.isNotEmpty()) {
        VLine(stringResource(R.string.fxv_left), v.logoLeft, 0f..90f, ::whole) { s, x -> s.copy(logoLeft = x) }
        VLine(stringResource(R.string.fxv_top), v.logoTop, 0f..90f, ::whole) { s, x -> s.copy(logoTop = x) }
        VLine(stringResource(R.string.fxv_opacity), v.logoOpacity, 0f..1f, ::pct) { s, x -> s.copy(logoOpacity = x) }
    }
    Toggle(stringResource(R.string.fxv_erase_logo), v.erase) { on -> set { it.copy(erase = on) } }
    if (v.erase) {
        VLine(stringResource(R.string.fxv_left), v.eraseLeft, 0f..95f, ::whole) { s, x -> s.copy(eraseLeft = x) }
        VLine(stringResource(R.string.fxv_top), v.eraseTop, 0f..95f, ::whole) { s, x -> s.copy(eraseTop = x) }
        VLine(stringResource(R.string.fxv_width), v.eraseWidth, 3f..60f, ::whole) { s, x -> s.copy(eraseWidth = x) }
        VLine(stringResource(R.string.fxv_height), v.eraseHeight, 3f..60f, ::whole) { s, x -> s.copy(eraseHeight = x) }
    }
}

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Glass.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip("−", false, onClick = minus)
                Text(value, color = Glass.text, fontSize = 13.sp, modifier = Modifier.width(72.dp), textAlign = TextAlign.Center)
                GlassChip("+", false, onClick = plus)
            }
        }
    }
}

/** Audio / subtitle synchronisation. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SyncTab() {
    var audio by remember { mutableFloatStateOf(AvSync.audioDelayUs / 1_000_000f) }
    val delay by PlaybackHub.subtitleDelayMs.collectAsState()
    val speed by PlaybackHub.subtitleSpeed.collectAsState()
    fun setAudio(v: Float) { audio = (v * 20).roundToInt() / 20f; AvSync.audioDelayUs = (audio * 1_000_000f).toLong() }
    Stepper(stringResource(R.string.sync_audio), String.format(Locale.US, "%+.2f s", audio), { setAudio(audio - 0.05f) }, { setAudio(audio + 0.05f) })
    HorizontalDivider(color = Glass.line)
    Stepper(
        stringResource(R.string.sync_subtitle), String.format(Locale.US, "%+.1f s", delay / 1000f),
        { PlaybackHub.setSubtitleSync(delay - 500, speed) }, { PlaybackHub.setSubtitleSync(delay + 500, speed) },
    )
    Stepper(
        stringResource(R.string.sync_sub_speed), String.format(Locale.US, "%.3f", speed),
        { PlaybackHub.setSubtitleSync(delay, (speed - 0.001f).coerceAtLeast(0.5f)) },
        { PlaybackHub.setSubtitleSync(delay, (speed + 0.001f).coerceAtMost(1.5f)) },
    )
    Text(stringResource(R.string.sync_note), color = Glass.textDim, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
    TextButton(onClick = { setAudio(0f); PlaybackHub.setSubtitleSync(0, 1f) }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.fx_reset), color = Glass.accent, fontSize = 13.sp)
    }
}
