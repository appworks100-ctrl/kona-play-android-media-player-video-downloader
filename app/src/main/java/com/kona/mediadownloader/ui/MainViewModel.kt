package com.kona.mediadownloader.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlan
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.SharedInput
import com.kona.mediadownloader.core.ShareInputParser
import com.kona.mediadownloader.data.AppSettings
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.EnqueueResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ExtractState {
    data class Loading(val url: String) : ExtractState
    data class Ready(val info: MediaInfo) : ExtractState
    data class Failed(val error: KonaError, val url: String?) : ExtractState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = KonaApp.container(app)
    val storage get() = c.storage

    val downloads: StateFlow<List<DownloadEntity>> =
        c.repository.downloads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings: StateFlow<AppSettings> =
        c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    var extract by mutableStateOf<ExtractState?>(null)
        private set
    private var job: Job? = null

    /** Entry point for Share (ACTION_SEND) and Open-with (ACTION_VIEW) intents. */
    fun handleIntent(intent: Intent?) {
        intent ?: return
        val stream = runCatching { IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.toString() }.getOrNull()
        when (val input = ShareInputParser.parse(intent.action, intent.dataString, intent.getStringExtra(Intent.EXTRA_TEXT), stream)) {
            is SharedInput.Remote -> startExtract(input.url)
            is SharedInput.Local -> extract = ExtractState.Failed(KonaError(ErrorCode.LOCAL_MEDIA, "Local media URI"), null)
            SharedInput.None -> Unit
        }
    }

    fun startExtract(url: String) {
        job?.cancel()
        extract = ExtractState.Loading(url)
        job = viewModelScope.launch {
            extract = try {
                ExtractState.Ready(c.registry.extract(url))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ExtractState.Failed(ErrorMapper.fromThrowable(t), url)
            }
        }
    }

    suspend fun extractInfoDirect(url: String): MediaInfo = c.registry.extract(url)

    fun dismissExtract() { job?.cancel(); extract = null }

    suspend fun enqueue(info: MediaInfo, plan: DownloadPlan, force: Boolean): EnqueueResult =
        c.repository.enqueue(info, plan, force)

    suspend fun enqueuePlaylist(
        entries: List<MediaInfo>,
        selection: com.kona.mediadownloader.core.Selection,
    ): com.kona.mediadownloader.data.PlaylistEnqueueResult =
        c.repository.enqueuePlaylist(entries, selection) { url -> extractInfoDirect(url) }

    /**
     * Closes the download screen at once and adds the playlist items in the background
     * (each item must be extracted first, which can take minutes for long playlists).
     */
    fun enqueuePlaylistInBackground(entries: List<MediaInfo>, selection: com.kona.mediadownloader.core.Selection, playlistName: String? = null,
        /** Place of each entry in the whole playlist, from 1. */
        positions: List<Int> = emptyList()) {
        val app = getApplication<Application>()
        dismissExtract()
        android.widget.Toast.makeText(app, app.getString(com.kona.mediadownloader.R.string.playlist_adding_toast, entries.size), android.widget.Toast.LENGTH_LONG).show()
        com.kona.mediadownloader.download.PlaylistWorker.start(
            app,
            com.kona.mediadownloader.download.PlaylistJob(
                name = playlistName ?: app.getString(com.kona.mediadownloader.R.string.playlist),
                selection = selection,
                items = entries.mapIndexed { i, it -> com.kona.mediadownloader.download.PlaylistJobItem(it.sourceUrl, it.title, positions.getOrElse(i) { i + 1 }) },
            ),
        )
    }

    fun pause(id: Long) = viewModelScope.launch { c.repository.pause(id) }
    fun resume(id: Long) = viewModelScope.launch { c.repository.resume(id) }
    fun retry(id: Long) = viewModelScope.launch { c.repository.retry(id) }
    fun cancel(id: Long) = viewModelScope.launch { c.repository.cancel(id) }
    fun remove(id: Long) = viewModelScope.launch { c.repository.remove(id) }
    fun deleteFile(id: Long) = viewModelScope.launch { c.repository.deleteFileAndEntry(id) }
    fun renameFile(id: Long, newName: String) = viewModelScope.launch { c.repository.renameFileAndEntry(id, FileNames.sanitize(newName)) }
    fun deleteSelected(ids: Set<Long>) = viewModelScope.launch { c.repository.deleteSelected(ids) }

    /** Shown on first run and after each app update (approved 2026-12-12). */
    fun shouldShowSplash(s: AppSettings): Boolean =
        com.kona.mediadownloader.data.ConsentPolicy.shouldShow(s, com.kona.mediadownloader.BuildConfig.VERSION_CODE)

    fun recordConsentAgreed() = viewModelScope.launch { c.settings.recordConsentAgreed(com.kona.mediadownloader.BuildConfig.VERSION_CODE) }

    fun setDestination(uri: String?) = viewModelScope.launch { c.settings.setDestination(uri) }
    fun setVideoQuality(v: Int) = viewModelScope.launch { c.settings.setVideoQuality(v) }
    fun setAudioQuality(v: Int) = viewModelScope.launch { c.settings.setAudioQuality(v) }
    fun setMode(m: DownloadMode) = viewModelScope.launch { c.settings.setMode(m) }
    fun setTheme(t: String) = viewModelScope.launch { c.settings.setTheme(t) }
    fun setPalette(id: String) = viewModelScope.launch { c.settings.setPalette(id) }
    fun setNeumorphic(b: Boolean) = viewModelScope.launch { c.settings.setNeumorphic(b) }
    fun setWifiOnly(b: Boolean) = viewModelScope.launch { c.settings.setWifiOnly(b); c.repository.rescheduleWaiting() }
    fun setMaxParallel(n: Int) = viewModelScope.launch { c.settings.setMaxParallel(n) }
    fun setNotifications(b: Boolean) = viewModelScope.launch { c.settings.setNotifications(b) }
    fun setOrganize(b: Boolean) = viewModelScope.launch { c.settings.setOrganize(b) }
    fun setLanguage(tag: String) {
        viewModelScope.launch { c.settings.setLanguage(tag) }
        AppCompatDelegate.setApplicationLocales(if (tag == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag))
    }
}
