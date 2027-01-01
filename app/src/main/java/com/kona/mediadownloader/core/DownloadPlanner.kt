package com.kona.mediadownloader.core

/**
 * Turns the user's choice into a concrete [DownloadPlan].
 * Only qualities that exist in [MediaInfo.streams] are ever offered or selected.
 */
object DownloadPlanner {
    private fun isMp4(s: StreamOption) = s.ext.equals("mp4", true) || s.mimeType.contains("mp4", true)
    private fun isWebm(s: StreamOption) = s.ext.equals("webm", true) || s.mimeType.contains("webm", true)
    private fun isM4aAudio(s: StreamOption) = s.ext.equals("m4a", true) || (isMp4(s) && !s.isVideo)

    /** Codecs MediaMuxer can write into MP4 on every supported API level. */
    private fun mp4MuxableCodec(c: String?): Boolean {
        val x = c?.lowercase() ?: return true
        return x.startsWith("avc") || x.startsWith("hvc") || x.startsWith("hev")
    }

    private fun webmMuxableCodec(c: String?): Boolean {
        val x = c?.lowercase() ?: return true
        return x.startsWith("vp9") || x.startsWith("vp09") || x.startsWith("vp8")
    }

    private fun streams(info: MediaInfo, kind: StreamKind) = info.streams.filter { it.kind == kind }

    fun audioStreams(info: MediaInfo): List<StreamOption> =
        streams(info, StreamKind.AUDIO_ONLY)
            .sortedWith(compareByDescending<StreamOption> { it.isOriginalTrack }.thenByDescending { it.bitrateKbps })

    private fun isMp3(s: StreamOption) = s.ext.equals("mp3", true) || s.mimeType.equals("audio/mpeg", true)

    private fun isLossless(s: StreamOption) = s.delivery == Delivery.HTTP &&
        (s.ext.lowercase() in setOf("flac", "wav") || s.mimeType.contains("flac", true) || s.mimeType.contains("wav", true))

    /** Container used for an audio-only download of [s] ("m4a" for AAC delivered over HLS). */
    fun audioFormatOf(s: StreamOption): String? = when {
        isLossless(s) -> if (s.ext.equals("flac", true) || s.mimeType.contains("flac", true)) "flac" else "wav"
        isMp3(s) -> "mp3"
        isM4aAudio(s) || (s.delivery == Delivery.HLS && !s.mimeType.contains("mpeg", true)) -> "m4a"
        else -> null
    }

    /**
     * Audio choices worth offering, only from what the source really has: lossless (FLAC, or WAV without a FLAC),
     * the best M4A (AAC) and every MP3 bitrate (320, 192, ...). Opus/WebM and low-bitrate duplicates are hidden;
     * they are offered only when none of these exists.
     */
    fun practicalAudioChoices(info: MediaInfo): List<StreamOption> {
        val all = audioStreams(info)
        val a = all.filter { it.isOriginalTrack }.ifEmpty { all }
        fun best(f: String) = a.filter { audioFormatOf(it) == f }.maxByOrNull { it.bitrateKbps }
        val mp3 = a.filter { audioFormatOf(it) == "mp3" }.sortedByDescending { it.bitrateKbps }.distinctBy { it.bitrateKbps }
            .filterIndexed { i, s -> i == 0 || s.bitrateKbps >= 96 }
        val common = listOfNotNull(best("flac") ?: best("wav"), best("m4a")) + mp3
        return common.ifEmpty { listOfNotNull(a.maxByOrNull { it.bitrateKbps }) }
    }

    /** The best sounding of the practical choices: lossless first; AAC counts for more than MP3 at the same bitrate. */
    private fun bestAudio(choices: List<StreamOption>): StreamOption? = choices.maxByOrNull {
        when (audioFormatOf(it)) {
            "flac" -> 1_000_000
            "wav" -> 900_000
            "m4a" -> it.bitrateKbps * 14 / 10 + 1
            else -> it.bitrateKbps
        }
    }

    private fun hasM4a(info: MediaInfo) = audioStreams(info).any(::isM4aAudio)
    private fun hasWebmAudio(info: MediaInfo) = audioStreams(info).any { isWebm(it) }

    /** Video-only streams for which a matching audio stream exists (so they can be muxed). */
    private fun muxableVideoOnly(info: MediaInfo): List<StreamOption> =
        streams(info, StreamKind.VIDEO_ONLY).filter {
            (isMp4(it) && mp4MuxableCodec(it.codec) && hasM4a(info)) ||
                (isWebm(it) && webmMuxableCodec(it.codec) && hasWebmAudio(info))
        }

