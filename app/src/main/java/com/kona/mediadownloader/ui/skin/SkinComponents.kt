package com.kona.mediadownloader.ui.skin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.kona.mediadownloader.ui.KonaColors
import com.kona.mediadownloader.ui.KonaTypography
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.FilledTonalButton as M3Tonal
import androidx.compose.material3.OutlinedButton as M3Outlined
import androidx.compose.material3.OutlinedTextField as M3Field

/*
 * The Material components of the main screens under the same names. Screens import them from here instead of from
 * material3. Without the neumorphic look they pass everything on unchanged.
 */

@Composable
fun Card(
    modifier: Modifier = Modifier, shape: Shape = CardDefaults.shape, colors: CardColors = CardDefaults.cardColors(),
    border: BorderStroke? = null, content: @Composable ColumnScope.() -> Unit,
) = M3Card(modifier.neu(shape), shape = shape, colors = colors, border = border, content = content)

/** Raised at rest, pressed in while held, flat when disabled. */
@Composable
private fun Modifier.key(shape: Shape, enabled: Boolean, source: MutableInteractionSource): Modifier {
    if (!neuOn() || !enabled) return this
    val down by source.collectIsPressedAsState()
    return neu(shape, pressed = down, depth = 4.dp)
}

@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(), border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    // A see-through button draws its own background, which the surface would cover.
    M3Button(onClick, if (colors.containerColor.alpha == 0f) modifier else modifier.key(shape, enabled, source), enabled, shape, colors,
        border = border, contentPadding = contentPadding, interactionSource = source, content = content)
}

@Composable
fun FilledTonalButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.filledTonalShape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(), border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    M3Tonal(onClick, modifier.key(shape, enabled, source), enabled, shape,
        if (neuOn()) colors.copy(containerColor = Color.Transparent) else colors,
        border = if (neuOn()) null else border, contentPadding = contentPadding, interactionSource = source, content = content)
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(), border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    M3Outlined(onClick, modifier.key(shape, enabled, source), enabled, shape, colors,
        border = if (neuOn() && enabled) null else border, contentPadding = contentPadding, interactionSource = source, content = content)
}

/** Tabs of the neumorphic look: raised keys, the open one pressed in. [fill] shares the width, otherwise they scroll. */
@Composable
fun NeuTabs(titles: List<String>, selected: Int, fill: Boolean = false, onSelect: (Int) -> Unit) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    Row(
        Modifier.fillMaxWidth().then(if (fill) Modifier else Modifier.horizontalScroll(scroll)).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        titles.forEachIndexed { i, t ->
            val on = i == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier).neu(pill, pressed = on, depth = 4.dp).clip(pill)
                    .selectable(selected = on, role = Role.Tab) { onSelect(i) }.padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(t, color = if (on) KonaColors.Lavender else KonaColors.TextSecondary, style = KonaTypography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A field is a well in the surface; with the focus it keeps its accent ring, with an error its red one. */
@Composable
fun OutlinedTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    label: @Composable (() -> Unit)? = null, placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null, trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null, isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1,
    shape: Shape = OutlinedTextFieldDefaults.shape, colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    // With a text underneath, the well would reach below the field, so such a field keeps its plain frame.
    val well = neuOn() && supportingText == null
    M3Field(
        value, onValueChange, if (well) modifier.neu(shape, pressed = true, top = if (label != null) 8.dp else 0.dp) else modifier, enabled,
        label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon, supportingText = supportingText,
        isError = isError, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, minLines = minLines, shape = shape,
        colors = if (well) colors.copy(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            errorContainerColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent) else colors,
    )
}
