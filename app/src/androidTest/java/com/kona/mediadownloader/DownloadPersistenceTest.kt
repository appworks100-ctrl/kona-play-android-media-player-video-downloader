package com.kona.mediadownloader

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.KonaDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Download history must survive closing and re-opening the database (i.e. an app restart). */
@RunWith(AndroidJUnit4::class)
class DownloadPersistenceTest {
    private fun entity(key: String, status: DownloadStatus) = DownloadEntity(
        sourceUrl = "https://example.com/v", platform = "DIRECT", title = "T", uploader = null, thumbnailUrl = null,
        mode = "VIDEO_AUDIO", qualityLabel = "720p", status = status.name, fileName = "T.mp4", mimeType = "video/mp4",
        planJson = "{}", dedupeKey = key, createdAt = 1, updatedAt = 1,
    )

    @Test fun stateAndProgressSurviveReopen() {
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
            ctx.deleteDatabase("persist-test.db")
            var db = Room.databaseBuilder(ctx, KonaDatabase::class.java, "persist-test.db").build()
            val id = db.downloadDao().insert(entity("k1", DownloadStatus.QUEUED))
            db.downloadDao().setStatus(id, DownloadStatus.RUNNING.name)
            db.downloadDao().setProgress(id, 500, 1000, 100)
            db.close()

            db = Room.databaseBuilder(ctx, KonaDatabase::class.java, "persist-test.db").build()
            val e = db.downloadDao().get(id)!!
            assertEquals(DownloadStatus.RUNNING, e.state); assertEquals(500L, e.downloadedBytes); assertEquals(0.5f, e.progress, 0.001f)
            assertEquals(1, db.downloadDao().byStatus(listOf("RUNNING", "QUEUED")).size)
            db.close(); ctx.deleteDatabase("persist-test.db")
        }
    }

    @Test fun userPauseIsNotOverriddenByWorkerUpdates() {
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
            val db = Room.inMemoryDatabaseBuilder(ctx, KonaDatabase::class.java).build()
            val dao = db.downloadDao()
            val id = dao.insert(entity("k2", DownloadStatus.RUNNING))
            dao.setStatus(id, DownloadStatus.PAUSED.name)
            assertEquals(0, dao.setStatusIfActive(id, DownloadStatus.FAILED.name, "NETWORK", "x"))
            assertEquals(0, dao.complete(id, "content://x", "T.mp4", 10))
            assertEquals(DownloadStatus.PAUSED, dao.get(id)!!.state)
            db.close()
        }
    }

    @Test fun duplicateLookupIgnoresFailedAndCancelled() {
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
            val db = Room.inMemoryDatabaseBuilder(ctx, KonaDatabase::class.java).build()
            val dao = db.downloadDao()
            dao.insert(entity("dup", DownloadStatus.FAILED)); dao.insert(entity("dup", DownloadStatus.CANCELLED))
            assertNull(dao.findLive("dup"))
            dao.insert(entity("dup", DownloadStatus.COMPLETED))
            assertNotNull(dao.findLive("dup"))
            db.close()
        }
    }

    @Test fun recoverResetsOrphanedRunningTaskToQueued() {
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
            val db = Room.inMemoryDatabaseBuilder(ctx, KonaDatabase::class.java).build()
            val dao = db.downloadDao()
            val id = dao.insert(entity("recover-test", DownloadStatus.RUNNING))
            dao.setProgress(id, 250, 1000, 50)

            val settings = com.kona.mediadownloader.data.SettingsRepository(ctx)
            val storage = com.kona.mediadownloader.download.Storage(ctx)
            val repo = com.kona.mediadownloader.data.DownloadRepository(ctx, dao, settings, storage) { java.io.File(ctx.cacheDir, "$it") }

            repo.recover()

            val recovered = dao.get(id)!!
            assertEquals(DownloadStatus.QUEUED, recovered.state)
            assertEquals(250L, recovered.downloadedBytes)
            assertEquals(1000L, recovered.totalBytes)
            assertEquals(0L, recovered.speedBps)
            db.close()
        }
    }
}
