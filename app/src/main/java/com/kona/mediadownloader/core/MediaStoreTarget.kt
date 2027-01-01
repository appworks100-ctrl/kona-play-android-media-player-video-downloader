package com.kona.mediadownloader.core

enum class StoreCollection { AUDIO, VIDEO, DOWNLOADS }

data class StoreTarget(val collection: StoreCollection, val relativePath: String) {
    /** The same place, one folder deeper. */
    fun inFolder(name: String?): StoreTarget = if (name == null) this else copy(relativePath = "$relativePath/$name")
}

/**
 * Chooses the MediaStore collection for the default (no folder picked) save location.
 *
 * Android's MediaStore *audio* collection only accepts a fixed list of audio MIME types and throws
 * "Unsupported MIME type audio/webm" for WebM/Opus audio. Such files are stored unchanged (still
 * audio/webm, still ".webm") in the Downloads collection instead of being relabelled as another format.
 */
object MediaStoreTarget {
    private val audioCollectionMimes = setOf(
        "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/x-wav", "audio/wav", "audio/flac",
    )

    fun choose(mime: String, isAudio: Boolean): StoreTarget {
        val m = mime.lowercase().substringBefore(';').trim()
        return when {
            isAudio && m in audioCollectionMimes -> StoreTarget(StoreCollection.AUDIO, "Music/KONA MD")
            isAudio -> StoreTarget(StoreCollection.DOWNLOADS, "Download/KONA MD")
            m.startsWith("video/") -> StoreTarget(StoreCollection.VIDEO, "Movies/KONA MD")
            else -> StoreTarget(StoreCollection.DOWNLOADS, "Download/KONA MD")
        }
    }

    /** Where to retry when the chosen audio/video collection rejects the insert. */
    fun fallback(): StoreTarget = StoreTarget(StoreCollection.DOWNLOADS, "Download/KONA MD")
}
