package com.kona.mediadownloader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import com.kona.mediadownloader.ui.skin.NeuTabs
import com.kona.mediadownloader.ui.skin.neu
import com.kona.mediadownloader.ui.skin.neuOn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.kona.mediadownloader.ui.skin.neuOr
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.lazy.itemsIndexed
import com.kona.mediadownloader.playback.LibraryEdits
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.PlayerActivity
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.BuiltInStations
import com.kona.mediadownloader.playback.CountryLibrary
import com.kona.mediadownloader.playback.DirectoryStation
import com.kona.mediadownloader.playback.RadioDirectory
import com.kona.mediadownloader.playback.Station
import com.kona.mediadownloader.playback.StationM3u
import com.kona.mediadownloader.playback.StationStore
import com.kona.mediadownloader.playback.StreamLinks
import com.kona.mediadownloader.playback.TvDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Radio and live streams: my stations (with selection tools), the radio directory and free live TV. */
@Composable
fun RadioScreen() {
    val ctx = LocalContext.current
    val store = remember { StationStore.get(ctx) }
    val all by store.items.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Station?>(null) }
    var adding by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.radio_title), style = KonaTypography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary, modifier = Modifier.weight(1f).padding(start = KonaSpacing.md, end = KonaSpacing.md, top = KonaSpacing.md)
                )
                Box(Modifier.padding(top = KonaSpacing.sm)) { SettingsButton() }
            }
            if (neuOn()) NeuTabs(listOf(R.string.radio_my, R.string.radio_directory, R.string.radio_tv_tab).map { stringResource(it) }, tab, fill = true) { tab = it }
            else TabRow(
                selectedTabIndex = tab, containerColor = Color0, contentColor = KonaColors.Lavender,
                indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), color = KonaColors.Lavender) },
            ) {
                listOf(R.string.radio_my, R.string.radio_directory, R.string.radio_tv_tab).forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label), maxLines = 1) },
                        selectedContentColor = KonaColors.Lavender, unselectedContentColor = KonaColors.TextSecondary)
                }
            }
            when (tab) {
                0 -> MyStations(all, store, onEdit = { editing = it })
                1 -> DirectoryTab(store)
                else -> TvTab(store)
            }
        }
        if (tab == 0) FloatingActionButton(
            onClick = { adding = true }, containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).padding(KonaSpacing.md)
        ) { Icon(Icons.Filled.Add, stringResource(R.string.radio_add)) }
    }

    if (adding || editing != null) {
        StationDialog(
            initial = editing,
            categories = store.categories(),
            onDismiss = { adding = false; editing = null },
            onSave = { st -> store.save(st); adding = false; editing = null },
        )
    }
}

private val Color0 = androidx.compose.ui.graphics.Color.Transparent

private fun play(ctx: Context, list: List<Station>, index: Int) {
    val s = list.getOrNull(index) ?: return
    // Radio starts here, with the bar at the bottom; TV channels open the player.
    if (s.kind == Station.KIND_LIVE) PlayerActivity.startStations(ctx, list.map { it.id }, index)
    else com.kona.mediadownloader.playback.QuickPlay.stations(ctx, list.filter { it.kind != Station.KIND_LIVE }.map { it.id }, list.take(index).count { it.kind != Station.KIND_LIVE })
}

private fun copyLinks(ctx: Context, list: List<Station>) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("KONA Play", list.joinToString("\n") { it.url }))
    Toast.makeText(ctx, ctx.getString(R.string.radio_copied), Toast.LENGTH_SHORT).show()
}

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.neuOr(RoundedCornerShape(KonaSpacing.chipRadius), pressed = on, depth = 3.dp) {
            clip(RoundedCornerShape(KonaSpacing.chipRadius)).background(if (on) KonaColors.PurplePrimary else KonaColors.IndigoCard)
        }
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(label, color = if (on) (if (neuOn()) KonaColors.Lavender else KonaColors.OnPrimary) else KonaColors.TextPrimary, style = KonaTypography.labelLarge, maxLines = 1) }
}

