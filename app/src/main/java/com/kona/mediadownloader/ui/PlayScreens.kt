package com.kona.mediadownloader.ui

import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VideoLibrary
import com.kona.mediadownloader.ui.skin.Button
import com.kona.mediadownloader.ui.skin.neuOr
import com.kona.mediadownloader.ui.skin.NeuTabs
import com.kona.mediadownloader.ui.skin.neu
import com.kona.mediadownloader.ui.skin.neuOn
import com.kona.mediadownloader.ui.skin.neuTile
import com.kona.mediadownloader.ui.skin.neuTileMargin
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.kona.mediadownloader.ui.skin.OutlinedButton
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.PlayerActivity
import com.kona.mediadownloader.R
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.LibSort
import com.kona.mediadownloader.library.SortKey
import com.kona.mediadownloader.library.MediaEntry
import com.kona.mediadownloader.library.MediaGroup
import com.kona.mediadownloader.library.MediaSource
import com.kona.mediadownloader.library.UserLists
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

// ───────────────────────── Navigation of the KONA Play shell ─────────────────────────

/** Bottom-bar destinations of KONA Play. */
object PlayTabs {
    const val HOME = 0
    const val MUSIC = 1
    const val VIDEO = 2
    const val STREAMING = 3
    const val MORE = 4
}

/** Pages reachable from "More" (and from home cards). */
enum class MorePage { NONE, DOWNLOADS, DL_LIBRARY, SETTINGS, COUNTRIES, ABOUT }

private object CardTint {
    val Music = Color(0xFF00D4FF)
    val Video = Color(0xFF7B61FF)
    val Stream = Color(0xFFFF6B35)
    val Downloads = Color(0xFF22C55E)
    val Search = Color(0xFF3B82F6)
    val Settings = Color(0xFF94A3B8)
}

/** Keeps the unified library fresh: on start, when downloads finish, and when the app comes back. */
@Composable
fun LibrarySync() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        KonaApp.container(ctx).dao.observeAll()
            .map { l -> l.count { it.state == DownloadStatus.COMPLETED } }
            .distinctUntilChanged()
            .collectLatest { LocalLibrary.refresh(ctx) }
    }
    // "Auto rescan": the phone is scanned for new or deleted media when the app starts and comes back.
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (com.kona.mediadownloader.playback.PlayerPrefs.autoRescan(ctx) || LocalLibrary.items.value.isEmpty()) LocalLibrary.refresh(ctx)
        }
    }
    // Files added, deleted or changed on the phone (by any app) update the library on their own.
    androidx.compose.runtime.DisposableEffect(Unit) {
        val scope = kotlinx.coroutines.MainScope()
        var pending: kotlinx.coroutines.Job? = null
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                pending?.cancel()
                pending = scope.launch { kotlinx.coroutines.delay(1500); LocalLibrary.refresh(ctx) }
            }
        }
        val cr = ctx.contentResolver
        runCatching {
            cr.registerContentObserver(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            cr.registerContentObserver(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
        onDispose { runCatching { cr.unregisterContentObserver(observer) }; scope.cancel() }
    }
}

fun playEntries(ctx: android.content.Context, list: List<MediaEntry>, index: Int) {
    if (list.isEmpty()) return
    val i = index.coerceIn(0, list.lastIndex)
    if (list[i].isAudio) {
        // Sound starts right here with the bar at the bottom; videos of a mixed list are left to the player.
        val audio = list.filter { it.isAudio }
        com.kona.mediadownloader.playback.QuickPlay.items(ctx, audio.map { com.kona.mediadownloader.PlayItem(it.uri, it.title, it.artwork) }, audio.indexOf(list[i]))
        return
    }
    PlayerActivity.start(ctx, list.map { it.uri to it.title }, i, list.map { it.artwork })
}

private fun fmtDur(ms: Long): String {
    if (ms <= 0) return ""
    val s = ms / 1000
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ───────────────────────── Shared pieces ─────────────────────────

@Composable
fun MediaArt(entry: MediaEntry?, modifier: Modifier = Modifier, corner: Int = 12) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(corner.dp)
    val tint = if (entry?.isAudio != false) CardTint.Music else CardTint.Video
    Box(
        modifier.clip(shape).background(Brush.linearGradient(listOf(tint.copy(alpha = 0.35f), KonaColors.IndigoCard))),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (entry?.isAudio != false) Icons.Default.MusicNote else Icons.Default.Movie, null,
            tint = tint.copy(alpha = 0.8f), modifier = Modifier.size(28.dp)
        )
        if (entry != null) {
            val art = entry.artwork
            if (!art.isNullOrBlank()) {
                AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                val bmp by produceState<android.graphics.Bitmap?>(null, entry.uri) { value = LocalLibrary.thumbnail(ctx, entry.uri) }
                bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

/** Opens the settings from any tab; provided by the app root. */
val LocalOpenSettings = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

/** Gear button shown in the header of every main tab, so the settings are one tap away. */
@Composable
fun SettingsButton() {
    val open = LocalOpenSettings.current ?: return
    IconButton(onClick = open) { Icon(Icons.Default.Settings, stringResource(R.string.tab_settings), tint = KonaColors.TextSecondary) }
}

@Composable
internal fun PageTitle(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = KonaColors.TextPrimary) }
        else Spacer(Modifier.width(8.dp))
        Text(
            title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        actions()
        if (onBack == null) SettingsButton()
    }
}

@Composable
private fun SearchField(q: String, onQ: (String) -> Unit, modifier: Modifier = Modifier) {
    SearchBox(q, onQ, stringResource(R.string.lib_search_hint), modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

/** Asks for the read-media permission; downloads keep showing without it. */
@Composable
private fun PermissionCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        scope.launch { LocalLibrary.refresh(ctx) }
    }
    Column(
        Modifier.fillMaxWidth().padding(16.dp).neuOr(RoundedCornerShape(20.dp)) {
            clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(KonaColors.PurplePrimary.copy(alpha = 0.22f), KonaColors.IndigoCard)))
                .border(1.dp, KonaColors.IndigoBorder, RoundedCornerShape(20.dp))
        }.padding(18.dp)
    ) {
        Icon(Icons.Default.LibraryMusic, null, tint = KonaColors.PurplePrimary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.lib_perm_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.lib_perm_body), style = MaterialTheme.typography.bodyMedium, color = KonaColors.TextSecondary)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { launcher.launch(LocalLibrary.permissions()) },
                colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary)
            ) { Text(stringResource(R.string.lib_perm_allow)) }
            if (asked) OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
            }) { Text(stringResource(R.string.lib_perm_settings)) }
        }
    }
}

