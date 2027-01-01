package com.kona.mediadownloader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.kona.mediadownloader.PlaybackPositions
import com.kona.mediadownloader.R

/** One line of the queue. The same file can be in it twice, so [key] also counts its appearances. */
private class QueueRow(val key: String, val item: MediaItem)

/** Order of the lines while one of them is dragged; the player is told once, when the finger lifts. */
private class QueueDrag(val rows: MutableList<QueueRow>, val list: LazyListState) {
    var key by mutableStateOf<String?>(null)
    var offset by mutableFloatStateOf(0f)
    private var from = -1
    private var seen: LazyListLayoutInfo? = null

    fun start(k: String) { from = rows.indexOfFirst { it.key == k }; if (from >= 0) { key = k; offset = 0f } }

    /** Changes places with the line whose area the middle of the dragged one has reached. */
    fun settle() {
        val k = key ?: return
        val info = list.layoutInfo
        if (info === seen) return // the last change is not laid out yet
        val me = info.visibleItemsInfo.firstOrNull { it.key == k } ?: return
        val middle = me.offset + me.size / 2f + offset
        val other = info.visibleItemsInfo.firstOrNull { it.key != k && middle >= it.offset && middle < it.offset + it.size } ?: return
        val a = rows.indexOfFirst { it.key == k }
        val b = rows.indexOfFirst { it.key == other.key }
        if (a < 0 || b < 0) return
        // Enough of the way that the lines do not jump back and forth when their heights differ.
        val target = if (b > a) other.offset + other.size - me.size else other.offset
        if (kotlin.math.abs(me.offset + offset - target) > kotlin.math.abs(offset)) return
        seen = info
        // The list would otherwise scroll along with its first line.
        if (a == list.firstVisibleItemIndex || b == list.firstVisibleItemIndex) list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        rows.add(b, rows.removeAt(a))
        offset += me.offset - target
    }

    /** Old and new place, or null when nothing changed. */
    fun end(): Pair<Int, Int>? {
        val to = rows.indexOfFirst { it.key == key }
        val r = if (from >= 0 && to >= 0 && from != to) from to to else null
        key = null; offset = 0f; from = -1; seen = null
        return r
    }
}

