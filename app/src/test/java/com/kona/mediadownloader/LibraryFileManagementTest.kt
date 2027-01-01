package com.kona.mediadownloader

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import com.kona.mediadownloader.data.AppSettings
import com.kona.mediadownloader.data.DownloadDao
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadRepository
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.SettingsRepository
import com.kona.mediadownloader.download.Storage
import com.kona.mediadownloader.ui.formatBytes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.io.File

@RunWith(JUnit4::class)
class LibraryFileManagementTest {

    @Test
    fun testFormatBytesFormatting() {
        assertEquals("?", formatBytes(-1))
        assertEquals("500 B", formatBytes(500))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("1.5 MB", formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.0 GB", formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun testMultiselectToggleAndSelectAllLogic() {
        val item1 = createEntity(1L, "video1.mp4")
        val item2 = createEntity(2L, "video2.mp4")
        val item3 = createEntity(3L, "audio1.m4a")

        val items = listOf(item1, item2, item3)
        var selectedIds = setOf<Long>()

        // Initially empty
        assertTrue(selectedIds.isEmpty())

        // Toggle item 1
        selectedIds = selectedIds + item1.id
        assertEquals(1, selectedIds.size)
        assertTrue(selectedIds.contains(1L))

        // Toggle item 2
        selectedIds = selectedIds + item2.id
        assertEquals(2, selectedIds.size)
        assertTrue(selectedIds.contains(2L))

        // Toggle item 1 off
        selectedIds = selectedIds - item1.id
        assertEquals(1, selectedIds.size)
        assertFalse(selectedIds.contains(1L))
        assertTrue(selectedIds.contains(2L))

        // Select All
        selectedIds = items.map { it.id }.toSet()
        assertEquals(3, selectedIds.size)
        assertTrue(selectedIds.containsAll(listOf(1L, 2L, 3L)))

        // Deselect All
        selectedIds = emptySet()
        assertTrue(selectedIds.isEmpty())
    }

    @Test
    fun testActualDownloadRepository_RenameFailure_LeavesRoomEntityUnchanged() {
        runBlocking {
            val tempDir = createTempDir()
            val realFile = File(tempDir, "original_name.mp4")
            realFile.writeText("sample data")

            val ctx = createDummyContext()
            val dao = createFakeDao()
            val initial = createEntity(100L, "original_name.mp4", uri = "file://" + realFile.absolutePath)
            dao.insert(initial)

            val storageDouble = object : Storage(ctx) {
                override fun rename(uriString: String?, newName: String): String? = null
            }
            val repository = DownloadRepository(
                ctx = ctx,
                dao = dao,
                settings = createDummySettings(ctx),
                storage = storageDouble,
                tempDirProvider = { id -> File(tempDir, "temp_$id") }
            )

            val success = repository.renameFileAndEntry(100L, "new_name.mp4")

            assertFalse(success)
            val entityAfter = dao.get(100L)
            assertNotNull(entityAfter)
            assertEquals("original_name.mp4", entityAfter?.fileName) // DB entity UNCHANGED
            assertEquals("file://" + realFile.absolutePath, entityAfter?.outputUri)

            realFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun testActualDownloadRepository_RenameSuccess_UpdatesFileNameAndUri() {
        runBlocking {
            val tempDir = createTempDir()
            val realFile = File(tempDir, "old_name.mp4")
            realFile.writeText("sample data")

            val ctx = createDummyContext()
            val dao = createFakeDao()
            val initial = createEntity(101L, "old_name.mp4", uri = "file://" + realFile.absolutePath)
            dao.insert(initial)

            val storageDouble = Storage(ctx)
            val repository = DownloadRepository(
                ctx = ctx,
                dao = dao,
                settings = createDummySettings(ctx),
                storage = storageDouble,
                tempDirProvider = { id -> File(tempDir, "temp_$id") }
            )

            val success = repository.renameFileAndEntry(101L, "new_name.mp4")

            assertTrue(success)
            val entityAfter = dao.get(101L)
            assertNotNull(entityAfter)
            assertEquals("new_name.mp4", entityAfter?.fileName)
            val expectedNewFile = File(tempDir, "new_name.mp4")
            assertEquals("file://" + expectedNewFile.absolutePath, entityAfter?.outputUri)
            assertTrue(expectedNewFile.exists())

            expectedNewFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun testActualDownloadRepository_DeleteFailure_PreservesRoomEntity() {
        runBlocking {
            val tempDir = createTempDir()
            val realFile = File(tempDir, "protected.mp4")
            realFile.writeText("protected content")

            val ctx = createDummyContext()
            val dao = createFakeDao()
            val initial = createEntity(200L, "protected.mp4", uri = "file://" + realFile.absolutePath)
            dao.insert(initial)

            val storageDouble = object : Storage(ctx) {
                override fun delete(uri: String): Boolean = false
            }
            val repository = DownloadRepository(
                ctx = ctx,
                dao = dao,
                settings = createDummySettings(ctx),
                storage = storageDouble,
                tempDirProvider = { id -> File(tempDir, "temp_$id") }
            )

            val success = repository.deleteFileAndEntry(200L)

            assertFalse(success)
            val entityAfter = dao.get(200L)
            assertNotNull(entityAfter) // Room DB record PRESERVED
            assertTrue(realFile.exists())

            realFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun testActualDownloadRepository_DeleteSuccess_RemovesRoomEntity() {
        runBlocking {
            val tempDir = createTempDir()
            val realFile = File(tempDir, "to_delete.mp4")
            realFile.writeText("to be deleted")

            val ctx = createDummyContext()
            val dao = createFakeDao()
            val initial = createEntity(201L, "to_delete.mp4", uri = "file://" + realFile.absolutePath)
            dao.insert(initial)

            val storageDouble = Storage(ctx)
            val repository = DownloadRepository(
                ctx = ctx,
                dao = dao,
                settings = createDummySettings(ctx),
                storage = storageDouble,
                tempDirProvider = { id -> File(tempDir, "temp_$id") }
            )

            val success = repository.deleteFileAndEntry(201L)

            assertTrue(success)
            val entityAfter = dao.get(201L)
            assertNull(entityAfter) // Room DB record REMOVED
            assertFalse(realFile.exists())

            tempDir.delete()
        }
    }

    @Test
    fun testActualStorage_FileScheme_RealRenameAndDelete() {
        val ctx = createDummyContext()
        val storage = Storage(ctx)
        val tempDir = createTempDir()
        val oldFile = File(tempDir, "sample_video.mp4")
        oldFile.writeText("test_content")
        assertTrue(oldFile.exists())

        val oldUri = "file://" + oldFile.absolutePath
        assertTrue(storage.exists(oldUri))

        // Invoke actual Storage.rename
        val renamedUri = storage.rename(oldUri, "renamed_sample.mp4")
        assertNotNull(renamedUri)
        assertTrue(renamedUri!!.endsWith("renamed_sample.mp4"))
        assertFalse(oldFile.exists())

        // Invoke actual Storage.delete
        val deleteSuccess = storage.delete(renamedUri)
        assertTrue(deleteSuccess)
        assertFalse(storage.exists(renamedUri))

        tempDir.delete()
    }

    private fun createTempDir(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "kona_test_${System.nanoTime()}")
        dir.mkdirs()
        return dir
    }

    private fun createEntity(id: Long, fileName: String, uri: String = "file:///tmp/media/$id.mp4"): DownloadEntity {
        val now = System.currentTimeMillis()
        return DownloadEntity(
            id = id,
            sourceUrl = "https://example.com/media/$id",
            platform = "YOUTUBE",
            title = "Test Media $id",
            uploader = "Tester",
            thumbnailUrl = null,
            mode = "VIDEO_AUDIO",
            qualityLabel = "1080p",
            status = DownloadStatus.COMPLETED.name,
            fileName = fileName,
            mimeType = "video/mp4",
            totalBytes = 10L * 1024 * 1024,
            downloadedBytes = 10L * 1024 * 1024,
            outputUri = uri,
            planJson = "{}",
            dedupeKey = "key_$id",
            createdAt = now,
            updatedAt = now,
            completedAt = now
        )
    }

    private fun createDummyContext(): Context = object : ContextWrapper(null) {
        override fun getContentResolver(): ContentResolver? = null
        override fun getApplicationContext(): Context = this
    }

    private fun createDummySettings(ctx: Context): SettingsRepository = object : SettingsRepository(ctx) {
        override suspend fun current(): AppSettings = AppSettings()
    }

    private fun createFakeDao(): DownloadDao = object : DownloadDao {
        val map = mutableMapOf<Long, DownloadEntity>()

        override fun observeAll(): Flow<List<DownloadEntity>> = flowOf(map.values.toList())

        override suspend fun get(id: Long): DownloadEntity? = map[id]

        override suspend fun insert(e: DownloadEntity): Long {
            val id = if (e.id == 0L) map.size.toLong() + 1L else e.id
            val entity = e.copy(id = id)
            map[id] = entity
            return id
        }

        override suspend fun update(e: DownloadEntity) {
            map[e.id] = e
        }

        override suspend fun delete(id: Long) {
            map.remove(id)
        }

        override suspend fun findLive(key: String): DownloadEntity? = map.values.firstOrNull { it.dedupeKey == key }
        override suspend fun byStatus(statuses: List<String>): List<DownloadEntity> = map.values.filter { it.status in statuses }
        override suspend fun setStatus(id: Long, status: String, code: String?, msg: String?, now: Long) {
            map[id]?.let { map[id] = it.copy(status = status, errorCode = code, errorMessage = msg, updatedAt = now) }
        }
        override suspend fun setStatusIfActive(id: Long, status: String, code: String?, msg: String?, now: Long): Int {
            val e = map[id] ?: return 0
            if (e.status in listOf("QUEUED", "RUNNING")) {
                map[id] = e.copy(status = status, errorCode = code, errorMessage = msg, updatedAt = now)
                return 1
            }
            return 0
        }
        override suspend fun setProgress(id: Long, done: Long, total: Long, speed: Long, now: Long) {
            map[id]?.let { map[id] = it.copy(downloadedBytes = done, totalBytes = total, speedBps = speed, updatedAt = now) }
        }
        override suspend fun setPlan(id: Long, json: String, now: Long) {
            map[id]?.let { map[id] = it.copy(planJson = json, updatedAt = now) }
        }
        override suspend fun complete(id: Long, uri: String, name: String, size: Long, now: Long): Int {
            map[id]?.let { map[id] = it.copy(status = "COMPLETED", outputUri = uri, fileName = name, downloadedBytes = size, totalBytes = size, completedAt = now, updatedAt = now) }
            return 1
        }
    }
}