@Composable
private fun MyStations(all: List<Station>, store: StationStore, onEdit: (Station) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Filter: "" all, "*fav", "*radio", "*tv", or one of the user's categories.
    var filter by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var askDelete by remember { mutableStateOf(false) }
    var recat by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<List<Station>>(emptyList()) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) scope.launch {
            val text = StationM3u.export(pendingExport)
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }.isSuccess
            }
            if (ok) Toast.makeText(ctx, ctx.getString(R.string.radio_exported), Toast.LENGTH_SHORT).show()
        }
    }
    fun export(list: List<Station>) { pendingExport = list; exporter.launch("KONA_Play_stations.m3u") }

    val savedAll = all.filter { it.saved }.sortedWith(compareByDescending<Station> { it.favorite }.thenByDescending { it.addedAt })
    val categories = savedAll.mapNotNull { it.category }.distinct().sorted()
    val saved = when (filter) {
        "" -> savedAll
        "*fav" -> savedAll.filter { it.favorite }
        "*radio" -> savedAll.filter { it.kind != Station.KIND_LIVE }
        "*tv" -> savedAll.filter { it.kind == Station.KIND_LIVE }
        else -> savedAll.filter { it.category == filter }
    }
    val recent = all.filter { it.lastPlayedAt > 0 }.sortedByDescending { it.lastPlayedAt }.take(8)
    val selecting = selected.isNotEmpty()
    BackHandler(enabled = selecting) { selected = emptySet() }

    if (savedAll.isEmpty() && recent.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(KonaSpacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.Radio, null, tint = KonaColors.Mauve, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(KonaSpacing.md))
            Text(stringResource(R.string.radio_empty), color = KonaColors.TextSecondary, style = KonaTypography.bodyLarge)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            // Selection toolbar: select all, favourite, copy links, export, category, delete.
            val sel = savedAll.filter { it.id in selected }
            Row(
                Modifier.fillMaxWidth().then(if (neuOn()) Modifier.padding(horizontal = 6.dp, vertical = 6.dp).neu(RoundedCornerShape(16.dp), depth = 4.dp) else Modifier.background(KonaColors.IndigoCard)).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, null, tint = KonaColors.TextPrimary) }
                Text(stringResource(R.string.radio_selected, selected.size), color = KonaColors.TextPrimary, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), maxLines = 1)
                IconButton(onClick = { selected = saved.map { it.id }.toSet() }) { Icon(Icons.Filled.SelectAll, stringResource(R.string.radio_select_all), tint = KonaColors.TextPrimary) }
                val allFav = sel.isNotEmpty() && sel.all { it.favorite }
                IconButton(onClick = { store.setFavorite(selected, !allFav) }) {
                    Icon(if (allFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                        stringResource(if (allFav) R.string.radio_fav_remove else R.string.radio_fav_add), tint = KonaColors.Warning)
                }
                IconButton(onClick = { copyLinks(ctx, sel) }) { Icon(Icons.Filled.ContentCopy, stringResource(R.string.radio_copy_links), tint = KonaColors.TextPrimary) }
                IconButton(onClick = { export(sel) }) { Icon(Icons.Filled.FileUpload, stringResource(R.string.radio_export), tint = KonaColors.TextPrimary) }
                IconButton(onClick = { recat = true }) { Icon(Icons.Filled.Category, stringResource(R.string.radio_recategorize), tint = KonaColors.TextPrimary) }
                IconButton(onClick = { askDelete = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.radio_delete), tint = KonaColors.Error) }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = KonaSpacing.md, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (!selecting) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null, tint = KonaColors.TextSecondary) }
                    GlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_select)) }, leadingIcon = { Icon(Icons.Filled.CheckBox, null) },
                            onClick = { menu = false; saved.firstOrNull()?.let { selected = setOf(it.id) } })
                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_select_all)) }, leadingIcon = { Icon(Icons.Filled.SelectAll, null) },
                            onClick = { menu = false; selected = saved.map { it.id }.toSet() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_export)) }, leadingIcon = { Icon(Icons.Filled.FileUpload, null) },
                            onClick = { menu = false; export(saved) })
                    }
                }
            }
            FilterChip(stringResource(R.string.radio_filter_all), filter == "") { filter = "" }
            FilterChip(stringResource(R.string.radio_filter_fav), filter == "*fav") { filter = "*fav" }
            FilterChip(stringResource(R.string.radio_filter_radio), filter == "*radio") { filter = "*radio" }
            FilterChip(stringResource(R.string.radio_filter_tv), filter == "*tv") { filter = "*tv" }
            categories.forEach { c -> FilterChip(c, filter == c) { filter = c } }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            if (recent.isNotEmpty() && !selecting && filter == "") {
                item { Header(stringResource(R.string.radio_recent)) }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = KonaSpacing.md), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        recent.forEachIndexed { i, s ->
                            Column(Modifier.width(88.dp).clickable { play(ctx, recent, i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box { Logo(s, 72); PlayingOverlay(playMarkOf(s), 12.dp) }
                                Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = KonaTypography.labelMedium, color = KonaColors.TextPrimary)
                            }
                        }
                    }
                }
            }
            if (saved.isNotEmpty()) {
                item { Header(stringResource(R.string.radio_saved)) }
                items(saved, key = { it.id }) { s ->
                    val on = s.id in selected
                    StationRow(
                        s, selected = on, selecting = selecting,
                        onClick = { if (selecting) selected = if (on) selected - s.id else selected + s.id else play(ctx, saved, saved.indexOf(s)) },
                        onLongClick = { selected = if (on) selected - s.id else selected + s.id },
                        trailing = {
                            if (!selecting) {
                                StationQuickActions(store, s)
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null, tint = KonaColors.TextSecondary) }
                                    GlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_edit)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                            onClick = { menu = false; onEdit(s) })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_copy_link)) }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                            onClick = { menu = false; copyLinks(ctx, listOf(s)) })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.radio_select)) }, leadingIcon = { Icon(Icons.Filled.CheckBox, null) },
                                            onClick = { menu = false; selected = setOf(s.id) })
                                        if (!BuiltInStations.isBuiltIn(s)) DropdownMenuItem(text = { Text(stringResource(R.string.radio_delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                            onClick = { menu = false; store.delete(s.id) })
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (askDelete) GlassAlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text(stringResource(R.string.radio_delete_confirm, selected.size), color = KonaColors.TextPrimary) },
        confirmButton = {
            TextButton(onClick = { store.deleteAll(selected); selected = emptySet(); askDelete = false }) {
                Text(stringResource(R.string.radio_delete), color = KonaColors.Error)
            }
        },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(android.R.string.cancel), color = KonaColors.TextSecondary) } },
    )
    if (recat) RecategorizeDialog(
        categories = categories,
        onDismiss = { recat = false },
        onApply = { kind, cat, clear -> store.recategorize(selected, kind, cat, clear); recat = false; selected = emptySet() },
    )
}

