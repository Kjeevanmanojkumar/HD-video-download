package com.example.data.db

import com.example.model.CompatibilityStatus
import com.example.model.DownloadStatus
import com.example.security.SecurityUtils
import kotlinx.coroutines.flow.Flow

class DownloaderRepository(
    private val db: AppDatabase,
) {
    private val taskDao = db.downloadTaskDao()
    private val historyDao = db.historyDao()
    private val logDao = db.diagnosticLogDao()
    private val siteDao = db.siteCompatibilityDao()

    val tasksFlow: Flow<List<DownloadTaskEntity>> = taskDao.observeAllTasks()
    val historyFlow: Flow<List<HistoryEntryEntity>> = historyDao.observeHistory()
    val logsFlow: Flow<List<DiagnosticLogEntity>> = logDao.observeRecentLogs()
    val sitesFlow: Flow<List<SiteCompatibilityEntity>> = siteDao.observeAllSites()

    suspend fun ensureSeededSites() {
        if (siteDao.countSites() == 0) {
            siteDao.insertSites(AppDatabase.defaultSupportedSites())
        }
    }

    suspend fun recoverInterruptedQueue() {
        taskDao.recoverInterruptedTasks()
    }

    suspend fun getAllTasksOnce(): List<DownloadTaskEntity> = taskDao.getAllTasksOnce()
    suspend fun getTaskById(id: Long): DownloadTaskEntity? = taskDao.getById(id)
    suspend fun getExistingNormalizedUrls(): Set<String> = taskDao.getAllNormalizedUrls().toHashSet()
    suspend fun getTasksByStatuses(vararg statuses: DownloadStatus): List<DownloadTaskEntity> =
        taskDao.getTasksByStatuses(statuses.map { it.name })

    suspend fun insertTask(task: DownloadTaskEntity): Long = taskDao.insertTask(task)
    suspend fun insertTasks(tasks: List<DownloadTaskEntity>): List<Long> {
        val inserted = mutableListOf<Long>()
        // Chunk bulk inserts for 10,000-URL imports to stay well inside SQLite bind parameter limits
        tasks.chunked(400).forEach { chunk ->
            inserted.addAll(taskDao.insertTasks(chunk))
        }
        return inserted
    }

    suspend fun updateTask(task: DownloadTaskEntity) = taskDao.updateTask(task)

    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBps: Long,
        etaSec: Long,
    ) = taskDao.updateProgress(id, downloadedBytes, totalBytes, speedBps, etaSec)

    suspend fun updateStatus(
        id: Long,
        status: DownloadStatus,
        errorCode: String? = null,
        errorMessage: String? = null,
        requiresBrowser: Boolean = false,
    ) = taskDao.updateStatus(
        id = id,
        status = status.name,
        errorCode = errorCode,
        errorMessage = errorMessage?.let { SecurityUtils.redactSensitive(it) },
        requiresBrowser = requiresBrowser,
    )

    suspend fun pauseAll() = taskDao.pauseAllActiveAndQueued()
    suspend fun queueAllResumable() = taskDao.queueAllResumable()
    suspend fun clearCompleted() = taskDao.clearCompleted()
    suspend fun deleteTask(id: Long) = taskDao.deleteById(id)
    suspend fun deleteTasks(ids: List<Long>) {
        ids.chunked(400).forEach { chunk -> taskDao.deleteByIds(chunk) }
    }

    suspend fun addHistoryEntry(entry: HistoryEntryEntity): Long = historyDao.insertHistory(entry)
    suspend fun getHistoryOnce(): List<HistoryEntryEntity> = historyDao.getAllHistoryOnce()
    suspend fun deleteHistoryEntry(id: Long) = historyDao.deleteById(id)

    suspend fun log(level: String, source: String, message: String, technicalDetails: String? = null) {
        logDao.insertLog(
            DiagnosticLogEntity(
                level = level,
                source = source,
                message = SecurityUtils.redactSensitive(message),
                technicalDetails = technicalDetails?.let { SecurityUtils.redactSensitive(it) },
            )
        )
        logDao.trimOldLogs()
    }

    suspend fun getRecentLogsOnce(): List<DiagnosticLogEntity> = logDao.getRecentLogsOnce()
    suspend fun clearLogs() = logDao.clearLogs()

    suspend fun updateSiteTestResult(
        domainKey: String,
        status: CompatibilityStatus,
        resultMessage: String,
    ) {
        siteDao.updateTestResult(
            domainKey = domainKey,
            status = status.name,
            testedAt = System.currentTimeMillis(),
            resultMessage = SecurityUtils.redactSensitive(resultMessage),
        )
    }
}
