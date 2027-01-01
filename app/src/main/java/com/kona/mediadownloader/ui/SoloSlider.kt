package com.kona.mediadownloader.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The slider under the finger. While it is held, its window turns invisible and only this slider is
 * drawn at the same place, so the picture behind shows the change at once.
 */
object SoloSlider {
    data class Shown(val label: String, val text: String, val fraction: Float, val bounds: Rect, val color: Color)
    var now by mutableStateOf<Shown?>(null)
}

@Composable
internal fun SoloSliderOverlay(origin: androidx.compose.ui.geometry.Offset) {
    val s = SoloSlider.now ?: return
    val d = LocalDensity.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.absoluteOffset { IntOffset((s.bounds.left - origin.x - 10.dp.toPx()).roundToInt(), (s.bounds.top - origin.y - 22.dp.toPx()).roundToInt()) }
                .width(with(d) { s.bounds.width.toDp() } + 20.dp)
                .glass(RoundedCornerShape(14.dp), Color(0x59080614)).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Row {
                Text(s.label, color = Color.White, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text(s.text, color = Color.White, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 1)
            }
            Box { ThinSlider(s.fraction, {}, Modifier.fillMaxWidth(), color = s.color) }
        }
    }
}

/** Top edge on the screen (px) of the open synchronisation window, or null: subtitles move above it. */
object SyncLift { var topPx by mutableStateOf<Int?>(null) }

/** Moves the subtitle view up so that its text sits above [top]. */
internal fun liftSubtitles(v: View, top: Int?) {
    if (top == null) { v.translationY = 0f; return }
    v.post {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        val bottom = loc[1] - v.translationY + v.height
        v.translationY = -(bottom - top).coerceIn(0f, v.height * 0.8f)
    }
}