/** Moves the selected stations to another type and / or category. */
@Composable
private fun RecategorizeDialog(categories: List<String>, onDismiss: () -> Unit, onApply: (String?, String?, Boolean) -> Unit) {
    var kind by remember { mutableStateOf<String?>(null) }
    var cat by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radio_recategorize), color = KonaColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.radio_kind), color = KonaColors.TextSecondary, style = KonaTypography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.radio_keep), kind == null) { kind = null }
                    FilterChip(stringResource(R.string.radio_kind_radio), kind == Station.KIND_RADIO) { kind = Station.KIND_RADIO }
                    FilterChip(stringResource(R.string.radio_kind_live), kind == Station.KIND_LIVE) { kind = Station.KIND_LIVE }
                }
                Text(stringResource(R.string.radio_category), color = KonaColors.TextSecondary, style = KonaTypography.labelLarge)
                CategoryField(cat, categories) { cat = it; clear = false }
                FilterChip(stringResource(R.string.radio_category_none), clear) { clear = !clear; if (clear) cat = "" }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(kind, cat.ifBlank { null }, clear) }) { Text(stringResource(R.string.radio_save), color = KonaColors.Lavender) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel), color = KonaColors.TextSecondary) } },
    )
}

@Composable
private fun CategoryField(value: String, categories: List<String>, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true,
            label = { Text(stringResource(R.string.radio_category)) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = KonaColors.PurplePrimary, unfocusedBorderColor = KonaColors.IndigoBorder, focusedLabelColor = KonaColors.Lavender,
                cursorColor = KonaColors.Lavender, focusedTextColor = KonaColors.TextPrimary, unfocusedTextColor = KonaColors.TextPrimary,
            ),
        )
        if (categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { c -> FilterChip(c, c == value) { onChange(c) } }
        }
    }
}