@Composable
private fun EmptyNote() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.lib_empty), color = KonaColors.TextTertiary)
    }
}

@Composable
private fun TrackRow(e: MediaEntry, onClick: () -> Unit) {
    val mark = playMarkOf(e.uri)
    Row(
        Modifier.fillMaxWidth().rowMark(mark, false).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box { MediaArt(e, Modifier.size(52.dp).neu(RoundedCornerShape(10.dp), depth = 3.dp), corner = 10); PlayingOverlay(mark, 10.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                e.artist ?: e.folder,
                fmtDur(e.durationMs).ifBlank { null },
                if (e.source == MediaSource.DOWNLOAD) stringResource(R.string.lib_source_download) else null,
            ).joinToString(" • ")
            Text(sub, color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GroupRow(g: MediaGroup, icon: ImageVector, cover: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).neu(RoundedCornerShape(10.dp), depth = 3.dp)) {
            CoverArt(cover, g.cover, Modifier.fillMaxSize(), corner = 10)
            Box(
                Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(KonaColors.DeepIndigo),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = KonaColors.Mauve, modifier = Modifier.size(13.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(g.title, color = KonaColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(g.subtitle, stringResource(R.string.lib_count_items, g.items.size)).joinToString(" • "),
                color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = KonaColors.TextTertiary)
    }
}

@Composable
private fun PlayAllBar(list: List<MediaEntry>) {
    val ctx = LocalContext.current
    if (list.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { playEntries(ctx, list, 0) },
            colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary),
            modifier = Modifier.weight(1f)
        ) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.lib_play_all)) }
        OutlinedButton(onClick = { playEntries(ctx, list.shuffled(), 0) }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.lib_shuffle_all))
        }
    }
}

@Composable
internal fun PlayTabRow(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    if (neuOn()) { NeuTabs(titles, selected, onSelect = onSelect); return }
    ScrollableTabRow(
        selectedTabIndex = selected,
        containerColor = Color.Transparent,
        contentColor = KonaColors.TextPrimary,
        edgePadding = 12.dp,
        divider = {},
        indicator = { pos ->
            if (selected < pos.size) TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[selected]), color = KonaColors.PurplePrimary)
        }
    ) {
        titles.forEachIndexed { i, t ->
            Tab(
                selected = i == selected, onClick = { onSelect(i) },
                text = { Text(t, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium) },
                selectedContentColor = KonaColors.TextPrimary, unselectedContentColor = KonaColors.TextSecondary
            )
        }
    }
}

// ───────────────────────── Home ─────────────────────────

