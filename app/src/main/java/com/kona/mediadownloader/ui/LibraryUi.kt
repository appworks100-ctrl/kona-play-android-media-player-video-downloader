package com.kona.mediadownloader.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.RingVolume
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kona.mediadownloader.R
import com.kona.mediadownloader.ui.skin.neu
import com.kona.mediadownloader.ui.skin.neuOr
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.MediaActions
import com.kona.mediadownloader.library.MediaEntry
import com.kona.mediadownloader.library.MediaSource
import com.kona.mediadownloader.library.UserLists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Library file actions with their dialogs: favourites, playlists, share, details, rename / tags,
 * ringtone, delete and cover images. Create with [rememberLibActions] and place [LibActionsHost] once.
 */
class LibActions internal constructor(private val ctx: Context, private val scope: CoroutineScope) {
    var addTo by mutableStateOf<List<MediaEntry>?>(null)
    var editing by mutableStateOf<MediaEntry?>(null)
    var details by mutableStateOf<MediaEntry?>(null)
    var confirmDelete by mutableStateOf<List<MediaEntry>?>(null)
    var newPlaylist by mutableStateOf(false)
    private var pendingDelete: List<MediaEntry> = emptyList()
    private var pendingWrite: (() -> Unit)? = null
    private var coverTarget: String? = null
    internal lateinit var consent: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult>
    internal lateinit var picker: ManagedActivityResultLauncher<Array<String>, Uri?>

    /** Called after an action that should end the selection (delete, add to playlist...). */
    var onDone: () -> Unit = {}

