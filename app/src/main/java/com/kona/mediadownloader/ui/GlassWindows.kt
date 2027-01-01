package com.kona.mediadownloader.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import com.kona.mediadownloader.ui.skin.neuOr
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Glass windows are dark in every theme, so everything inside uses the dark side of the chosen colours. */
@Composable
fun GlassDark(content: @Composable () -> Unit) = KonaTheme("dark", LocalKonaThemeState.current.paletteId, content = content)

/** True over a video or a visualizer (the player): windows there are glass. Everywhere else they are solid. */
val LocalOverPicture = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Over the player see-through glass; on the app's screens a solid window in the colours of the chosen theme. */
@Composable
private fun windowColor(): Color = if (LocalOverPicture.current) Glass.sheet else KonaColors.IndigoCard

@Composable
private fun windowEdge() = BorderStroke(1.dp, if (LocalOverPicture.current) Glass.edge else KonaColors.IndigoBorder)

/** Buttons and field labels in a window are plain text, and the main colour of some themes (amber) is too pale for that. */
@Composable
private fun WindowTheme(content: @Composable () -> Unit) = androidx.compose.material3.MaterialTheme(
    colorScheme = androidx.compose.material3.MaterialTheme.colorScheme.copy(primary = KonaColors.Lavender),
    typography = androidx.compose.material3.MaterialTheme.typography, content = content,
)

@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = Color.Unspecified,
) = WindowTheme {
    AlertDialog(
        onDismissRequest = onDismissRequest, confirmButton = confirmButton,
        modifier = modifier.border(windowEdge(), shape),
        dismissButton = dismissButton, icon = icon, title = title, text = text,
        shape = shape, containerColor = if (containerColor == Color.Unspecified) windowColor() else containerColor, tonalElevation = 0.dp,
    )
}

@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val over = LocalOverPicture.current
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier,
        shape = RoundedCornerShape(14.dp), containerColor = windowColor(), tonalElevation = 0.dp, shadowElevation = if (over) 0.dp else 8.dp,
        border = windowEdge(), content = content,
    )
}

/** Small switch (36 x 20 dp); null [onChange] when the whole row is the switch. */
@Composable
fun GlassSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val pos by animateFloatAsState(if (checked) 1f else -1f, label = "switch")
    val off = KonaColors.TextPrimary
    Box(
        modifier
            .then(if (onChange == null) Modifier else Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp))
            .size(36.dp, 20.dp)
            .neuOr(CircleShape, pressed = true, depth = 3.dp) { clip(CircleShape).background(off.copy(alpha = if (checked) 0f else 0.12f)) }
            .background(if (checked) KonaColors.PurplePrimary else Color.Transparent)
            .border(BorderStroke(1.dp, off.copy(alpha = 0.16f)), CircleShape)
            .padding(3.dp),
        contentAlignment = BiasAlignment(pos, 0f),
    ) { Box(Modifier.size(14.dp).clip(CircleShape).background(if (checked) Color.White else off.copy(alpha = 0.6f))) }
}
