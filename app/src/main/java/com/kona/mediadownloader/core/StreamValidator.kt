package com.kona.mediadownloader.core

object StreamValidator {
    private val okMimePrefixes = listOf("video/", "audio/")

    /** True when the download engine can actually fetch and finalize this stream. */
    fun isDownloadable(s: StreamOption): Boolean {
        if (s.id.isBlank() || s.ext.isBlank()) return false
        val u = s.url.lowercase()
        if (!(u.startsWith("http://") || u.startsWith("https://"))) return false
        if (okMimePrefixes.none { s.mimeType.lowercase().startsWith(it) }) return false
        if (s.isVideo && s.kind == StreamKind.VIDEO_ONLY && s.quality <= 0) return false
        return when (s.delivery) {
            Delivery.HTTP -> true
            // HLS audio: MP3 segments are concatenated as-is; AAC segments (MPEG-TS, fMP4 or ADTS) are
            // concatenated and then losslessly remuxed to .m4a. Opus/Ogg/other HLS is not supported.
            Delivery.HLS -> s.kind == StreamKind.AUDIO_ONLY && isHlsAudioSupported(s.mimeType)
        }
    }

    fun isHlsAudioSupported(mime: String): Boolean {
        val m = mime.lowercase()
        return m.contains("mpeg") || m == "audio/mp4" || m == "audio/aac"
    }

    fun filter(streams: List<StreamOption>): List<StreamOption> = streams.filter(::isDownloadable)
        .distinctBy { it.id }
}
