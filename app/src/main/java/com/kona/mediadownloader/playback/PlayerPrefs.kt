package com.kona.mediadownloader.playback

import android.content.Context

/** Small player options kept between runs. */
object PlayerPrefs {
    private const val FILE = "kona_player_prefs"
    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Video keeps playing as sound when the player screen goes to the background or is closed. */
    fun backgroundVideoAudio(ctx: Context) = p(ctx).getBoolean("bg_video_audio", false)
    fun setBackgroundVideoAudio(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("bg_video_audio", on).apply()

    /**
     * Always-on spectrum: during audio playback, after a few idle seconds the screen dims to a pure black
     * view with soft bars that drift slowly (OLED friendly, avoids burn-in). Uses more battery.
     */
    fun ambientSpectrum(ctx: Context) = p(ctx).getBoolean("ambient_spectrum", false)
    fun setAmbientSpectrum(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("ambient_spectrum", on).apply()

    /** Visualizer style key, see [VisualizerStyle]. */
    const val K_VISUALIZER = "visualizer_style"
    fun visualizer(ctx: Context): VisualizerStyle = VizLibrary.find(ctx, p(ctx).getString(K_VISUALIZER, null))
    fun setVisualizer(ctx: Context, style: VisualizerStyle) {
        VizLibrary.clearCrashes(ctx, style)
        p(ctx).edit().putString(K_VISUALIZER, style.key).apply()
    }
    /** For listeners that follow a setting while a screen is open. */
    fun prefs(ctx: Context): android.content.SharedPreferences = p(ctx)

    /**
     * Screen orientation: locked portrait (default), locked landscape, or following the phone.
     * Locked means turning the phone does not turn the app.
     */
    const val ORIENT_PORTRAIT = "portrait"
    const val ORIENT_LANDSCAPE = "landscape"
    const val ORIENT_AUTO = "auto"
    val orientations = listOf(ORIENT_PORTRAIT, ORIENT_LANDSCAPE, ORIENT_AUTO)

    fun orientation(ctx: Context): String = p(ctx).getString("player_orientation", ORIENT_PORTRAIT)?.takeIf { it in orientations } ?: ORIENT_PORTRAIT
    fun setOrientation(ctx: Context, value: String) = p(ctx).edit().putString("player_orientation", value).apply()

    /** The Activity orientation constant for a stored value. */
    fun activityOrientation(value: String): Int = when (value) {
        ORIENT_LANDSCAPE -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ORIENT_AUTO -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    /**
     * Turns [activity] to the stored choice. Every screen calls it when it comes to the front, so the choice
     * works the same from the main settings and from the player. [onlyIfChosen]: leave the screen as it is
     * until the owner of the phone has picked something.
     */
    fun applyOrientation(activity: android.app.Activity, onlyIfChosen: Boolean = false) {
        if (onlyIfChosen && !p(activity).contains("player_orientation")) return
        val o = activityOrientation(orientation(activity))
        if (activity.requestedOrientation != o) activity.requestedOrientation = o
    }

    /** Video follows the way the phone is held unless something else is chosen for it; sound keeps [orientation]. */
    fun videoOrientation(ctx: Context): String = p(ctx).getString("video_orientation", ORIENT_AUTO)?.takeIf { it in orientations } ?: ORIENT_AUTO
    fun setVideoOrientation(ctx: Context, value: String) = p(ctx).edit().putString("video_orientation", value).apply()

    fun orientation(ctx: Context, video: Boolean) = if (video) videoOrientation(ctx) else orientation(ctx)
    fun setOrientation(ctx: Context, value: String, video: Boolean) = if (video) setVideoOrientation(ctx, value) else setOrientation(ctx, value)

    /** Turns the player for what it shows. Video follows the sensor, also when the phone itself is set to stay upright. */
    fun applyPlayerOrientation(activity: android.app.Activity, video: Boolean) {
        val value = orientation(activity, video)
        val o = if (video && value == ORIENT_AUTO) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR else activityOrientation(value)
        if (activity.requestedOrientation != o) activity.requestedOrientation = o
    }

    /** Video goes on in a small floating window when the user leaves for the home screen. */
    fun autoPip(ctx: Context) = p(ctx).getBoolean("auto_pip", false)
    fun setAutoPip(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("auto_pip", on).apply()

    /** Plays songs equally loud, from the value (ReplayGain) stored in the file. */
    fun normalize(ctx: Context) = p(ctx).getBoolean("normalize", false)
    fun setNormalize(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("normalize", on).apply()

    /** Seconds for which two songs overlap; 0 = off. */
    val crossfadeChoices = listOf(0, 3, 5, 8, 12)
    fun crossfade(ctx: Context) = p(ctx).getInt("crossfade_s", 0)
    fun setCrossfade(ctx: Context, seconds: Int) = p(ctx).edit().putInt("crossfade_s", seconds).apply()

    /** Order of a list ("music" / "video" / "video_folder"), see LibSort. */
    fun sort(ctx: Context, list: String): String? = p(ctx).getString("sort_$list", null)
    fun setSort(ctx: Context, list: String, value: String) = p(ctx).edit().putString("sort_$list", value).apply()

    fun next(value: String): String = orientations[(orientations.indexOf(value) + 1) % orientations.size]

    /** Scan the phone for new or deleted media each time the app starts. */
    fun autoRescan(ctx: Context) = p(ctx).getBoolean("auto_rescan", true)
    fun setAutoRescan(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("auto_rescan", on).apply()

    /** Grid or list display of the Music / Video sections ("music" / "video" -> true = grid). */
    fun grid(ctx: Context, section: String, default: Boolean) = p(ctx).getBoolean("grid_$section", default)
    fun setGrid(ctx: Context, section: String, on: Boolean) = p(ctx).edit().putBoolean("grid_$section", on).apply()

    /**
     * With the phone connected to Android Auto, video shows only while the car is parked and turns into
     * sound only once the car moves.
     */
    fun parkedVideo(ctx: Context) = p(ctx).getBoolean("parked_video", true)
    fun setParkedVideo(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("parked_video", on).apply()

    /** Sound plays with its cover picture only: no visualizer is drawn and the sound is not analysed. */
    const val K_VIZ_OFF = "visualizer_off"
    fun visualizerOff(ctx: Context) = p(ctx).getBoolean(K_VIZ_OFF, false)
    fun setVisualizerOff(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(K_VIZ_OFF, on).apply()

    /** Offers a copied link when the app comes to the front; the last clip seen is remembered. */
    fun clipboardLinks(ctx: Context) = p(ctx).getBoolean("clipboard_links", true)
    fun setClipboardLinks(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("clipboard_links", on).apply()
    fun clipStamp(ctx: Context) = p(ctx).getLong("clip_stamp", 0L)
    fun setClipStamp(ctx: Context, stamp: Long) = p(ctx).edit().putLong("clip_stamp", stamp).apply()
    fun clipLast(ctx: Context): String? = p(ctx).getString("clip_last", null)
    fun setClipLast(ctx: Context, link: String) = p(ctx).edit().putString("clip_last", link).apply()

    /** Repeat mode (Player.REPEAT_MODE_*) and shuffle, remembered between runs. */
    fun repeatMode(ctx: Context) = p(ctx).getInt("repeat_mode", 0)
    fun setRepeatMode(ctx: Context, mode: Int) = p(ctx).edit().putInt("repeat_mode", mode).apply()
    fun shuffle(ctx: Context) = p(ctx).getBoolean("shuffle", false)
    fun setShuffle(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("shuffle", on).apply()
}
