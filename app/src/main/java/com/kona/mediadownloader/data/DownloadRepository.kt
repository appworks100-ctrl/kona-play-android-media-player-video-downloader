package com.kona.mediadownloader.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.kona.mediadownloader.core.DedupeKey
import com.kona.mediadownloader.core.DownloadPlan
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.download.DownloadWorker
import com.kona.mediadownloader.download.Notifier
import com.kona.mediadownloader.download.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

sealed interface EnqueueResult {
    data class Queued(val id: Long) : EnqueueResult
    data class Duplicate(val existing: DownloadEntity) : EnqueueResult
}

data class PlaylistEnqueueResult(
    val queuedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
) {
    fun summaryMessage(): String = buildString {
        append("Playlist: $queuedCount queued")
        if (duplicateCount > 0) append(", $duplicateCount duplicate${if (duplicateCount > 1) "s" else ""}")
        if (failedCount > 0) append(", $failedCount failed")
    }
}

class DownloadRepository(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val settings: SettingsRepository,
    private val storage: Storage,
    private val tempDirProvider: (Long) -> File,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val wm get() = WorkManager.getInstance(ctx)

    val downloads: Flow<List<DownloadEntity>> = dao.observeAll()

    suspend fun enqueue(info: MediaInfo, plan: DownloadPlan, force: Boolean = false): EnqueueResult {
        val key = DedupeKey.of(info.sourceUrl, plan)
        if (!force) {
            val live = dao.findLive(key)
            if (live != null && (live.state != DownloadStatus.COMPLETED || storage.exists(live.outputUri))) {
                return EnqueueResult.Duplicate(live)
            }
        }
        val now = System.currentTimeMillis()
        val q = plan.video?.takeIf { plan.selection.mode != com.kona.mediadownloader.core.DownloadMode.AUDIO_ONLY }?.qualityText()
            ?: plan.audio?.label().orEmpty()
        val id = dao.insert(
            DownloadEntity(
                sourceUrl = info.sourceUrl, platform = info.platform.name, title = info.title, uploader = info.uploader,
                thumbnailUrl = info.thumbnailUrl, mode = plan.selection.mode.name, qualityLabel = q,
                status = DownloadStatus.QUEUED.name, fileName = FileNames.build(info.title, plan), mimeType = plan.outputMime,
                totalBytes = plan.estimatedBytes ?: -1, planJson = json.encodeToString(plan), dedupeKey = key,
                createdAt = now, updatedAt = now,
            ),
        )
        runCatching { schedule(id, replace = true) }
        return EnqueueResult.Queued(id)
    }

    suspend fun enqueuePlaylist(
        entries: List<MediaInfo>,
        selection: com.kona.mediadownloader.core.Selection,
        extractInfo: suspend (String) -> MediaInfo?,
    ): PlaylistEnqueueResult {
        var queuedCount = 0
        var duplicateCount = 0
        var failedCount = 0

        for (entry in entries) {
            val targetInfo = runCatching { extractInfo(entry.sourceUrl) }.getOrNull()
            if (targetInfo == null || targetInfo.streams.isEmpty()) {
                failedCount++
                continue
            }
            val targetPlan = runCatching { com.kona.mediadownloader.core.DownloadPlanner.plan(targetInfo, selection) }.getOrNull()
            if (targetPlan == null) {
                failedCount++
                continue
            }
            when (enqueue(targetInfo, targetPlan, force = false)) {
                is EnqueueResult.Queued -> queuedCount++
                is EnqueueResult.Duplicate -> duplicateCount++
            }
        }
        return PlaylistEnqueueResult(queuedCount, duplicateCount, failedCount)
    }

    /**
     * Extracts and queues playlist items [urls] (three at a time), reporting progress after each one.
     * Items that cannot be read or have no stream for [selection] are counted as failed.
     */
    suspend fun enqueuePlaylistUrls(
        urls: List<String>,
        selection: com.kona.mediadownloader.core.Selection,
        extract: suspend (String) -> MediaInfo,
        /** Place of each url in its playlist, from 1. */
        positions: List<Int> = emptyList(),
        /** An item that was downloaded before, so it is not downloaded again; with its place in the playlist. */
        onDuplicate: (DownloadEntity, Int) -> Unit = { _, _ -> },
        onProgress: (done: Int, total: Int) -> Unit,
    ): PlaylistEnqueueResult = kotlinx.coroutines.coroutineScope {
        var queued = 0; var dup = 0; var failed = 0; var done = 0
        val lock = kotlinx.coroutines.sync.Mutex()
        for (chunk in urls.withIndex().chunked(3)) {
            val results = chunk.map { (i, u) ->
                async {
                    val info = try { extract(u) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) { null }
                    val plan = info?.takeIf { it.streams.isNotEmpty() }?.let {
                        runCatching { com.kona.mediadownloader.core.DownloadPlanner.plan(it, selection.copy(position = positions.getOrNull(i)?.takeIf { p -> p > 0 })) }.getOrNull()
                    }
                    Triple(i, info, plan)
                }
            }.map { it.await() }
            for ((i, info, plan) in results) {
                lock.lock()
                try {
                    if (info == null || plan == null) failed++
                    else when (val r = enqueue(info, plan, force = false)) {
                        is EnqueueResult.Queued -> queued++
                        is EnqueueResult.Duplicate -> { dup++; onDuplicate(r.existing, positions.getOrNull(i) ?: 0) }
                    }
                    done++
                } finally { lock.unlock() }
                onProgress(done, urls.size)
            }
        }
        PlaylistEnqueueResult(queued, dup, failed)
    }

    private suspend fun schedule(id: Long, replace: Boolean, expedited: Boolean = true) {
        val wifi = settings.current().wifiOnly
        val builder = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .addTag("download")
        if (expedited) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        val req = builder.build()
        wm.enqueueUniqueWork(workName(id), if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, req)
    }

    private fun workName(id: Long) = "download-$id"

    /** Re-applies the network rule (e.g. "Wi-Fi only" just changed) to items still waiting in the queue. */
    suspend fun rescheduleWaiting() {
        dao.byStatus(listOf(DownloadStatus.QUEUED.name)).forEach { schedule(it.id, replace = true, expedited = false) }
    }

    suspend fun pause(id: Long) {
        val e = dao.get(id) ?: return
        if (!e.state.canPause) return
        dao.setStatus(id, DownloadStatus.PAUSED.name)
        wm.cancelUniqueWork(workName(id))
        Notifier.cancel(ctx, id)
    }

    suspend fun resume(id: Long) {
        val e = dao.get(id) ?: return
        if (!e.state.canResume) return
        dao.setStatus(id, DownloadStatus.QUEUED.name)
        schedule(id, replace = true, expedited = true)
    }

    suspend fun retry(id: Long) {
        val e = dao.get(id) ?: return
        if (!e.state.canRetry) return
        dao.setStatus(id, DownloadStatus.QUEUED.name)
        schedule(id, replace = true, expedited = true)
    }

    suspend fun cancel(id: Long) {
        val e = dao.get(id) ?: return
        if (!e.state.canCancel) return
        dao.setStatus(id, DownloadStatus.CANCELLED.name)
        wm.cancelUniqueWork(workName(id))
        Notifier.cancel(ctx, id)
        cleanTemp(id)
    }

    /** Removes the entry from history; downloaded media stays on disk. */
    suspend fun remove(id: Long) {
        wm.cancelUniqueWork(workName(id))
        Notifier.cancel(ctx, id)
        cleanTemp(id)
        dao.delete(id)
    }

    /** Deletes the media file and the history entry. Returns true if DB record deleted, false if physical file deletion failed. */
    suspend fun deleteFileAndEntry(id: Long): Boolean {
        val e = dao.get(id) ?: return true
        val uri = e.outputUri

        if (!uri.isNullOrBlank() && storage.exists(uri)) {
            val deleted = storage.delete(uri)
            if (!deleted && storage.exists(uri)) {
                // Physical file deletion failed and file still exists! Abort DB record deletion.
                return false
            }
        }
        dao.delete(id)
        return true
    }

    /** Renames the physical media file (if present) and updates the database record. Returns true ONLY if physical rename succeeds. */
    suspend fun renameFileAndEntry(id: Long, newName: String): Boolean {
        if (newName.isBlank()) return false
        val e = dao.get(id) ?: return false
        val currentUri = e.outputUri

        val finalUri: String? = if (!currentUri.isNullOrBlank() && storage.exists(currentUri)) {
            val renamedUri = storage.rename(currentUri, newName)
            if (renamedUri == null) {
                // Physical rename failed! ABORT database update to preserve transaction integrity.
                return false
            }
            renamedUri
        } else {
            currentUri
        }

        val updatedEntity = e.copy(
            fileName = newName,
            outputUri = finalUri,
            updatedAt = System.currentTimeMillis()
        )
        dao.update(updatedEntity)
        return true
    }

    /** Deletes media files and history entries for multiple selected IDs. */
    suspend fun deleteSelected(ids: Set<Long>) {
        for (id in ids) {
            deleteFileAndEntry(id)
        }
    }

    private suspend fun cleanTemp(id: Long) = withContext(Dispatchers.IO) { tempDirProvider(id).deleteRecursively() }

    /** After an app/process restart: make sure every unfinished download still has a scheduled job. */
    suspend fun recover() {
        val unfinished = dao.byStatus(listOf(DownloadStatus.QUEUED.name, DownloadStatus.RUNNING.name))
        for (e in unfinished) {
            if (e.status == DownloadStatus.RUNNING.name) {
                val isWorkerRunning = try {
                    val infos = withContext(Dispatchers.IO) { wm.getWorkInfosForUniqueWork(workName(e.id)).get() }
                    infos.any { it.state == WorkInfo.State.RUNNING }
                } catch (_: Throwable) {
                    false
                }
                if (!isWorkerRunning) {
                    dao.setStatus(e.id, DownloadStatus.QUEUED.name)
                }
            }
            schedule(e.id, replace = false, expedited = false)
        }
    }
}
