package com.kona.mediadownloader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.TextureView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.edit.CropRect
import com.kona.mediadownloader.edit.EditMath
import com.kona.mediadownloader.edit.EditRequest
import com.kona.mediadownloader.edit.EditSource
import com.kona.mediadownloader.edit.MediaEditor
import com.kona.mediadownloader.edit.OutFormat
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.ui.Glass
import com.kona.mediadownloader.ui.GlassChip
import com.kona.mediadownloader.ui.GlassKey
import com.kona.mediadownloader.ui.GlassSwitch
import com.kona.mediadownloader.ui.KonaColors
import com.kona.mediadownloader.ui.KonaTheme
import com.kona.mediadownloader.ui.ThinSlider
import com.kona.mediadownloader.ui.VolumeHudHost
import com.kona.mediadownloader.ui.glass
import com.kona.mediadownloader.ui.ltr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.min

/** Cut, crop, convert: opens one file and saves the result as a new one. The original stays as it is. */
@androidx.annotation.OptIn(UnstableApi::class)
class EditorActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        val uri = intent.getStringExtra(URI)?.let(Uri::parse) ?: return finish()
        val title = intent.getStringExtra(TITLE).orEmpty().ifBlank { "KONA" }
        setContent {
            val palette by remember { KonaApp.container(applicationContext).settings.flow.map { it.palette } }.collectAsState("teal")
            KonaTheme("dark", palette) {
                Box(Modifier.fillMaxSize().background(KonaColors.DeepIndigoDark)) {
                    Editor(uri, title, intent.getBooleanExtra(AUDIO, false), ::finish)
                    VolumeHudHost()
                }
            }
        }
    }

    companion object {
        private const val URI = "uri"
        private const val TITLE = "title"
        private const val AUDIO = "audio"
        fun start(ctx: Context, uri: String, title: String, audio: Boolean) = ctx.startActivity(
            Intent(ctx, EditorActivity::class.java).putExtra(URI, uri).putExtra(TITLE, title).putExtra(AUDIO, audio)
        )
    }
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    val rest = "%02d:%02d.%d".format(java.util.Locale.US, s / 60 % 60, s % 60, ms % 1000 / 100)
    return ltr(if (s >= 3600) "${s / 3600}:$rest" else rest)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun Editor(uri: Uri, title: String, audioOnly: Boolean, close: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as EditorActivity
    var source by remember { mutableStateOf<EditSource?>(null) }
    var openError by remember { mutableStateOf(false) }
    LaunchedEffect(uri) {
        try {
            val s = MediaEditor.open(ctx.applicationContext, uri)
            // A song with a cover stored as a picture track is still a song.
            source = if (audioOnly) s.copy(videoMime = null) else s
        } catch (e: CancellationException) { throw e } catch (e: Exception) { openError = true }
    }
    val s = source
    if (s == null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            if (!openError) CircularProgressIndicator(color = Glass.accent)
            else {
                Text(stringResource(R.string.ed_cannot_open), color = Glass.text, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                GlassChip(stringResource(R.string.close), false, onClick = close)
            }
        }
        return
    }

    var start by remember { mutableLongStateOf(0L) }
    var end by remember { mutableLongStateOf(s.durationMs) }
    var position by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var crop by remember { mutableStateOf(CropRect()) }
    var aspect by remember { mutableStateOf<Float?>(null) }
    var cropping by remember { mutableStateOf(false) }
    var turn by remember { mutableIntStateOf(0) }
    var maxShort by remember { mutableIntStateOf(0) }
    var volume by remember { mutableFloatStateOf(1f) }
    var mute by remember { mutableStateOf(false) }
    var exact by remember { mutableStateOf(false) }
    var kbps by remember { mutableIntStateOf(192) }
    var wanted by remember { mutableStateOf<OutFormat?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }

    // Only what this phone can really write with these settings is offered.
    val formats = buildList {
        if (s.hasVideo) {
            val untouched = crop.isFull && turn == 0 && maxShort == 0 && !exact && (volume == 1f || mute)
            if (untouched && EditMath.copyVideoTo(s.videoMime, s.audioMime.takeIf { !mute }) == OutFormat.WEBM) add(OutFormat.WEBM)
            add(OutFormat.MP4)
        }
        if (s.hasAudio) {
            s.sameAudio?.takeIf { volume == 1f || (it != OutFormat.MP3 && it != OutFormat.OGG) }?.let(::add)
            addAll(listOf(OutFormat.M4A, OutFormat.FLAC, OutFormat.WAV))
        }
    }.distinct()
    val format = wanted?.takeIf { it in formats } ?: formats.first()
    val request = EditRequest(start, end, format, kbps, if (format.isVideo && mute) 1f else volume, mute, crop, turn, maxShort, exact)
    val outW = if (turn % 180 == 0) s.width else s.height
    val outH = if (turn % 180 == 0) s.height else s.width

    // The preview has its own small player; taking the audio focus pauses the music that is playing.
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setSeekParameters(SeekParameters.EXACT)
            setMediaItem(MediaItem.fromUri(uri)); prepare()
        }
    }
    DisposableEffect(Unit) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) player.pause() }
        activity.lifecycle.addObserver(o)
        onDispose { activity.lifecycle.removeObserver(o); player.release() }
    }
    LaunchedEffect(volume, mute, format) { player.volume = if (mute && format.isVideo) 0f else min(volume, 1f) }
    val from by rememberUpdatedState(start)
    val to by rememberUpdatedState(end)
    LaunchedEffect(Unit) {
        while (isActive) {
            playing = player.playWhenReady && player.playbackState != androidx.media3.common.Player.STATE_ENDED
            if (playing) {
                position = player.currentPosition
                if (position >= to) { player.pause(); player.seekTo(from); position = from }
            }
            delay(if (playing) 33 else 120)
        }
    }
    fun seek(ms: Long) { position = ms.coerceIn(0, s.durationMs); player.seekTo(position) }
    fun togglePlay() {
        if (playing) player.pause()
        else { if (position < start || position >= end - 50) seek(start); player.play() }
    }
    val least = min(500L, s.durationMs)
    fun moveStart(ms: Long) { start = ms.coerceIn(0, end - least); player.pause(); seek(start) }
    fun moveEnd(ms: Long) { end = ms.coerceIn(start + least, s.durationMs); player.pause(); seek(end) }

    val changed = start > 0 || end < s.durationMs || !crop.isFull || turn != 0 || maxShort != 0 || mute || volume != 1f || format != formats.first()
    fun save() {
        player.pause()
        progress = 0f
        job = activity.lifecycleScope.launch {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val app = ctx.applicationContext
            val dir = File(app.cacheDir, "edit")
            var note: String
            var done = false
            try {
                val file = MediaEditor.run(app, s, request, dir) { progress = it }
                val c = KonaApp.container(app)
                val set = c.settings.current()
                val name = FileNames.sanitize(title, 80) + " - " + ctx.getString(R.string.ed_suffix) + "." + format.ext
                val saved = c.storage.export(file, name, format.mime, !format.isVideo, set.destinationUri, set.organizeByType)
                note = ctx.getString(R.string.ed_saved, saved.displayName)
                done = true
                (app as KonaApp).let { a -> kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { LocalLibrary.refresh(a) } }
            } catch (e: CancellationException) {
                note = ctx.getString(R.string.ed_cancelled)
            } catch (e: Throwable) {
                android.util.Log.w("KonaEdit", "edit failed", e)
                val full = (e as? KonaError)?.code == ErrorCode.STORAGE || e.toString().contains("ENOSPC")
                note = ctx.getString(if (full) R.string.ed_failed_storage else R.string.ed_failed)
            } finally {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { dir.deleteRecursively() }
                job = null
            }
            Toast.makeText(app, note, Toast.LENGTH_LONG).show()
            if (done) close()
        }
    }
    BackHandler(job != null) { job?.cancel() }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassKey(Icons.Filled.Close, stringResource(R.string.close), close)
            Text(title, color = Glass.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (changed) KonaColors.PurplePrimary else Glass.button)
                    .clickable(enabled = changed && job == null) { save() }.padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text(stringResource(R.string.ed_save), color = if (changed) KonaColors.OnPrimary else Glass.textDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
        Preview(s, uri, player, turn, crop, cropping && format.isVideo, aspect?.let { it * outH / outW }, Modifier.weight(1f).fillMaxWidth()) { crop = it }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassKey(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (playing) R.string.ed_pause else R.string.ed_play), ::togglePlay)
            Spacer(Modifier.width(10.dp))
            Text(clock(position), color = Glass.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.ed_length, clock(end - start)), color = Glass.accent, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        TrimStrip(s, uri, start, end, position, ::moveStart, ::moveEnd) { player.pause(); seek(it) }
        Column(Modifier.weight(0.9f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            Panel(stringResource(R.string.ed_trim)) {
                Nudge(stringResource(R.string.ed_start), clock(start), { moveStart(start - 100) }, { moveStart(start + 100) }) { moveStart(position) }
                Nudge(stringResource(R.string.ed_end), clock(end), { moveEnd(end - 100) }, { moveEnd(end + 100) }) { moveEnd(position) }
            }
            Panel(stringResource(R.string.ed_format)) {
                Chips {
                    formats.forEach { f ->
                        GlassChip(ltr(f.ext.uppercase()) + " " + stringResource(if (f.isVideo) R.string.ed_video else R.string.ed_sound), f == format) { wanted = f }
                    }
                }
                val copies = if (format.isVideo) !MediaEditor.encodesVideo(s, request) else EditMath.copiesAudio(s.audioMime, format, request.volume)
                Text(
                    stringResource(when {
                        copies && format.isVideo -> R.string.ed_note_copy_video
                        copies -> R.string.ed_note_copy
                        format.isVideo -> R.string.ed_note_encode_video
                        format == OutFormat.M4A -> R.string.ed_note_m4a
                        else -> R.string.ed_note_lossless
                    }), color = Glass.textDim, fontSize = 12.sp,
                )
                if (format == OutFormat.M4A && !copies) Chips { listOf(128, 192, 256, 320).forEach { k -> GlassChip(ltr("$k kbps"), k == kbps) { kbps = k } } }
            }
            if (format.isVideo) {
                Panel(stringResource(R.string.ed_crop)) {
                    fun pick(a: Float?) { aspect = a; crop = EditMath.centred(a, outW, outH); cropping = true }
                    Chips {
                        GlassChip(stringResource(R.string.ed_crop_none), !cropping) { aspect = null; crop = CropRect(); cropping = false }
                        GlassChip(stringResource(R.string.ed_crop_free), cropping && aspect == null) { aspect = null; if (!cropping) crop = CropRect(0.05f, 0.05f, 0.95f, 0.95f); cropping = true }
                        listOf("1:1" to 1f, "9:16" to 9f / 16, "16:9" to 16f / 9, "4:5" to 0.8f, "4:3" to 4f / 3).forEach { (l, a) ->
                            GlassChip(ltr(l), cropping && aspect == a) { pick(a) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ed_rotate), color = Glass.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        GlassKey(Icons.Filled.RotateRight, stringResource(R.string.ed_rotate), {
                            turn = (turn + 90) % 360
                            crop = if (aspect != null) EditMath.centred(aspect, outH, outW) else EditMath.turned(crop)
                        })
                    }
                    val short = min(s.width, s.height)
                    if (short > 480) {
                        Text(stringResource(R.string.ed_size), color = Glass.text, fontSize = 13.sp)
                        Chips {
                            GlassChip(stringResource(R.string.ed_size_same), maxShort == 0) { maxShort = 0 }
                            listOf(1080, 720, 480).filter { it < short }.forEach { q -> GlassChip(ltr("${q}p"), maxShort == q) { maxShort = q } }
                        }
                    }
                    if (exact || !MediaEditor.encodesVideo(s, request)) Toggle(stringResource(R.string.ed_exact), stringResource(R.string.ed_exact_note), exact) { exact = it }
                }
            }
            if (s.hasAudio) Panel(stringResource(R.string.ed_volume)) {
                if (format.isVideo) Toggle(stringResource(R.string.ed_mute), null, mute) { mute = it }
                if (!mute || !format.isVideo) Row(verticalAlignment = Alignment.CenterVertically) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        // Snaps to 100 %, where the sound can be copied without loss.
                        ThinSlider(volume, { v -> volume = if (abs(v - 1f) < 0.04f) 1f else v }, Modifier.weight(1f), 0.1f..2f)
                    }
                    Text(ltr("${Math.round(volume * 100)}%"), color = Glass.text, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp).width(44.dp))
                }
            }
            Text(stringResource(R.string.ed_original_safe), color = Glass.textDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }

    if (job != null) Box(
        // Takes every touch, so nothing changes while the file is being written.
        Modifier.fillMaxSize().background(Color(0xB3000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(32.dp).glass(color = Glass.sheet).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ed_working, ltr("${(progress * 100).toInt()}%")), color = Glass.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Glass.accent, trackColor = Glass.button)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.ed_keep_open), color = Glass.textDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            GlassChip(stringResource(R.string.ed_cancel), false) { job?.cancel() }
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().glass(color = Color(0x12FFFFFF)).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Text(title, color = Glass.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        content()
    }