@Composable
private fun Header(text: String) = Text(
    text, style = KonaTypography.titleSmall, color = KonaColors.TextSecondary, fontWeight = FontWeight.Bold,
    modifier = Modifier.padding(start = KonaSpacing.md, end = KonaSpacing.md, top = KonaSpacing.md, bottom = KonaSpacing.xs)
)

@Composable
private fun Logo(s: Station, sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).neu(RoundedCornerShape(12.dp), depth = 3.dp).clip(RoundedCornerShape(12.dp)).background(KonaColors.IndigoCard), contentAlignment = Alignment.Center) {
        Icon(if (s.kind == Station.KIND_LIVE) Icons.Filled.LiveTv else Icons.Filled.Radio, null, tint = KonaColors.Mauve)
        if (s.logo != null) coil.compose.AsyncImage(model = s.logo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(sizeDp.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationRow(
    s: Station, selected: Boolean, selecting: Boolean, onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null, trailing: @Composable () -> Unit,
) {
    val mark = playMarkOf(s)
    Row(
        Modifier.fillMaxWidth()
            .rowMark(mark, selected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = KonaSpacing.md, end = KonaSpacing.xs, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Icon(if (selected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null,
                tint = if (selected) KonaColors.PurplePrimary else KonaColors.TextSecondary)
            Spacer(Modifier.width(KonaSpacing.sm))
        }
        Box { Logo(s, 48); PlayingOverlay(mark, 12.dp) }
        Spacer(Modifier.width(KonaSpacing.sm))
        Column(Modifier.weight(1f)) {
            Text(s.name, color = mark.titleColor(), style = KonaTypography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(s.category, s.country, s.tags?.split(',')?.take(3)?.joinToString(", ")).joinToString(" · ")
                .ifBlank { StreamLinks.defaultName(s.url) }
            Text(sub, color = KonaColors.TextSecondary, style = KonaTypography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Free live TV channels by country (Arab countries first). */
@Composable
private fun TvTab(store: StationStore) {
    val ctx = LocalContext.current
    val savedList by store.items.collectAsState()
    val ver by CountryLibrary.version.collectAsState()
    val preferred = remember(ver) { CountryLibrary.preferred(ctx) }
    val countries = remember(preferred) { (preferred + TvDirectory.arabCountries).distinct() }
    var country by rememberSaveable { mutableStateOf(preferred.firstOrNull() ?: "AE") }
    var results by remember { mutableStateOf<List<Station>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(country) {
        loading = true; failed = false
        results = runCatching { CountryLibrary.tv(ctx, country) }.onFailure { failed = true }.getOrDefault(emptyList())
        loading = false
    }
    val edits by LibraryEdits.edits.collectAsState()
    val edited = remember(results, edits) { LibraryEdits.apply(results, edits) }
    val shown = if (query.isBlank()) edited else edited.filter { it.name.contains(query.trim(), ignoreCase = true) }
    var libEditing by remember { mutableStateOf<Station?>(null) }
    var libDeleting by remember { mutableStateOf<Station?>(null) }
    LibraryChannelDialogs(store, libEditing, libDeleting) { libEditing = null; libDeleting = null }
    val head = rememberCollapse(country, loading)
    Column(Modifier.fillMaxSize().nestedScroll(head.connection)) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = KonaSpacing.md, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            countries.forEach { cc ->
                FilterChip(CountryLibrary.flag(cc) + " " + CountryLibrary.displayName(cc), cc == country) { country = cc }
            }
        }
        Collapsing(head, pinned = query.isNotEmpty()) {
            SearchBox(query, { query = it }, stringResource(R.string.radio_search_hint), Modifier.padding(horizontal = KonaSpacing.md, vertical = 6.dp))
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = KonaColors.VioletAccent) }
            failed -> Box(Modifier.fillMaxSize().padding(KonaSpacing.xl), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.tv_error), color = KonaColors.TextSecondary)
            }
            shown.isEmpty() -> Box(Modifier.fillMaxSize().padding(KonaSpacing.xl), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.library_no_results), color = KonaColors.TextSecondary)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                item { LibraryHint() }
                itemsIndexed(shown, key = { i, s -> "$i|${s.url}" }) { _, st ->
                    val existing = savedList.firstOrNull { it.url == st.url && it.saved }
                    var menu by remember { mutableStateOf(false) }
                    StationRow(
                        st, selected = false, selecting = false,
                        onClick = {
                            val stored = store.save(st.copy(saved = existing != null))
                            PlayerActivity.startStations(ctx, listOf(stored.id), 0)
                        },
                        onLongClick = { menu = true },
                        trailing = {
                            StationQuickActions(store, existing ?: st)
                            IconButton(onClick = { if (existing == null) store.save(st.copy(saved = true)) else store.setSaved(existing.id, false) }) {
                                Icon(if (existing != null) Icons.Filled.Check else Icons.Filled.Add,
                                    stringResource(if (existing != null) R.string.radio_saved_done else R.string.radio_add_to_mine),
                                    tint = if (existing != null) KonaColors.Success else KonaColors.Lavender)
                            }
                            LibraryChannelMenu(menu, { menu = it }, st, onEdit = { libEditing = st }, onDelete = { libDeleting = st })
                        },
                    )
                }
                item { RestoreHidden(edits) }
                item {
                    Text(stringResource(R.string.tv_credit), color = KonaColors.TextTertiary, style = KonaTypography.bodySmall,
                        modifier = Modifier.padding(KonaSpacing.md))
                }
            }
        }
    }
}

private data class Quick(val label: Int, val load: suspend () -> List<DirectoryStation>, val text: String? = null, val country: String? = null)

@Composable
private fun DirectoryTab(store: StationStore) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by store.items.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DirectoryStation>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val ver by CountryLibrary.version.collectAsState()
    val quick = remember(ver) {
        // The user's countries (from setup) come right after "Top"; their stored library is used when there is one.
        val mine = CountryLibrary.preferred(ctx).ifEmpty { listOf("AE", "SA", "EG") }
        listOf(Quick(R.string.radio_q_top, { RadioDirectory.top() })) +
            mine.map { cc -> Quick(0, { CountryLibrary.radio(ctx, cc) }, CountryLibrary.flag(cc) + " " + CountryLibrary.displayName(cc), cc) } +
        listOf(
            Quick(R.string.radio_q_quran, { RadioDirectory.byTag("quran") }),
            Quick(R.string.radio_q_news, { RadioDirectory.byTag("news") }),
            Quick(R.string.radio_q_arabic, { RadioDirectory.byTag("arabic") }),
            Quick(R.string.radio_q_music, { RadioDirectory.byTag("pop") }),
        )
    }
    fun run(block: suspend () -> List<DirectoryStation>) {
        loading = true; failed = false
        scope.launch {
            results = runCatching { block() }.onFailure { failed = true }.getOrDefault(emptyList())
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (results.isEmpty()) run(quick[chosen.coerceAtLeast(0)].load) }
    val edits by LibraryEdits.edits.collectAsState()
    // The app's own stations come first in the list of the home country and of Egypt, also without a connection.
    val country = quick.getOrNull(chosen)?.country
    val own = remember(country, saved) { country?.let { BuiltInStations.stored(saved, it, CountryLibrary.home(ctx)) }.orEmpty() }
    val shownSt = remember(results, edits, own) { own + LibraryEdits.apply(results.map { it.toStation() }, edits).filterNot { s -> own.any { it.url == s.url } } }
    var libEditing by remember { mutableStateOf<Station?>(null) }
    var libDeleting by remember { mutableStateOf<Station?>(null) }
    LibraryChannelDialogs(store, libEditing, libDeleting) { libEditing = null; libDeleting = null }

    val head = rememberCollapse(chosen, loading)
    Column(Modifier.fillMaxSize().nestedScroll(head.connection)) {
        Collapsing(head, pinned = query.isNotEmpty()) {
            SearchBox(query, { query = it }, stringResource(R.string.radio_search_hint), Modifier.padding(horizontal = KonaSpacing.md, vertical = 6.dp),
                onSearch = { if (query.isNotBlank()) { chosen = -1; run { RadioDirectory.search(query) } } })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = KonaSpacing.md, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.forEachIndexed { i, q -> FilterChip(q.text ?: stringResource(q.label), i == chosen) { chosen = i; query = ""; run(q.load) } }
        }
        Spacer(Modifier.height(KonaSpacing.xs))
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = KonaColors.VioletAccent) }
            failed && own.isEmpty() -> Box(Modifier.fillMaxSize().padding(KonaSpacing.xl), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.radio_directory_error), color = KonaColors.TextSecondary)
            }
            shownSt.isEmpty() -> Box(Modifier.fillMaxSize().padding(KonaSpacing.xl), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.library_no_results), color = KonaColors.TextSecondary)
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                item { LibraryHint() }
                if (failed) item { Text(stringResource(R.string.radio_directory_error), color = KonaColors.TextSecondary, style = KonaTypography.bodySmall, modifier = Modifier.padding(horizontal = KonaSpacing.md, vertical = 4.dp)) }
                itemsIndexed(shownSt, key = { i, s -> "$i|${s.url}" }) { _, st ->
                    val existing = saved.firstOrNull { it.url == st.url && it.saved }
                    var menu by remember { mutableStateOf(false) }
                    StationRow(
                        st, selected = false, selecting = false,
                        onClick = {
                            // Played stations are kept (not in "My stations") so the car and "Recent" can find them.
                            val stored = store.save(st.copy(saved = existing != null))
                            play(ctx, listOf(stored), 0)
                        },
                        onLongClick = { menu = true },
                        trailing = {
                            StationQuickActions(store, existing ?: st)
                            IconButton(onClick = { if (existing == null) store.save(st.copy(saved = true)) else store.setSaved(existing.id, false) }) {
                                Icon(if (existing != null) Icons.Filled.Check else Icons.Filled.Add,
                                    stringResource(if (existing != null) R.string.radio_saved_done else R.string.radio_add_to_mine),
                                    tint = if (existing != null) KonaColors.Success else KonaColors.Lavender)
                            }
                            LibraryChannelMenu(menu, { menu = it }, st, onEdit = { libEditing = st }, onDelete = { libDeleting = st })
                        },
                    )
                }
                item { RestoreHidden(edits) }
                item {
                    Text(stringResource(R.string.radio_directory_credit), color = KonaColors.TextTertiary, style = KonaTypography.bodySmall,
                        modifier = Modifier.padding(KonaSpacing.md))
                }
            }
        }
    }
}