@Composable
private fun FeatureCard(title: String, sub: String, icon: ImageVector, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(118.dp).neuOr(RoundedCornerShape(18.dp)) {
            clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), KonaColors.IndigoCard, KonaColors.IndigoSurface)))
                .border(1.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
        }
            .clickable(onClick = onClick).padding(11.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.weight(1f))
        Text(title, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, fontSize = 11.sp, lineHeight = 14.sp, color = KonaColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MediaTile(e: MediaEntry, onClick: () -> Unit) {
    val mark = playMarkOf(e.uri)
    Column(Modifier.width(132.dp).then(if (neuOn()) Modifier.neuTile(RoundedCornerShape(16.dp)) else Modifier).clickable(onClick = onClick).neuTileMargin()) {
        Box { MediaArt(e, Modifier.fillMaxWidth().aspectRatio(1f), corner = 16); PlayingOverlay(mark, 16.dp, 30.dp) }
        Spacer(Modifier.height(6.dp))
        Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(e.artist ?: e.folder ?: "", color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TileRow(title: String, list: List<MediaEntry>) {
    val ctx = LocalContext.current
    if (list.isEmpty()) return
    SectionHeader(title)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (neuOn()) 6.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(if (neuOn()) 16.dp else 12.dp)) {
        itemsIndexed(list, key = { _, e -> e.uri }) { i, e -> MediaTile(e) { playEntries(ctx, list, i) } }
    }
}

@Composable
fun PlayHomeScreen(onTab: (Int) -> Unit, onMore: (MorePage) -> Unit) {
    val ctx = LocalContext.current
    val items by LocalLibrary.items.collectAsState()
    val tick by LocalLibrary.statsTick.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    if (searching) {
        BackHandler { searching = false }
        LibrarySearch(items, onBack = { searching = false })
        return
    }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val recentPlayed = remember(items, tick) { LocalLibrary.recentlyPlayed(ctx, items, 20) }
    val recentAdded = remember(items) { LocalLibrary.recent(items, 20) }
    val most = remember(items, tick) { LocalLibrary.mostPlayed(ctx, items, 20) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(KonaColors.PurplePrimary.copy(alpha = 0.18f), Color.Transparent)))
                    .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp)
            ) {
                Box(Modifier.align(Alignment.TopEnd)) { SettingsButton() }
                Column {
                    Wordmark(21.sp, color = KonaColors.TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(if (hour in 4..11) R.string.home_good_morning else R.string.home_good_evening),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary
                    )
                    Text(stringResource(R.string.home_ready), style = MaterialTheme.typography.bodyMedium, color = KonaColors.TextSecondary)
                }
            }
        }
        item {
            val cards = listOf(
                Triple(R.string.tab_music, R.string.card_music_sub, Icons.Default.MusicNote) to (CardTint.Music to { onTab(PlayTabs.MUSIC) }),
                Triple(R.string.tab_video, R.string.card_video_sub, Icons.Default.Movie) to (CardTint.Video to { onTab(PlayTabs.VIDEO) }),
                Triple(R.string.tab_streaming, R.string.card_stream_sub, Icons.Default.Radio) to (CardTint.Stream to { onTab(PlayTabs.STREAMING) }),
                Triple(R.string.card_downloads, R.string.card_downloads_sub, Icons.Default.CloudDownload) to (CardTint.Downloads to { onMore(MorePage.DOWNLOADS) }),
                Triple(R.string.card_search, R.string.card_search_sub, Icons.Default.Search) to (CardTint.Search to { searching = true }),
                Triple(R.string.tab_settings, R.string.card_settings_sub, Icons.Default.Settings) to (CardTint.Settings to { onMore(MorePage.SETTINGS) }),
            )
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                cards.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (t, a) ->
                            FeatureCard(stringResource(t.first), stringResource(t.second), t.third, a.first, Modifier.weight(1f), a.second)
                        }
                    }
                }
            }
        }
        item { TileRow(stringResource(R.string.home_recent_played), recentPlayed) }
        item { TileRow(stringResource(R.string.home_recent_added), recentAdded) }
        item { TileRow(stringResource(R.string.home_most_played), most) }
    }
}