/** "Up next": drag the handle to reorder, swipe a line away to remove it, tap to play. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(player: Player, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val rows = remember { mutableStateListOf<QueueRow>() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (player.currentMediaItemIndex - 1).coerceAtLeast(0))
    val drag = remember { QueueDrag(rows, listState) }
    var current by remember { mutableStateOf<String?>(null) }
    fun sync() {
        if (drag.key != null) return
        val count = HashMap<String, Int>()
        val next = (0 until player.mediaItemCount).map { i ->
            val item = player.getMediaItemAt(i)
            val n = count.merge(item.mediaId, 1, Int::plus)
            QueueRow("$n|${item.mediaId}", item)
        }
        if (next.map { it.key } != rows.map { it.key }) { rows.clear(); rows.addAll(next) }
        current = next.getOrNull(player.currentMediaItemIndex)?.key
    }
    remember(player) { sync(); 0 }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) sync()
            }
        }
        player.addListener(l); onDispose { player.removeListener(l) }
    }
    fun drop() { drag.end()?.let { (a, b) -> player.moveMediaItem(a, b) }; sync() }
    fun remove(key: String) { val i = rows.indexOfFirst { it.key == key }; if (i in 0 until player.mediaItemCount && key != current) player.removeMediaItem(i) }

    // Near the edges the list moves on under the finger.
    LaunchedEffect(drag.key) {
        while (drag.key != null) {
            withFrameNanos { }
            val info = listState.layoutInfo
            val me = info.visibleItemsInfo.firstOrNull { it.key == drag.key } ?: continue
            val top = me.offset + drag.offset
            val step = when {
                top < info.viewportStartOffset -> -14f
                top + me.size > info.viewportEndOffset -> 14f
                else -> 0f
            }
            if (step != 0f) { drag.offset += listState.scrollBy(step); drag.settle() }
        }
    }

    GlassSheet(onDismiss) {
        Row(Modifier.fillMaxWidth().padding(end = KonaSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SheetTitle(stringResource(R.string.up_next)) }
            // What plays now goes on; everything around it leaves the queue.
            if (rows.size > 1) GlassChip(stringResource(R.string.queue_clear), false) {
                val i = player.currentMediaItemIndex
                if (i + 1 < player.mediaItemCount) player.removeMediaItems(i + 1, player.mediaItemCount)
                if (i > 0) player.removeMediaItems(0, i)
            }
        }
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), state = listState) {
            itemsIndexed(rows, key = { _, r -> r.key }) { i, r ->
                val on = r.key == current
                val held = r.key == drag.key
                val swipe = rememberSwipeToDismissBoxState()
                LaunchedEffect(swipe.currentValue) { if (swipe.currentValue != SwipeToDismissBoxValue.Settled) remove(r.key) }
                val up = stringResource(R.string.queue_move_up)
                val down = stringResource(R.string.queue_move_down)
                val away = stringResource(R.string.queue_remove)
                SwipeToDismissBox(
                    state = swipe,
                    enableDismissFromStartToEnd = !on && drag.key == null, enableDismissFromEndToStart = !on && drag.key == null,
                    modifier = (if (held) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offset } else Modifier).semantics {
                        customActions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction(up) { player.moveMediaItem(i, i - 1); true } else null,
                            if (i < rows.size - 1) CustomAccessibilityAction(down) { player.moveMediaItem(i, i + 1); true } else null,
                            if (!on) CustomAccessibilityAction(away) { remove(r.key); true } else null,
                        )
                    },
                    backgroundContent = {
                        if (swipe.dismissDirection != SwipeToDismissBoxValue.Settled) Box(
                            Modifier.fillMaxSize().background(KonaColors.Warning.copy(alpha = 0.18f)).padding(horizontal = 20.dp),
                            contentAlignment = if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                        ) { Icon(Icons.Filled.Delete, null, tint = KonaColors.Warning) }
                    },
                ) { QueueLine(r.item, on, held,
                    onClick = {
                        val at = rows.indexOfFirst { it.key == r.key }
                        if (at >= 0) { player.seekTo(at, if (on) 0L else PlaybackPositions.get(ctx, r.item.mediaId)); player.play(); onDismiss() }
                    },
                    onDragStart = { drag.start(r.key) }, onDrag = { drag.offset += it; drag.settle() }, onDragEnd = { drop() }) }
            }
        }
        Spacer(Modifier.height(KonaSpacing.md))
    }
}

@Composable
private fun QueueLine(item: MediaItem, on: Boolean, held: Boolean, onClick: () -> Unit, onDragStart: () -> Unit, onDrag: (Float) -> Unit, onDragEnd: () -> Unit) {
    val started by rememberUpdatedState(onDragStart)
    val moved by rememberUpdatedState(onDrag)
    val ended by rememberUpdatedState(onDragEnd)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick)
            .background(if (held) Glass.sheet else if (on) Glass.active.copy(alpha = 0.16f) else Color.Transparent)
            .padding(start = KonaSpacing.md, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Glass.button), contentAlignment = Alignment.Center) {
            val art = item.mediaMetadata.artworkUri
            if (art != null) coil.compose.AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp))
            else Icon(Icons.Filled.MusicNote, null, tint = Glass.textDim)
        }
        Spacer(Modifier.width(KonaSpacing.sm))
        Text(item.mediaMetadata.title?.toString().orEmpty(), fontSize = 13.sp, lineHeight = 17.sp,
            color = if (on) Glass.accent else Glass.text, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(52.dp, 44.dp).pointerInput(Unit) {
                detectDragGestures(onDragStart = { started() }, onDragEnd = { ended() }, onDragCancel = { ended() }) { c, d -> c.consume(); moved(d.y) }
            },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.DragHandle, stringResource(R.string.queue_drag), tint = Glass.textDim) }
    }
}