    private fun toast(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
    private fun str(id: Int, vararg args: Any) = ctx.getString(id, *args)

    fun share(list: List<MediaEntry>) {
        if (list.isEmpty()) return
        runCatching { ctx.startActivity(MediaActions.shareIntent(list).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun toggleFavorite(list: List<MediaEntry>) = UserLists.toggleFavorite(list.map { it.uri })

    /** Adds to the queue without interrupting what plays; with nothing loaded it starts playing. */
    fun enqueue(list: List<MediaEntry>, next: Boolean) = com.kona.mediadownloader.playback.QuickPlay.enqueue(
        ctx, list.map { com.kona.mediadownloader.PlayItem(it.uri, it.title, it.artwork) }, next) { playEntries(ctx, list, 0) }

    fun addToPlaylist(list: List<MediaEntry>) { if (list.isNotEmpty()) addTo = list }

    internal fun addTo(playlistId: String, list: List<MediaEntry>) {
        UserLists.add(playlistId, list.map { it.uri })
        toast(str(R.string.ul_added_to, UserLists.playlist(playlistId)?.name ?: ""))
        addTo = null
        onDone()
    }

    /** Asks first; other apps' media files on Android 11+ are confirmed by the system dialog instead. */
    fun delete(list: List<MediaEntry>) {
        if (list.isEmpty()) return
        if (android.os.Build.VERSION.SDK_INT >= 30 && list.all { MediaActions.isMediaStore(it.uri) && it.source == MediaSource.PHONE }) doDelete(list)
        else confirmDelete = list
    }

    internal fun doDelete(list: List<MediaEntry>) {
        confirmDelete = null
        scope.launch {
            when (val o = MediaActions.delete(ctx, list)) {
                is MediaActions.Outcome.NeedConsent -> {
                    pendingDelete = o.items
                    runCatching { consent.launch(IntentSenderRequest.Builder(o.sender).build()) }
                        .onFailure { pendingDelete = emptyList(); toast(str(R.string.ul_failed, it.message ?: "")) }
                }
                is MediaActions.Outcome.Done -> { toast(str(R.string.ul_deleted)); onDone() }
                is MediaActions.Outcome.Failed -> toast(str(R.string.ul_failed, o.reason))
            }
        }
    }

    fun ringtone(e: MediaEntry) {
        if (!MediaActions.canSetRingtone(ctx)) {
            toast(str(R.string.ul_ringtone_perm))
            runCatching { ctx.startActivity(MediaActions.ringtonePermissionIntent(ctx)) }
            return
        }
        toast(str(if (MediaActions.setRingtone(ctx, e)) R.string.ul_ringtone_done else R.string.ul_ringtone_failed))
    }

    fun saveTags(e: MediaEntry, title: String, artist: String, album: String, fileName: String?) {
        scope.launch {
            when (val o = MediaActions.saveTags(ctx, e, title, artist, album, fileName)) {
                is MediaActions.Outcome.NeedConsent -> {
                    pendingWrite = { saveTags(e, title, artist, album, fileName) }
                    runCatching { consent.launch(IntentSenderRequest.Builder(o.sender).build()) }
                        .onFailure { pendingWrite = null; toast(str(R.string.ul_tags_failed)) }
                }
                is MediaActions.Outcome.Done -> { editing = null; toast(str(R.string.ul_tags_saved)) }
                is MediaActions.Outcome.Failed -> { editing = null; toast(str(R.string.ul_tags_failed)) }
            }
        }
    }

    /** Picks an image for a playlist ("pl:<id>") or a folder / album group key. */
    fun pickCover(target: String) {
        coverTarget = target
        runCatching { picker.launch(arrayOf("image/*")) }
    }

    fun resetCover(target: String) {
        if (target.startsWith("pl:")) UserLists.setCover(target.removePrefix("pl:"), null) else UserLists.setGroupCover(target, null)
        if (target.startsWith(UserLists.ART_PREFIX)) scope.launch { LocalLibrary.refresh(ctx) }
    }

    internal fun onCover(uri: Uri?) {
        val t = coverTarget ?: return
        coverTarget = null
        if (uri == null) return
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        if (t.startsWith("pl:")) UserLists.setCover(t.removePrefix("pl:"), uri.toString()) else UserLists.setGroupCover(t, uri.toString())
        // A song's own artwork shows in the lists, the player and the car once the library reloads.
        if (t.startsWith(UserLists.ART_PREFIX)) scope.launch { LocalLibrary.refresh(ctx) }
    }

    internal fun onConsent(ok: Boolean) {
        val del = pendingDelete
        val write = pendingWrite
        pendingDelete = emptyList(); pendingWrite = null
        if (!ok) return
        when {
            del.isNotEmpty() -> scope.launch {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    // The system dialog already deleted the files.
                    MediaActions.afterDelete(ctx, del.map { it.uri })
                    toast(str(R.string.ul_deleted)); onDone()
                } else doDelete(del)
            }
            write != null -> write()
        }
    }

    suspend fun refresh(): Int {
        LocalLibrary.refresh(ctx)
        return LocalLibrary.items.value.size
    }
}

@Composable
fun rememberLibActions(onDone: () -> Unit = {}): LibActions {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val a = remember { LibActions(ctx, scope) }
    a.onDone = onDone
    a.consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        a.onConsent(r.resultCode == Activity.RESULT_OK)
    }
    a.picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { a.onCover(it) }
    return a
}

// ───────────────────────── Rows, menus and the selection bar ─────────────────────────

/** A song row with long-press selection and a three-dot menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibTrackRow(
    e: MediaEntry, selecting: Boolean, selected: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, menu: @Composable () -> Unit,
) {
    val favs by UserLists.state.collectAsState()
    val mark = playMarkOf(e.uri)
    Row(
        Modifier.fillMaxWidth()
            .rowMark(mark, selected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            MediaArt(e, Modifier.size(52.dp).neu(RoundedCornerShape(10.dp), depth = 3.dp), corner = 10)
            if (!selecting) PlayingOverlay(mark, 10.dp)
            if (selecting) Box(Modifier.matchParentSizeCompat().clip(RoundedCornerShape(10.dp)).background(KonaColors.DeepIndigo.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                    tint = if (selected) KonaColors.Lavender else KonaColors.TextSecondary, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = mark.titleColor(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                e.artist ?: e.folder,
                fmtDuration(e.durationMs).ifBlank { null },
                if (e.source == MediaSource.DOWNLOAD) stringResource(R.string.lib_source_download) else null,
            ).joinToString(" • ")
            Text(sub, color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (e.uri in favs.favorites) Icon(Icons.Filled.Favorite, null, tint = KonaColors.PurplePrimary, modifier = Modifier.size(16.dp))
        if (!selecting) menu() else Spacer(Modifier.width(8.dp))
    }
}

private fun Modifier.matchParentSizeCompat() = this.size(52.dp)

/** The three-dot menu of one file. Playlist actions show when [playlistId] is set. */
@Composable
fun TrackMenu(
    e: MediaEntry, a: LibActions,
    playlistId: String? = null, index: Int = -1, count: Int = 0,
    onAlbum: ((String) -> Unit)? = null, onArtist: ((String) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val fav = UserLists.state.collectAsState().value.favorites.contains(e.uri)
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.ul_more), tint = KonaColors.TextSecondary) }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable fun item(icon: ImageVector, text: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(text), color = KonaColors.TextPrimary) },
                leadingIcon = { Icon(icon, null, tint = KonaColors.Mauve) },
                onClick = { open = false; action() },
            )
            item(Icons.AutoMirrored.Filled.PlaylistPlay, R.string.queue_play_next) { a.enqueue(listOf(e), true) }
            item(Icons.AutoMirrored.Filled.QueueMusic, R.string.queue_add) { a.enqueue(listOf(e), false) }
            item(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (fav) R.string.ul_fav_remove else R.string.ul_fav_add) { a.toggleFavorite(listOf(e)) }
            item(Icons.AutoMirrored.Filled.PlaylistAdd, R.string.ul_add_to_playlist) { a.addToPlaylist(listOf(e)) }
            if (playlistId != null) {
                if (index > 0) item(Icons.Filled.ArrowUpward, R.string.ul_move_up) { UserLists.move(playlistId, index, index - 1) }
                if (index in 0 until count - 1) item(Icons.Filled.ArrowDownward, R.string.ul_move_down) { UserLists.move(playlistId, index, index + 1) }
                item(Icons.Filled.RemoveCircleOutline, R.string.ul_remove_from_playlist) { UserLists.remove(playlistId, listOf(e.uri)) }
            }
            item(Icons.Filled.Share, R.string.ul_share) { a.share(listOf(e)) }
            item(Icons.Filled.Info, R.string.ul_details) { a.details = e }
            item(Icons.Filled.Edit, R.string.ul_edit_tags) { a.editing = e }
            val ctx = LocalContext.current
            item(Icons.Filled.ContentCut, R.string.ed_open) { com.kona.mediadownloader.EditorActivity.start(ctx, e.uri, e.title, e.isAudio) }
            if (e.isAudio) item(Icons.Filled.Image, R.string.ul_change_art) { a.pickCover(UserLists.ART_PREFIX + e.uri) }
            if (e.isAudio && UserLists.artFor(e.uri) != null) item(Icons.Filled.Image, R.string.ul_reset_art) { a.resetCover(UserLists.ART_PREFIX + e.uri) }
            if (e.isAudio && e.album != null && onAlbum != null) item(Icons.Filled.Album, R.string.ul_go_album) { onAlbum(e.album) }
            if (e.isAudio && e.artist != null && onArtist != null) item(Icons.Filled.Person, R.string.ul_go_artist) { onArtist(e.artist) }
            if (e.isAudio) item(Icons.Filled.RingVolume, R.string.ul_ringtone) { a.ringtone(e) }
            HorizontalDivider(color = KonaColors.IndigoBorder)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ul_delete_file), color = KonaColors.Warning) },
                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = KonaColors.Warning) },
                onClick = { open = false; a.delete(listOf(e)) },
            )
        }
    }
}

