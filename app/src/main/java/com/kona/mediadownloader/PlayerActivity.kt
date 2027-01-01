package com.kona.mediadownloader

import com.kona.mediadownloader.ui.glass
import com.kona.mediadownloader.ui.GlassChip
import com.kona.mediadownloader.ui.Glass
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import com.kona.mediadownloader.ui.AppWatermark
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kona.mediadownloader.ui.KonaColors
import com.kona.mediadownloader.ui.KonaSpacing
import com.kona.mediadownloader.ui.KonaTheme
import com.kona.mediadownloader.ui.KonaTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * KONA Media Downloader - Phase 5 In-App Media Player
 *
 * Fully integrated with Media3 ExoPlayer with KONA MD Premium Dark UI:
 * - Edge-to-edge layout with auto-hiding immersive controls
 * - High contrast visual hierarchy with Deep Indigo, Purple, Mauve & Lavender
 * - Gesture/tap visibility toggle and 3.5s auto-hide while playing
 * - Dedicated Audio-Only visualizer mode with glowing animated pulsation
 * - Interactive Scrub bar with smooth position tracking
 * - 10-second rewind/forward controls and Play/Pause/Replay state management
 * - Playback speed selector (0.75x, 1.0x, 1.25x, 1.5x, 2.0x)
 * - Video resize modes (Fit, Fill, Zoom)
 * - Full Arabic RTL and English LTR support
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Files to play: a queue (library order) or one file. None = reconnect to the running playback
        // (notification tap) or a recreated screen whose playback is still going on.
        showFrom(intent, restored = savedInstanceState != null)
        // Sound keeps the orientation chosen in the settings; video follows the phone unless the user fixed it.
        com.kona.mediadownloader.playback.PlayerPrefs.applyPlayerOrientation(this, videoNow)
    }

    /** Builds the player for [intent]; a new intent (another file opened) starts a fresh player screen. */
    private var screenGen = 0
    private fun showFrom(intent: android.content.Intent, restored: Boolean) {
        val uris = intent.getStringArrayListExtra(EXTRA_URIS)
            ?: intent.getStringExtra(EXTRA_URI)?.let { arrayListOf(it) }
        val titles = intent.getStringArrayListExtra(EXTRA_TITLES)
            ?: intent.getStringExtra(EXTRA_TITLE)?.let { arrayListOf(it) }
        val start = intent.getIntExtra(EXTRA_INDEX, 0)
        val stationIds = if (restored) null else intent.getStringArrayListExtra(EXTRA_STATION_IDS)
        val thumbs = intent.getStringArrayListExtra(EXTRA_THUMBS)
        val queue = if (restored || uris.isNullOrEmpty()) null else uris.mapIndexed { i, u ->
            val uri = Uri.parse(u)
            PlayItem(u, titles?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: resolveMediaTitle(this, uri), thumbs?.getOrNull(i)?.takeIf { it.isNotBlank() })
        }

        val external = intent.getBooleanExtra(EXTRA_EXTERNAL, false)
        if (queue != null) {
            if (external) queue.forEach { com.kona.mediadownloader.playback.ExternalPlays.mark(it.uri) }
            else com.kona.mediadownloader.playback.ExternalPlays.unmark(queue.map { it.uri })
        }

        queue?.getOrNull(start)?.let { q -> com.kona.mediadownloader.library.LocalLibrary.entry(q.uri)?.let { videoNow = !it.isAudio } }

        val gen = ++screenGen
        setContent {
            // Opened from another app there is no KONA screen underneath: back leads to the app's main screen.
            androidx.activity.compose.BackHandler(enabled = isTaskRoot) { closePlayer() }
            val palette by KonaApp.container(applicationContext).settings.flow
                .map { it.palette }.collectAsState(initial = "teal")
            KonaTheme(mode = "dark", palette = palette) { androidx.compose.runtime.CompositionLocalProvider(com.kona.mediadownloader.ui.LocalOverPicture provides true) {
                androidx.compose.runtime.key(gen) { KonaMediaPlayerScreen(
                    queue = queue,
                    stationIds = stationIds,
                    inPip = inPip.value,
                    onEnterPip = { enterPip() },
                    startIndex = start.coerceIn(0, ((queue?.size ?: stationIds?.size ?: 1) - 1).coerceAtLeast(0)),
                    external = external,
                    onClose = { closePlayer() }
                ) }
                if (!inPip.value) com.kona.mediadownloader.ui.VolumeHudHost()
            } }
        }
    }

    /** Leaves the player for the app's screens, also when the player was opened from outside the app. */
    private fun closePlayer() {
        if (isTaskRoot) startActivity(android.content.Intent(this, MainActivity::class.java))
        finish()
    }

    /** A new file arrives while the player is open (e.g. "Open with" from another app): play it. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getStringArrayListExtra(EXTRA_URIS).isNullOrEmpty() && intent.getStringArrayListExtra(EXTRA_STATION_IDS).isNullOrEmpty()) return
        setIntent(intent)
        showFrom(intent, restored = false)
    }

    /** The setting may have been changed in the main settings while this player stayed open. */
    override fun onResume() {
        super.onResume()
        com.kona.mediadownloader.playback.PlayerPrefs.applyPlayerOrientation(this, videoNow)
        updatePip()
    }

    /** What the player shows, reported by its screen: turns the screen for it and prepares the floating window. */
    private var videoNow = false
    private var videoPlays = false
    private var videoShape = android.util.Rational(16, 9)
    internal fun showing(video: Boolean, playing: Boolean, width: Int, height: Int) {
        if (video != videoNow) { videoNow = video; com.kona.mediadownloader.playback.PlayerPrefs.applyPlayerOrientation(this, video) }
        videoPlays = video && playing
        // The system refuses windows that are narrower or wider than this.
        videoShape = if (width <= 0 || height <= 0 || width * 100 > height * 238 || height * 100 > width * 238) android.util.Rational(16, 9) else android.util.Rational(width, height)
        updatePip()
    }

    private val wantsPip get() = videoPlays && com.kona.mediadownloader.playback.PlayerPrefs.autoPip(this)

    private fun updatePip() {
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { setPictureInPictureParams(pipParams()!!) }
    }

    /** Home button before Android 12; later versions open the window by themselves (see [pipParams]). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (android.os.Build.VERSION.SDK_INT < 31 && wantsPip && !inPip.value) enterPip()
    }

    // The volume keys show the app's glass bar instead of the phone's one.
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean =
        com.kona.mediadownloader.ui.VolumeHud.onKey(this, keyCode) || super.onKeyDown(keyCode, event)

    /** True while the player is shown as a small floating window. */
    val inPip = mutableStateOf(false)

    private fun pipParams(): android.app.PictureInPictureParams? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return null
        return android.app.PictureInPictureParams.Builder().setAspectRatio(videoShape)
            .apply { if (android.os.Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(wantsPip) }.build()
    }

    fun enterPip() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            runCatching { enterPictureInPictureMode(pipParams()!!) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
    }

    companion object {
        const val EXTRA_STATION_IDS = "station_ids"
        const val EXTRA_URI = "uri"
        const val EXTRA_TITLE = "title"
        const val EXTRA_URIS = "uris"
        const val EXTRA_TITLES = "titles"
        const val EXTRA_INDEX = "index"
        const val EXTRA_THUMBS = "thumbs"
        /** Set when another app opened the file: it is played, but not remembered. */
        const val EXTRA_EXTERNAL = "external"
        const val ACTION_RESUME = "com.kona.mediadownloader.RESUME_PLAYBACK"

        /** Opens the player on [index] of [items] (uri to title); next/previous move through the list. */
        fun start(context: Context, items: List<Pair<String, String>>, index: Int, thumbs: List<String?> = emptyList()) {
            if (items.isEmpty()) return
            context.startActivity(
                android.content.Intent(context, PlayerActivity::class.java)
                    .putStringArrayListExtra(EXTRA_URIS, ArrayList(items.map { it.first }))
                    .putStringArrayListExtra(EXTRA_TITLES, ArrayList(items.map { it.second }))
                    .putStringArrayListExtra(EXTRA_THUMBS, ArrayList(thumbs.map { it.orEmpty() }))
                    .putExtra(EXTRA_INDEX, index)
            )
        }

        /** Plays saved stations (radio / live streams) by id; the playback service opens their links. */
        fun startStations(context: Context, ids: List<String>, index: Int) {
            if (ids.isEmpty()) return
            context.startActivity(
                android.content.Intent(context, PlayerActivity::class.java)
                    .putStringArrayListExtra(EXTRA_STATION_IDS, ArrayList(ids))
                    .putExtra(EXTRA_INDEX, index)
            )
        }

        fun resolveMediaTitle(context: Context, uri: Uri): String {
            if (uri.scheme == "content") {
                try {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0) {
                                val name = cursor.getString(nameIdx)
                                if (!name.isNullOrBlank()) return name
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
            val lastSegment = uri.lastPathSegment
            if (!lastSegment.isNullOrBlank()) {
                val clean = lastSegment.substringAfterLast('/')
                if (clean.isNotBlank()) return clean
            }
            return context.getString(R.string.player_title_default)
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun KonaMediaPlayerScreen(
    queue: List<PlayItem>?,
    stationIds: List<String>? = null,
    inPip: Boolean = false,
    onEnterPip: () -> Unit = {},
    startIndex: Int,
    external: Boolean = false,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }

    DisposableEffect(Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull()
            if (c == null) { onClose(); return@addListener }
            if (queue != null) {
                val items = queue.map(com.kona.mediadownloader.playback.QuickPlay::mediaItem)
                c.setMediaItems(items, startIndex, PlaybackPositions.get(context, queue[startIndex].uri))
                c.prepare()
                c.playWhenReady = true
            } else if (!stationIds.isNullOrEmpty()) {
                // Only the ids: the playback service looks the stations up and opens (and resolves) their links.
                val store = com.kona.mediadownloader.playback.StationStore.get(context)
                val items = stationIds.mapNotNull { store.get(it) }.map(com.kona.mediadownloader.playback.QuickPlay::stationItem)
                if (items.isEmpty()) { c.release(); onClose(); return@addListener }
                c.setMediaItems(items, startIndex.coerceIn(0, items.size - 1), androidx.media3.common.C.TIME_UNSET)
                c.prepare()
                c.playWhenReady = true
            } else if (c.mediaItemCount == 0) {
                c.release(); onClose(); return@addListener
            } else com.kona.mediadownloader.playback.LastPlayed.wake(c) // opened from the bar while on standby
            controller = c
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            controller?.let { c ->
                PlaybackPositions.saveFrom(context, c)
                // Leaving the player (back / close) ends video playback (it stays on standby in the bar); sound (audio files, radio, and video when
                // "keep video sound in the background" is on) goes on with the notification / control-centre controls.
                // A screen destroyed by the system keeps playback in every case.
                val keepSound = c.videoSize.width == 0 || com.kona.mediadownloader.playback.PlayerPrefs.backgroundVideoAudio(context)
                if ((context as? android.app.Activity)?.isFinishing != false && !keepSound) { c.pause(); c.stop() }
            }
            MediaController.releaseFuture(future)
        }
    }

    val c = controller
    if (c == null) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = KonaColors.VioletAccent)
        }
    } else {
        KonaPlayerContent(
            player = c,
            initialTitle = c.mediaMetadata.title?.toString() ?: queue?.getOrNull(startIndex)?.title
                ?: stringResource(R.string.player_title_default),
            inPip = inPip,
            onEnterPip = onEnterPip,
            external = external,
            onClose = onClose,
        )
    }
}