    private fun bestPerHeight(list: List<StreamOption>): Map<Int, StreamOption> =
        list.groupBy { it.quality }.mapValues { (_, v) ->
            v.sortedWith(
                compareByDescending<StreamOption> { isMp4(it) }
                    .thenByDescending { it.fps }
                    .thenByDescending { it.bitrateKbps },
            ).first()
        }

    private fun muxedByHeight(info: MediaInfo) = bestPerHeight(streams(info, StreamKind.MUXED).filter { it.quality > 0 })
    private fun dashByHeight(info: MediaInfo) = bestPerHeight(muxableVideoOnly(info))
    private fun videoOnlyByHeight(info: MediaInfo) = bestPerHeight(streams(info, StreamKind.VIDEO_ONLY).filter { it.quality > 0 })

    fun availableModes(info: MediaInfo): List<DownloadMode> = buildList {
        if (availableHeights(info, DownloadMode.VIDEO_AUDIO).isNotEmpty() || streams(info, StreamKind.MUXED).isNotEmpty())
            add(DownloadMode.VIDEO_AUDIO)
        if (audioStreams(info).isNotEmpty() || extractableAudioSource(info) != null) add(DownloadMode.AUDIO_ONLY)
        if (availableHeights(info, DownloadMode.VIDEO_ONLY).isNotEmpty()) add(DownloadMode.VIDEO_ONLY)
    }

    /** Determines the default download mode for [info] given [userPreferredMode]. */
    fun defaultMode(info: MediaInfo, userPreferredMode: DownloadMode): DownloadMode {
        val modes = availableModes(info)
        if (info.platform == Platform.SOUNDCLOUD || modes.size == 1) {
            return modes.firstOrNull() ?: DownloadMode.AUDIO_ONLY
        }
        return modes.firstOrNull { it == userPreferredMode } ?: modes.firstOrNull() ?: DownloadMode.VIDEO_AUDIO
    }

    /** Heights that really exist for [mode], highest first. */
    fun availableHeights(info: MediaInfo, mode: DownloadMode): List<Int> = when (mode) {
        DownloadMode.VIDEO_AUDIO -> (muxedByHeight(info).keys + dashByHeight(info).keys).distinct().sortedDescending()
        DownloadMode.VIDEO_ONLY -> videoOnlyByHeight(info).keys.sortedDescending()
        DownloadMode.AUDIO_ONLY -> emptyList()
    }

    /** A muxed MP4 whose audio track can be copied out into an .m4a file. */
    private fun extractableAudioSource(info: MediaInfo): StreamOption? =
        streams(info, StreamKind.MUXED).filter { isMp4(it) }.minByOrNull { it.sizeBytes ?: Long.MAX_VALUE }

    /** Best audio stream with bitrate <= [maxKbps]; the lowest if none qualifies; best when [maxKbps] is null. */
    fun audioForMaxBitrate(info: MediaInfo, maxKbps: Int?): StreamOption? {
        val a = audioStreams(info)
        if (maxKbps == null || maxKbps <= 0) return a.firstOrNull()
        val own = a.filter { it.isOriginalTrack }.ifEmpty { a }
        val originals = own.filter { audioFormatOf(it) != null }.ifEmpty { own }
        return originals.filter { it.bitrateKbps in 1..maxKbps }.maxByOrNull { it.bitrateKbps }
            ?: originals.minByOrNull { it.bitrateKbps }
    }

    /** Human text for a selection key, e.g. "1080p" or "HD". */
    fun qualityText(info: MediaInfo, key: Int): String =
        info.streams.firstOrNull { it.isVideo && it.quality == key }?.qualityText() ?: "${key}p"

    /** Highest available height that is <= [requested]; falls back to the lowest if none is. */
    fun pickHeight(heights: List<Int>, requested: Int?): Int? {
        if (heights.isEmpty()) return null
        if (requested == null) return heights.max()
        return heights.filter { it <= requested }.maxOrNull() ?: heights.min()
    }

    fun plan(info: MediaInfo, selection: Selection): DownloadPlan = when (selection.mode) {
        DownloadMode.VIDEO_AUDIO -> planVideoAudio(info, selection)
        DownloadMode.VIDEO_ONLY -> planVideoOnly(info, selection)
        DownloadMode.AUDIO_ONLY -> planAudio(info, selection)
    }