@Composable
private fun Chips(content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { content() }

@Composable
private fun Toggle(label: String, note: String?, on: Boolean, change: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(label, color = Glass.text, fontSize = 13.sp)
        if (note != null) Text(note, color = Glass.textDim, fontSize = 12.sp)
    }
    GlassSwitch(on, change, Modifier.padding(start = 10.dp))
}

@Composable
private fun Nudge(label: String, time: String, less: () -> Unit, more: () -> Unit, here: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, color = Glass.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        GlassChip("\u2212 0.1", false, onClick = less)
        Text(time, color = Glass.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
        GlassChip("+ 0.1", false, onClick = more)
    }
    Spacer(Modifier.width(6.dp))
    GlassChip(stringResource(R.string.ed_here), false, onClick = here)
}

/** The picture as it will be saved (turned), with the crop frame on it; for sound its cover. */
@Composable
private fun Preview(
    s: EditSource, uri: Uri, player: ExoPlayer, turn: Int, crop: CropRect, cropping: Boolean, ratio: Float?,
    modifier: Modifier, onCrop: (CropRect) -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        if (!s.hasVideo) {
            val ctx = LocalContext.current
            var art by remember { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(uri) {
                art = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(uri, android.util.Size(640, 640), null) }.getOrNull() }
            }
            Icon(Icons.Filled.MusicNote, null, tint = KonaColors.Mauve, modifier = Modifier.size(64.dp))
            art?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxHeight(), contentScale = ContentScale.Fit) }
            return@BoxWithConstraints
        }
        val across = turn % 180 != 0
        val shape = if (across) s.height.toFloat() / s.width else s.width.toFloat() / s.height
        val pad = 14.dp // room for the fingers at the edges
        val w = minOf(maxWidth - pad * 2, (maxHeight - pad * 2) * shape)
        val h = w / shape
        Box(Modifier.size(w, h), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { TextureView(it).also { v -> player.setVideoTextureView(v) } },
                modifier = Modifier.requiredSize(if (across) h else w, if (across) w else h).rotate(turn.toFloat()),
            )
        }
        if (cropping) {
            val now by rememberUpdatedState(crop)
            val keep by rememberUpdatedState(ratio)
            val change by rememberUpdatedState(onCrop)
            Canvas(Modifier.size(w + pad * 2, h + pad * 2).pointerInput(Unit) {
                val p = pad.toPx()
                val near = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val iw = size.width - 2 * p
                    val ih = size.height - 2 * p
                    val at = down.position - Offset(p, p)
                    val c = now
                    fun side(v: Float, a: Float, b: Float) = when { abs(v - a) < near && abs(v - a) <= abs(v - b) -> -1; abs(v - b) < near -> 1; else -> 0 }
                    val hx = side(at.x, c.left * iw, c.right * iw)
                    val hy = side(at.y, c.top * ih, c.bottom * ih)
                    drag(down.id) { m ->
                        val d = m.positionChange()
                        m.consume()
                        change(EditMath.drag(now, hx, hy, d.x / iw, d.y / ih, keep))
                    }
                }
            }) {
                val p = pad.toPx()
                val iw = size.width - 2 * p
                val ih = size.height - 2 * p
                val l = p + crop.left * iw; val r = p + crop.right * iw
                val t = p + crop.top * ih; val b = p + crop.bottom * ih
                val shade = Color(0x99000000)
                drawRect(shade, Offset(p, p), Size(iw, t - p))
                drawRect(shade, Offset(p, b), Size(iw, p + ih - b))
                drawRect(shade, Offset(p, t), Size(l - p, b - t))
                drawRect(shade, Offset(r, t), Size(p + iw - r, b - t))
                for (i in 1..2) {
                    val x = l + (r - l) * i / 3; val y = t + (b - t) * i / 3
                    drawLine(Color(0x55FFFFFF), Offset(x, t), Offset(x, b), 1.dp.toPx())
                    drawLine(Color(0x55FFFFFF), Offset(l, y), Offset(r, y), 1.dp.toPx())
                }
                drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(1.5.dp.toPx()))
                val k = 16.dp.toPx()
                val th = 4.dp.toPx()
                for ((x, dx) in listOf(l to 1, r to -1)) for ((y, dy) in listOf(t to 1, b to -1)) {
                    drawLine(Color.White, Offset(x, y), Offset(x + dx * k, y), th)
                    drawLine(Color.White, Offset(x, y), Offset(x, y + dy * k), th)
                }
            }
        }
    }
}