data class PlayItem(val uri: String, val title: String, val thumb: String? = null)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun KonaPlayerContent(
    player: Player,
    initialTitle: String,
    inPip: Boolean = false,
    onEnterPip: () -> Unit = {},
    external: Boolean = false,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val window = (context as? ComponentActivity)?.window

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var playbackState by remember { mutableIntStateOf(player.playbackState) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var isBuffering by remember { mutableStateOf(playbackState == Player.STATE_BUFFERING) }
    var playerError by remember { mutableStateOf<PlaybackException?>(null) }
    var videoSize by remember { mutableStateOf(player.videoSize) }
    // With video effects the size can stay unknown, so the tracks decide whether this is a video.
    var videoTrack by remember { mutableStateOf(player.currentTracks.isTypeSelected(androidx.media3.common.C.TRACK_TYPE_VIDEO)) }
    var mediaTitle by remember { mutableStateOf(initialTitle) }
    var hasQueue by remember { mutableStateOf(player.mediaItemCount > 1) }
    var artwork by remember { mutableStateOf<Any?>(artworkOf(player.currentMediaItem, player.mediaMetadata)) }
    var showQueue by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(com.kona.mediadownloader.ui.PlayerSheet.NONE) }
    val isLive by com.kona.mediadownloader.playback.PlaybackHub.live.collectAsState()
    val subtitlePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            com.kona.mediadownloader.playback.PlaybackHub.addSubtitle(uri, PlayerActivity.resolveMediaTitle(context, uri))
        }
    }
    // Always-on spectrum: dims to black after a few idle seconds while audio plays.
    var ambientIdle by remember { mutableStateOf(false) }
    var queueIndex by remember { mutableIntStateOf(player.currentMediaItemIndex) }

    // Controls state
    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableLongStateOf(0L) }
    var currentSpeed by remember { mutableFloatStateOf(1.0f) }
    var vizSheet by remember { mutableStateOf(false) }
    var vizPick by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun notifyUserInteraction() {
        lastInteractionTime = System.currentTimeMillis()
        if (!controlsVisible) controlsVisible = true
    }

    // System bars visibility sync
    DisposableEffect(window, controlsVisible) {
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (controlsVisible) {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        onDispose {}
    }

    // ExoPlayer event listener
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing && controlsVisible) notifyUserInteraction()
            }

            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                isBuffering = (state == Player.STATE_BUFFERING)
                duration = if (player.duration > 0L) player.duration else 0L
                if (state == Player.STATE_READY) playerError = null
                if (state == Player.STATE_ENDED) {
                    controlsVisible = true
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playerError = error
                controlsVisible = true
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                videoTrack = tracks.isTypeSelected(androidx.media3.common.C.TRACK_TYPE_VIDEO)
            }

            override fun onVideoSizeChanged(newSize: VideoSize) {
                videoSize = newSize
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                hasQueue = player.mediaItemCount > 1
                queueIndex = player.currentMediaItemIndex
                artwork = artworkOf(mediaItem, player.mediaMetadata)
                playerError = null
            }

            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                // The file's embedded picture (ID3 / MP4 cover) arrives here once the file is read.
                artwork = artworkOf(player.currentMediaItem, mediaMetadata)
                val metaTitle = mediaMetadata.title?.toString()
                if (!metaTitle.isNullOrBlank()) {
                    mediaTitle = metaTitle
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Playback position polling loop
    LaunchedEffect(isPlaying, isScrubbing) {
        currentPosition = player.currentPosition
        while (isPlaying && !isScrubbing) {
            currentPosition = player.currentPosition
            duration = if (player.duration > 0L) player.duration else duration
            delay(250)
        }
    }

    // Auto-hide controls after 3.5s of inactivity while playing
    LaunchedEffect(controlsVisible, isPlaying, lastInteractionTime, isScrubbing, vizSheet, sheet) {
        if (controlsVisible && isPlaying && !isScrubbing && !vizSheet && sheet == com.kona.mediadownloader.ui.PlayerSheet.NONE && playbackState != Player.STATE_ENDED) {
            delay(4000)
            controlsVisible = false
        }
    }

    // Keep the screen awake while media is playing; allow it to sleep again when paused or closed.
    val hostView = LocalView.current
    DisposableEffect(isPlaying) {
        hostView.keepScreenOn = isPlaying
        onDispose { hostView.keepScreenOn = false }
    }

    // Video pauses when the player screen goes to the background; audio keeps playing in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                PlaybackPositions.saveFrom(context, player)
                val changing = (context as? android.app.Activity)?.isChangingConfigurations == true
                if (!changing && player.videoSize.width > 0) {
                    // Either pause, or keep the sound and stop decoding the picture until the screen is back.
                    if (com.kona.mediadownloader.playback.PlayerPrefs.backgroundVideoAudio(context)) com.kona.mediadownloader.playback.PlaybackHub.setVideoEnabled(false)
                    else player.pause()
                }
            } else if (event == Lifecycle.Event.ON_START) {
                com.kona.mediadownloader.playback.PlaybackHub.setVideoEnabled(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Check if content is audio-only
    val isAudioOnly = remember(videoSize, playbackState, videoTrack) {
        playbackState == Player.STATE_READY && !videoTrack && videoSize.width == 0 && videoSize.height == 0
    }

    val isVideo = videoTrack || videoSize.width > 0
    LaunchedEffect(isVideo, isAudioOnly, isPlaying, videoSize) {
        // While a file is still opening neither is known, and the screen stays as it is.
        if (isVideo || isAudioOnly) (context as? PlayerActivity)?.showing(isVideo, isPlaying, videoSize.width, videoSize.height)
    }
    // Touch lock: nothing on the screen reacts except the key that opens the lock again.
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(playerError, isAudioOnly, playbackState) {
        if (playerError != null || isAudioOnly || playbackState == Player.STATE_ENDED) locked = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val subDelay by com.kona.mediadownloader.playback.PlaybackHub.subtitleDelayMs.collectAsState()
        // A loaded subtitle file is re-timed by the hub; subtitles inside the file are delayed here.
        val delayedSubtitles = subDelay > 0 && !com.kona.mediadownloader.playback.PlaybackHub.hasExternalSubtitle
        // Player Surface View (made again when the player had to be replaced)
        val generation by com.kona.mediadownloader.playback.PlaybackHub.generation.collectAsState()
        androidx.compose.runtime.key(generation) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = com.kona.mediadownloader.playback.PlaybackHub.videoPlayer() ?: player
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    this.resizeMode = resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                if (playerView.resizeMode != resizeMode) {
                    playerView.resizeMode = resizeMode
                }
                playerView.subtitleView?.let { com.kona.mediadownloader.ui.liftSubtitles(it, com.kona.mediadownloader.ui.SyncLift.topPx) }
                playerView.subtitleView?.visibility = if (delayedSubtitles) android.view.View.INVISIBLE else android.view.View.VISIBLE
            },
            onRelease = { it.player = null },
        )
        }
        if (delayedSubtitles) DelayedSubtitles(player, subDelay)

        // Audio visualizer backdrop if no video track is present
        if (isAudioOnly) {
            LaunchedEffect(controlsVisible, isPlaying, sheet) {
                ambientIdle = false
                if (!controlsVisible && isPlaying && sheet == com.kona.mediadownloader.ui.PlayerSheet.NONE &&
                    com.kona.mediadownloader.playback.PlayerPrefs.ambientSpectrum(context)) {
                    delay(8_000); ambientIdle = true
                }
            }
            AudioVisualizerBackdrop(
                isPlaying = isPlaying,
                artwork = artwork,
                ambient = ambientIdle && !inPip,
                elapsedMs = { player.currentPosition },
                showText = !controlsVisible && !inPip,
            )
        }

        // Video only while parked: with Android Auto connected, the picture hides while the car moves and
        // the sound keeps playing; it comes back once the car stands still.
        var locTick by remember { mutableStateOf(0) }
        val locAsk = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
        ) { locTick++ }
        val drive = com.kona.mediadownloader.playback.rememberDriveState(
            enabled = !isAudioOnly && com.kona.mediadownloader.playback.PlayerPrefs.parkedVideo(context), permissionTick = locTick
        )
        if (!isAudioOnly && drive.hideVideo) {
            Box(Modifier.fillMaxSize()) {
                AudioVisualizerBackdrop(isPlaying = isPlaying, artwork = artwork, ambient = false)
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.6f)) {
                        Text(stringResource(R.string.parked_driving), color = Color.White, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                    if (drive.noPermission) {
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.material3.TextButton(onClick = {
                            locAsk.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) { Text(stringResource(R.string.parked_allow_location), color = KonaColors.Lavender) }
                    }
                }
            }
        }

        // Tap toggles the controls; double tap on the left / right half jumps 10 s back / forward;
        // a vertical swipe on the left half changes brightness, on the right half the volume.
        var gestureHint by remember { mutableStateOf<String?>(null) }
        fun seekBy(ms: Long) {
            val d = player.duration
            val to = (player.currentPosition + ms).coerceAtLeast(0L).let { if (d > 0L) it.coerceAtMost(d) else it }
            player.seekTo(to); currentPosition = to
        }
        fun previousTrack(always: Boolean = false) {
            if (!always && player.currentPosition > 3000L) player.seekTo(0L)
            else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
            else player.seekTo(0L)
            currentPosition = player.currentPosition
        }
        fun nextTrack() {
            if (player.hasNextMediaItem()) player.seekToNextMediaItem()
            currentPosition = player.currentPosition
        }
        // Brightness level while the finger moves; the volume has its own bar (VolumeHud).
        var gestureLevel by remember { mutableStateOf<Float?>(null) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        // A tap in the middle pauses / resumes; a tap anywhere else shows or hides the controls.
                        onTap = { o ->
                            val middle = o.x > size.width * 0.3f && o.x < size.width * 0.7f && o.y > size.height * 0.32f && o.y < size.height * 0.68f
                            if (middle) {
                                if (player.playbackState == Player.STATE_ENDED) { player.seekTo(0); player.play() }
                                else if (player.playWhenReady) { player.pause(); gestureHint = "❚❚" }
                                else { player.play(); gestureHint = "▶" }
                                if (controlsVisible) notifyUserInteraction()
                            } else {
                                controlsVisible = !controlsVisible
                                if (controlsVisible) notifyUserInteraction()
                            }
                        },
                        onDoubleTap = { offset ->
                            val forward = offset.x > size.width / 2f
                            seekBy(if (forward) 10_000L else -10_000L)
                            gestureHint = if (forward) "+10" else "-10"
                        }
                    )
                }
                // Horizontal swipes: in the upper half they change the track (left = next), in the lower
                // half they scrub (the full width is up to 2 minutes, or the whole file when shorter).
                .pointerInput(Unit) {
                    var start = 0L
                    var target = 0L
                    var moved = 0f
                    var tracks = false
                    detectHorizontalDragGestures(
                        onDragStart = { o -> start = player.currentPosition; target = start; moved = 0f; tracks = o.y < size.height / 2f },
                        onDragEnd = {
                            if (tracks) {
                                if (kotlin.math.abs(moved) > size.width * 0.18f) {
                                    if (moved < 0) { nextTrack(); gestureHint = "⏭" } else { previousTrack(true); gestureHint = "⏮" }
                                }
                            } else if (!com.kona.mediadownloader.playback.PlaybackHub.live.value && target != start) {
                                player.seekTo(target); currentPosition = target
                            }
                        },
                        onDragCancel = { gestureHint = null },
                    ) { change, dx ->
                        change.consume()
                        moved += dx
                        if (tracks || com.kona.mediadownloader.playback.PlaybackHub.live.value) return@detectHorizontalDragGestures
                        val d = player.duration.takeIf { it > 0L } ?: return@detectHorizontalDragGestures
                        val span = minOf(d, 120_000L).toFloat()
                        target = (start + (moved / size.width * span).toLong()).coerceIn(0L, d)
                        val delta = (target - start) / 1000
                        gestureHint = (if (delta >= 0) "+" else "-") + fmtClock(kotlin.math.abs(delta)) + "  (" + fmtClock(target / 1000) + ")"
                    }
                }
                .pointerInput(Unit) {
                    val audio = context.getSystemService(android.media.AudioManager::class.java)
                    var leftHalf = false
                    var acc = 0f
                    detectVerticalDragGestures(
                        onDragStart = { o -> leftHalf = o.x < size.width / 2f; acc = 0f },
                        onDragEnd = { gestureHint = null; gestureLevel = null },
                        onDragCancel = { gestureHint = null; gestureLevel = null },
                    ) { change, dy ->
                        change.consume()
                        acc -= dy / size.height
                        if (leftHalf && window != null) {
                            val lp = window.attributes
                            val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            lp.screenBrightness = (cur - dy / size.height).coerceIn(0.02f, 1f)
                            window.attributes = lp
                            gestureLevel = lp.screenBrightness
                        } else if (audio != null) {
                            val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                            val step = (acc * max).toInt()
                            if (step != 0) {
                                val v = (audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) + step).coerceIn(0, max)
                                audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0)
                                acc = 0f
                                com.kona.mediadownloader.ui.VolumeHud.show(context)
                            }
                        }
                    }
                }
        )
        gestureLevel?.let { level ->
            Box(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = androidx.compose.ui.AbsoluteAlignment.CenterLeft) {
                com.kona.mediadownloader.ui.GlassLevelBar(Icons.Filled.LightMode, level)
            }
        }
        gestureHint?.let { hint ->
            LaunchedEffect(hint) { delay(900); gestureHint = null }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.6f)) {
                    Text(hint, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }

        // The app name stays on screen while the controls are hidden; with controls it is the top bar subtitle.
        if (!inPip && !controlsVisible) {
            if (!isAudioOnly) AppWatermark(bottom = 24.dp)
            if (!locked) com.kona.mediadownloader.EdgeSeekBar(player, isLive, Modifier.align(Alignment.BottomCenter))
        }

        // Central Buffering Spinner
        if (isBuffering && playerError == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(54.dp),
                    color = KonaColors.VioletAccent,
                    trackColor = KonaColors.IndigoBorder,
                    strokeWidth = 3.5.dp
                )
            }
        }

        // Error Dialog Overlay
        if (playerError != null) {
            PlayerErrorOverlay(
                onRetry = {
                    playerError = null
                    player.prepare()
                    player.play()
                },
                onClose = onClose
            )
        }

        // Animated Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !locked && !inPip && !vizSheet && sheet == com.kona.mediadownloader.ui.PlayerSheet.NONE,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(250)),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerControlsOverlay(
                player = player,
                title = mediaTitle,
                isPlaying = isPlaying,
                ended = playbackState == Player.STATE_ENDED,
                currentPosition = if (isScrubbing) scrubPosition else currentPosition,
                duration = duration,
                currentSpeed = currentSpeed,
                isLive = isLive,
                audioOnly = isAudioOnly,
                onSheet = { sheet = it; controlsVisible = false },
                onVizControls = { vizSheet = true; controlsVisible = false },
                onResizeToggle = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    notifyUserInteraction()
                },
                onPlayPause = {
                    if (playbackState == Player.STATE_ENDED) { player.seekTo(0); player.play() }
                    else if (isPlaying) player.pause() else player.play()
                    notifyUserInteraction()
                },
                onPrevious = { previousTrack(); notifyUserInteraction() },
                onNext = { nextTrack(); notifyUserInteraction() },
                onSeekBy = { seekBy(it); notifyUserInteraction() },
                onScrub = { isScrubbing = true; scrubPosition = it; notifyUserInteraction() },
                onScrubFinished = {
                    if (isScrubbing) { player.seekTo(scrubPosition); currentPosition = scrubPosition }
                    isScrubbing = false
                    notifyUserInteraction()
                },
                onInteraction = { notifyUserInteraction() },
                external = external,
                onLock = { locked = true; controlsVisible = false },
                onBack = onClose
            )
        }

        if (locked) TouchLock(showKey = !inPip) { locked = false; notifyUserInteraction() }
    }

    if (showQueue) {
        com.kona.mediadownloader.ui.QueueSheet(player) { showQueue = false }
    }
    val closeSheet = { sheet = com.kona.mediadownloader.ui.PlayerSheet.NONE }
    val vizStyle = rememberVisualizerStyle()
    if (vizSheet) com.kona.mediadownloader.ui.VizControlsSheet(vizStyle, onPickStyle = { vizSheet = false; vizPick = true }, onDismiss = { vizSheet = false })
    if (vizPick) com.kona.mediadownloader.ui.VisualizerPickerDialog(vizStyle, onPick = {
        com.kona.mediadownloader.playback.PlayerPrefs.setVisualizer(context, it); vizPick = false
    }, onDismiss = { vizPick = false })
    when (sheet) {
        com.kona.mediadownloader.ui.PlayerSheet.MENU -> com.kona.mediadownloader.ui.PlayerMenuSheet(
            player = player,
            canPip = videoSize.width > 0 && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O,
            onOpen = { sheet = it },
            onPip = { closeSheet(); onEnterPip() },
            onDismiss = closeSheet,
        )
        com.kona.mediadownloader.ui.PlayerSheet.EFFECTS -> com.kona.mediadownloader.ui.EffectsSheet(player = player, onDismiss = closeSheet)
        com.kona.mediadownloader.ui.PlayerSheet.SLEEP -> com.kona.mediadownloader.ui.SleepTimerSheet(onDismiss = closeSheet)
        com.kona.mediadownloader.ui.PlayerSheet.SPEED -> com.kona.mediadownloader.ui.SpeedPitchSheet(player = player, onDismiss = {
            currentSpeed = player.playbackParameters.speed; closeSheet()
        })
        com.kona.mediadownloader.ui.PlayerSheet.TRACKS -> com.kona.mediadownloader.ui.TracksSheet(
            player = player,
            onLoadSubtitle = { closeSheet(); subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "application/octet-stream", "*/*")) },
            onDismiss = closeSheet,
        )
        com.kona.mediadownloader.ui.PlayerSheet.DEVICES -> com.kona.mediadownloader.nearby.NearbySheet(onDismiss = closeSheet)
        com.kona.mediadownloader.ui.PlayerSheet.QUEUE -> com.kona.mediadownloader.ui.QueueSheet(player = player, onDismiss = closeSheet)
        else -> {}
    }
}