@Composable
private fun LibrarySearch(items: List<MediaEntry>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    val res = remember(items, q) { LocalLibrary.searchGroups(items, q) }
    val lists by UserLists.state.collectAsState()
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val sel = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val a = rememberLibActions(onDone = { sel.clear() })
    LibActionsHost(a)
    LaunchedEffect(openKey) { sel.clear() }
    val groups = remember(items) { LocalLibrary.albums(items) + LocalLibrary.artists(items) }
    groups.firstOrNull { it.key == openKey }?.let { g ->
        BackHandler { if (sel.isNotEmpty()) sel.clear() else openKey = null }
        GroupDetail(g, a, sel, { openKey = "album:$it" }, { openKey = "artist:$it" }) { openKey = null }
        return
    }
    var allSongs by remember(q) { mutableStateOf(false) }
    var allVideos by remember(q) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageTitle(stringResource(R.string.card_search), onBack)
        SearchField(q, { q = it })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (q.isNotBlank() && res.isEmpty) item { Text(stringResource(R.string.search_none), color = KonaColors.TextTertiary, modifier = Modifier.padding(24.dp)) }
            // Songs and videos first show a few lines, so albums and artists are in sight without scrolling far.
            fun files(title: Int, list: List<MediaEntry>, all: Boolean, showAll: () -> Unit) {
                if (list.isEmpty()) return
                item { SectionHeader(stringResource(title)) }
                val shown = if (all) list else list.take(5)
                itemsIndexed(shown, key = { _, e -> e.uri }) { i, e ->
                    LibTrackRow(e, selecting = false, selected = false, onClick = { playEntries(ctx, list, i) }, onLongClick = {}) {
                        TrackMenu(e, a, onAlbum = { openKey = "album:$it" }, onArtist = { openKey = "artist:$it" })
                    }
                }
                if (shown.size < list.size) item {
                    Text(stringResource(R.string.search_show_all, list.size), color = KonaColors.Lavender, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = showAll).padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            files(R.string.lib_tracks, res.songs, allSongs) { allSongs = true }
            if (res.albums.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.lib_albums)) }
                items(res.albums, key = { it.key }) { g -> GroupRow(g, Icons.Default.Album, lists.covers[g.key]) { openKey = g.key } }
            }
            if (res.artists.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.lib_artists)) }
                items(res.artists, key = { it.key }) { g -> GroupRow(g, Icons.Default.Person, lists.covers[g.key]) { openKey = g.key } }
            }
            files(R.string.search_videos, res.videos, allVideos) { allVideos = true }
        }
    }
}

/** Order of a list, kept in the player preferences under [name]. */
@Composable
private fun rememberSort(name: String, default: LibSort): androidx.compose.runtime.MutableState<LibSort> {
    val ctx = LocalContext.current
    return remember(name) { mutableStateOf(LibSort.parse(com.kona.mediadownloader.playback.PlayerPrefs.sort(ctx, name), default)) }
}

/** Name, date, duration or size, and the reverse of it. */
@Composable
private fun SortButton(name: String, sort: androidx.compose.runtime.MutableState<LibSort>) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    fun set(s: LibSort) { sort.value = s; com.kona.mediadownloader.playback.PlayerPrefs.setSort(ctx, name, s.store()); open = false }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort_title), tint = KonaColors.TextSecondary) }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable fun line(text: Int, on: Boolean, action: () -> Unit) = androidx.compose.material3.DropdownMenuItem(
                text = { Text(stringResource(text), color = if (on) KonaColors.Lavender else KonaColors.TextPrimary) },
                trailingIcon = { if (on) Icon(Icons.Default.Check, null, tint = KonaColors.Lavender) }, onClick = action,
            )
            SortKey.entries.forEach { k ->
                // A new choice starts the usual way round: names from A, everything else with the newest, longest or largest.
                line(when (k) { SortKey.NAME -> R.string.sort_by_name; SortKey.DATE -> R.string.sort_by_date; SortKey.DURATION -> R.string.sort_by_duration; SortKey.SIZE -> R.string.sort_by_size },
                    k == sort.value.key) { set(LibSort(k, k != SortKey.NAME)) }
            }
            androidx.compose.material3.HorizontalDivider(color = KonaColors.IndigoBorder)
            line(R.string.sort_reverse, sort.value.descending != (sort.value.key != SortKey.NAME)) { set(sort.value.copy(descending = !sort.value.descending)) }
        }
    }
}

// ───────────────────────── Music ─────────────────────────