/** The whole file as a strip with two handles; touching elsewhere moves the playing position. */
@Composable
private fun TrimStrip(
    s: EditSource, uri: Uri, start: Long, end: Long, position: Long,
    onStart: (Long) -> Unit, onEnd: (Long) -> Unit, onSeek: (Long) -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val ctx = LocalContext.current
    val shots = remember { mutableStateListOf<Bitmap?>().apply { repeat(8) { add(null) } } }
    if (s.hasVideo) LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                for (i in shots.indices) {
                    if (!isActive) break
                    val b = r.getScaledFrameAtTime((s.durationMs * 1000L * (2 * i + 1)) / (2 * shots.size), MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                    withContext(Dispatchers.Main) { shots[i] = b }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                android.util.Log.i("KonaEdit", "no pictures for the strip: ${e.message}")
            } finally { runCatching { r.release() } }
        }
    }
    val a by rememberUpdatedState(start)
    val b by rememberUpdatedState(end)
    val setStart by rememberUpdatedState(onStart)
    val setEnd by rememberUpdatedState(onEnd)
    val seek by rememberUpdatedState(onSeek)
    val accent = KonaColors.PurplePrimary
    Box(Modifier.fillMaxWidth().height(54.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp).clip(RoundedCornerShape(8.dp)).background(Glass.button)) {
            if (s.hasVideo) shots.forEach { shot ->
                Box(Modifier.weight(1f).fillMaxHeight()) { shot?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
        }
        Canvas(Modifier.fillMaxSize().pointerInput(s.durationMs) {
            val p = 14.dp.toPx()
            val near = 26.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                val w = size.width - 2 * p
                fun x(ms: Long) = p + w * ms / s.durationMs
                fun ms(px: Float) = ((px - p) / w * s.durationMs).toLong().coerceIn(0, s.durationMs)
                // Outside the chosen part a handle is easier to catch than the one on the inside.
                val toA = abs(down.position.x - x(a))
                val toB = abs(down.position.x - x(b))
                val held = when { min(toA, toB) > near -> 0; toA < toB || (toA == toB && down.position.x < x(a)) -> 1; else -> 2 }
                val shift = when (held) { 1 -> down.position.x - x(a); 2 -> down.position.x - x(b); else -> 0f }
                fun apply(px: Float) = when (held) { 1 -> setStart(ms(px - shift)); 2 -> setEnd(ms(px - shift)); else -> seek(ms(px)) }
                down.consume()
                if (held == 0) apply(down.position.x)
                drag(down.id) { m -> m.consume(); apply(m.position.x) }
            }
        }) {
            val p = 14.dp.toPx()
            val w = size.width - 2 * p
            fun x(ms: Long) = p + w * ms / s.durationMs
            val l = x(start); val r = x(end)
            drawRect(Color(0xA6000000), Offset(p, 0f), Size(l - p, size.height))
            drawRect(Color(0xA6000000), Offset(r, 0f), Size(p + w - r, size.height))
            val line = 3.dp.toPx()
            drawLine(accent, Offset(l, line / 2), Offset(r, line / 2), line)
            drawLine(accent, Offset(l, size.height - line / 2), Offset(r, size.height - line / 2), line)
            val g = 12.dp.toPx()
            val round = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
            for (left in listOf(l - g, r)) {
                drawRoundRect(accent, Offset(left, 0f), Size(g, size.height), round)
                drawLine(Color.White, Offset(left + g / 2, size.height * 0.35f), Offset(left + g / 2, size.height * 0.65f), 2.dp.toPx())
            }
            val at = x(position.coerceIn(0, s.durationMs))
            drawLine(Color.White, Offset(at, 0f), Offset(at, size.height), 2.dp.toPx())
        }
    }
}