/** Covers the whole player and takes every touch; a touch (or back) shows the key that opens the lock for a moment. */
@Composable
private fun TouchLock(showKey: Boolean, onUnlock: () -> Unit) {
    var touches by remember { mutableIntStateOf(1) }
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(touches) { shown = true; delay(3_000); shown = false }
    androidx.activity.compose.BackHandler { touches++ }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) touches++
                    e.changes.forEach { it.consume() }
                }
            }
        })
        AnimatedVisibility(shown && showKey, Modifier.align(Alignment.TopCenter).padding(top = 56.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.glass(RoundedCornerShape(50)).clickable(onClick = onUnlock).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.unlock_touch), color = Color.White)
            }
        }
    }
}

/** Subtitles that are inside the media file, shown [delayMs] later. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun DelayedSubtitles(player: Player, delayMs: Long) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var cues by remember { mutableStateOf<List<androidx.media3.common.text.Cue>>(emptyList()) }
    DisposableEffect(player, delayMs) {
        val listener = object : Player.Listener {
            override fun onCues(group: androidx.media3.common.text.CueGroup) {
                val next = group.cues
                scope.launch { delay(delayMs); cues = next }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { androidx.media3.ui.SubtitleView(it).apply { setUserDefaultStyle(); setUserDefaultTextSize() } },
        update = { it.setCues(cues); com.kona.mediadownloader.ui.liftSubtitles(it, com.kona.mediadownloader.ui.SyncLift.topPx) },
    )
}

@Composable
private fun AudioVisualizerBackdrop(
    isPlaying: Boolean,
    artwork: Any? = null,
    ambient: Boolean = false,
    elapsedMs: () -> Long = { 0L },
    showText: Boolean = true,
) {
    if (rememberVisualizerOff()) { CoverOnlyBackdrop(artwork, ambient); return }
    // Always-on mode: everything dims on pure black and drifts a few dp every 40 s to spare OLED pixels.
    val dim by animateFloatAsState(if (ambient) 0.42f else 1f, tween(1200), label = "ambientDim")
    var shift by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    LaunchedEffect(ambient) {
        if (!ambient) { shift = androidx.compose.ui.geometry.Offset.Zero; return@LaunchedEffect }
        while (true) {
            delay(40_000)
            shift = androidx.compose.ui.geometry.Offset((-24..24).random().toFloat(), (-32..32).random().toFloat())
        }
    }
    val style = rememberVisualizerStyle()
    val ctx = LocalContext.current
    val vizVersion = com.kona.mediadownloader.ui.rememberVizVersion()
    val tuning = remember(style, vizVersion) { com.kona.mediadownloader.ui.tuningFor(ctx, style) }
    val spectrum = rememberLiveSpectrum(isPlaying, tuning.reactivity)
    // Centre of the cover disc inside this backdrop, for styles drawn across the whole screen.
    var origin by remember { mutableStateOf(Offset.Zero) }
    var discCenter by remember { mutableStateOf<Offset?>(null) }
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ambient) Color.Black else KonaColors.DeepIndigoDark)
            .onGloballyPositioned { origin = it.positionInRoot() },
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(com.kona.mediadownloader.ui.LocalVizTuning provides tuning) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { scaleX = tuning.zoom; scaleY = tuning.zoom; alpha = tuning.brightness },
            contentAlignment = Alignment.Center,
        ) {
        VisualizerBackground(style, spectrum, isPlaying, ambient, discCenter?.minus(origin))
        if (!style.fullScene()) Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = KonaSpacing.xl)
                .graphicsLayer {
                    alpha = dim
                    translationX = shift.x * density
                    translationY = shift.y * density
                }
        ) {
            // Ring, halo and icon share one centre so they stay concentric.
            Box(
                modifier = Modifier.size(320.dp).onGloballyPositioned {
                    discCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                },
                contentAlignment = Alignment.Center
            ) {
                VisualizerRing(style, spectrum, isPlaying, Modifier.fillMaxSize()) {
                    CircularRadialSpectrumVisualizer(
                        isPlaying = isPlaying,
                        spectrum = spectrum,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (!style.ownBackground()) Box(
                    modifier = Modifier
                        .size(230.dp)
                        // The halo breathes with the bass when live audio data is there.
                        .graphicsLayer {
                            val k = when {
                                !isPlaying -> 1f
                                spectrum.live -> 0.95f + spectrum.bass * 0.16f
                                else -> pulseScale
                            }
                            scaleX = k; scaleY = k
                        }
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    KonaColors.PurplePrimary.copy(alpha = 0.45f),
                                    KonaColors.VioletAccent.copy(alpha = 0.15f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Surface(
                    modifier = Modifier.size(if (artwork != null) 168.dp else 120.dp),
                    shape = CircleShape,
                    color = KonaColors.IndigoCard,
                    shadowElevation = 12.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        // The cover art sits in a framed disc in the middle of the ring when there is one.
                        if (artwork != null) {
                            coil.compose.AsyncImage(
                                model = artwork,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                                    .border(4.dp, Brush.sweepGradient(listOf(KonaColors.PurplePrimary, KonaColors.Lavender, KonaColors.VioletAccent, KonaColors.PurplePrimary)), CircleShape)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = stringResource(R.string.player_audio_mode),
                                tint = KonaColors.Lavender,
                                modifier = Modifier.size(52.dp)
                            )
                        }
                    }
                }
            }

            // No title, artist or album on any visualizer (owner's rule, confirmed 2026-12-23).
            Spacer(modifier = Modifier.height(140.dp))
        }
        }
        }
        com.kona.mediadownloader.ui.VizColorOverlay()
        androidx.compose.animation.AnimatedVisibility(
            visible = showText,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
        ) { VizInfo(stringResource(R.string.viz_model, style.title()), elapsedMs, Modifier.padding(bottom = 40.dp)) }
    }
}

/**
 * Sound without a visualizer: only the picture of the file (its cover, else its thumbnail, else a note).
 * Nothing moves and the sound is not analysed, so it costs no battery beyond the playback itself.
 */
