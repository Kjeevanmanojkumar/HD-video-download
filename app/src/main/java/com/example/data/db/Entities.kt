package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.CompatibilityStatus
import com.example.model.DownloadPriority
import com.example.model.DownloadStatus
import com.example.model.OutputFormat
import com.example.model.VideoQuality

@Entity(
    tableName = "download_tasks",
    indices = [
        Index(value = ["normalizedUrl"]),
        Index(value = ["status"]),
        Index(value = ["sortOrder"]),
    ],
)
data class DownloadTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val normalizedUrl: String,
    val title: String,
    val sourceSite: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val selectedQuality: String = VideoQuality.BEST.name,
    val availableQualitiesCsv: String = VideoQuality.BEST.name,
    val resolvedMediaUrl: String? = null,
    val resolvedAudioUrl: String? = null,
    val streamType: String = "DIRECT", // DIRECT, HLS, DASH, ADAPTER
    val outputFormat: String = OutputFormat.MP4.name,
    val threadCount: Int = 4,
    val priority: Int = DownloadPriority.NORMAL.rank,
    val sortOrder: Long = System.currentTimeMillis(),
    val status: String = DownloadStatus.QUEUED.name,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val destinationFolderUri: String? = null,
    val destinationDisplay: String = "App Downloads",
    val localFilePath: String? = null,
    val tempPartPath: String? = null,
    val verifiedWidth: Int = 0,
    val verifiedHeight: Int = 0,
    val hasAudioTrack: Boolean = true,
    val subtitleUrl: String? = null,
    val sharePassword: String? = null,
    val retryCount: Int = 0,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val requiresBrowserFallback: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val statusEnum: DownloadStatus
        get() = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED)

    val qualityEnum: VideoQuality
        get() = runCatching { VideoQuality.valueOf(selectedQuality) }.getOrDefault(VideoQuality.BEST)

    val formatEnum: OutputFormat
        get() = runCatching { OutputFormat.valueOf(outputFormat) }.getOrDefault(OutputFormat.MP4)

    val priorityEnum: DownloadPriority
        get() = DownloadPriority.entries.firstOrNull { it.rank == priority } ?: DownloadPriority.NORMAL

    val progressFraction: Float
        get() = when {
            statusEnum == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Entity(
    tableName = "history_entries",
    indices = [Index(value = ["completedAt"]), Index(value = ["sourceSite"])],
)
data class HistoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val sourceSite: String,
    val thumbnailUrl: String? = null,
    val filePathOrUri: String,
    val fileSizeBytes: Long,
    val resolution: String,
    val durationMs: Long,
    val format: String,
    val verified: Boolean,
    val completedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "diagnostic_logs",
    indices = [Index(value = ["timestamp"])],
)
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val level: String, // INFO, WARN, ERROR
    val source: String,
    val message: String,
    val technicalDetails: String? = null,
)

@Entity(tableName = "site_compatibility")
data class SiteCompatibilityEntity(
    @PrimaryKey val domainKey: String,
    val displayName: String,
    val category: String,
    val status: String = CompatibilityStatus.PARTIAL.name,
    val methodSummary: String,
    val notes: String,
    val sampleTestUrl: String,
    val lastTestedAt: Long? = null,
    val lastResultMessage: String? = null,
) {
    val statusEnum: CompatibilityStatus
        get() = runCatching { CompatibilityStatus.valueOf(status) }.getOrDefault(CompatibilityStatus.PARTIAL)
}
