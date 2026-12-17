package com.example.engine

import android.content.Context
import com.example.adapters.AdapterRegistry
import com.example.adapters.DirectUrlAdapter
import com.example.adapters.HlsAdapter
import com.example.adapters.ResolutionStatus
import com.example.adapters.SiteResolutionResult
import com.example.adapters.StreamProtocol
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.DownloaderRepository
import com.example.data.db.HistoryEntryEntity
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.UserSettings
import com.example.model.DownloadStatus
import com.example.model.MediaStreamOption
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecureCookieVault
import com.example.security.SecurityUtils
import com.example.service.DownloadForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.pow

class SpeedLimiter(@Volatile var limitKbps: Int) {
    private val mutex = Mutex()
    private var windowStartMs = System.currentTimeMillis()
    private var bytesInWindow = 0L

    suspend fun throttle(bytesRead: Int) {
        val limit = limitKbps
        if (limit <= 0 || bytesRead <= 0) return
        val maxBytesPerSec = limit.toLong() * 1024L
        var sleepMs = 0L
        mutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - windowStartMs
            if (elapsed >= 1000L) {
                windowStartMs = now
                bytesInWindow = 0L
            }
            bytesInWindow += bytesRead
            if (bytesInWindow > maxBytesPerSec) {
                sleepMs = (1000L - elapsed).coerceIn(10L, 1000L)
            }
        }
        if (sleepMs > 0L) delay(sleepMs)
    }
}

