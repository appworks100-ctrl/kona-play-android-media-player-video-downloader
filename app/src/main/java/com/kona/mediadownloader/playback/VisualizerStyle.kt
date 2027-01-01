package com.kona.mediadownloader.playback

import androidx.annotation.StringRes
import com.kona.mediadownloader.R

/**
 * Visualizer styles of the player (the animation behind music). The styles of the app are the constants
 * below; styles the user added from a file carry a [pack] (see [VizPack], docs/VISUALIZER_FORMAT.md).
 * Which ones are offered is decided by [VizLibrary]. The stored key must never change. To add a style to
 * the app: a constant here, its place in [entries], and a branch in VisualizerBackground / VisualizerRing.
 */
class VisualizerStyle private constructor(
    val key: String, @StringRes val label: Int, val heavy: Boolean = false, val advanced: Boolean = heavy, val pack: VizPack? = null,
) {
    override fun equals(other: Any?) = other is VisualizerStyle && other.key == key && other.pack?.stamp == pack?.stamp
    override fun hashCode() = key.hashCode()
    override fun toString() = key

    fun next(): VisualizerStyle = entries[(entries.indexOf(this) + 1) % entries.size]

    companion object {
        val CLASSIC = VisualizerStyle("classic", R.string.viz_classic)
        val GALACTIC = VisualizerStyle("galactic", R.string.viz_galactic, advanced = true)
        val AURORA = VisualizerStyle("aurora", R.string.viz_aurora)
        val BLOOM = VisualizerStyle("bloom", R.string.viz_bloom)
        val MOUNTAINS = VisualizerStyle("mountains", R.string.viz_mountains)
        val BLOB = VisualizerStyle("blob", R.string.viz_blob)
        val RIDGES = VisualizerStyle("ridges", R.string.viz_ridges, advanced = true)
        val GLASS = VisualizerStyle("glass", R.string.viz_glass, advanced = true)
        val WAVE = VisualizerStyle("wave", R.string.viz_wave)
        val CONE_NEBULA = VisualizerStyle("cone_nebula", R.string.viz_cone_nebula, heavy = true)
        val NEBULA_TRAVEL = VisualizerStyle("nebula_travel", R.string.viz_nebula_travel, heavy = true)
        val CONE_NEBULA_V2 = VisualizerStyle("cone_nebula_v2", R.string.viz_cone_nebula_v2, heavy = true)
        val COSMIC_HORIZON = VisualizerStyle("cosmic_horizon", R.string.viz_cosmic_horizon, heavy = true)

        /** The styles of the app, in the order they are listed. */
        val entries = listOf(
            CLASSIC, GALACTIC, AURORA, BLOOM, MOUNTAINS, BLOB, RIDGES, GLASS, WAVE, CONE_NEBULA, NEBULA_TRAVEL, CONE_NEBULA_V2, COSMIC_HORIZON,
        )

        /** Keys of added styles start with this, so they can never meet a key of the app. */
        const val PACK_PREFIX = "pack:"

        fun of(pack: VizPack) = VisualizerStyle(PACK_PREFIX + pack.id, R.string.viz_title, heavy = pack.heavy, pack = pack)

        fun of(key: String?): VisualizerStyle = when (key) {
            // Two styles removed in 1.0.6: whoever used them gets the closest one.
            "cone_nebula_galactic" -> CONE_NEBULA
            "galactic_shader" -> GALACTIC
            else -> entries.firstOrNull { it.key == key } ?: CLASSIC
        }
    }
}
