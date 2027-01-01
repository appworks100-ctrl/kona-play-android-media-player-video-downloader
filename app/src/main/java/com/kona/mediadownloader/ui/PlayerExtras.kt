package com.kona.mediadownloader.ui

import androidx.compose.material.icons.filled.Cast
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import com.kona.mediadownloader.playback.AudioEffects
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.kona.mediadownloader.R
import com.kona.mediadownloader.title
import com.kona.mediadownloader.playback.EqPresets
import com.kona.mediadownloader.playback.PlaybackHub
import com.kona.mediadownloader.playback.PlayerPrefs
import com.kona.mediadownloader.playback.SleepTimer
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Which extra sheet the player shows. */
enum class PlayerSheet { NONE, MENU, EFFECTS, SLEEP, SPEED, TRACKS, QUEUE, DEVICES }

@Composable
internal fun SheetTitle(text: String) = Text(
    text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Glass.text,
    modifier = Modifier.padding(horizontal = KonaSpacing.md, vertical = KonaSpacing.xs)
)

@Composable
private fun SectionLabel(text: String) = Text(
    text, fontSize = 12.sp, color = Glass.textDim,
    modifier = Modifier.padding(start = KonaSpacing.md, end = KonaSpacing.md, top = KonaSpacing.sm, bottom = 4.dp)
)

/** Sliders always run left-to-right (low → high), also in Arabic. */
@Composable
private fun Ltr(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
private fun MenuRow(icon: ImageVector, title: String, value: String? = null, highlighted: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (highlighted) Glass.accent else Glass.text, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 13.sp, lineHeight = 16.sp, color = Glass.text, modifier = Modifier.weight(1f))
        if (value != null) Text(value, fontSize = 12.sp, lineHeight = 15.sp, color = if (highlighted) Glass.accent else Glass.textDim)
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, note: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.heightIn(min = 36.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (checked) Glass.accent else Glass.text, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 13.sp, lineHeight = 16.sp, color = Glass.text)
            if (note != null) Text(note, fontSize = 10.sp, lineHeight = 13.sp, color = Glass.textDim)
        }
        GlassSwitch(checked, null)
    }
}

private fun speedText(s: Float) = String.format(Locale.US, "%.2f", s).trimEnd('0').trimEnd('.') + "x"

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
fun orientationLabel(value: String, video: Boolean = false): String = stringResource(
    if (video && value == PlayerPrefs.ORIENT_AUTO) R.string.orient_follow else when (value) {
        PlayerPrefs.ORIENT_LANDSCAPE -> R.string.orient_landscape
        PlayerPrefs.ORIENT_AUTO -> R.string.orient_auto
        else -> R.string.orient_portrait
    }
)

