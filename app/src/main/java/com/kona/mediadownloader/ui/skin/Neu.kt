package com.kona.mediadownloader.ui.skin

import androidx.compose.foundation.layout.padding
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.ui.LocalKonaThemeState

/** True inside the neumorphic look. False everywhere else, and then every function here changes nothing. */
@Composable
fun neuOn(): Boolean = LocalKonaThemeState.current.neu

private fun Outline.path(): Path = when (this) {
    is Outline.Generic -> path.asAndroidPath()
    is Outline.Rectangle -> Path().apply { addRect(rect.left, rect.top, rect.right, rect.bottom, Path.Direction.CW) }
    is Outline.Rounded -> Path().apply {
        val r = roundRect
        addRoundRect(r.left, r.top, r.right, r.bottom, floatArrayOf(
            r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, r.topRightCornerRadius.x, r.topRightCornerRadius.y,
            r.bottomRightCornerRadius.x, r.bottomRightCornerRadius.y, r.bottomLeftCornerRadius.x, r.bottomLeftCornerRadius.y,
        ), Path.Direction.CW)
    }
}

/**
 * A surface that stands out ([pressed] = false) or is pressed in. The light always comes from the top left of the
 * screen, in Arabic too: it is a lamp, not part of the reading direction. Paths and paints are made once per size.
 */
@Composable
fun Modifier.neu(shape: Shape, pressed: Boolean = false, depth: Dp = 5.dp, top: Dp = 0.dp): Modifier {
    val t = LocalKonaThemeState.current
    if (!t.neu) return this
    val surface = t.palette.surface
    val fill = surface.toInt()
    val light = NeuPalette.light(surface, t.isDark).toInt()
    val shade = NeuPalette.shade(surface, t.isDark).toInt()
    return drawWithCache {
        val y = top.toPx()
        val d = depth.toPx() * if (pressed) 0.5f else 0.8f
        val blur = depth.toPx() * if (pressed) 1.1f else 1.9f
        val form = shape.createOutline(Size(size.width, (size.height - y).coerceAtLeast(1f)), layoutDirection, this).path()
        fun paint(shadow: Int, dx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill; setShadowLayer(blur, dx, dx, shadow) }
        val flat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
        // Pressed in: the shadows of the rim around the shape fall into it.
        val rim = if (!pressed) null else Path(form).apply {
            val m = blur * 4
            addRect(-m, -m, size.width + m, size.height + m, Path.Direction.CW)
            fillType = Path.FillType.EVEN_ODD
        }
        val first = paint(light, -d)
        val second = paint(shade, d)
        onDrawBehind {
            drawIntoCanvas { c ->
                val n = c.nativeCanvas
                n.save()
                n.translate(0f, y)
                if (rim == null) { n.drawPath(form, first); n.drawPath(form, second) }
                else {
                    n.clipPath(form)
                    n.drawPath(form, flat)
                    n.drawPath(rim, first)
                    n.drawPath(rim, second)
                }
                n.restore()
            }
        }
    }
}

/** [classic] look normally; in the neumorphic look a raised (or [pressed]) surface with the same shape instead. */
@Composable
fun Modifier.neuOr(shape: Shape, pressed: Boolean = false, depth: Dp = 5.dp, classic: @Composable Modifier.() -> Modifier): Modifier =
    if (neuOn()) neu(shape, pressed, depth).clip(shape) else classic()

/** A tile of a grid: raised, with room around its picture. Without the look only [shape] cuts it. */
@Composable
fun Modifier.neuTile(shape: Shape): Modifier = if (neuOn()) neu(shape, depth = 4.dp).clip(shape) else clip(shape)

/** Inner margin of a [neuTile], after its click area. */
@Composable
fun Modifier.neuTileMargin(): Modifier = if (neuOn()) padding(7.dp) else this

internal val pill = RoundedCornerShape(50)
