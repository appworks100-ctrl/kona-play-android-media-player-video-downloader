package com.kona.mediadownloader.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.library.LocalLibrary
import com.kona.mediadownloader.library.TagOverride
import com.kona.mediadownloader.library.UserLists
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** One playlist item the user picked: only its page URL and title are needed until it is extracted. */
@Serializable
data class PlaylistJobItem(val url: String, val title: String, /** Place in the playlist, from 1; 0 = unknown. */ val position: Int = 0)

@Serializable
data class PlaylistJob(val name: String, val selection: Selection, val items: List<PlaylistJobItem>)

/**
 * Adds the chosen playlist items to the download queue in the background. Each item has to be
 * read from its site first (fresh stream links), which takes a few seconds per item, so this runs
 * as background work that survives closing the app. The job is kept in a small file because
 * WorkManager input data is limited to 10 KB.
 */
class PlaylistWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val path = inputData.getString(KEY_FILE) ?: return Result.failure()
        val file = File(path)
        if (!file.exists()) return Result.failure()
        val job = runCatching { json.decodeFromString<PlaylistJob>(file.readText()) }.getOrNull()
            ?: return Result.failure().also { file.delete() }
        val c = KonaApp.container(applicationContext)
        val title = applicationContext.getString(R.string.playlist_adding_title, job.name)
        runCatching { setForeground(Notifier.playlistForeground(applicationContext, nid, title, 0, job.items.size)) }
            .onFailure { if (it is CancellationException) throw it }

        // A song that is on the phone already is not downloaded twice, but it joins the playlist's album.
        val album = job.selection.album
        UserLists.ensure(applicationContext)
        val r = c.repository.enqueuePlaylistUrls(job.items.map { it.url }, job.selection, { c.registry.extract(it) }, positions = job.items.map { it.position }, onDuplicate = { e, place ->
            val uri = e.outputUri
            if (album != null && e.state == DownloadStatus.COMPLETED && uri != null) {
                val now = UserLists.state.value.overrides[uri] ?: TagOverride()
                if (now.album.isNullOrBlank()) UserLists.setOverride(uri, now.copy(album = album, track = place.takeIf { it > 0 }))
            }
        }) { done, total ->
            Notifier.playlistProgress(applicationContext, nid, title, done, total)
        }
        if (r.duplicateCount > 0) LocalLibrary.refresh(applicationContext)
        file.delete()
        Notifier.playlistDone(
            applicationContext, nid, job.name,
            applicationContext.getString(R.string.playlist_done_toast, r.queuedCount, r.duplicateCount, r.failedCount),
        )
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        Notifier.playlistForeground(applicationContext, nid, applicationContext.getString(R.string.app_name), 0, 0)

    private val nid get() = 900 + (id.hashCode() and 0xFF)

    companion object {
        private const val KEY_FILE = "file"
        private val json = Json { ignoreUnknownKeys = true }

        fun start(ctx: Context, job: PlaylistJob) {
            val dir = File(ctx.filesDir, "playlist_jobs").apply { mkdirs() }
            val f = File(dir, "${UUID.randomUUID()}.json")
            f.writeText(json.encodeToString(job))
            val req = OneTimeWorkRequestBuilder<PlaylistWorker>()
                .setInputData(workDataOf(KEY_FILE to f.absolutePath))
                .addTag("playlist")
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("playlist-${f.nameWithoutExtension}", ExistingWorkPolicy.KEEP, req)
        }
    }
}