/** "More" menu of the player: every extra feature in one list. */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMenuSheet(
    player: Player,
    canPip: Boolean,
    onOpen: (PlayerSheet) -> Unit,
    onPip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sleep by PlaybackHub.sleep.collectAsState()
    val ab by PlaybackHub.ab.collectAsState()
    val live by PlaybackHub.live.collectAsState()
    val fx by PlaybackHub.effectsOrNull(LocalContext.current).state.collectAsState()
    var shuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeat by remember { mutableIntStateOf(player.repeatMode) }
    var sleepLeft by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sleep) { while (sleep is SleepTimer.At) { sleepLeft = PlaybackHub.sleepLeftMs() ?: 0; delay(1000) } }

    GlassSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())) {
            MenuRow(Icons.Filled.Equalizer, stringResource(R.string.fx_title),
                if (fx.enabled) stringResource(R.string.state_on) else stringResource(R.string.state_off), fx.enabled) { onOpen(PlayerSheet.EFFECTS) }
            MenuRow(Icons.Filled.Cast, stringResource(R.string.near_title)) { onOpen(PlayerSheet.DEVICES) }
            MenuRow(Icons.Filled.Bedtime, stringResource(R.string.sleep_title),
                when (sleep) {
                    is SleepTimer.At -> clock(sleepLeft)
                    SleepTimer.EndOfItem -> stringResource(R.string.sleep_end_of_item)
                    else -> stringResource(R.string.state_off)
                }, sleep != SleepTimer.Off) { onOpen(PlayerSheet.SLEEP) }
            if (!live) MenuRow(Icons.Filled.Speed, stringResource(R.string.speed_pitch_title), speedText(player.playbackParameters.speed),
                player.playbackParameters.speed != 1f || player.playbackParameters.pitch != 1f) { onOpen(PlayerSheet.SPEED) }
            MenuRow(Icons.Filled.ClosedCaption, stringResource(R.string.tracks_title)) { onOpen(PlayerSheet.TRACKS) }
            if (player.mediaItemCount > 1) MenuRow(Icons.Filled.MusicNote, stringResource(R.string.up_next), player.mediaItemCount.toString()) { onOpen(PlayerSheet.QUEUE) }
            HorizontalDivider(color = Glass.line)
            if (!live) MenuRow(
                Icons.Filled.SyncAlt, stringResource(R.string.ab_title),
                when {
                    ab == null -> stringResource(R.string.ab_set_a)
                    ab?.bMs == null -> stringResource(R.string.ab_set_b, clock(ab!!.aMs))
                    else -> "${clock(ab!!.aMs)} – ${clock(ab!!.bMs!!)}"
                }, ab != null,
            ) { PlaybackHub.cycleAb() }
            MenuRow(Icons.Filled.Shuffle, stringResource(R.string.player_shuffle),
                if (shuffle) stringResource(R.string.state_on) else stringResource(R.string.state_off), shuffle) {
                player.shuffleModeEnabled = !player.shuffleModeEnabled; shuffle = player.shuffleModeEnabled
            }
            MenuRow(if (repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, stringResource(R.string.player_repeat),
                when (repeat) {
                    Player.REPEAT_MODE_ONE -> stringResource(R.string.repeat_one)
                    Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_all)
                    else -> stringResource(R.string.state_off)
                }, repeat != Player.REPEAT_MODE_OFF) {
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                repeat = player.repeatMode
            }
            if (canPip) MenuRow(Icons.Filled.PictureInPictureAlt, stringResource(R.string.pip_title)) { onPip() }
            val ctx = LocalContext.current
            // Video has its own choice, so the one for sound stays as it is.
            val video = com.kona.mediadownloader.PlaybackPositions.isVideo(player) == true
            var orient by remember(video) { mutableStateOf(PlayerPrefs.orientation(ctx, video)) }
            MenuRow(Icons.Filled.ScreenLockRotation, stringResource(if (video) R.string.set_video_orientation else R.string.orient_title), orientationLabel(orient, video), orient != PlayerPrefs.ORIENT_AUTO) {
                orient = PlayerPrefs.next(orient)
                PlayerPrefs.setOrientation(ctx, orient, video)
                (ctx as? android.app.Activity)?.let { PlayerPrefs.applyPlayerOrientation(it, video) }
            }
            HorizontalDivider(color = Glass.line)
            var bgVideo by remember { mutableStateOf(PlayerPrefs.backgroundVideoAudio(ctx)) }
            var ambient by remember { mutableStateOf(PlayerPrefs.ambientSpectrum(ctx)) }
            ToggleRow(Icons.Filled.Headphones, stringResource(R.string.setting_bg_video_audio), null, bgVideo) {
                bgVideo = it; PlayerPrefs.setBackgroundVideoAudio(ctx, it)
            }
            ToggleRow(Icons.Filled.DarkMode, stringResource(R.string.ambient_title), stringResource(R.string.ambient_note), ambient) {
                ambient = it; PlayerPrefs.setAmbientSpectrum(ctx, it)
            }
            val viz = com.kona.mediadownloader.rememberVisualizerStyle()
            var vizPick by remember { mutableStateOf(false) }
            MenuRow(Icons.Filled.GraphicEq, stringResource(R.string.viz_title), viz.title(), true) { vizPick = true }
            if (vizPick) VisualizerPickerDialog(viz, onPick = {
                PlayerPrefs.setVisualizer(ctx, it); vizPick = false
            }, onDismiss = { vizPick = false })
            var coverOnly by remember { mutableStateOf(PlayerPrefs.visualizerOff(ctx)) }
            ToggleRow(Icons.Filled.Image, stringResource(R.string.viz_cover_only), null, coverOnly) {
                coverOnly = it; PlayerPrefs.setVisualizerOff(ctx, it)
            }
            Spacer(Modifier.height(KonaSpacing.md))
        }
    }
}