/** Replaces the page title while files are selected. */
@Composable
fun SelectionBar(
    selected: List<MediaEntry>, total: List<MediaEntry>, a: LibActions,
    onSelectAll: () -> Unit, onClear: () -> Unit, playlistId: String? = null,
) {
    var more by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
            .neuOr(RoundedCornerShape(16.dp), depth = 4.dp) { clip(RoundedCornerShape(16.dp)).background(KonaColors.IndigoCard) }.padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClear) { Icon(Icons.Filled.Close, null, tint = KonaColors.TextPrimary) }
        Text(stringResource(R.string.ul_selected, selected.size), color = KonaColors.TextPrimary, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f), maxLines = 1)
        if (selected.size < total.size) IconButton(onClick = onSelectAll) { Icon(Icons.Filled.SelectAll, stringResource(R.string.ul_select_all), tint = KonaColors.Lavender) }
        IconButton(onClick = { a.addToPlaylist(selected) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.ul_add_to_playlist), tint = KonaColors.Lavender) }
        IconButton(onClick = { a.share(selected) }) { Icon(Icons.Filled.Share, stringResource(R.string.ul_share), tint = KonaColors.Lavender) }
        IconButton(onClick = { a.delete(selected) }) { Icon(Icons.Filled.Delete, stringResource(R.string.ul_delete_file), tint = KonaColors.Warning) }
        Box {
            IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.ul_more), tint = KonaColors.TextSecondary) }
            GlassDropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                val allFav = selected.all { UserLists.isFavorite(it.uri) }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.queue_play_next), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.enqueue(selected, true); onClear() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.queue_add), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.enqueue(selected, false); onClear() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(if (allFav) R.string.ul_fav_remove else R.string.ul_fav_add), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(if (allFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.toggleFavorite(selected); onClear() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ul_new_playlist), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.Add, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.addTo = selected; a.newPlaylist = true },
                )
                if (playlistId != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.ul_remove_from_playlist), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; UserLists.remove(playlistId, selected.map { it.uri }); onClear() },
                )
                if (selected.size == 1) DropdownMenuItem(
                    text = { Text(stringResource(R.string.ul_edit_tags), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.Edit, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.editing = selected.first() },
                )
                if (selected.size == 1) DropdownMenuItem(
                    text = { Text(stringResource(R.string.ul_details), color = KonaColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Filled.Info, null, tint = KonaColors.Mauve) },
                    onClick = { more = false; a.details = selected.first() },
                )
            }
        }
    }
}