@Composable
fun MusicScreen() {
    val ctx = LocalContext.current
    val all by LocalLibrary.items.collectAsState()
    val loading by LocalLibrary.loading.collectAsState()
    val tick by LocalLibrary.statsTick.collectAsState()
    val lists by UserLists.state.collectAsState()
    val audio = remember(all) { all.filter { it.isAudio } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var newPlaylist by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.grid(ctx, "music", false)) }
    val scope = rememberCoroutineScope()
    val sel = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val a = rememberLibActions(onDone = { sel.clear() })
    LibActionsHost(a)
    LaunchedEffect(tab, openKey) { sel.clear() }

    val sort = rememberSort("music", LibSort(SortKey.NAME, false))
    val tracks = remember(audio, sort.value) { LocalLibrary.sorted(audio, sort.value) }
    val albums = remember(audio) { LocalLibrary.albums(audio) }
    val artists = remember(audio) { LocalLibrary.artists(audio) }
    val folders = remember(audio) { LocalLibrary.folders(audio) }
    val byUri = remember(all) { all.associateBy { it.uri } }
    val goAlbum: (String) -> Unit = { openKey = "album:$it" }
    val goArtist: (String) -> Unit = { openKey = "artist:$it" }

    openKey?.let { key ->
        if (key.startsWith("pl:")) {
            BackHandler { openKey = null }
            PlaylistDetail(key.removePrefix("pl:"), byUri, a, sel, goAlbum, goArtist) { openKey = null }
            return
        }
        (albums + artists + folders).firstOrNull { it.key == key }?.let { g ->
            BackHandler { if (sel.isNotEmpty()) sel.clear() else openKey = null }
            GroupDetail(g, a, sel, goAlbum, goArtist) { openKey = null }
            return
        }
    }
    if (sel.isNotEmpty()) BackHandler { sel.clear() }
    // Title and search slide away while the list is scrolled down; the tabs stay.
    val head = rememberCollapse(tab)
    Column(Modifier.fillMaxSize().nestedScroll(head.connection)) {
        val titles = listOf(
            stringResource(R.string.lib_tracks), stringResource(R.string.ul_playlists), stringResource(R.string.ul_favorites),
            stringResource(R.string.lib_albums), stringResource(R.string.lib_artists), stringResource(R.string.lib_folders),
            stringResource(R.string.home_recent_added), stringResource(R.string.home_most_played),
        )
        val list: List<MediaEntry> = when (tab) {
            0 -> LocalLibrary.search(tracks, q)
            2 -> LocalLibrary.search(lists.favorites.mapNotNull { byUri[it] }, q)
            6 -> LocalLibrary.search(LocalLibrary.recent(audio), q)
            7 -> LocalLibrary.search(LocalLibrary.mostPlayed(ctx, audio).also { tick }, q)
            else -> emptyList()
        }
        if (sel.isNotEmpty()) {
            SelectionBar(list.filter { it.uri in sel }, list, a, onSelectAll = { sel.clear(); sel.addAll(list.map { it.uri }) }, onClear = { sel.clear() })
        } else Collapsing(head, pinned = q.isNotEmpty()) { PageTitle(stringResource(R.string.tab_music)) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
            if (tab == 0) SortButton("music", sort)
            ViewModeButton(grid) { grid = it; com.kona.mediadownloader.playback.PlayerPrefs.setGrid(ctx, "music", it) }
            IconButton(onClick = {
                scope.launch {
                    val n = a.refresh()
                    android.widget.Toast.makeText(ctx, ctx.getString(R.string.ul_refreshed, n), android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { Icon(Icons.Default.Refresh, stringResource(R.string.ul_refresh), tint = KonaColors.TextSecondary) }
        }
        SearchField(q, { q = it }) }
        PlayTabRow(titles, tab) { tab = it }
        val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(
            if (grid) GridCells.Adaptive(150.dp) else GridCells.Fixed(1), Modifier.fillMaxSize(),
            contentPadding = if (grid) PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp) else PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (grid) 10.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (grid) 12.dp else 0.dp),
        ) {
            if (!LocalLibrary.hasPermission(ctx)) item(span = full) { PermissionCard() }
            when (tab) {
                1 -> {
                    item(span = full) {
                        Row(
                            Modifier.fillMaxWidth().clickable { newPlaylist = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(KonaColors.PurplePrimary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Add, null, tint = KonaColors.Lavender)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.ul_new_playlist), color = KonaColors.Lavender, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    val pls = lists.playlists.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
                    if (pls.isEmpty()) item(span = full) { Text(stringResource(R.string.ul_no_playlists), color = KonaColors.TextTertiary, modifier = Modifier.padding(24.dp)) }
                    items(pls, key = { it.id }) { p ->
                        if (grid) CoverTile(p.name, stringResource(R.string.lib_count_items, p.items.count { it in byUri }), { CoverArt(p.cover, p.items.firstNotNullOfOrNull { byUri[it] }, it, corner = 14) }) { openKey = "pl:${p.id}" }
                        else Row(
                            Modifier.fillMaxWidth().clickable { openKey = "pl:${p.id}" }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArt(p.cover, p.items.firstNotNullOfOrNull { byUri[it] }, Modifier.size(52.dp).neu(RoundedCornerShape(10.dp), depth = 3.dp), corner = 10)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = KonaColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.lib_count_items, p.items.count { it in byUri }), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = KonaColors.TextTertiary)
                        }
                    }
                }
                3, 4, 5 -> {
                    val groups = when (tab) { 3 -> albums; 4 -> artists; else -> folders }
                        .filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
                    val icon = when (tab) { 3 -> Icons.Default.Album; 4 -> Icons.Default.Person; else -> Icons.Default.Folder }
                    if (groups.isEmpty()) item(span = full) { EmptyNote() }
                    items(groups, key = { it.key }) { g ->
                        if (grid) CoverTile(g.title, listOfNotNull(g.subtitle, stringResource(R.string.lib_count_items, g.items.size)).joinToString(" • "), { CoverArt(lists.covers[g.key], g.cover, it, corner = 14) }) { openKey = g.key }
                        else GroupRow(g, icon, lists.covers[g.key]) { openKey = g.key }
                    }
                }
                else -> {
                    if (sel.isEmpty()) item(span = full) { PlayAllBar(list) }
                    if (list.isEmpty()) item(span = full) { EmptyNote() }
                    itemsIndexed(list, key = { _, e -> e.uri }) { i, e ->
                        if (grid) MediaTile(
                            e, square = true, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                            onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, list, i) },
                            onLongClick = { toggle(sel, e.uri) },
                        ) { TrackMenu(e, a, onAlbum = goAlbum, onArtist = goArtist) }
                        else LibTrackRow(
                            e, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                            onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, list, i) },
                            onLongClick = { toggle(sel, e.uri) },
                        ) { TrackMenu(e, a, onAlbum = goAlbum, onArtist = goArtist) }
                    }
                }
            }
        }
    }
    if (newPlaylist) NameDialog(stringResource(R.string.ul_new_playlist), "", stringResource(R.string.ul_create), { newPlaylist = false }) {
        newPlaylist = false
        openKey = "pl:" + UserLists.create(it)
    }
}