class DownloadCoordinator(
    private val context: Context,
    private val client: OkHttpClient,
    private val repository: DownloaderRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val adapterRegistry: AdapterRegistry,
    private val storageManager: StorageManager,
    private val mediaValidator: MediaValidator,
    private val cookieVault: SecureCookieVault,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningJobs = ConcurrentHashMap<Long, Job>()
    private val activePerHost = ConcurrentHashMap<String, Int>()
    private val speedLimiter = SpeedLimiter(0)
    private val schedulerLock = Mutex()

    private val _totalSpeedBps = MutableStateFlow(0L)
    val totalSpeedBps: StateFlow<Long> = _totalSpeedBps.asStateFlow()

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    init {
        scope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                speedLimiter.limitKbps = settings.speedLimitKbps
            }
        }
        // Periodic aggregate speed refresh
        scope.launch {
            while (true) {
                delay(750L)
                val tasks = repository.getAllTasksOnce()
                val active = tasks.filter { it.statusEnum.isActiveWork }
                val totalSpeed = active.sumOf { it.speedBytesPerSec }
                _activeCount.value = active.size
                _totalSpeedBps.value = totalSpeed
            }
        }
    }

    suspend fun analyzeAndEnqueue(
        urls: List<String>,
        requestedQuality: VideoQuality,
        requestedFormat: OutputFormat,
        threadCount: Int,
        sharePassword: String? = null,
        folderUriOverride: String? = null,
        folderDisplayOverride: String? = null,
        autoStart: Boolean = true,
    ): Int {
        val settings = prefsRepo.settingsFlow.first()
        val effectiveQuality = if (!settings.developerProEnabled && requestedQuality.requiresPro) {
            VideoQuality.P1080
        } else {
            requestedQuality
        }
        val destUri = folderUriOverride ?: settings.defaultFolderUri
        val destDisplay = folderDisplayOverride ?: settings.defaultFolderDisplay

        val insertedIds = mutableListOf<Long>()
        val existing = repository.getExistingNormalizedUrls().toMutableSet()

        for (rawUrl in urls) {
            val trimmed = rawUrl.trim()
            if (!SecurityUtils.isValidWebUrl(trimmed)) {
                repository.log("WARN", "Validator", "Rejected invalid URL: $trimmed")
                continue
            }
            val norm = SecurityUtils.normalizeUrl(trimmed)
            if (!existing.add(norm)) {
                repository.log("INFO", "Queue", "Skipped duplicate URL: $trimmed")
                continue
            }
            val task = DownloadTaskEntity(
                url = trimmed,
                normalizedUrl = norm,
                title = DirectUrlAdapter.inferTitleFromUrl(trimmed),
                sourceSite = SecurityUtils.extractHost(trimmed),
                selectedQuality = effectiveQuality.name,
                outputFormat = requestedFormat.name,
                threadCount = threadCount.coerceIn(1, 16),
                status = if (autoStart) DownloadStatus.QUEUED.name else DownloadStatus.READY.name,
                destinationFolderUri = destUri,
                destinationDisplay = destDisplay,
                sharePassword = sharePassword,
            )
            val id = repository.insertTask(task)
            insertedIds.add(id)
        }
        if (autoStart && insertedIds.isNotEmpty()) {
            triggerScheduler()
        }
        return insertedIds.size
    }

    fun startTask(taskId: Long) {
        scope.launch {
            val task = repository.getTaskById(taskId) ?: return@launch
            if (task.statusEnum == DownloadStatus.COMPLETED || runningJobs.containsKey(taskId)) return@launch
            repository.updateStatus(taskId, DownloadStatus.QUEUED)
            triggerScheduler()
        }
    }

    fun pauseTask(taskId: Long) {
        runningJobs.remove(taskId)?.cancel(CancellationException("Paused by user"))
        scope.launch {
            repository.updateStatus(taskId, DownloadStatus.PAUSED)
            triggerScheduler()
        }
    }

    fun cancelTask(taskId: Long) {
        runningJobs.remove(taskId)?.cancel(CancellationException("Cancelled by user"))
        scope.launch {
            storageManager.cleanupTaskTempFiles(taskId)
            repository.updateStatus(taskId, DownloadStatus.CANCELLED)
            triggerScheduler()
        }
    }

    fun retryTask(taskId: Long) {
        scope.launch {
            val task = repository.getTaskById(taskId) ?: return@launch
            repository.updateTask(
                task.copy(
                    status = DownloadStatus.QUEUED.name,
                    retryCount = 0,
                    errorCode = null,
                    errorMessage = null,
                    requiresBrowserFallback = false,
                    updatedAt = System.currentTimeMillis(),
                )
            )
            triggerScheduler()
        }
    }

    fun startAll() {
        scope.launch {
            repository.queueAllResumable()
            triggerScheduler()
        }
    }

    fun pauseAll() {
        runningJobs.values.forEach { it.cancel(CancellationException("Pause all")) }
        runningJobs.clear()
        scope.launch {
            repository.pauseAll()
            DownloadForegroundService.stop(context)
        }
    }

    fun triggerScheduler() {
        scope.launch {
            schedulerLock.withLock {
                val settings = prefsRepo.settingsFlow.first()
                if (settings.scheduleEnabled && !isWithinScheduleWindow(settings)) {
                    repository.log("INFO", "Scheduler", "Downloads deferred outside schedule window (${settings.scheduleStartHour}:00 - ${settings.scheduleEndHour}:00)")
                    return@withLock
                }

                val queued = repository.getTasksByStatuses(DownloadStatus.QUEUED)
                val availableSlots = settings.maxSimultaneousDownloads - runningJobs.size
                if (availableSlots <= 0) return@withLock

                var launched = 0
                for (task in queued) {
                    if (launched >= availableSlots) break
                    if (runningJobs.containsKey(task.id)) continue
                    val hostCount = activePerHost[task.sourceSite] ?: 0
                    if (hostCount >= 2) continue // Per-host concurrency safeguard

                    activePerHost[task.sourceSite] = hostCount + 1
                    val job = scope.launch {
                        try {
                            executeTask(task.id, settings)
                        } finally {
                            runningJobs.remove(task.id)
                            activePerHost.compute(task.sourceSite) { _, v ->
                                val next = (v ?: 1) - 1
                                if (next <= 0) null else next
                            }
                            if (runningJobs.isEmpty()) {
                                DownloadForegroundService.stop(context)
                            }
                            triggerScheduler()
                        }
                    }
                    runningJobs[task.id] = job
                    launched++
                }

                if (runningJobs.isNotEmpty() && settings.backgroundServiceEnabled) {
                    DownloadForegroundService.updateOrStart(
                        context = context,
                        activeCount = runningJobs.size,
                        speedText = "Downloading ${runningJobs.size} task(s)...",
                    )
                }
            }
        }
    }

    private fun isWithinScheduleWindow(settings: UserSettings): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val start = settings.scheduleStartHour
        val end = settings.scheduleEndHour
        return if (start <= end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    private suspend fun executeTask(taskId: Long, settings: UserSettings) {
        var task = repository.getTaskById(taskId) ?: return

        // 1. Storage permission check before network transfer
        val storageStatus = storageManager.checkDestinationStatus(task.destinationFolderUri)
        if (!storageStatus.isWritable) {
            repository.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED,
                errorCode = "STORAGE_UNAVAILABLE",
                errorMessage = storageStatus.errorReason ?: "Destination folder unavailable.",
            )
            repository.log("ERROR", "Storage", "Task #$taskId failed: ${storageStatus.errorReason}")
            return
        }

        // 2. Analyze URL through AdapterRegistry
        repository.updateStatus(taskId, DownloadStatus.ANALYZING)
        val resolution = adapterRegistry.resolve(task.url, task.sharePassword)

        if (resolution.status != ResolutionStatus.RESOLVED || resolution.options.isEmpty()) {
            val mappedStatus = when (resolution.status) {
                ResolutionStatus.UNSUPPORTED, ResolutionStatus.DRM_PROTECTED -> DownloadStatus.UNSUPPORTED
                else -> DownloadStatus.FAILED
            }
            repository.updateTask(
                task.copy(
                    title = resolution.title.ifBlank { task.title },
                    sourceSite = resolution.sourceSite.ifBlank { task.sourceSite },
                    thumbnailUrl = resolution.thumbnailUrl ?: task.thumbnailUrl,
                    durationMs = if (resolution.durationMs > 0) resolution.durationMs else task.durationMs,
                    status = mappedStatus.name,
                    errorCode = resolution.errorCode,
                    errorMessage = resolution.errorMessage ?: "Unable to resolve downloadable media.",
                    requiresBrowserFallback = resolution.requiresBrowserFallback,
                    updatedAt = System.currentTimeMillis(),
                )
            )
            repository.log(
                "WARN",
                resolution.adapterName,
                "Task #$taskId (${resolution.sourceSite}): ${resolution.errorCode} - ${resolution.errorMessage}",
                resolution.technicalDetails,
            )
            return
        }

        val chosenOption = selectBestOption(resolution, task.qualityEnum, settings.developerProEnabled)
        val availableQualities = resolution.options.map { it.quality.name }.distinct().joinToString(",")
        val estimatedTotal = chosenOption.estimatedSizeBytes

        if (estimatedTotal > 0L && !storageManager.hasEnoughSpace(task.destinationFolderUri, estimatedTotal)) {
            repository.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED,
                errorCode = "INSUFFICIENT_DISK_SPACE",
                errorMessage = "Insufficient free storage space for ${formatBytes(estimatedTotal)} file.",
            )
            return
        }

        task = task.copy(
            title = resolution.title,
            sourceSite = resolution.sourceSite,
            thumbnailUrl = resolution.thumbnailUrl ?: task.thumbnailUrl,
            durationMs = if (resolution.durationMs > 0) resolution.durationMs else task.durationMs,
            availableQualitiesCsv = availableQualities.ifBlank { task.qualityEnum.name },
            resolvedMediaUrl = chosenOption.streamUrl,
            resolvedAudioUrl = chosenOption.audioStreamUrl,
            streamType = resolution.protocol.name,
            totalBytes = estimatedTotal,
            status = DownloadStatus.DOWNLOADING.name,
            updatedAt = System.currentTimeMillis(),
        )
        repository.updateTask(task)

        // 3. Execute download with exponential backoff retries
        val maxRetries = settings.autoRetryCount
        var attempt = 0
        var lastError: Throwable? = null
        val stagedVideoFile = storageManager.getTempPartFile(taskId, "video.${chosenOption.format.ext}")
        val stagedAudioFile = if (chosenOption.audioStreamUrl != null) {
            storageManager.getTempPartFile(taskId, "audio.mp4")
        } else null

        while (attempt <= maxRetries) {
            try {
                if (attempt > 0) {
                    repository.updateStatus(taskId, DownloadStatus.RETRYING)
                    val backoffMs = min(15_000L, (1000.0 * 2.0.pow(attempt - 1)).toLong())
                    delay(backoffMs)
                    repository.updateStatus(taskId, DownloadStatus.DOWNLOADING)
                }

                when (resolution.protocol) {
                    StreamProtocol.HLS -> downloadHlsPlaylist(
                        taskId = taskId,
                        playlistUrl = chosenOption.streamUrl,
                        outFile = stagedVideoFile,
                        threadCount = task.threadCount,
                    )
                    StreamProtocol.DIRECT, StreamProtocol.DASH -> {
                        downloadDirectFile(
                            taskId = taskId,
                            mediaUrl = chosenOption.streamUrl,
                            partFile = stagedVideoFile,
                            threadCount = task.threadCount,
                            host = resolution.sourceSite,
                            referer = task.url,
                        )
                        if (chosenOption.audioStreamUrl != null && stagedAudioFile != null) {
                            runCatching {
                                downloadDirectFile(
                                    taskId = taskId,
                                    mediaUrl = chosenOption.audioStreamUrl,
                                    partFile = stagedAudioFile,
                                    threadCount = 1,
                                    host = resolution.sourceSite,
                                    referer = task.url,
                                )
                            }
                        }
                    }
                }
                lastError = null
                break
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: HttpException) {
                lastError = ex
                if (ex.code in setOf(401, 403, 404, 410)) break // Do not retry hard denials/missing
                if (ex.code == 429 && ex.retryAfterSec > 0) {
                    delay(min(30_000L, ex.retryAfterSec * 1000L))
                }
                attempt++
            } catch (ex: Throwable) {
                lastError = ex
                attempt++
            }
        }

        if (lastError != null) {
            val code = (lastError as? HttpException)?.let { "HTTP_${it.code}" } ?: "DOWNLOAD_FAILED"
            val msg = lastError.localizedMessage ?: "Download failed after $attempt attempts."
            repository.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED,
                errorCode = code,
                errorMessage = msg,
                requiresBrowser = (lastError as? HttpException)?.code in setOf(401, 403),
            )
            repository.log("ERROR", "Engine", "Task #$taskId failed ($code): $msg")
            return
        }

        // 4. Merge video + audio if separate tracks exist
        val finalStagedFile = storageManager.getTempPartFile(taskId, "final.${task.formatEnum.ext}")
        if (stagedAudioFile != null && stagedAudioFile.exists() && stagedAudioFile.length() > 512L) {
            repository.updateStatus(taskId, DownloadStatus.MERGING)
            val mergeRes = MediaMuxerHelper.mergeVideoAndAudio(stagedVideoFile, stagedAudioFile, finalStagedFile)
            if (mergeRes.isFailure) {
                // Fall back to video file if audio track was incompatible/empty
                stagedVideoFile.copyTo(finalStagedFile, overwrite = true)
            }
            stagedVideoFile.delete()
            stagedAudioFile.delete()
        } else {
            stagedVideoFile.renameTo(finalStagedFile)
        }

        // 5. Media Integrity Verification before Completed
        repository.updateStatus(taskId, DownloadStatus.VERIFYING)
        val validation = mediaValidator.validateFile(
            file = finalStagedFile,
            expectedAudioOnly = task.qualityEnum == VideoQuality.AUDIO_ONLY,
        )
        if (!validation.isValid) {
            storageManager.cleanupTaskTempFiles(taskId)
            repository.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED,
                errorCode = validation.errorCode ?: "VALIDATION_FAILED",
                errorMessage = validation.errorMessage ?: "Media integrity check failed.",
            )
            repository.log("ERROR", "Validator", "Task #$taskId failed verification: ${validation.errorMessage}")
            return
        }

        // 6. Commit to user destination folder (Internal Downloads or SAF DocumentFile)
        val commitRes = storageManager.commitFinalFile(
            stagedFile = finalStagedFile,
            desiredTitle = task.title,
            format = task.formatEnum,
            folderUriString = task.destinationFolderUri,
        )
        if (commitRes.isFailure) {
            repository.updateStatus(
                id = taskId,
                status = DownloadStatus.FAILED,
                errorCode = "FILE_SAVE_ERROR",
                errorMessage = commitRes.exceptionOrNull()?.localizedMessage ?: "Failed writing final file.",
            )
            return
        }

        val finalLocation = commitRes.getOrThrow()
        storageManager.cleanupTaskTempFiles(taskId)

        val completedAt = System.currentTimeMillis()
        val updated = task.copy(
            status = DownloadStatus.COMPLETED.name,
            totalBytes = validation.fileSizeBytes,
            downloadedBytes = validation.fileSizeBytes,
            speedBytesPerSec = 0L,
            etaSeconds = 0L,
            localFilePath = finalLocation,
            verifiedWidth = validation.width,
            verifiedHeight = validation.height,
            hasAudioTrack = validation.hasAudioTrack,
            durationMs = if (validation.durationMs > 0) validation.durationMs else task.durationMs,
            errorCode = null,
            errorMessage = null,
            updatedAt = completedAt,
        )
        repository.updateTask(updated)

        val resText = if (validation.width > 0 && validation.height > 0) {
            "${validation.width}x${validation.height}"
        } else {
            task.qualityEnum.label
        }
        repository.addHistoryEntry(
            HistoryEntryEntity(
                url = task.url,
                title = task.title,
                sourceSite = task.sourceSite,
                thumbnailUrl = task.thumbnailUrl,
                filePathOrUri = finalLocation,
                fileSizeBytes = validation.fileSizeBytes,
                resolution = resText,
                durationMs = updated.durationMs,
                format = task.formatEnum.ext.uppercase(),
                verified = true,
                completedAt = completedAt,
            )
        )
        repository.log("INFO", "Engine", "Completed & verified '${task.title}' (${formatBytes(validation.fileSizeBytes)})")
    }

    private fun selectBestOption(
        resolution: SiteResolutionResult,
        desired: VideoQuality,
        isPro: Boolean,
    ): MediaStreamOption {
        val allowed = if (isPro) {
            resolution.options
        } else {
            resolution.options.filter { it.height <= 1080 || it.quality == VideoQuality.BEST || it.quality == VideoQuality.ORIGINAL }
                .ifEmpty { resolution.options }
        }
        return when (desired) {
            VideoQuality.BEST, VideoQuality.ORIGINAL -> allowed.maxByOrNull { it.height } ?: resolution.options.first()
            VideoQuality.AUDIO_ONLY -> allowed.minByOrNull { it.height } ?: resolution.options.first()
            else -> allowed.firstOrNull { it.quality == desired }
                ?: allowed.minByOrNull { kotlin.math.abs(it.height - desired.heightPx) }
                ?: allowed.first()
        }
    }

    private suspend fun downloadDirectFile(
        taskId: Long,
        mediaUrl: String,
        partFile: File,
        threadCount: Int,
        host: String,
        referer: String,
    ) = withContext(Dispatchers.IO) {
        val cookieHeader = resolveCookieForHost(host)
        val probeReq = Request.Builder()
            .url(mediaUrl)
            .head()
            .header("User-Agent", DirectUrlAdapter.USER_AGENT)
            .header("Referer", referer)
            .apply { if (cookieHeader != null) header("Cookie", cookieHeader) }
            .build()

        var contentLength = 0L
        var supportsRanges = false
        runCatching {
            client.newCall(probeReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    contentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                    supportsRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
                }
            }
        }

        val workers = threadCount.coerceIn(1, 16)
        if (supportsRanges && workers > 1 && contentLength >= 512L * 1024L && !partFile.exists()) {
            downloadMultiRange(taskId, mediaUrl, partFile, contentLength, workers, cookieHeader, referer)
        } else {
            downloadSingleResumable(taskId, mediaUrl, partFile, contentLength, cookieHeader, referer)
        }
    }

    private suspend fun downloadSingleResumable(
        taskId: Long,
        mediaUrl: String,
        partFile: File,
        knownLength: Long,
        cookieHeader: String?,
        referer: String,
    ) {
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (knownLength > 0L && existingBytes == knownLength) return

        val reqBuilder = Request.Builder()
            .url(mediaUrl)
            .header("User-Agent", DirectUrlAdapter.USER_AGENT)
            .header("Referer", referer)
        if (cookieHeader != null) reqBuilder.header("Cookie", cookieHeader)
        if (existingBytes > 0L) reqBuilder.header("Range", "bytes=$existingBytes-")

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                val retryAfter = resp.header("Retry-After")?.toLongOrNull() ?: 0L
                throw HttpException(resp.code, retryAfter, "HTTP ${resp.code} downloading media stream.")
            }

            val appendMode = resp.code == 206 && existingBytes > 0L
            val bodyLength = resp.body?.contentLength() ?: -1L
            val totalBytes = when {
                appendMode && bodyLength > 0L -> existingBytes + bodyLength
                bodyLength > 0L -> bodyLength
                knownLength > 0L -> knownLength
                else -> 0L
            }

            val bodyStream = resp.body?.byteStream() ?: error("Empty response stream")
            var downloaded = if (appendMode) existingBytes else 0L
            val startTime = System.currentTimeMillis()
            var lastReportTime = startTime
            var bytesSinceReport = 0L

            java.io.FileOutputStream(partFile, appendMode).use { fos ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = bodyStream.read(buffer)
                    if (read == -1) break
                    fos.write(buffer, 0, read)
                    downloaded += read
                    bytesSinceReport += read
                    speedLimiter.throttle(read)

                    val now = System.currentTimeMillis()
                    val dt = now - lastReportTime
                    if (dt >= 400L) {
                        val speedBps = (bytesSinceReport * 1000L) / dt.coerceAtLeast(1L)
                        val eta = if (totalBytes > downloaded && speedBps > 0L) {
                            (totalBytes - downloaded) / speedBps
                        } else -1L
                        repository.updateProgress(taskId, downloaded, totalBytes, speedBps, eta)
                        lastReportTime = now
                        bytesSinceReport = 0L
                    }
                }
            }
            repository.updateProgress(taskId, downloaded, maxOf(totalBytes, downloaded), 0L, 0L)
        }
    }

    private suspend fun downloadMultiRange(
        taskId: Long,
        mediaUrl: String,
        partFile: File,
        totalBytes: Long,
        workers: Int,
        cookieHeader: String?,
        referer: String,
    ) = coroutineScope {
        RandomAccessFile(partFile, "rw").use { raf -> raf.setLength(totalBytes) }

        val downloadedCounter = AtomicLong(0L)
        val chunkSize = (totalBytes + workers - 1) / workers
        val startTime = System.currentTimeMillis()

        val progressJob = launch {
            var prevBytes = 0L
            var prevTime = startTime
            while (true) {
                delay(400L)
                val now = System.currentTimeMillis()
                val cur = downloadedCounter.get()
                val dt = (now - prevTime).coerceAtLeast(1L)
                val speedBps = ((cur - prevBytes) * 1000L) / dt
                val eta = if (totalBytes > cur && speedBps > 0L) (totalBytes - cur) / speedBps else -1L
                repository.updateProgress(taskId, cur, totalBytes, speedBps, eta)
                prevBytes = cur
                prevTime = now
            }
        }

        try {
            (0 until workers).map { idx ->
                val start = idx * chunkSize
                val end = min(totalBytes - 1, (idx + 1) * chunkSize - 1)
                async(Dispatchers.IO) {
                    if (start > end) return@async
                    val req = Request.Builder()
                        .url(mediaUrl)
                        .header("User-Agent", DirectUrlAdapter.USER_AGENT)
                        .header("Referer", referer)
                        .header("Range", "bytes=$start-$end")
                        .apply { if (cookieHeader != null) header("Cookie", cookieHeader) }
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful && resp.code != 206) {
                            val retryAfter = resp.header("Retry-After")?.toLongOrNull() ?: 0L
                            throw HttpException(resp.code, retryAfter, "Chunk $idx failed with HTTP ${resp.code}")
                        }
                        val stream = resp.body?.byteStream() ?: error("Empty chunk stream")
                        RandomAccessFile(partFile, "rw").use { raf ->
                            raf.seek(start)
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val read = stream.read(buffer)
                                if (read == -1) break
                                raf.write(buffer, 0, read)
                                downloadedCounter.addAndGet(read.toLong())
                                speedLimiter.throttle(read)
                            }
                        }
                    }
                }
            }.awaitAll()
        } finally {
            progressJob.cancel()
        }
        repository.updateProgress(taskId, downloadedCounter.get(), totalBytes, 0L, 0L)
    }

    private suspend fun downloadHlsPlaylist(
        taskId: Long,
        playlistUrl: String,
        outFile: File,
        threadCount: Int,
    ) = coroutineScope {
        val m3u8Text = client.newCall(
            Request.Builder().url(playlistUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
        ).execute().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, 0L, "HTTP ${r.code} fetching HLS segments")
            r.body?.string().orEmpty()
        }

        if (HlsAdapter.isDrmProtected(m3u8Text)) {
            throw IllegalStateException("DRM-encrypted HLS stream is not supported.")
        }

        val segmentUrls = HlsAdapter.parseSegmentUrls(playlistUrl, m3u8Text)
        if (segmentUrls.isEmpty()) error("No downloadable segments found in HLS playlist.")

        val semaphore = Semaphore(threadCount.coerceIn(1, 8))
        val downloadedBytes = AtomicLong(0L)
        val completedSegments = AtomicLong(0L)
        val totalSegments = segmentUrls.size.toLong()
        val segmentFiles = Array<File?>(segmentUrls.size) { null }

        val startTime = System.currentTimeMillis()
        val progressJob = launch {
            var prevBytes = 0L
            var prevTime = startTime
            while (true) {
                delay(400L)
                val now = System.currentTimeMillis()
                val cur = downloadedBytes.get()
                val doneSegs = completedSegments.get().coerceAtLeast(1L)
                val estTotal = (cur * totalSegments) / doneSegs
                val dt = (now - prevTime).coerceAtLeast(1L)
                val speedBps = ((cur - prevBytes) * 1000L) / dt
                val eta = if (estTotal > cur && speedBps > 0L) (estTotal - cur) / speedBps else -1L
                repository.updateProgress(taskId, cur, estTotal, speedBps, eta)
                prevBytes = cur
                prevTime = now
            }
        }

        try {
            segmentUrls.mapIndexed { idx, segUrl ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val segFile = storageManager.getTempPartFile(taskId, "seg_$idx.ts")
                        val req = Request.Builder().url(segUrl).header("User-Agent", DirectUrlAdapter.USER_AGENT).build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw HttpException(resp.code, 0L, "Segment $idx failed HTTP ${resp.code}")
                            val stream = resp.body?.byteStream() ?: error("Empty segment")
                            segFile.outputStream().use { fos ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val read = stream.read(buf)
                                    if (read == -1) break
                                    fos.write(buf, 0, read)
                                    downloadedBytes.addAndGet(read.toLong())
                                    speedLimiter.throttle(read)
                                }
                            }
                        }
                        segmentFiles[idx] = segFile
                        completedSegments.incrementAndGet()
                    }
                }
            }.awaitAll()
        } finally {
            progressJob.cancel()
        }

        outFile.outputStream().use { out ->
            segmentFiles.forEach { seg ->
                if (seg != null && seg.exists()) {
                    seg.inputStream().use { it.copyTo(out) }
                    seg.delete()
                }
            }
        }
        val finalSize = outFile.length()
        repository.updateProgress(taskId, finalSize, finalSize, 0L, 0L)
    }

    private fun resolveCookieForHost(host: String): String? {
        val clean = host.lowercase()
        return when {
            com.example.adapters.TeraBoxAdapter.isTeraBoxDomain(clean) ->
                cookieVault.getSiteCookie(com.example.adapters.TeraBoxAdapter.COOKIE_KEY)
            com.example.adapters.DiskWalaAdapter.isDiskWalaDomain(clean) ->
                cookieVault.getSiteCookie(com.example.adapters.DiskWalaAdapter.COOKIE_KEY)
            else -> null
        }
    }

    class HttpException(val code: Int, val retryAfterSec: Long, message: String) : Exception(message)

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            var value = bytes.toDouble()
            var idx = 0
            while (value >= 1024.0 && idx < units.lastIndex) {
                value /= 1024.0
                idx++
            }
            return if (idx == 0) "${value.toLong()} B" else String.format("%.1f %s", value, units[idx])
        }
    }
}