/** Preset picker as a compact drop-down list. */
@Composable
internal fun PresetDropdown(selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Glass.button).clickable { open = true }
                .padding(start = 11.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (selected == "custom") stringResource(R.string.eq_preset_custom) else presetLabel(selected),
                color = if (enabled) Glass.accent else Glass.textDim, fontSize = 12.sp, maxLines = 1,
            )
            Icon(Icons.Filled.ArrowDropDown, null, tint = Glass.textDim, modifier = Modifier.size(20.dp))
        }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            EqPresets.allIds.forEach { id ->
                DropdownMenuItem(
                    text = { Text(presetLabel(id), color = if (id == selected) Glass.accent else Glass.text) },
                    trailingIcon = { if (id == selected) Icon(Icons.Filled.Check, null, tint = Glass.accent) },
                    onClick = { open = false; onSelect(id) },
                )
            }
        }
    }
}

/** A tall equaliser column: drag or tap to set the band gain; 0 dB sits in the middle. */
@Composable
internal fun VerticalBandSlider(value: Float, min: Float, max: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val accent = Glass.accent
    val accent2 = Glass.accent
    val track = Color(0x33FFFFFF)
    val current = androidx.compose.runtime.rememberUpdatedState(onChange)
    fun valueAt(y: Float, h: Float) = (max - (y / h).coerceIn(0f, 1f) * (max - min))
    androidx.compose.foundation.Canvas(
        Modifier.width(26.dp).height(130.dp)
            .pointerInput(min, max) {
                detectTapGestures { current.value(valueAt(it.y, size.height.toFloat())) }
            }
            .pointerInput(min, max) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    current.value(valueAt(change.position.y, size.height.toFloat()))
                }
            }
    ) {
        val cx = size.width / 2
        val w = 3.dp.toPx()
        val frac = { v: Float -> 1f - (v - min) / (max - min) }
        val zeroY = size.height * frac(0f)
        val y = size.height * frac(value.coerceIn(min, max))
        drawLine(track, androidx.compose.ui.geometry.Offset(cx, 0f), androidx.compose.ui.geometry.Offset(cx, size.height), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(track.copy(alpha = 0.9f), androidx.compose.ui.geometry.Offset(cx - 10.dp.toPx(), zeroY), androidx.compose.ui.geometry.Offset(cx + 10.dp.toPx(), zeroY), 1.dp.toPx())
        val a = if (enabled) 1f else 0.35f
        drawLine(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(accent2.copy(alpha = a), accent.copy(alpha = a))),
            androidx.compose.ui.geometry.Offset(cx, zeroY), androidx.compose.ui.geometry.Offset(cx, y), w, cap = androidx.compose.ui.graphics.StrokeCap.Round
        )
        drawCircle(androidx.compose.ui.graphics.Color.White.copy(alpha = a), radius = 6.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, y))
    }
}

/**
 * A rotary control with a 270 degree sweep. Drag around the knob (or tap a point on the ring) to set it.
 * [value] is 0..1; a [bipolar] knob is centred at 0.5 and lights the arc from the top.
 */