private fun toggle(sel: MutableList<String>, uri: String) { if (uri in sel) sel.remove(uri) else sel.add(uri) }

@Composable
private fun GroupDetail(
    g: MediaGroup, a: LibActions, sel: MutableList<String>,
    goAlbum: (String) -> Unit, goArtist: (String) -> Unit, onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val covers by UserLists.state.collectAsState()
    Column(Modifier.fillMaxSize()) {
        if (sel.isNotEmpty()) SelectionBar(g.items.filter { it.uri in sel }, g.items, a, { sel.clear(); sel.addAll(g.items.map { it.uri }) }, { sel.clear() })
        else PageTitle(g.title, onBack) { GroupCoverMenu(g.key, a) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(covers.covers[g.key], g.cover, Modifier.size(112.dp).clickable { a.pickCover(g.key) }, corner = 18)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(g.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        g.subtitle?.let { Text(it, color = KonaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text(stringResource(R.string.lib_count_items, g.items.size), color = KonaColors.TextTertiary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (sel.isEmpty()) item { PlayAllBar(g.items) }
            itemsIndexed(g.items, key = { _, e -> e.uri }) { i, e ->
                LibTrackRow(
                    e, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                    onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, g.items, i) },
                    onLongClick = { toggle(sel, e.uri) },
                ) { TrackMenu(e, a, onAlbum = goAlbum, onArtist = goArtist) }
            }
        }
    }
}

@Composable
private fun PlaylistDetail(
    id: String, byUri: Map<String, MediaEntry>, a: LibActions, sel: MutableList<String>,
    goAlbum: (String) -> Unit, goArtist: (String) -> Unit, onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val s by UserLists.state.collectAsState()
    val p = s.playlists.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(Unit) { onBack() }; return }
    val items = p.items.mapNotNull { byUri[it] }
    val titleOf: (String) -> String = { byUri[it]?.title ?: it.substringAfterLast('/') }
    Column(Modifier.fillMaxSize()) {
        if (sel.isNotEmpty()) SelectionBar(items.filter { it.uri in sel }, items, a, { sel.clear(); sel.addAll(items.map { it.uri }) }, { sel.clear() }, playlistId = id)
        else PageTitle(p.name, onBack) { PlaylistToolsMenu(id, a, titleOf, onDeleted = onBack) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArt(p.cover, items.firstOrNull(), Modifier.size(112.dp).clickable { a.pickCover("pl:$id") }, corner = 18)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(p.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.lib_count_items, items.size), color = KonaColors.TextTertiary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (items.isEmpty()) item { Text(stringResource(R.string.ul_playlist_empty), color = KonaColors.TextTertiary, modifier = Modifier.padding(24.dp)) }
            if (sel.isEmpty()) item { PlayAllBar(items) }
            itemsIndexed(items, key = { _, e -> e.uri }) { i, e ->
                LibTrackRow(
                    e, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                    onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, items, i) },
                    onLongClick = { toggle(sel, e.uri) },
                ) { TrackMenu(e, a, playlistId = id, index = p.items.indexOf(e.uri), count = p.items.size, onAlbum = goAlbum, onArtist = goArtist) }
            }
        }
    }
}