@Composable
private fun CoverOnlyBackdrop(artwork: Any?, ambient: Boolean) {
    val ctx = LocalContext.current
    val dim by animateFloatAsState(if (ambient) 0.42f else 1f, tween(1200), label = "coverDim")
    val now by com.kona.mediadownloader.playback.NowPlaying.state.collectAsState()
    val thumb by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, now.mediaId, artwork == null) {
        value = null
        val id = now.mediaId
        if (artwork == null && id != null && id.startsWith("content:")) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(Uri.parse(id), android.util.Size(720, 720), null) }.getOrNull()
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().background(if (ambient) Color.Black else KonaColors.DeepIndigoDark),
        contentAlignment = Alignment.Center,
    ) {
        val side = minOf(maxWidth - 48.dp, maxHeight * 0.5f, 420.dp)
        Box(
            // A little above the middle, clear of the title and the seek bar.
            Modifier.padding(bottom = if (maxHeight > maxWidth) 96.dp else 0.dp).size(side).graphicsLayer { alpha = dim }
                .clip(RoundedCornerShape(22.dp)).background(KonaColors.IndigoCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.MusicNote, stringResource(R.string.player_audio_mode), tint = KonaColors.Mauve, modifier = Modifier.size(side * 0.3f))
            (artwork ?: thumb)?.let {
                coil.compose.AsyncImage(model = it, contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** Smoothed live spectrum of the playing audio, updated once per screen frame. */
internal class LiveSpectrum {
    val bars = FloatArray(SpectrumAnalyzer.BANDS)
    var live by mutableStateOf(false)
    var bass by mutableFloatStateOf(0f)
    var frame by mutableLongStateOf(0L)
}

@Composable
private fun rememberLiveSpectrum(isPlaying: Boolean, reactivity: Float = 1f): LiveSpectrum {
    val gain by androidx.compose.runtime.rememberUpdatedState(reactivity)
    val s = remember { LiveSpectrum() }
    DisposableEffect(Unit) {
        SpectrumAnalyzer.active = true
        onDispose { SpectrumAnalyzer.active = false }
    }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) { s.live = false; return@LaunchedEffect }
        val raw = FloatArray(SpectrumAnalyzer.BANDS)
        var lastHit = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                val got = SpectrumAnalyzer.read(raw)
                if (got) lastHit = now
                for (b in raw.indices) {
                    val cur = s.bars[b]
                    val target = if (got) (raw[b] * gain).coerceAtMost(1f) else 0f
                    // Fast rise, slower fall: bars snap to beats and settle smoothly.
                    s.bars[b] = cur + (target - cur) * (if (target > cur) 0.65f else 0.16f)
                }
                // Short gaps (seek, track change) keep the live look instead of flickering.
                s.live = lastHit != 0L && now - lastHit < 700_000_000L
                s.bass = (s.bars[0] + s.bars[1] + s.bars[2] + s.bars[3]) / 4f
                s.frame = now
            }
        }
    }
    return s
}

