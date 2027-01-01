package com.kona.mediadownloader.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlin.math.pow

/** Which errors belong to the file itself, so that the queue goes on with the next one. */
object QueueErrors {
    const val MAX_IN_A_ROW = 3

    /** Lost connections are not the file's fault: there the player stays and can try again. */
    fun isFileProblem(code: Int): Boolean = when (code) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> false
        PlaybackException.ERROR_CODE_UNSPECIFIED, in 2000..2999, in 3000..3999, in 4000..4999 -> true
        else -> false
    }
}

object QueueOrder {
    /**
     * Shuffle order after [count] items were added at index [at]: they are played one after the other right after
     * the item [after], or last when [after] is null. [old] is the order before, as indexes.
     */
    fun insert(old: List<Int>, at: Int, count: Int, after: Int?): List<Int> {
        val moved = old.map { if (it >= at) it + count else it }
        val added = (at until at + count).toList()
        val place = after?.let { a -> moved.indexOf(if (a >= at) a + count else a) + 1 } ?: moved.size
        return moved.take(place) + added + moved.drop(place)
    }
}

/** The loudness value that many music programs store in a file (ReplayGain, or R128 in Opus files). */
@UnstableApi
object ReplayGain {
    /** Track gain in dB of the sound that plays, or null when the file has none. */
    fun of(tracks: Tracks): Float? {
        for (g in tracks.groups) {
            if (g.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until g.length) {
                val m = g.getTrackFormat(i).metadata ?: continue
                for (n in 0 until m.length()) {
                    val e = m.get(n)
                    val v = when (e) {
                        is TextInformationFrame -> parse(e.description, e.values.firstOrNull())
                        is VorbisComment -> parse(e.key, e.value)
                        is InternalFrame -> parse(e.description, e.text)
                        else -> null
                    }
                    if (v != null) return v
                }
            }
        }
        return null
    }

    fun parse(name: String?, value: String?): Float? {
        if (name == null || value == null) return null
        return when (name.trim().uppercase()) {
            "REPLAYGAIN_TRACK_GAIN" -> Regex("[-+]?[0-9]*[.,]?[0-9]+").find(value)?.value?.replace(',', '.')?.toFloatOrNull()
            // Opus: 1/256 dB steps against a reference 5 dB lower than ReplayGain's.
            "R128_TRACK_GAIN" -> value.trim().toIntOrNull()?.let { it / 256f + 5f }
            else -> null
        }?.takeIf { it in -40f..40f }
    }

    /** Loud files are turned down. Quiet ones stay at full volume: raising them would distort. */
    fun factor(db: Float): Float = 10f.pow(db / 20f).coerceIn(0.05f, 1f)
}
