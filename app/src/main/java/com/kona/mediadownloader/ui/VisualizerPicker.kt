package com.kona.mediadownloader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.isArabic
import com.kona.mediadownloader.playback.PlayerPrefs
import com.kona.mediadownloader.playback.VisualizerStyle
import com.kona.mediadownloader.playback.VizLibrary
import com.kona.mediadownloader.playback.VizPack
import com.kona.mediadownloader.title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Preview picture of each style (a real frame of it, bundled with the app). */
@DrawableRes
private fun VisualizerStyle.thumb(): Int = when (this) {
    VisualizerStyle.CLASSIC -> R.drawable.viz_classic
    VisualizerStyle.GALACTIC -> R.drawable.viz_galactic
    VisualizerStyle.AURORA -> R.drawable.viz_aurora
    VisualizerStyle.BLOOM -> R.drawable.viz_bloom
    VisualizerStyle.MOUNTAINS -> R.drawable.viz_mountains
    VisualizerStyle.BLOB -> R.drawable.viz_blob
    VisualizerStyle.RIDGES -> R.drawable.viz_ridges
    VisualizerStyle.GLASS -> R.drawable.viz_glass
    VisualizerStyle.WAVE -> R.drawable.viz_wave
    VisualizerStyle.CONE_NEBULA -> R.drawable.viz_cone_nebula
    VisualizerStyle.NEBULA_TRAVEL -> R.drawable.viz_nebula_travel
    VisualizerStyle.CONE_NEBULA_V2 -> R.drawable.viz_cone_nebula_v2
    VisualizerStyle.COSMIC_HORIZON -> R.drawable.viz_cosmic_horizon
    else -> R.drawable.viz_classic
}

/**
 * Grid of style cards (picture + name); heavy (GPU) styles carry a battery warning. Every style can be
 * deleted (after a small sum, so it never happens by accident), and new ones can be added from a file.
 */
@Composable
fun VisualizerPickerDialog(current: VisualizerStyle, onPick: (VisualizerStyle) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rev = VizLibrary.revision.intValue
    val styles = remember(rev) { VizLibrary.all(ctx) }
    val deleted = remember(rev) { VizLibrary.deletedOfApp(ctx) }
    var toDelete by remember { mutableStateOf<VisualizerStyle?>(null) }
    var busy by remember { mutableStateOf(false) }
    /** Result of the last file: text, and true when it went well. */
    var note by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val arabic = isArabic()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true; note = null
            note = try {
                val s = withContext(Dispatchers.IO) { VizLibrary.install(ctx, uri) }
                PlayerPrefs.setVisualizer(ctx, s)
                ctx.getString(R.string.viz_added, s.pack!!.title(arabic)) to true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val why = when ((e as? VizPack.Refused)?.problem) {
                    VizPack.Problem.NEWER_FORMAT -> R.string.viz_add_newer
                    VizPack.Problem.BAD_MANIFEST -> R.string.viz_add_manifest
                    VizPack.Problem.BAD_SHADER -> R.string.viz_add_shader
                    VizPack.Problem.BAD_MEDIA -> R.string.viz_add_media
                    VizPack.Problem.TOO_LARGE -> R.string.viz_add_large
                    else -> R.string.viz_add_not_pack
                }
                (ctx.getString(why) + (e.message?.let { "\n" + it.take(300) } ?: "")) to false
            }
            busy = false
        }
    }
    toDelete?.let { s -> DeleteStyleDialog(s, onDelete = { VizLibrary.delete(ctx, s); toDelete = null }, onDismiss = { toDelete = null }) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viz_title), color = KonaColors.TextPrimary) },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val groups = listOf(
                    R.string.viz_added_group to styles.filter { it.pack != null },
                    R.string.viz_classic_group to styles.filter { it.pack == null && !it.advanced },
                    R.string.viz_advanced_group to styles.filter { it.pack == null && it.advanced },
                ).filter { it.second.isNotEmpty() }
                Column {
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) {
                        Icon(Icons.Filled.Add, null, tint = KonaColors.Lavender, modifier = Modifier.size(20.dp))
                        Text(stringResource(if (busy) R.string.viz_adding else R.string.viz_add), color = KonaColors.Lavender, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                    note?.let { (t, ok) -> Text(t, color = if (ok) KonaColors.Lavender else KonaColors.Warning, fontSize = 12.sp, lineHeight = 16.sp) }
                }
                groups.forEach { (title, list) ->
                    val advanced = title == R.string.viz_advanced_group
                    Column {
                        Text(stringResource(title),
                            color = KonaColors.Lavender, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (advanced) Text(stringResource(R.string.viz_advanced_note), color = KonaColors.TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
                    }
                    list.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { s -> StyleCard(s, s == current, Modifier.weight(1f), onDelete = if (styles.size > 1) ({ toDelete = s }) else null) { onPick(s) } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (deleted > 0) TextButton(onClick = { VizLibrary.restoreOfApp(ctx) }) {
                    Text(stringResource(R.string.viz_restore, deleted), color = KonaColors.Lavender, fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok), color = KonaColors.Lavender) } },
    )
}

/** Asks for the result of a small sum before a style is deleted. */
@Composable
private fun DeleteStyleDialog(s: VisualizerStyle, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val a = remember { (1..9).random() }
    val b = remember { (1..9).random() }
    var answer by remember { mutableStateOf("") }
    val right = answer.trim().toIntOrNull() == a + b
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.viz_delete_title, s.title()), color = KonaColors.TextPrimary, fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (s.pack != null) R.string.viz_delete_added else R.string.viz_delete_app), color = KonaColors.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                Text(stringResource(R.string.viz_delete_sum), color = KonaColors.TextPrimary, fontSize = 14.sp)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("$a + $b =", color = KonaColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(answer, { answer = it.take(3) }, singleLine = true, modifier = Modifier.width(96.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDelete, enabled = right) {
                Text(stringResource(R.string.delete), color = if (right) KonaColors.Warning else KonaColors.TextSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = KonaColors.Lavender) } },
        containerColor = KonaColors.IndigoSurface, // over the pictures of the list
    )
}

@Composable
private fun StyleCard(s: VisualizerStyle, selected: Boolean, modifier: Modifier, onDelete: (() -> Unit)?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .border(if (selected) BorderStroke(2.5.dp, KonaColors.Lavender) else BorderStroke(1.dp, KonaColors.IndigoBorder), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
    ) {
        Box {
            val picture = Modifier.fillMaxWidth().aspectRatio(1.2f).clip(RoundedCornerShape(10.dp))
            val own = remember(s) { s.pack?.let { android.graphics.BitmapFactory.decodeFile(it.preview.path)?.asImageBitmap() } }
            if (own != null) Image(own, contentDescription = null, contentScale = ContentScale.Crop, modifier = picture)
            else Image(painterResource(s.thumb()), contentDescription = null, contentScale = ContentScale.Crop, modifier = picture)
            if (onDelete != null) IconButton(onClick = onDelete, modifier = Modifier.align(Alignment.TopEnd).size(40.dp)) {
                Icon(Icons.Filled.Delete, stringResource(R.string.viz_delete_title, s.title()), tint = Color.White,
                    modifier = Modifier.background(Color(0x99000000), CircleShape).padding(5.dp).size(16.dp))
            }
        }
        Text(
            s.title(), color = if (selected) KonaColors.Lavender else KonaColors.TextPrimary,
            fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center, maxLines = 2, lineHeight = 16.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        if (s.heavy) Text(
            stringResource(R.string.viz_heavy_warning), color = KonaColors.Warning, fontSize = 11.sp, lineHeight = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}