@Composable
private fun CircularRadialSpectrumVisualizer(
    isPlaying: Boolean,
    spectrum: LiveSpectrum,
    modifier: Modifier = Modifier
) {
    val c1 = KonaColors.PurplePrimary
    val c2 = KonaColors.VioletAccent
    val c3 = KonaColors.Mauve
    val c4 = KonaColors.Lavender
    if (!isPlaying) {
        Canvas(modifier = modifier) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 2f * 0.52f
            val barCount = 48
            for (i in 0 until barCount) {
                val angleRad = (i.toFloat() / barCount) * 2 * Math.PI.toFloat()
                val minBarLength = 12f
                val startX = center.x + baseRadius * kotlin.math.cos(angleRad)
                val startY = center.y + baseRadius * kotlin.math.sin(angleRad)
                val endX = center.x + (baseRadius + minBarLength) * kotlin.math.cos(angleRad)
                val endY = center.y + (baseRadius + minBarLength) * kotlin.math.sin(angleRad)
                drawLine(
                    color = c2.copy(alpha = 0.3f),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }
        }
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "spectrumPhase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(modifier = modifier) {
        spectrum.frame // redraw on every new spectrum frame
        val live = spectrum.live
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension / 2f * 0.52f
        // Fewer, thicker bars read cleaner (visual polish only; the analysis is unchanged).
        val barCount = 44
        val stroke = 6.dp.toPx()

        for (i in 0 until barCount) {
            val angleRad = (i.toFloat() / barCount) * 2 * Math.PI.toFloat() +
                if (live) (Math.PI / 2).toFloat() else 0f

            val amplitude = if (live) {
                // Bass at the bottom, treble at the top, mirrored left and right.
                val band = if (i < barCount / 2) i else barCount - 1 - i
                val raw = spectrum.bars[band * SpectrumAnalyzer.BANDS / (barCount / 2)].coerceIn(0.05f, 1f)
                // Stronger contrast between quiet and loud bands.
                Math.pow(raw.toDouble(), 1.6).toFloat().coerceIn(0.03f, 1f)
            } else {
                val freq1 = kotlin.math.sin(angleRad * 4 + phase)
                val freq2 = kotlin.math.cos(angleRad * 7 - phase * 1.5f)
                val freq3 = kotlin.math.sin(angleRad * 12 + phase * 2f)
                ((freq1 * 0.4 + freq2 * 0.35 + freq3 * 0.25 + 1.0) / 2.0).toFloat().coerceIn(0.1f, 1f)
            }
            
            val maxBarLength = size.minDimension / 2f * 0.46f
            val barLength = 10f + amplitude * maxBarLength

            val startX = center.x + baseRadius * kotlin.math.cos(angleRad)
            val startY = center.y + baseRadius * kotlin.math.sin(angleRad)
            val endX = center.x + (baseRadius + barLength) * kotlin.math.cos(angleRad)
            val endY = center.y + (baseRadius + barLength) * kotlin.math.sin(angleRad)

            val barColor = when (i % 4) {
                0 -> c1
                1 -> c2
                2 -> c3
                else -> c4
            }

            // Each bar fades towards its outer tip, so tall bars stay soft.
            drawLine(
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(barColor.copy(alpha = 0.95f), barColor.copy(alpha = 0.55f), barColor.copy(alpha = 0.12f)),
                    start = Offset(startX, startY), end = Offset(endX, endY)
                ),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun PlayerErrorOverlay(
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(KonaSpacing.lg).fillMaxWidth(0.8f).glass(RoundedCornerShape(18.dp), Glass.sheet).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.ErrorOutline, null, tint = KonaColors.Error, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.player_playback_error), color = Glass.text, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(stringResource(R.string.close), false, onClick = onClose)
                GlassChip(stringResource(R.string.retry), true, onClick = onRetry)
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val sec = ms / 1000
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}


/**
 * What the player shows in the middle of the ring: the user's own artwork for the file, then the
 * picture embedded in the file, then the item's artwork link (download thumbnail, station logo).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun artworkOf(item: MediaItem?, shown: androidx.media3.common.MediaMetadata): Any? {
    val meta = shown
    val uri = item?.localConfiguration?.uri?.toString() ?: item?.mediaId
    uri?.let { com.kona.mediadownloader.library.UserLists.artFor(it) }?.let { return it }
    meta.artworkData?.takeIf { it.isNotEmpty() }?.let { return it }
    return meta.artworkUri?.toString() ?: item?.mediaMetadata?.artworkUri?.toString()
}

private fun fmtClock(sec: Long): String =
    if (sec >= 3600) String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, sec % 3600 / 60, sec % 60)
    else String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60)