/** Cover of a playlist or group: the user's image when set, otherwise the first item's art. */
@Composable
fun CoverArt(image: String?, fallback: MediaEntry?, modifier: Modifier, corner: Int = 12) {
    if (image != null) Box(modifier.clip(RoundedCornerShape(corner.dp)).background(KonaColors.IndigoCard)) {
        AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } else MediaArt(fallback, modifier, corner)
}

// ───────────────────────── Dialogs ─────────────────────────

@Composable
fun LibActionsHost(a: LibActions) {
    a.addTo?.let { list -> AddToPlaylistDialog(a, list) }
    a.editing?.let { e -> EditTagsDialog(a, e) }
    a.details?.let { e -> DetailsDialog(e) { a.details = null } }
    a.confirmDelete?.let { list ->
        GlassAlertDialog(
            onDismissRequest = { a.confirmDelete = null },
            title = { Text(stringResource(R.string.ul_delete_file)) },
            text = { Text(stringResource(R.string.ul_delete_confirm, list.size)) },
            confirmButton = { TextButton(onClick = { a.doDelete(list) }) { Text(stringResource(R.string.delete), color = KonaColors.Warning) } },
            dismissButton = { TextButton(onClick = { a.confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.ul_playlist_name)) }) },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AddToPlaylistDialog(a: LibActions, list: List<MediaEntry>) {
    val s by UserLists.state.collectAsState()
    if (a.newPlaylist || s.playlists.isEmpty()) {
        NameDialog(stringResource(R.string.ul_new_playlist), "", stringResource(R.string.ul_create),
            onDismiss = { a.newPlaylist = false; a.addTo = null }) { name ->
            val id = UserLists.create(name)
            a.newPlaylist = false
            a.addTo(id, list)
        }
        return
    }
    GlassAlertDialog(
        onDismissRequest = { a.addTo = null },
        title = { Text(stringResource(R.string.ul_add_to_playlist)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().clickable { a.newPlaylist = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Add, null, tint = KonaColors.Lavender)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.ul_new_playlist), color = KonaColors.Lavender, fontWeight = FontWeight.SemiBold)
                    }
                }
                items(s.playlists, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { a.addTo(p.id, list) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.QueueMusic, null, tint = KonaColors.Mauve)
                        Spacer(Modifier.width(12.dp))
                        Text(p.name, color = KonaColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.items.size}", color = KonaColors.TextTertiary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { a.addTo = null }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun EditTagsDialog(a: LibActions, e: MediaEntry) {
    val ctx = LocalContext.current
    var title by remember(e.uri) { mutableStateOf(e.title) }
    var artist by remember(e.uri) { mutableStateOf(e.artist.orEmpty()) }
    var album by remember(e.uri) { mutableStateOf(e.album.orEmpty()) }
    var file by remember(e.uri) { mutableStateOf<String?>(null) }
    var mp3 by remember(e.uri) { mutableStateOf(false) }
    LaunchedEffect(e.uri) {
        withContext(Dispatchers.IO) {
            mp3 = MediaActions.isMp3(ctx, e)
            if (mp3) MediaActions.readTags(ctx, e).let { t ->
                t["TIT2"]?.takeIf { it.isNotBlank() && title == e.title }?.let { title = it }
                t["TPE1"]?.takeIf { it.isNotBlank() && artist.isBlank() }?.let { artist = it }
                t["TALB"]?.takeIf { it.isNotBlank() && album.isBlank() }?.let { album = it }
            }
            if (MediaActions.isMediaStore(e.uri)) file = MediaActions.fileInfo(ctx, e.uri).name?.substringBeforeLast('.')
        }
    }
    GlassAlertDialog(
        onDismissRequest = { a.editing = null },
        title = { Text(stringResource(R.string.ul_edit_tags)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text(stringResource(R.string.ul_title)) })
                if (e.isAudio) {
                    OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text(stringResource(R.string.ul_artist)) })
                    OutlinedTextField(album, { album = it }, singleLine = true, label = { Text(stringResource(R.string.ul_album)) })
                }
                file?.let { f -> OutlinedTextField(f, { file = it }, singleLine = true, label = { Text(stringResource(R.string.ul_file_name)) }) }
                Text(stringResource(if (mp3) R.string.ul_tags_note_mp3 else R.string.ul_tags_note_other),
                    color = KonaColors.TextTertiary, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { a.saveTags(e, title.trim().ifBlank { e.title }, artist.trim(), album.trim(), file) }) {
                Text(stringResource(R.string.ul_save))
            }
        },
        dismissButton = { TextButton(onClick = { a.editing = null }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun DetailsDialog(e: MediaEntry, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var info by remember(e.uri) { mutableStateOf<MediaActions.FileInfo?>(null) }
    LaunchedEffect(e.uri) { info = withContext(Dispatchers.IO) { MediaActions.fileInfo(ctx, e.uri) } }
    val rows = listOfNotNull(
        R.string.ul_title to e.title,
        e.artist?.let { R.string.ul_artist to it },
        e.album?.let { R.string.ul_album to it },
        R.string.ul_detail_duration to fmtDuration(e.durationMs).ifBlank { "—" },
        R.string.ul_detail_size to Formatter.formatShortFileSize(ctx, info?.size ?: e.sizeBytes),
        R.string.ul_detail_format to (e.mime ?: "—"),
        R.string.ul_detail_folder to (info?.folder ?: e.folder ?: "—"),
        info?.name?.let { R.string.ul_detail_file to it },
        R.string.ul_detail_added to (if (e.addedAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.addedAt)) else "—"),
        R.string.ul_detail_source to stringResource(if (e.source == MediaSource.DOWNLOAD) R.string.lib_source_download else R.string.ul_source_phone),
    )
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ul_details)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { (label, value) ->
                    Column {
                        Text(stringResource(label), color = KonaColors.TextTertiary, style = MaterialTheme.typography.labelMedium)
                        Text(value, color = KonaColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

// ───────────────────────── Playlists ─────────────────────────

/** Playlist tools menu: rename, cover, sort, duplicate, share as M3U, delete. */
@Composable
fun PlaylistToolsMenu(id: String, a: LibActions, titleOf: (String) -> String, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    val p = UserLists.state.collectAsState().value.playlists.firstOrNull { it.id == id } ?: return
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val copyName = stringResource(R.string.ul_copy_suffix, p.name)
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.ul_more), tint = KonaColors.TextPrimary) }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable fun item(icon: ImageVector, text: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(text), color = KonaColors.TextPrimary) },
                leadingIcon = { Icon(icon, null, tint = KonaColors.Mauve) },
                onClick = { open = false; action() },
            )
            item(Icons.Filled.Edit, R.string.ul_rename) { renaming = true }
            item(Icons.Filled.Image, R.string.ul_change_cover) { a.pickCover("pl:$id") }
            if (p.cover != null) item(Icons.Filled.Image, R.string.ul_reset_cover) { a.resetCover("pl:$id") }
            item(Icons.Filled.SortByAlpha, R.string.ul_sort_az) { UserLists.sort(id, titleOf) }
            item(Icons.Filled.ContentCopy, R.string.ul_duplicate) { UserLists.duplicate(id, copyName) }
            item(Icons.Filled.Share, R.string.ul_share_m3u) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, p.name + ".m3u").putExtra(Intent.EXTRA_TEXT, UserLists.toM3u(p, titleOf))
                runCatching { ctx.startActivity(Intent.createChooser(send, null)) }
            }
            HorizontalDivider(color = KonaColors.IndigoBorder)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ul_delete_playlist), color = KonaColors.Warning) },
                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = KonaColors.Warning) },
                onClick = { open = false; deleting = true },
            )
        }
    }
    if (renaming) NameDialog(stringResource(R.string.ul_rename), p.name, stringResource(R.string.ul_save), { renaming = false }) {
        UserLists.rename(id, it); renaming = false
    }
    if (deleting) GlassAlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(stringResource(R.string.ul_delete_playlist)) },
        text = { Text(stringResource(R.string.ul_delete_playlist_confirm, p.name)) },
        confirmButton = { TextButton(onClick = { deleting = false; UserLists.delete(id); onDeleted() }) { Text(stringResource(R.string.delete), color = KonaColors.Warning) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Cover menu for a folder or album: change or reset its image. */
@Composable
fun GroupCoverMenu(key: String, a: LibActions) {
    val custom = UserLists.state.collectAsState().value.covers.containsKey(key)
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.ul_more), tint = KonaColors.TextPrimary) }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ul_change_cover), color = KonaColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Filled.Image, null, tint = KonaColors.Mauve) },
                onClick = { open = false; a.pickCover(key) },
            )
            if (custom) DropdownMenuItem(
                text = { Text(stringResource(R.string.ul_reset_cover), color = KonaColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Filled.Image, null, tint = KonaColors.Mauve) },
                onClick = { open = false; a.resetCover(key) },
            )
        }
    }
}

fun fmtDuration(ms: Long): String {
    if (ms <= 0) return ""
    val s = ms / 1000
    return if (s >= 3600) String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    else String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60)
}

@Suppress("unused")
private val circle = CircleShape
