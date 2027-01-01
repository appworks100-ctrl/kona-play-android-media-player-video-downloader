package com.kona.mediadownloader.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.playback.StationStore

/** Puts a station in a group (an existing one or a new one). */
@Composable
fun StationGroupDialog(store: StationStore, station: Station, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    fun choose(group: String) {
        // A directory station that was never added is added first, so the group can show it.
        store.save(station.copy(saved = true))
        val id = store.items.value.firstOrNull { it.url == station.url }?.id ?: station.id
        store.recategorize(setOf(id), null, group)
        onDismiss()
    }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text(stringResource(R.string.group_add), color = KonaColors.TextPrimary) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                store.categories().forEach { c -> GlassChip(c, c == station.category, Modifier.fillMaxWidth()) { choose(c) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.group_new)) }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (name.isNotBlank()) choose(name.trim()) }) { Text(stringResource(android.R.string.ok), color = KonaColors.Lavender) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = KonaColors.TextSecondary) } },
    )
}

/** Favorite star and "add to group" for a station row. [station] may not be saved yet (directory list). */
@Composable
fun StationQuickActions(store: StationStore, station: Station, showStar: Boolean = true) {
    var group by remember { mutableStateOf(false) }
    if (showStar) IconButton(onClick = {
        if (store.items.value.none { it.url == station.url }) store.save(station.copy(favorite = true, saved = true))
        else store.toggleFavorite(store.items.value.first { it.url == station.url }.id)
    }, modifier = Modifier.size(36.dp)) {
        val on = station.favorite
        Icon(
            if (on) Icons.Filled.Star else Icons.Filled.StarBorder,
            stringResource(if (on) R.string.favorite_remove else R.string.favorite_add),
            tint = if (on) KonaColors.Warning else KonaColors.TextSecondary, modifier = Modifier.size(20.dp),
        )
    }
    IconButton(onClick = { group = true }, modifier = Modifier.size(36.dp)) {
        Icon(Icons.Filled.PlaylistAdd, stringResource(R.string.group_add), tint = KonaColors.TextSecondary, modifier = Modifier.size(20.dp))
    }
    if (group) StationGroupDialog(store, station) { group = false }
}
