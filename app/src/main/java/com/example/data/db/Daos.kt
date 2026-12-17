package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY priority DESC, sortOrder ASC, id DESC")
    fun observeAllTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks ORDER BY priority DESC, sortOrder ASC, id DESC")
    suspend fun getAllTasksOnce(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadTaskEntity?

    @Query("SELECT normalizedUrl FROM download_tasks")
    suspend fun getAllNormalizedUrls(): List<String>

    @Query("SELECT * FROM download_tasks WHERE status IN (:statuses) ORDER BY priority DESC, sortOrder ASC, id ASC")
    suspend fun getTasksByStatuses(statuses: List<String>): List<DownloadTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: DownloadTaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<DownloadTaskEntity>): List<Long>

    @Update
    suspend fun updateTask(task: DownloadTaskEntity)

    @Query(
        "UPDATE download_tasks SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, " +
            "speedBytesPerSec = :speedBps, etaSeconds = :etaSec, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBps: Long,
        etaSec: Long,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query(
        "UPDATE download_tasks SET status = :status, errorCode = :errorCode, errorMessage = :errorMessage, " +
            "requiresBrowserFallback = :requiresBrowser, speedBytesPerSec = 0, etaSeconds = -1, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateStatus(
        id: Long,
        status: String,
        errorCode: String? = null,
        errorMessage: String? = null,
        requiresBrowser: Boolean = false,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE download_tasks SET status = 'PAUSED', speedBytesPerSec = 0, etaSeconds = -1 WHERE status IN ('DOWNLOADING', 'ANALYZING', 'MERGING', 'CONVERTING', 'VERIFYING', 'RETRYING')")
    suspend fun recoverInterruptedTasks()

    @Query("UPDATE download_tasks SET status = 'PAUSED', speedBytesPerSec = 0, etaSeconds = -1 WHERE status IN ('DOWNLOADING', 'QUEUED', 'RETRYING')")
    suspend fun pauseAllActiveAndQueued()

    @Query("UPDATE download_tasks SET status = 'QUEUED', errorCode = NULL, errorMessage = NULL WHERE status IN ('PAUSED', 'READY', 'FAILED')")
    suspend fun queueAllResumable()

    @Query("DELETE FROM download_tasks WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM download_tasks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries ORDER BY completedAt DESC")
    fun observeHistory(): Flow<List<HistoryEntryEntity>>

    @Query("SELECT * FROM history_entries ORDER BY completedAt DESC")
    suspend fun getAllHistoryOnce(): List<HistoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: HistoryEntryEntity): Long

    @Query("DELETE FROM history_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history_entries")
    suspend fun clearAll()
}

@Dao
interface DiagnosticLogDao {
    @Query("SELECT * FROM diagnostic_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeRecentLogs(): Flow<List<DiagnosticLogEntity>>

    @Query("SELECT * FROM diagnostic_logs ORDER BY timestamp DESC LIMIT 500")
    suspend fun getRecentLogsOnce(): List<DiagnosticLogEntity>

    @Insert
    suspend fun insertLog(log: DiagnosticLogEntity)

    @Query("DELETE FROM diagnostic_logs WHERE id NOT IN (SELECT id FROM diagnostic_logs ORDER BY timestamp DESC LIMIT 500)")
    suspend fun trimOldLogs()

    @Query("DELETE FROM diagnostic_logs")
    suspend fun clearLogs()
}

@Dao
interface SiteCompatibilityDao {
    @Query("SELECT * FROM site_compatibility ORDER BY displayName ASC")
    fun observeAllSites(): Flow<List<SiteCompatibilityEntity>>

    @Query("SELECT COUNT(*) FROM site_compatibility")
    suspend fun countSites(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSites(sites: List<SiteCompatibilityEntity>)

    @Query("UPDATE site_compatibility SET status = :status, lastTestedAt = :testedAt, lastResultMessage = :resultMessage WHERE domainKey = :domainKey")
    suspend fun updateTestResult(
        domainKey: String,
        status: String,
        testedAt: Long,
        resultMessage: String,
    )
}
