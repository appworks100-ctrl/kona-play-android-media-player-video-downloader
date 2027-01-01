package com.kona.mediadownloader.ui

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The app's own volume bar, shown instead of the phone's one while a KONA Play screen is open. */
object VolumeHud {
    var level by mutableFloatStateOf(0f)
        private set
    var visible by mutableStateOf(false)
    /** Changes on every key press, so the bar stays while the volume is being changed. */
    var tick by mutableIntStateOf(0)
        private set

    private fun audio(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    /** Handles the hardware volume keys; false leaves the key to the phone (for example during a call). */
    fun onKey(ctx: Context, keyCode: Int): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val a = audio(ctx) ?: return false
        if (a.mode != AudioManager.MODE_NORMAL) return false
        val up = keyCode == KeyEvent.KEYCODE_VOLUME_UP
        val stream = AudioManager.STREAM_MUSIC
        val before = a.getStreamVolume(stream)
        val dir = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        a.adjustStreamVolume(stream, dir, 0)
        // The phone refused to go louder (its headphone safety limit): let it show its own question.
        if (up && a.getStreamVolume(stream) == before && before < a.getStreamMaxVolume(stream))
            a.adjustStreamVolume(stream, dir, AudioManager.FLAG_SHOW_UI)
        show(ctx)
        return true
    }

    fun set(ctx: Context, fraction: Float) {
        val a = audio(ctx) ?: return
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        a.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction.coerceIn(0f, 1f) * max).roundToInt(), 0)
        show(ctx)
    }

    fun show(ctx: Context) {
        val a = audio(ctx) ?: return
        level = a.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        visible = true
        tick++
    }
}

/** Vertical glass level bar; [onSet] makes it draggable. */
@Composable
fun GlassLevelBar(icon: ImageVector, level: Float, onSet: ((Float) -> Unit)? = null) {
    Column(
        Modifier.width(42.dp).glass(RoundedCornerShape(21.dp)).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Glass.text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.width(26.dp).height(150.dp)
                .then(if (onSet == null) Modifier else Modifier
                    .pointerInput(Unit) { detectTapGestures { onSet(1f - it.y / size.height) } }
                    .pointerInput(Unit) { detectVerticalDragGestures { c, _ -> c.consume(); onSet(1f - c.position.y / size.height) } }),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(6.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF)), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(level.coerceIn(0f, 1f)).background(Glass.accent))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("${(level * 100).roundToInt()}%", color = Glass.text, fontSize = 10.sp, maxLines = 1)
    }
}

private fun volumeIcon(level: Float) = if (level <= 0f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp

/** Draws the volume bar at the right edge; placed on top of each screen. */
@Composable
fun VolumeHudHost() {
    val ctx = LocalContext.current
    LaunchedEffect(VolumeHud.tick) { if (VolumeHud.visible) { delay(1_800); VolumeHud.visible = false } }
    Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = AbsoluteAlignment.CenterRight) {
        AnimatedVisibility(VolumeHud.visible, enter = fadeIn(), exit = fadeOut()) {
            GlassLevelBar(volumeIcon(VolumeHud.level), VolumeHud.level) { VolumeHud.set(ctx, it) }
        }
    }
}

/** The same level as a slim line at the top of a bottom window, which covers the bar behind it. */
@Composable
internal fun VolumeStrip() {
    val ctx = LocalContext.current
    AnimatedVisibility(VolumeHud.visible) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(volumeIcon(VolumeHud.level), null, tint = Glass.text, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                ThinSlider(VolumeHud.level, { VolumeHud.set(ctx, it) }, Modifier.weight(1f))
                Text("${(VolumeHud.level * 100).roundToInt()}%", color = Glass.textDim, fontSize = 11.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}