@Composable
private fun StationDialog(initial: Station?, categories: List<String>, onDismiss: () -> Unit, onSave: (Station) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var kind by remember { mutableStateOf(initial?.kind ?: Station.KIND_RADIO) }
    var category by remember { mutableStateOf(initial?.category.orEmpty()) }
    var logo by remember { mutableStateOf(initial?.logo.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            logo = uri.toString()
        }
    }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = KonaColors.PurplePrimary, unfocusedBorderColor = KonaColors.IndigoBorder, focusedLabelColor = KonaColors.Lavender,
        cursorColor = KonaColors.Lavender, focusedTextColor = KonaColors.TextPrimary, unfocusedTextColor = KonaColors.TextPrimary,
    )
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.radio_add else R.string.radio_edit), color = KonaColors.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KonaSpacing.xs)) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it; invalid = false; if (kind == Station.KIND_RADIO && StreamLinks.looksLikeVideo(it)) kind = Station.KIND_LIVE },
                    singleLine = true, label = { Text(stringResource(R.string.radio_field_url)) }, isError = invalid,
                    supportingText = { if (invalid) Text(stringResource(R.string.err_invalid_url)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), colors = fieldColors,
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.radio_field_name)) }, colors = fieldColors)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stringResource(R.string.radio_kind_radio), kind == Station.KIND_RADIO) { kind = Station.KIND_RADIO }
                    FilterChip(stringResource(R.string.radio_kind_live), kind == Station.KIND_LIVE) { kind = Station.KIND_LIVE }
                }
                CategoryField(category, categories) { category = it }
                // Station image: a picture from the phone, or a web link.
                Text(stringResource(R.string.radio_artwork), color = KonaColors.TextSecondary, style = KonaTypography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Logo(Station(name = name, url = url, kind = kind, logo = logo.ifBlank { null }), 56)
                    TextButton(onClick = { picker.launch(arrayOf("image/*")) }) {
                        Icon(Icons.Filled.Image, null, tint = KonaColors.Lavender)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.radio_artwork_pick), color = KonaColors.Lavender)
                    }
                    if (logo.isNotBlank()) TextButton(onClick = { logo = "" }) { Text(stringResource(R.string.radio_artwork_remove), color = KonaColors.TextSecondary) }
                }
                OutlinedTextField(
                    value = if (logo.startsWith("content:")) "" else logo, onValueChange = { logo = it.trim() }, singleLine = true,
                    label = { Text(stringResource(R.string.radio_artwork_url)) }, colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val u = url.trim()
                if (!StreamLinks.isValid(u)) { invalid = true; return@TextButton }
                val base = initial ?: Station(name = "", url = u)
                onSave(base.copy(
                    name = name.trim().ifBlank { StreamLinks.defaultName(u) }, url = u, kind = kind, saved = true,
                    category = category.trim().ifBlank { null }, logo = logo.trim().ifBlank { null },
                ))
            }) { Text(stringResource(R.string.radio_save), color = KonaColors.Lavender) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel), color = KonaColors.TextSecondary) } },
    )
}

