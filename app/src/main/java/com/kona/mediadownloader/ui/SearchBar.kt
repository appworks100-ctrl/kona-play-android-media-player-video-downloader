package com.kona.mediadownloader.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.ui.skin.neuOr
import kotlin.math.roundToInt

/** The search field of every list: one slim line. */
@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(21.dp)
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true,
        textStyle = KonaTypography.bodyMedium.copy(color = KonaColors.TextPrimary),
        cursorBrush = SolidColor(KonaColors.Lavender),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke(); focus.clearFocus() }),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(42.dp).neuOr(shape, pressed = true, depth = 4.dp) {
                    clip(shape).background(KonaColors.IndigoSurface).border(1.dp, KonaColors.IndigoBorder, shape)
                }.padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = KonaColors.TextSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = KonaColors.TextTertiary, style = KonaTypography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                if (value.isNotEmpty()) Box(Modifier.size(38.dp).clip(CircleShape).clickable { onChange("") }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Clear, stringResource(R.string.close), tint = KonaColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        },
    )
}

/** Header that slides away while the list below it is scrolled down, and returns with the first swipe back. */
class Collapse internal constructor(private val focus: FocusManager) {
    internal var height = 0
    internal var pinned = false
    internal var focused = false
    internal var offset by mutableFloatStateOf(0f)

    /** For the parent of both the header ([Collapsing]) and the list. */
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
            if (focused) focus.clearFocus() // looking through the results: the keyboard makes room
            if (pinned) return Offset.Zero
            val old = offset
            offset = (old + available.y).coerceIn(-height.toFloat(), 0f)
            return Offset(0f, offset - old)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val h = height.toFloat()
            if (offset < 0f && offset > -h) animate(offset, if (offset < -h / 2) -h else 0f) { v, _ -> offset = v }
            return Velocity.Zero
        }
    }
}

/** A change of any of [keys] (another tab, another folder) brings the header back. */
@Composable
fun rememberCollapse(vararg keys: Any?): Collapse {
    val focus = LocalFocusManager.current
    val c = remember(focus) { Collapse(focus) }
    LaunchedEffect(c, *keys) { c.offset = 0f }
    return c
}

/** [pinned]: stays in place, e.g. while it holds a search text. */
@Composable
fun Collapsing(c: Collapse, pinned: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    SideEffect { c.pinned = pinned }
    LaunchedEffect(pinned) { if (pinned) c.offset = 0f }
    DisposableEffect(c) { onDispose { c.height = 0; c.offset = 0f } }
    Column(
        Modifier.fillMaxWidth().clipToBounds().onFocusChanged { c.focused = it.hasFocus }.layout { m, limits ->
            val p = m.measure(limits)
            c.height = p.height
            val shown = (p.height + c.offset.roundToInt()).coerceIn(0, p.height)
            layout(p.width, shown) { p.place(0, shown - p.height) }
        },
        content = content,
    )
}
