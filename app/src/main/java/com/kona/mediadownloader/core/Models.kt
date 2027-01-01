package com.kona.mediadownloader.core

import kotlinx.serialization.Serializable

@Serializable enum class StreamKind { MUXED, VIDEO_ONLY, AUDIO_ONLY }
@Serializable enum class Delivery { HTTP, HLS }
@Serializable enum class DownloadMode { VIDEO_AUDIO, AUDIO_ONLY, VIDEO_ONLY }
@Serializable enum class PostProcess { NONE, MUX, EXTRACT_AUDIO }

/** One concrete, downloadable stream returned by an extractor. */
@Serializable
data class StreamOption(
    val id: String,
    val kind: StreamKind,
    val url: String,
    val mimeType: String,
    val ext: String,
    val delivery: Delivery = Delivery.HTTP,
    val codec: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrateKbps: Int = 0,
    val sizeBytes: Long? = null,
    /** Download with bounded Range requests (needed by googlevideo hosts). */
    val chunked: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val isOriginalTrack: Boolean = true,
    val trackName: String? = null,
    /** "HD"/"SD" for sources that do not expose real dimensions (e.g. Facebook). */
    val qualityTag: String? = null,
) {
    val isVideo get() = kind != StreamKind.AUDIO_ONLY

    /** Selection key: shorter frame side (so vertical 1080x1920 is "1080p"); 0 = unknown. */
    val quality: Int
        get() = when {
            width > 0 && height > 0 -> minOf(width, height)
            height > 0 -> height
            else -> when (qualityTag) { "HD" -> 720; "SD" -> 360; else -> 0 }
        }

    fun qualityText(): String = if (height > 0) "${quality}p" else qualityTag ?: "Video"

    fun label(): String = if (isVideo) {
        val res = qualityText() + (if (height > 0 && fps > 30) "$fps" else "")
        listOfNotNull(res, containerLabel(ext, codec), trackName).joinToString(" • ")
    } else {
        listOfNotNull(
            StreamLabels.audioFormatName(ext, mimeType, codec),
            if (bitrateKbps > 0) "$bitrateKbps kbps" else null,
            trackName,
        ).joinToString(" • ")
    }

    private fun containerLabel(ext: String, codec: String?): String {
        val c = StreamLabels.videoCodecName(codec)
        return if (c != null) "${ext.uppercase()} ($c)" else ext.uppercase()
    }
}

object StreamLabels {
    /** Names a format from what the stream actually is — never guesses "MP3". */
    fun audioFormatName(ext: String, mime: String, codec: String?): String {
        val c = codec?.lowercase().orEmpty()
        val m = mime.lowercase()
        val e = ext.lowercase()
        return when {
            c.contains("opus") || m.contains("opus") -> if (e == "webm" || m.contains("webm")) "Opus (WebM)" else "Opus"
            c.contains("vorbis") -> "Vorbis"
            m.contains("mpeg") || e == "mp3" -> "MP3"
            c.startsWith("mp4a") || c.contains("aac") || e == "m4a" || m.contains("mp4") || m.contains("aac") ->
                if (e == "aac") "AAC" else "M4A (AAC)"
            else -> e.uppercase().ifBlank { "Audio" }
        }
    }

    fun videoCodecName(codec: String?): String? {
        val c = codec?.lowercase() ?: return null
        return when {
            c.startsWith("avc") -> "H.264"
            c.startsWith("hvc") || c.startsWith("hev") -> "H.265"
            c.startsWith("vp09") || c.startsWith("vp9") -> "VP9"
            c.startsWith("vp8") -> "VP8"
            c.startsWith("av01") -> "AV1"
            else -> null
        }
    }
}

data class MediaInfo(
    val platform: Platform,
    val sourceUrl: String,
    val title: String,
    val uploader: String?,
    val durationSec: Long?,
    val thumbnailUrl: String?,
    val streams: List<StreamOption>,
    val playlistEntries: List<MediaInfo>? = null,
    /** Name of the playlist the entries belong to, also when the link opens one item of it. */
    val playlistTitle: String? = null,
)

@Serializable
data class Selection(
    val mode: DownloadMode,
    /** Requested video height (planner picks the nearest height not above it); null = best available. */
    val videoHeight: Int? = null,
    /** Requested audio stream id; null = best available. */
    val audioId: String? = null,
    /** Requested audio container ("m4a" or "mp3") when no exact stream id applies, e.g. for playlist items. */
    val audioFormat: String? = null,
    /** Playlist this item was downloaded with: its own subfolder and its album in the library. */
    val album: String? = null,
    /** Place of this item in that playlist, from 1. */
    val position: Int? = null,
)

@Serializable
data class DownloadPlan(
    val selection: Selection,
    val video: StreamOption? = null,
    val audio: StreamOption? = null,
    val post: PostProcess = PostProcess.NONE,
    val outputExt: String,
    val outputMime: String,
) {
    val parts: List<StreamOption> get() = listOfNotNull(video, audio)
    val estimatedBytes: Long?
        get() = parts.map { it.sizeBytes }.let { s -> if (s.isEmpty() || s.any { it == null }) null else s.filterNotNull().sum() }
    val isAudio get() = selection.mode == DownloadMode.AUDIO_ONLY
}
