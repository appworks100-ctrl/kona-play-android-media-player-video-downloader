package com.kona.mediadownloader.playback

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/** The user's change to one channel of a downloaded library (TV / radio): new name, link or logo, or hidden. */
@Serializable
data class LibEdit(
    val name: String? = null,
    val url: String? = null,
    val logo: String? = null,
    val hidden: Boolean = false,
)

/**
 * Edits and deletions of channels that came from the country libraries or the radio directory. The
 * library files themselves are never changed (they are replaced on refresh), so each edit is kept by
 * the channel's original link and applied whenever a list is shown: TV tab, radio directory, car.
 */
object LibraryEdits {
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = MapSerializer(String.serializer(), LibEdit.serializer())
    private var file: File? = null
    private val _edits = MutableStateFlow<Map<String, LibEdit>>(emptyMap())
    val edits: StateFlow<Map<String, LibEdit>> = _edits.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.applicationContext.filesDir, "library_edits.json")
        file = f
        _edits.value = if (!f.exists()) emptyMap() else runCatching { json.decodeFromString(ser, f.readText()) }.getOrDefault(emptyMap())
    }

    /** Test hook: replace the in-memory map without touching disk. */
    internal fun setForTest(map: Map<String, LibEdit>) { _edits.value = map }

    @Synchronized
    private fun write(map: Map<String, LibEdit>) {
        _edits.value = map
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(ser, map))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    /** The channel's link as it is in the library, also after the user changed it. */
    fun originOf(s: Station): String = s.origin ?: s.url

    fun edit(originUrl: String, name: String, url: String, logo: String?) {
        val e = LibEdit(name = name.trim(), url = url.trim().takeIf { it != originUrl }, logo = logo?.ifBlank { null })
        write(_edits.value + (originUrl to e))
    }

    fun hide(originUrls: Collection<String>) =
        write(_edits.value + originUrls.associateWith { (_edits.value[it] ?: LibEdit()).copy(hidden = true) })

    fun hiddenCount(): Int = _edits.value.count { it.value.hidden }

    /** Shows the deleted channels again (their name / link edits stay). */
    fun restoreHidden() = write(_edits.value.mapValues { it.value.copy(hidden = false) })

    /** Applies the user's edits; hidden channels are left out. Each result keeps its library link in [Station.origin]. */
    fun apply(list: List<Station>, map: Map<String, LibEdit> = _edits.value): List<Station> {
        if (map.isEmpty()) return list
        return list.mapNotNull { s ->
            val key = originOf(s)
            val e = map[key] ?: return@mapNotNull s
            if (e.hidden) null else s.copy(
                name = e.name?.ifBlank { null } ?: s.name,
                url = e.url ?: key,
                logo = e.logo ?: s.logo,
                origin = key,
            )
        }
    }
}
