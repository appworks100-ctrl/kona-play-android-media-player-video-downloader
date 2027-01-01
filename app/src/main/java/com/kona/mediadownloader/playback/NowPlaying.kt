package com.kona.mediadownloader.playback

import com.kona.mediadownloader.library.LocalLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which file or station the player holds now, so every list can mark it. Written by [PlaybackHub]. */
object NowPlaying {
    /** [key] is the same for one file however it was opened (see [LocalLibrary.sameFileKey]). */
    data class State(val mediaId: String? = null, val key: String? = null, val playing: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    internal fun set(mediaId: String?, playing: Boolean) {
        val now = _state.value
        if (now.mediaId == mediaId && now.playing == playing) return
        _state.value = State(mediaId, if (now.mediaId == mediaId) now.key else mediaId?.let { LocalLibrary.sameFileKey(it) }, playing)
    }
}