@Composable
internal fun EffectKnob(
    label: String, value: Float, valueText: String, enabled: Boolean, bipolar: Boolean = false,
    leftLabel: String? = null, rightLabel: String? = null, knob: androidx.compose.ui.unit.Dp = 124.dp, onChange: (Float) -> Unit,
) {
    val accent = Glass.accent
    val accent2 = Glass.accent
    val track = Color(0xFF3A3D50)
    val face = Color(0xFF2A2C3E)
    val current = androidx.compose.runtime.rememberUpdatedState(onChange)
    val start = 135f
    val sweep = 270f
    fun valueAt(p: androidx.compose.ui.geometry.Offset, w: Float, h: Float): Float? {
        val dx = p.x - w / 2; val dy = p.y - h / 2
        if (dx * dx + dy * dy < (w * 0.12f) * (w * 0.12f)) return null
        var a = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
        a = ((a - start) % 360f + 360f) % 360f
        if (a > sweep) return if (a < sweep + 45f) 1f else 0f
        return a / sweep
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(knob + 16.dp)) {
        Text(label, color = Glass.textDim, fontSize = 11.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        androidx.compose.foundation.Canvas(
            Modifier.size(knob)
                .pointerInput(Unit) { detectTapGestures { p -> valueAt(p, size.width.toFloat(), size.height.toFloat())?.let { current.value(it) } } }
                .pointerInput(Unit) {
                    detectDragGestures(onDrag = { change: androidx.compose.ui.input.pointer.PointerInputChange, _: androidx.compose.ui.geometry.Offset ->
                        change.consume()
                        valueAt(change.position, size.width.toFloat(), size.height.toFloat())?.let { current.value(it) }
                    })
                }
        ) {
            val a = if (enabled) 1f else 0.4f
            val v = value.coerceIn(0f, 1f)
            val c = center
            val ringR = size.minDimension / 2 - 8.dp.toPx()
            val stroke = 4.dp.toPx()
            val tl = androidx.compose.ui.geometry.Offset(c.x - ringR, c.y - ringR)
            val arcSize = androidx.compose.ui.geometry.Size(ringR * 2, ringR * 2)
            val cap = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            // Tick dots around the ring.
            for (i in 0..10) {
                val ang = Math.toRadians((start + sweep * i / 10f).toDouble())
                val r = ringR + 5.5f.dp.toPx()
                val on = if (bipolar) (i / 10f - 0.5f) * (v - 0.5f) > 0 && kotlin.math.abs(i / 10f - 0.5f) <= kotlin.math.abs(v - 0.5f) + 0.001f
                         else i / 10f <= v + 0.001f && v > 0f
                drawCircle(
                    (if (on) accent2 else track).copy(alpha = a), radius = if (on) 2.6f.dp.toPx() else 2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(c.x + r * kotlin.math.cos(ang).toFloat(), c.y + r * kotlin.math.sin(ang).toFloat())
                )
            }
            drawArc(track, start, sweep, false, tl, arcSize, style = cap)
            val brush = androidx.compose.ui.graphics.Brush.sweepGradient(listOf(accent2.copy(alpha = a), accent.copy(alpha = a), accent2.copy(alpha = a)), c)
            if (bipolar) {
                val mid = start + sweep / 2
                drawArc(brush, mid, sweep * (v - 0.5f), false, tl, arcSize, style = cap)
            } else if (v > 0f) drawArc(brush, start, sweep * v, false, tl, arcSize, style = cap)
            // Knob face with a soft highlight and an indicator dot.
            val faceR = ringR - 8.dp.toPx()
            drawCircle(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f), faceR + 2.dp.toPx(), androidx.compose.ui.geometry.Offset(c.x, c.y + 3.dp.toPx()))
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(listOf(face.copy(alpha = 1f), track), androidx.compose.ui.geometry.Offset(c.x - faceR * 0.3f, c.y - faceR * 0.4f), faceR * 1.6f),
                faceR, c
            )
            val ang = Math.toRadians((start + sweep * v).toDouble())
            val dr = faceR * 0.68f
            drawCircle(accent.copy(alpha = a), 4.5f.dp.toPx(), androidx.compose.ui.geometry.Offset(c.x + dr * kotlin.math.cos(ang).toFloat(), c.y + dr * kotlin.math.sin(ang).toFloat()))
        }
        if (leftLabel != null && rightLabel != null) Ltr {
            // The knob's low end is always on the left, so its end labels are too.
            Row(Modifier.width(knob + 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(leftLabel, color = Glass.textDim, fontSize = 10.sp, maxLines = 1)
                Text(rightLabel, color = Glass.textDim, fontSize = 10.sp, maxLines = 1)
            }
        }
        Text(valueText, color = Glass.text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun EffectSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) {
        Row {
            Text(label, color = Glass.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = Glass.textDim, fontSize = 12.sp)
        }
        Ltr { ThinSlider(value, onChange, Modifier.fillMaxWidth(), range) }
    }
}

@Composable
internal fun presetLabel(id: String): String = when (id) {
    "flat" -> stringResource(R.string.eq_preset_flat)
    "bass" -> stringResource(R.string.eq_preset_bass)
    "treble" -> stringResource(R.string.eq_preset_treble)
    "vocal" -> stringResource(R.string.eq_preset_vocal)
    "pop" -> stringResource(R.string.eq_preset_pop)
    "rock" -> stringResource(R.string.eq_preset_rock)
    "jazz" -> stringResource(R.string.eq_preset_jazz)
    "classical" -> stringResource(R.string.eq_preset_classical)
    "electronic" -> stringResource(R.string.eq_preset_electronic)
    "hiphop" -> stringResource(R.string.eq_preset_hiphop)
    "acoustic" -> stringResource(R.string.eq_preset_acoustic)
    "spoken" -> stringResource(R.string.eq_preset_spoken)
    "car" -> stringResource(R.string.eq_preset_car)
    "night" -> stringResource(R.string.eq_preset_night)
    else -> vlcNames[id] ?: stringResource(R.string.eq_preset_custom)
}

private val vlcNames = mapOf(
    "vlc_club" to "Club", "vlc_dance" to "Dance", "vlc_fullbass" to "Full bass", "vlc_fullbasstreble" to "Full bass and treble",
    "vlc_fulltreble" to "Full treble", "vlc_headphones" to "Headphones", "vlc_largehall" to "Large hall", "vlc_live" to "Live",
    "vlc_party" to "Party", "vlc_reggae" to "Reggae", "vlc_ska" to "Ska", "vlc_soft" to "Soft", "vlc_softrock" to "Soft rock", "vlc_techno" to "Techno",
)

/** Sleep timer: minutes, end of the current item, extend or cancel. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val sleep by PlaybackHub.sleep.collectAsState()
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sleep) { while (sleep is SleepTimer.At) { left = PlaybackHub.sleepLeftMs() ?: 0; delay(500) } }
    GlassSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            SheetTitle(stringResource(R.string.sleep_title))
            when (sleep) {
                is SleepTimer.At -> Text(stringResource(R.string.sleep_stops_in, clock(left)), color = Glass.accent,
                    style = androidx.compose.ui.text.TextStyle(fontFamily = ThinFont, fontWeight = FontWeight.Light, fontSize = 22.sp), modifier = Modifier.padding(horizontal = KonaSpacing.md))
                SleepTimer.EndOfItem -> Text(stringResource(R.string.sleep_end_of_item), color = Glass.accent,
                    style = androidx.compose.ui.text.TextStyle(fontSize = 13.sp), modifier = Modifier.padding(horizontal = KonaSpacing.md))
                else -> {}
            }
            FlowRow(Modifier.padding(KonaSpacing.md), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20, 30, 45, 60, 90, 120).forEach { m ->
                    GlassChip(stringResource(R.string.minutes_n, m), false) { PlaybackHub.startSleep(m); onDismiss() }
                }
                GlassChip(stringResource(R.string.sleep_end_of_item), sleep == SleepTimer.EndOfItem) { PlaybackHub.sleepAtEndOfItem(); onDismiss() }
            }
            if (sleep != SleepTimer.Off) Row(Modifier.padding(horizontal = KonaSpacing.xs)) {
                if (sleep is SleepTimer.At) TextButton(onClick = { PlaybackHub.extendSleep(5) }) { Text(stringResource(R.string.sleep_plus5), color = Glass.accent, fontSize = 13.sp) }
                TextButton(onClick = { PlaybackHub.cancelSleep(); onDismiss() }) { Text(stringResource(R.string.sleep_cancel), color = KonaColors.Error, fontSize = 13.sp) }
            }
            Text(stringResource(R.string.sleep_fade_note), color = Glass.textDim, fontSize = 11.sp, lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = KonaSpacing.md))
            Spacer(Modifier.height(KonaSpacing.md))
        }
    }
}

/** Speed (0.25x – 3x) and pitch. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SpeedPitchSheet(player: Player, onDismiss: () -> Unit) {
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var pitch by remember { mutableFloatStateOf(player.playbackParameters.pitch) }
    fun apply() { player.playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch) }
    GlassSheet(onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            SheetTitle(stringResource(R.string.speed_pitch_title))
            FlowRow(Modifier.padding(horizontal = KonaSpacing.md), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { v ->
                    GlassChip(speedText(v), kotlin.math.abs(speed - v) < 0.01f) { speed = v; apply() }
                }
            }
            EffectSlider(stringResource(R.string.speed_label), speed, 0.25f..3f, speedText(speed)) { speed = (it * 20).roundToInt() / 20f; apply() }
            EffectSlider(stringResource(R.string.pitch_label), pitch, 0.5f..2f, String.format(Locale.US, "%.2f", pitch)) { pitch = (it * 20).roundToInt() / 20f; apply() }
            TextButton(onClick = { speed = 1f; pitch = 1f; apply() }, modifier = Modifier.padding(horizontal = KonaSpacing.xs)) {
                Text(stringResource(R.string.fx_reset), color = Glass.accent, fontSize = 13.sp)
            }
            Spacer(Modifier.height(KonaSpacing.md))
        }
    }
}

/** Audio track and subtitle choice, plus loading a subtitle file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TracksSheet(player: Player, onLoadSubtitle: () -> Unit, onDismiss: () -> Unit) {
    var tracks by remember { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onTracksChanged(t: Tracks) { tracks = t } }
        player.addListener(l); onDispose { player.removeListener(l) }
    }
    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val textOff = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || text.none { it.isSelected }

    GlassSheet(onDismiss) {
        LazyColumn(Modifier.navigationBarsPadding()) {
            item { SheetTitle(stringResource(R.string.tracks_title)) }
            item { SectionLabel(stringResource(R.string.tracks_audio)) }
            if (audio.isEmpty()) item { TrackRow(Icons.Filled.Audiotrack, stringResource(R.string.tracks_default), true) {} }
            audio.forEach { g ->
                for (i in 0 until g.length) {
                    item {
                        TrackRow(Icons.Filled.Audiotrack, trackName(g.getTrackFormat(i), i), g.isTrackSelected(i)) {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                        }
                    }
                }
            }
            item { SectionLabel(stringResource(R.string.tracks_subtitles)) }
            item {
                TrackRow(Icons.Filled.Close, stringResource(R.string.tracks_off), textOff) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                }
            }
            text.forEach { g ->
                for (i in 0 until g.length) {
                    item {
                        TrackRow(Icons.Filled.ClosedCaption, trackName(g.getTrackFormat(i), i), !textOff && g.isTrackSelected(i)) {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                        }
                    }
                }
            }
            item { TrackRow(Icons.Filled.UploadFile, stringResource(R.string.tracks_load_subtitle), false) { onLoadSubtitle() } }
            item { Spacer(Modifier.height(KonaSpacing.md)) }
        }
    }
}

@Composable
private fun trackName(f: androidx.media3.common.Format, i: Int): String {
    val lang = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } }
    val extra = listOfNotNull(
        f.label,
        if (f.channelCount > 0) "${f.channelCount}ch" else null,
        f.sampleMimeType?.substringAfter('/')?.uppercase(),
    )
    return listOfNotNull(lang).plus(extra).distinct().joinToString(" · ").ifBlank { stringResource(R.string.tracks_track_n, i + 1) }
}

@Composable
private fun TrackRow(icon: ImageVector, title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .background(if (selected) Glass.active.copy(alpha = 0.16f) else Color.Transparent)
            .padding(horizontal = KonaSpacing.md, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Glass.accent else Glass.text, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(KonaSpacing.md))
        Text(title, color = if (selected) Glass.accent else Glass.text, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Filled.Check, null, tint = Glass.accent, modifier = Modifier.size(17.dp))
    }
}