    private fun planVideoAudio(info: MediaInfo, sel: Selection): DownloadPlan {
        val muxed = muxedByHeight(info)
        val dash = dashByHeight(info)
        val h = pickHeight((muxed.keys + dash.keys).distinct(), sel.videoHeight)
            ?: return planMuxedWithoutHeight(info, sel)
        muxed[h]?.let { return DownloadPlan(sel, video = it, outputExt = it.ext, outputMime = it.mimeType) }
        val v = dash.getValue(h)
        val a = if (isMp4(v)) audioStreams(info).first(::isM4aAudio) else audioStreams(info).first { isWebm(it) }
        val ext = if (isMp4(v)) "mp4" else "webm"
        return DownloadPlan(sel, video = v, audio = a, post = PostProcess.MUX, outputExt = ext, outputMime = "video/$ext")
    }

    /** Muxed streams that report no height (e.g. some direct links): take the largest. */
    private fun planMuxedWithoutHeight(info: MediaInfo, sel: Selection): DownloadPlan {
        val m = streams(info, StreamKind.MUXED).maxByOrNull { it.sizeBytes ?: 0L }
            ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No downloadable video stream")
        return DownloadPlan(sel, video = m, outputExt = m.ext, outputMime = m.mimeType)
    }

    private fun planVideoOnly(info: MediaInfo, sel: Selection): DownloadPlan {
        val map = videoOnlyByHeight(info)
        val h = pickHeight(map.keys.toList(), sel.videoHeight)
            ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No video-only stream available")
        val v = map.getValue(h)
        return DownloadPlan(sel, video = v, outputExt = v.ext, outputMime = v.mimeType)
    }

    private fun planAudio(info: MediaInfo, sel: Selection): DownloadPlan {
        val audios = audioStreams(info)
        if (audios.isNotEmpty()) {
            val practical = practicalAudioChoices(info)
            val a = audios.firstOrNull { it.id == sel.audioId }
                ?: practical.firstOrNull { sel.audioFormat != null && audioFormatOf(it) == sel.audioFormat }
                ?: bestAudio(practical)
                ?: audios.first()
            if (a.delivery == Delivery.HLS && !a.mimeType.contains("mpeg", true)) {
                // AAC delivered as HLS segments: concatenate, then copy the AAC track into an .m4a (no re-encode).
                return DownloadPlan(sel, audio = a, post = PostProcess.EXTRACT_AUDIO, outputExt = "m4a", outputMime = "audio/mp4")
            }
            return DownloadPlan(sel, audio = a, outputExt = a.ext, outputMime = audioMime(a))
        }
        val src = extractableAudioSource(info)
            ?: throw KonaError(ErrorCode.UNSUPPORTED_STREAM, "No audio available for this media")
        return DownloadPlan(
            sel, video = src, post = PostProcess.EXTRACT_AUDIO, outputExt = "m4a", outputMime = "audio/mp4",
        )
    }

    private fun audioMime(a: StreamOption): String = when {
        a.mimeType.startsWith("audio/") -> a.mimeType
        else -> "audio/${a.ext}"
    }
}

object DedupeKey {
    fun of(canonicalUrl: String, plan: DownloadPlan): String =
        listOf(canonicalUrl, plan.selection.mode.name, plan.video?.id ?: "-", plan.audio?.id ?: "-").joinToString("|")
}

/** Safe, readable output file names. */
object FileNames {
    private val illegal = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

    fun sanitize(title: String, maxLen: Int = 100): String {
        var s = illegal.replace(title, " ").replace(Regex("\\s+"), " ").trim().trim('.', ' ')
        if (s.length > maxLen) s = s.take(maxLen).trim()
        return s.ifBlank { "media" }
    }

    /** Folder of a playlist, or null when the download belongs to none. */
    fun folder(playlist: String?): String? = playlist?.takeIf { it.isNotBlank() }?.let { sanitize(it, 80).trim('.', ' ').ifBlank { null } }

    /** "Title (1080p).mp4" for video, "Title.m4a" for audio. */
    fun build(title: String, plan: DownloadPlan): String {
        val base = sanitize(title)
        val q = plan.video?.takeIf { plan.selection.mode != DownloadMode.AUDIO_ONLY }?.qualityText()
        return if (q != null && q != "Video") "$base ($q).${plan.outputExt}" else "$base.${plan.outputExt}"
    }
}