// ───────────────────────── Video ─────────────────────────

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun VideoTile(e: MediaEntry, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, menu: @Composable () -> Unit) {
    val mark = playMarkOf(e.uri)
    Column(Modifier.neuTile(RoundedCornerShape(14.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).neuTileMargin()) {
        Box {
            MediaArt(e, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 14)
            if (!selecting) PlayingOverlay(mark, 14.dp, 30.dp)
            val d = fmtDur(e.durationMs)
            if (d.isNotEmpty()) Text(
                d, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
            if (selecting) Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(14.dp))
                    .background(if (selected) KonaColors.PurplePrimary.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.TopStart
            ) {
                Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                    tint = Color.White, modifier = Modifier.padding(8.dp).size(24.dp))
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 6.dp)) {
                Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(e.folder ?: "", color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (!selecting) menu()
        }
    }
}

@Composable
fun VideoScreen() {
    val ctx = LocalContext.current
    val all by LocalLibrary.items.collectAsState()
    val loading by LocalLibrary.loading.collectAsState()
    val lists by UserLists.state.collectAsState()
    val video = remember(all) { all.filter { !it.isAudio } }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val sel = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val a = rememberLibActions(onDone = { sel.clear() })
    LibActionsHost(a)
    LaunchedEffect(tab, openKey) { sel.clear() }
    val folders = remember(video) { LocalLibrary.folders(video) }
    var grid by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.grid(ctx, "video", true)) }
    val open = openKey?.let { k -> folders.firstOrNull { it.key == k } }
    if (open != null || sel.isNotEmpty()) BackHandler { if (sel.isNotEmpty()) sel.clear() else openKey = null }
    val byUri = remember(all) { all.associateBy { it.uri } }
    val sort = rememberSort("video", LibSort(SortKey.DATE, true))
    val folderSort = rememberSort("video_folder", LibSort(SortKey.NAME, false))
    val sorted = remember(video, sort.value) { LocalLibrary.sorted(video, sort.value) }
    val list = when {
        open != null -> LocalLibrary.sorted(open.items, folderSort.value)
        tab == 2 -> LocalLibrary.search(LocalLibrary.recent(video), q)
        tab == 3 -> LocalLibrary.search(lists.favorites.mapNotNull { byUri[it] }.filter { !it.isAudio }, q)
        else -> LocalLibrary.search(sorted, q)
    }
    val head = rememberCollapse(tab, openKey)
    Column(Modifier.fillMaxSize().nestedScroll(head.connection)) {
        if (sel.isNotEmpty()) SelectionBar(list.filter { it.uri in sel }, list, a, { sel.clear(); sel.addAll(list.map { it.uri }) }, { sel.clear() })
        else Collapsing(head, pinned = open == null && q.isNotEmpty()) { PageTitle(open?.title ?: stringResource(R.string.tab_video), onBack = open?.let { { openKey = null } }) {
            if (open != null) SortButton("video_folder", folderSort) else if (tab == 0) SortButton("video", sort)
            ViewModeButton(grid) { grid = it; com.kona.mediadownloader.playback.PlayerPrefs.setGrid(ctx, "video", it) }
            if (open != null) GroupCoverMenu(open.key, a)
            else {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                IconButton(onClick = {
                    scope.launch {
                        val n = a.refresh()
                        android.widget.Toast.makeText(ctx, ctx.getString(R.string.ul_refreshed, n), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Icon(Icons.Default.Refresh, stringResource(R.string.ul_refresh), tint = KonaColors.TextSecondary) }
            }
        }
        if (open == null) SearchField(q, { q = it }) }
        if (open == null) {
            PlayTabRow(
                listOf(stringResource(R.string.lib_all_videos), stringResource(R.string.lib_folders), stringResource(R.string.home_recent_added), stringResource(R.string.ul_favorites)),
                tab
            ) { tab = it }
        }
        LazyVerticalGrid(
            if (grid) GridCells.Adaptive(160.dp) else GridCells.Fixed(1), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(if (grid) 14.dp else 8.dp)
        ) {
            if (!LocalLibrary.hasPermission(ctx) && open == null) item(span = { GridItemSpan(maxLineSpan) }) { PermissionCard() }
            if (open == null && tab == 1) {
                val gs = folders.filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
                if (gs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyNote() }
                items(gs, key = { it.key }, span = { GridItemSpan(maxLineSpan) }) { g -> GroupRow(g, Icons.Default.Folder, lists.covers[g.key]) { openKey = g.key } }
            } else {
                if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyNote() }
                items(list, key = { it.uri }) { e ->
                    if (!grid) VideoListRow(
                        e, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                        onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, list, list.indexOf(e)) },
                        onLongClick = { toggle(sel, e.uri) },
                    ) { TrackMenu(e, a) }
                    else VideoTile(
                        e, selecting = sel.isNotEmpty(), selected = e.uri in sel,
                        onClick = { if (sel.isNotEmpty()) toggle(sel, e.uri) else playEntries(ctx, list, list.indexOf(e)) },
                        onLongClick = { toggle(sel, e.uri) },
                    ) { TrackMenu(e, a) }
                }
            }
        }
    }
}

