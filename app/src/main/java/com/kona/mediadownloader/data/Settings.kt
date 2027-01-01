package com.kona.mediadownloader.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kona.mediadownloader.core.DownloadMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("kona_settings")

data class AppSettings(
    val destinationUri: String? = null,
    /** 0 = original / best, otherwise max height (e.g. 1080). */
    val videoQuality: Int = 0,
    /** 0 = highest, otherwise max kbps. */
    val audioQuality: Int = 0,
    val mode: DownloadMode = DownloadMode.VIDEO_AUDIO,
    val language: String = "system",
    val theme: String = "dark",
    /** Colour palette id (see KonaPalettes): purple (original), amber, teal, indigo. */
    val palette: String = "teal",
    /** Optional neumorphic look of the main screens. */
    val neumorphic: Boolean = false,
    val wifiOnly: Boolean = false,
    /** How many downloads may run at the same time (1-3). */
    val maxParallel: Int = 3,
    val notifications: Boolean = true,
    val organizeByType: Boolean = true,
    /** App version (versionCode) for which the user last pressed "I Agree"; 0 = never. */
    val consentedVersion: Int = 0,
    /** False only for the placeholder value used before the stored settings are read. */
    val loaded: Boolean = false,
)

open class SettingsRepository(private val ctx: Context) {
    private object K {
        val dest = stringPreferencesKey("dest")
        val vq = intPreferencesKey("video_quality")
        val aq = intPreferencesKey("audio_quality")
        val mode = stringPreferencesKey("mode")
        val lang = stringPreferencesKey("language")
        val theme = stringPreferencesKey("theme")
        val palette = stringPreferencesKey("palette")
        val neumorphic = booleanPreferencesKey("neumorphic")
        val wifi = booleanPreferencesKey("wifi_only")
        val parallel = intPreferencesKey("max_parallel")
        val notif = booleanPreferencesKey("notifications")
        val organize = booleanPreferencesKey("organize")
        val consentedVersion = intPreferencesKey("consented_version")
    }

    val flow: Flow<AppSettings> = ctx.dataStore.data.map { p ->
        AppSettings(
            destinationUri = p[K.dest],
            videoQuality = p[K.vq] ?: 0,
            audioQuality = p[K.aq] ?: 0,
            mode = p[K.mode]?.let { runCatching { DownloadMode.valueOf(it) }.getOrNull() } ?: DownloadMode.VIDEO_AUDIO,
            language = p[K.lang] ?: "system",
            theme = p[K.theme] ?: "dark",
            palette = (p[K.palette] ?: "teal").let { if (it == "indigo") "nebula" else it }, // Indigo was removed 2026-12-19
            neumorphic = p[K.neumorphic] ?: false,
            wifiOnly = p[K.wifi] ?: false,
            maxParallel = p[K.parallel] ?: 3,
            notifications = p[K.notif] ?: true,
            organizeByType = p[K.organize] ?: true,
            consentedVersion = p[K.consentedVersion] ?: 0,
            loaded = true,
        )
    }

    open suspend fun current(): AppSettings = flow.first()

    private suspend fun <T> set(key: Preferences.Key<T>, value: T?) = ctx.dataStore.edit { p ->
        if (value == null) p.remove(key) else p[key] = value
    }

    suspend fun setDestination(uri: String?) = set(K.dest, uri)
    suspend fun setVideoQuality(v: Int) = set(K.vq, v)
    suspend fun setAudioQuality(v: Int) = set(K.aq, v)
    suspend fun setMode(m: DownloadMode) = set(K.mode, m.name)
    suspend fun setLanguage(l: String) = set(K.lang, l)
    suspend fun setTheme(t: String) = set(K.theme, t)
    suspend fun setPalette(id: String) = set(K.palette, id)
    suspend fun setNeumorphic(b: Boolean) = set(K.neumorphic, b)
    suspend fun setWifiOnly(b: Boolean) = set(K.wifi, b)
    suspend fun setMaxParallel(n: Int) = set(K.parallel, n)
    suspend fun setNotifications(b: Boolean) = set(K.notif, b)
    suspend fun setOrganize(b: Boolean) = set(K.organize, b)

    open suspend fun recordConsentAgreed(versionCode: Int) = set(K.consentedVersion, versionCode)
}

/** The consent notice is shown on first run and again after each app update, until "I Agree" is pressed. */
object ConsentPolicy {
    fun shouldShow(s: AppSettings, currentVersion: Int): Boolean = s.loaded && s.consentedVersion < currentVersion
}