/** ⋮ menu of a channel from a library or the directory: edit, copy link, remove from the list. */
@Composable
private fun LibraryChannelMenu(open: Boolean, onOpen: (Boolean) -> Unit, st: Station, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    Box {
        IconButton(onClick = { onOpen(true) }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.radio_edit), tint = KonaColors.TextSecondary) }
        GlassDropdownMenu(expanded = open, onDismissRequest = { onOpen(false) }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.radio_edit)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                onClick = { onOpen(false); onEdit() })
            DropdownMenuItem(text = { Text(stringResource(R.string.radio_copy_link)) }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                onClick = { onOpen(false); copyLinks(ctx, listOf(st)) })
            DropdownMenuItem(text = { Text(stringResource(R.string.radio_delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                onClick = { onOpen(false); onDelete() })
        }
    }
}

/** Edit dialog and delete confirmation for a library channel. Changes are kept in [LibraryEdits]. */
@Composable
private fun LibraryChannelDialogs(store: StationStore, editing: Station?, deleting: Station?, onClose: () -> Unit) {
    if (editing != null) {
        StationDialog(initial = editing, categories = store.categories(), onDismiss = onClose, onSave = { edited ->
            val origin = LibraryEdits.originOf(editing)
            LibraryEdits.edit(origin, edited.name, edited.url, edited.logo)
            // A copy the user already saved or played follows the edit too.
            store.items.value.filter { it.url == editing.url || it.url == origin }.forEach {
                store.save(it.copy(name = edited.name, url = edited.url, logo = edited.logo, kind = edited.kind, category = edited.category))
            }
            onClose()
        })
    }
    if (deleting != null) GlassAlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.lib_delete_confirm, deleting.name), color = KonaColors.TextPrimary) },
        confirmButton = {
            TextButton(onClick = {
                LibraryEdits.hide(listOf(LibraryEdits.originOf(deleting)))
                store.items.value.firstOrNull { it.url == deleting.url && !it.saved }?.let { store.delete(it.id) }
                onClose()
            }) { Text(stringResource(R.string.radio_delete), color = KonaColors.Error) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel), color = KonaColors.TextSecondary) } },
    )
}

@Composable
private fun LibraryHint() = Text(
    stringResource(R.string.lib_edit_hint), color = KonaColors.TextTertiary, style = KonaTypography.bodySmall,
    modifier = Modifier.padding(horizontal = KonaSpacing.md, vertical = 4.dp),
)

@Composable
private fun RestoreHidden(edits: Map<String, com.kona.mediadownloader.playback.LibEdit>) {
    val n = edits.count { it.value.hidden }
    if (n > 0) TextButton(onClick = { LibraryEdits.restoreHidden() }, modifier = Modifier.padding(horizontal = KonaSpacing.sm)) {
        Text(stringResource(R.string.lib_restore_hidden, n), color = KonaColors.Lavender)
    }
}
