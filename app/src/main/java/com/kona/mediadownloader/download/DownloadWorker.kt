package com.kona.mediadownloader.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.kona.mediadownloader.KonaApp
import kotlinx.coroutines.CancellationException

class DownloadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1L)
        if (id < 0) return Result.failure()
        val container = KonaApp.container(applicationContext)
        try {
            setForeground(getForegroundInfo())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Foreground start can be refused by the OS; the download still runs as normal background work.
        }
        container.engine.run(id)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val id = inputData.getLong(KEY_ID, -1L)
        val title = if (id >= 0) {
            KonaApp.container(applicationContext).dao.get(id)?.title?.takeIf { it.isNotBlank() } ?: "KONA MD"
        } else "KONA MD"
        return Notifier.foregroundInfo(applicationContext, if (id >= 0) id else 0L, title)
    }

    companion object { const val KEY_ID = "id" }
}
