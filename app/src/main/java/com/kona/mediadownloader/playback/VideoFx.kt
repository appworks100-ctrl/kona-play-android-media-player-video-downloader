package com.kona.mediadownloader.playback

import android.content.Context
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ScaleAndRotateTransformation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** VLC-style video effects (Essential, Crop, Colors, Geometry, Overlay, Advanced). */
@Serializable
data class VideoFxState(
    // Essential: image adjust
    val adjust: Boolean = false,
    val hue: Float = 0f,          // -180..180
    val brightness: Float = 0f,   // -1..1
    val contrast: Float = 0f,     // -1..1
    val saturation: Float = 0f,   // -100..100
    val gamma: Float = 1f,        // 0.2..3
    val sharpen: Float = 0f,      // 0..2 (0 = off)
    val grain: Float = 0f,        // 0..1 (0 = off)
    val deband: Float = 0f,       // 0..1 (0 = off)
    // Crop (percent of each side)
    val cropTop: Float = 0f, val cropBottom: Float = 0f, val cropLeft: Float = 0f, val cropRight: Float = 0f,
    // Colors
    val grayscale: Boolean = false,
    val sepia: Float = 0f,        // 0..1
    val invert: Boolean = false,
    val posterize: Int = 0,       // 0 = off, else levels 2..16
    val keepColor: Boolean = false, val keepHue: Float = 0f, // colour threshold: keep one hue, rest grey
    // Geometry
    val rotation: Float = 0f,     // degrees
    val flipH: Boolean = false, val flipV: Boolean = false,
    val zoom: Float = 1f,         // 1..3
    // Overlay
    val text: String = "", val textPos: Int = 0, // 0 top-left .. 4 centre
    val textSize: Int = 28, val textColor: Int = 0xFFFFFFFF.toInt(), val textOpacity: Float = 1f,
    val logo: String = "", val logoLeft: Float = 4f, val logoTop: Float = 4f, val logoOpacity: Float = 1f,
    // Logo erase: a rectangle (percent of the picture) filled from its surroundings.
    val erase: Boolean = false, val eraseLeft: Float = 70f, val eraseTop: Float = 5f, val eraseWidth: Float = 25f, val eraseHeight: Float = 12f,
    // Advanced
    val blur: Float = 0f,         // 0..1
    val vignette: Float = 0f,     // 0..1
    val waves: Float = 0f,        // 0..1
    val psychedelic: Boolean = false,
    val mirror: Boolean = false,
) {
    val any: Boolean get() = this != VideoFxState()
}

/** Holds the video effects, keeps them between runs and turns them into Media3 effects. */
@UnstableApi
object VideoFx {
    private const val PREFS = "kona_video_fx"
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(VideoFxState())
    val state: StateFlow<VideoFxState> = _state.asStateFlow()
    private var loaded = false

    fun load(ctx: Context): VideoFxState {
        if (!loaded) {
            loaded = true
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("state", null)?.let { s ->
                runCatching { json.decodeFromString(VideoFxState.serializer(), s) }.getOrNull()?.let { _state.value = it }
            }
        }
        return _state.value
    }

    /** Quarter turns (0, 90, 180, 270) done by the player itself, which changes the shape of the picture. */
    @Volatile var appliedQuarter = 0
        private set

    private fun quarter(s: VideoFxState) = (((s.rotation / 90f).roundToInt() * 90) % 360 + 360) % 360

    /**
     * Changes the effects. The picture follows at once, since [LiveVideoEffect] reads [state] for every frame.
     * [final] is false while a finger is still on a slider: nothing is stored yet.
     */
    fun update(ctx: Context, final: Boolean = true, transform: (VideoFxState) -> VideoFxState) {
        load(ctx)
        val next = transform(_state.value)
        _state.value = next
        if (final) ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("state", json.encodeToString(VideoFxState.serializer(), next)).apply()
        PlaybackHub.applyVideoEffects(next, turned = final && quarter(next) != appliedQuarter)
    }

    fun reset(ctx: Context) = update(ctx) { VideoFxState() }

    /** The effect list for the player: always the same live effect, after a quarter turn when there is one. */
    fun effects(s: VideoFxState): List<Effect> {
        val q = quarter(s)
        appliedQuarter = q
        return if (q == 0) listOf(LiveVideoEffect())
        else listOf(ScaleAndRotateTransformation.Builder().setRotationDegrees(-q.toFloat()).build(), LiveVideoEffect())
    }

    private var logoCache: Pair<String, android.graphics.Bitmap?>? = null
    internal fun logo(path: String): android.graphics.Bitmap? =
        logoCache?.takeIf { it.first == path }?.second ?: logoBitmap(path).also { logoCache = path to it }

    /** The logo file (copied into the app when picked), at most 320 px wide. */
    private fun logoBitmap(path: String): android.graphics.Bitmap? = runCatching {
        android.graphics.BitmapFactory.decodeFile(path)?.let { b ->
            if (b.width <= 320) b else android.graphics.Bitmap.createScaledBitmap(b, 320, (b.height * 320f / b.width).toInt().coerceAtLeast(1), true)
        }
    }.getOrNull()
}
