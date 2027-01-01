package com.kona.mediadownloader.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class DownloadStatus {
    QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED;

    val canPause get() = this == QUEUED || this == RUNNING
    val canResume get() = this == PAUSED
    val canRetry get() = this == FAILED || this == CANCELLED
    val canCancel get() = this == QUEUED || this == RUNNING || this == PAUSED
    val isActive get() = this == QUEUED || this == RUNNING
}

@Entity(tableName = "downloads", indices = [Index("dedupeKey"), Index("status")])
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceUrl: String,
    val platform: String,
    val title: String,
    val uploader: String?,
    val thumbnailUrl: String?,
    val mode: String,
    val qualityLabel: String,
    val status: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val speedBps: Long = 0,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val outputUri: String? = null,
    val planJson: String,
    val dedupeKey: String,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
) {
    val state: DownloadStatus get() = DownloadStatus.valueOf(status)
    val progress: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    @Insert
    suspend fun insert(e: DownloadEntity): Long

    @Update
    suspend fun update(e: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM downloads WHERE dedupeKey = :key AND status NOT IN ('FAILED','CANCELLED') ORDER BY createdAt DESC LIMIT 1")
    suspend fun findLive(key: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN (:statuses)")
    suspend fun byStatus(statuses: List<String>): List<DownloadEntity>

    /** Unconditional status change (used for user actions: pause, cancel, retry...). */
    @Query("UPDATE downloads SET status = :status, errorCode = :code, errorMessage = :msg, speedBps = 0, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, code: String? = null, msg: String? = null, now: Long = System.currentTimeMillis())

    /** Worker-side status change: never overrides PAUSED/CANCELLED set by the user in the meantime. */
    @Query("UPDATE downloads SET status = :status, errorCode = :code, errorMessage = :msg, speedBps = 0, updatedAt = :now WHERE id = :id AND status IN ('QUEUED','RUNNING')")
    suspend fun setStatusIfActive(id: Long, status: String, code: String? = null, msg: String? = null, now: Long = System.currentTimeMillis()): Int

    @Query("UPDATE downloads SET downloadedBytes = :done, totalBytes = :total, speedBps = :speed, updatedAt = :now WHERE id = :id AND status = 'RUNNING'")
    suspend fun setProgress(id: Long, done: Long, total: Long, speed: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE downloads SET planJson = :json, updatedAt = :now WHERE id = :id")
    suspend fun setPlan(id: Long, json: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE downloads SET status = 'COMPLETED', outputUri = :uri, fileName = :name, downloadedBytes = :size, totalBytes = :size, speedBps = 0, errorCode = NULL, errorMessage = NULL, completedAt = :now, updatedAt = :now WHERE id = :id AND status IN ('QUEUED','RUNNING')")
    suspend fun complete(id: Long, uri: String, name: String, size: Long, now: Long = System.currentTimeMillis()): Int
}

@Database(entities = [DownloadEntity::class], version = 1, exportSchema = true)
abstract class KonaDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
}