// ───────────────────────── More ─────────────────────────

@Composable
private fun MoreRow(title: String, sub: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .neuOr(RoundedCornerShape(16.dp)) { clip(RoundedCornerShape(16.dp)).background(KonaColors.IndigoCard) }
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = KonaColors.TextPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(sub, color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = KonaColors.TextTertiary)
    }
}

@Composable
fun MoreScreen(onOpen: (MorePage) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageTitle(stringResource(R.string.tab_more))
        MoreRow(stringResource(R.string.tab_settings), stringResource(R.string.more_settings_sub), Icons.Default.Settings, CardTint.Settings) { onOpen(MorePage.SETTINGS) }
        MoreRow(stringResource(R.string.more_downloads), stringResource(R.string.more_downloads_sub), Icons.Default.CloudDownload, CardTint.Downloads) { onOpen(MorePage.DOWNLOADS) }
        MoreRow(stringResource(R.string.more_dl_library), stringResource(R.string.more_dl_library_sub), Icons.Default.VideoLibrary, CardTint.Video) { onOpen(MorePage.DL_LIBRARY) }
        MoreRow(stringResource(R.string.more_countries), stringResource(R.string.more_countries_sub), Icons.Default.Public, CardTint.Stream) { onOpen(MorePage.COUNTRIES) }
        MoreRow(stringResource(R.string.settings_about), stringResource(R.string.more_about_sub), Icons.Default.Info, CardTint.Search) { onOpen(MorePage.ABOUT) }
    }
}


/** Switches a section between grid and list display. */
@Composable
private fun ViewModeButton(grid: Boolean, onChange: (Boolean) -> Unit) {
    IconButton(onClick = { onChange(!grid) }) {
        Icon(
            if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
            stringResource(if (grid) R.string.view_list else R.string.view_grid),
            tint = KonaColors.TextSecondary
        )
    }
}

/** A song in grid display: square artwork, title, artist and the file menu. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(e: MediaEntry, square: Boolean, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, menu: @Composable () -> Unit) {
    val mark = playMarkOf(e.uri)
    Column(Modifier.neuTile(RoundedCornerShape(14.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).neuTileMargin()) {
        Box {
            MediaArt(e, Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f), corner = 14)
            if (!selecting) PlayingOverlay(mark, 14.dp, 30.dp)
            if (selecting) Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(14.dp))
                    .background(if (selected) KonaColors.PurplePrimary.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.TopStart
            ) {
                Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                    tint = Color.White, modifier = Modifier.padding(8.dp).size(24.dp))
            }
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 6.dp)) {
                Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(e.artist ?: e.folder ?: "", color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!selecting) menu()
        }
    }
}

/** An album, artist, folder or playlist in grid display. */
@Composable
private fun CoverTile(title: String, sub: String, cover: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    Column(Modifier.neuTile(RoundedCornerShape(14.dp)).clickable(onClick = onClick).neuTileMargin()) {
        cover(Modifier.fillMaxWidth().aspectRatio(1f))
        Text(title, color = KonaColors.TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(sub, color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A video in list display: small thumbnail beside the title. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun VideoListRow(e: MediaEntry, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, menu: @Composable () -> Unit) {
    val mark = playMarkOf(e.uri)
    Row(
        Modifier.fillMaxWidth().then(if (neuOn()) Modifier.neuTile(RoundedCornerShape(12.dp)) else Modifier.clip(RoundedCornerShape(12.dp)))
            .background(mark.rowColor(selected))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            MediaArt(e, Modifier.width(128.dp).aspectRatio(16f / 9f), corner = 10)
            if (!selecting) PlayingOverlay(mark, 10.dp)
            val d = fmtDur(e.durationMs)
            if (d.isNotEmpty()) Text(
                d, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 5.dp, vertical = 1.dp)
            )
            if (selecting) Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.folder ?: "", color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        if (!selecting) menu()
    }
}
