package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VideoDownloaderApp
import com.example.adapters.ResolutionStatus
import com.example.adapters.SiteResolutionResult
import com.example.data.db.DiagnosticLogEntity
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.HistoryEntryEntity
import com.example.data.db.SiteCompatibilityEntity
import com.example.data.prefs.UserSettings
import com.example.engine.BatchImportProcessor
import com.example.engine.BatchUrlItem
import com.example.engine.DownloadCoordinator
import com.example.engine.StorageStatus
import com.example.model.AppDestination
import com.example.model.CompatibilityStatus
import com.example.model.DownloadPriority
import com.example.model.DownloadStatus
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.security.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class QueueFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    WAITING("Waiting"),
    PAUSED("Paused"),
    FAILED("Failed"),
    COMPLETED("Completed"),
}

data class BatchUiState(
    val rawText: String = "",
    val items: List<BatchUrlItem> = emptyList(),
    val totalLinesRead: Int = 0,
    val duplicateCount: Int = 0,
    val invalidCount: Int = 0,
    val isParsing: Boolean = false,
    val parseProgressCount: Int = 0,
    val isBulkAnalyzing: Boolean = false,
    val bulkAnalyzeCompleted: Int = 0,
    val bulkAnalyzeTotal: Int = 0,
    val bulkQuality: VideoQuality = VideoQuality.P1080,
    val folderUri: String? = null,
    val folderDisplay: String = "Use Default Folder",
)

data class PlayerMediaRequest(
    val title: String,
    val pathOrUri: String,
    val resolution: String,
    val format: String,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VideoDownloaderApp
    private val repository = app.repository
    private val prefsRepo = app.preferencesRepository
    private val coordinator = app.downloadCoordinator
    private val storageManager = app.storageManager
    private val adapterRegistry = app.adapterRegistry
    private val cookieVault = app.cookieVault

    private val _destination = MutableStateFlow(AppDestination.DOWNLOADER)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    val tasks: StateFlow<List<DownloadTaskEntity>> = repository.tasksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<DiagnosticLogEntity>> = repository.logsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sites: StateFlow<List<SiteCompatibilityEntity>> = repository.sitesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val totalSpeedBps: StateFlow<Long> = coordinator.totalSpeedBps
    val activeCount: StateFlow<Int> = coordinator.activeCount

    private val _storageStatus = MutableStateFlow(storageManager.checkDestinationStatus(null))
    val storageStatus: StateFlow<StorageStatus> = _storageStatus.asStateFlow()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _sharePasswordInput = MutableStateFlow("")
    val sharePasswordInput: StateFlow<String> = _sharePasswordInput.asStateFlow()

    private val _selectedQuality = MutableStateFlow(VideoQuality.P1080)
    val selectedQuality: StateFlow<VideoQuality> = _selectedQuality.asStateFlow()

    private val _selectedFormat = MutableStateFlow(OutputFormat.MP4)
    val selectedFormat: StateFlow<OutputFormat> = _selectedFormat.asStateFlow()

    private val _selectedThreads = MutableStateFlow(4)
    val selectedThreads: StateFlow<Int> = _selectedThreads.asStateFlow()

    private val _isAnalyzingUrl = MutableStateFlow(false)
    val isAnalyzingUrl: StateFlow<Boolean> = _isAnalyzingUrl.asStateFlow()

    private val _analyzedPreview = MutableStateFlow<SiteResolutionResult?>(null)
    val analyzedPreview: StateFlow<SiteResolutionResult?> = _analyzedPreview.asStateFlow()

    private val _batchState = MutableStateFlow(BatchUiState())
    val batchState: StateFlow<BatchUiState> = _batchState.asStateFlow()

    private val _queueFilter = MutableStateFlow(QueueFilter.ALL)
    val queueFilter: StateFlow<QueueFilter> = _queueFilter.asStateFlow()

    private val _queueSearch = MutableStateFlow("")
    val queueSearch: StateFlow<String> = _queueSearch.asStateFlow()

    private val _selectedQueueIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedQueueIds: StateFlow<Set<Long>> = _selectedQueueIds.asStateFlow()

    private val _historySearch = MutableStateFlow("")
    val historySearch: StateFlow<String> = _historySearch.asStateFlow()

    private val _sitesSearch = MutableStateFlow("")
    val sitesSearch: StateFlow<String> = _sitesSearch.asStateFlow()

    private val _sitesCategory = MutableStateFlow("All")
    val sitesCategory: StateFlow<String> = _sitesCategory.asStateFlow()

    private val _testingSiteKey = MutableStateFlow<String?>(null)
    val testingSiteKey: StateFlow<String?> = _testingSiteKey.asStateFlow()

    private val _playerMedia = MutableStateFlow<PlayerMediaRequest?>(null)
    val playerMedia: StateFlow<PlayerMediaRequest?> = _playerMedia.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    val filteredQueueTasks: StateFlow<List<DownloadTaskEntity>> = combine(
        tasks,
        _queueFilter,
        _queueSearch,
    ) { allTasks, filter, query ->
        val q = query.trim().lowercase()
        allTasks.filter { task ->
            val matchesFilter = when (filter) {
                QueueFilter.ALL -> true
                QueueFilter.ACTIVE -> task.statusEnum.isActiveWork
                QueueFilter.WAITING -> task.statusEnum == DownloadStatus.QUEUED || task.statusEnum == DownloadStatus.READY
                QueueFilter.PAUSED -> task.statusEnum == DownloadStatus.PAUSED
                QueueFilter.FAILED -> task.statusEnum == DownloadStatus.FAILED ||
                    task.statusEnum == DownloadStatus.UNSUPPORTED ||
                    task.statusEnum == DownloadStatus.CANCELLED
                QueueFilter.COMPLETED -> task.statusEnum == DownloadStatus.COMPLETED
            }
            val matchesQuery = q.isEmpty() ||
                task.title.lowercase().contains(q) ||
                task.sourceSite.lowercase().contains(q) ||
                task.url.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            settings.collect { s ->
                _storageStatus.value = storageManager.checkDestinationStatus(s.defaultFolderUri)
                if (!s.developerProEnabled && _selectedQuality.value.requiresPro) {
                    _selectedQuality.value = VideoQuality.P1080
                }
            }
        }
    }

    fun navigateTo(dest: AppDestination) {
        _destination.value = dest
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun postBanner(message: String) {
        _bannerMessage.value = message
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
        if (value.isBlank()) _analyzedPreview.value = null
    }

    fun updateSharePassword(value: String) {
        _sharePasswordInput.value = value
    }

    fun selectQuality(quality: VideoQuality) {
        val isPro = settings.value.developerProEnabled
        if (!isPro && quality.requiresPro) {
            postBanner("Enable Developer Pro Mode in Settings to unlock ${quality.label}.")
            return
        }
        _selectedQuality.value = quality
    }

    fun selectFormat(format: OutputFormat) {
        _selectedFormat.value = format
    }

    fun selectThreads(threads: Int) {
        _selectedThreads.value = threads.coerceIn(1, 16)
    }

    fun analyzeUrlInput() {
        val firstUrl = _urlInput.value.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        if (!SecurityUtils.isValidWebUrl(firstUrl)) {
            postBanner("Please enter a valid http:// or https:// video URL.")
            return
        }
        viewModelScope.launch {
            _isAnalyzingUrl.value = true
            _analyzedPreview.value = null
            val res = adapterRegistry.resolve(firstUrl, _sharePasswordInput.value.ifBlank { null })
            _analyzedPreview.value = res
            _isAnalyzingUrl.value = false
            if (res.status == ResolutionStatus.RESOLVED && res.options.isNotEmpty()) {
                val highest = res.options.maxByOrNull { it.height }?.quality
                if (highest != null && (settings.value.developerProEnabled || !highest.requiresPro)) {
                    _selectedQuality.value = highest
                }
            } else {
                postBanner(res.errorMessage ?: "Analysis completed with status: ${res.status.name}")
            }
        }
    }

    fun addUrlsToQueue(autoStart: Boolean) {
        val rawUrls = _urlInput.value.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rawUrls.isEmpty()) {
            postBanner("Paste or type at least one video URL.")
            return
        }
        viewModelScope.launch {
            val count = coordinator.analyzeAndEnqueue(
                urls = rawUrls,
                requestedQuality = _selectedQuality.value,
                requestedFormat = _selectedFormat.value,
                threadCount = _selectedThreads.value,
                sharePassword = _sharePasswordInput.value.ifBlank { null },
                autoStart = autoStart,
            )
            if (count > 0) {
                _urlInput.value = ""
                _analyzedPreview.value = null
                postBanner("Added $count download(s) to queue.")
            } else {
                postBanner("No new valid URLs added (duplicates or invalid links skipped).")
            }
        }
    }

    fun startAll() = coordinator.startAll()
    fun pauseAll() = coordinator.pauseAll()
    fun clearCompleted() {
        viewModelScope.launch { repository.clearCompleted() }
    }

    fun startTask(id: Long) = coordinator.startTask(id)
    fun pauseTask(id: Long) = coordinator.pauseTask(id)
    fun cancelTask(id: Long) = coordinator.cancelTask(id)
    fun retryTask(id: Long) = coordinator.retryTask(id)
    fun removeTask(id: Long) {
        coordinator.cancelTask(id)
        viewModelScope.launch { repository.deleteTask(id) }
    }

    fun setTaskPriority(task: DownloadTaskEntity, priority: DownloadPriority) {
        viewModelScope.launch {
            repository.updateTask(task.copy(priority = priority.rank, updatedAt = System.currentTimeMillis()))
            coordinator.triggerScheduler()
        }
    }

    fun moveTaskOrder(task: DownloadTaskEntity, moveUp: Boolean) {
        viewModelScope.launch {
            val all = repository.getAllTasksOnce()
            val idx = all.indexOfFirst { it.id == task.id }
            if (idx == -1) return@launch
            val swapIdx = if (moveUp) idx - 1 else idx + 1
            if (swapIdx !in all.indices) return@launch
            val other = all[swapIdx]
            repository.updateTask(task.copy(sortOrder = other.sortOrder, priority = other.priority))
            repository.updateTask(other.copy(sortOrder = task.sortOrder, priority = task.priority))
        }
    }

    // Queue filtering & bulk selection
    fun setQueueFilter(filter: QueueFilter) {
        _queueFilter.value = filter
    }

    fun setQueueSearch(query: String) {
        _queueSearch.value = query
    }

    fun toggleQueueSelection(taskId: Long) {
        _selectedQueueIds.value = _selectedQueueIds.value.let { current ->
            if (taskId in current) current - taskId else current + taskId
        }
    }

    fun selectAllFilteredQueue(visibleIds: List<Long>) {
        _selectedQueueIds.value = visibleIds.toSet()
    }

    fun clearQueueSelection() {
        _selectedQueueIds.value = emptySet()
    }

    fun bulkPauseSelected() {
        val ids = _selectedQueueIds.value.toList()
        ids.forEach { coordinator.pauseTask(it) }
        clearQueueSelection()
    }

    fun bulkRetrySelected() {
        val ids = _selectedQueueIds.value.toList()
        ids.forEach { coordinator.retryTask(it) }
        clearQueueSelection()
    }

    fun bulkDeleteSelected() {
        val ids = _selectedQueueIds.value.toList()
        ids.forEach { coordinator.cancelTask(it) }
        viewModelScope.launch { repository.deleteTasks(ids) }
        clearQueueSelection()
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            val failed = repository.getTasksByStatuses(DownloadStatus.FAILED, DownloadStatus.CANCELLED)
            failed.forEach { coordinator.retryTask(it.id) }
            postBanner("Re-queued ${failed.size} failed download(s).")
        }
    }

    // Batch 10,000+ URL system
    fun updateBatchText(text: String) {
        _batchState.value = _batchState.value.copy(rawText = text)
    }

    fun parseBatchText() {
        val text = _batchState.value.rawText
        if (text.isBlank()) {
            postBanner("Paste URLs or import a TXT/CSV file first.")
            return
        }
        viewModelScope.launch {
            _batchState.value = _batchState.value.copy(isParsing = true, parseProgressCount = 0)
            val existing = repository.getExistingNormalizedUrls()
            val result = BatchImportProcessor.parseText(
                rawText = text,
                existingNormalizedUrls = existing,
                defaultQuality = _batchState.value.bulkQuality,
            ) { processed ->
                _batchState.value = _batchState.value.copy(parseProgressCount = processed)
            }
            _batchState.value = _batchState.value.copy(
                items = result.validItems,
                totalLinesRead = result.totalLinesRead,
                duplicateCount = result.duplicateCount,
                invalidCount = result.invalidCount,
                isParsing = false,
            )
            postBanner("Parsed ${result.validItems.size} valid URLs (${result.duplicateCount} duplicates, ${result.invalidCount} invalid).")
        }
    }

    fun importBatchFile(uri: Uri) {
        viewModelScope.launch {
            _batchState.value = _batchState.value.copy(isParsing = true, parseProgressCount = 0)
            val existing = repository.getExistingNormalizedUrls()
            val result = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { stream: InputStream ->
                    BatchImportProcessor.parseStream(
                        inputStream = stream,
                        existingNormalizedUrls = existing,
                        defaultQuality = _batchState.value.bulkQuality,
                    ) { processed ->
                        _batchState.value = _batchState.value.copy(parseProgressCount = processed)
                    }
                }
            }
            if (result != null) {
                _batchState.value = _batchState.value.copy(
                    items = result.validItems,
                    totalLinesRead = result.totalLinesRead,
                    duplicateCount = result.duplicateCount,
                    invalidCount = result.invalidCount,
                    isParsing = false,
                )
                postBanner("Imported ${result.validItems.size} valid URLs from file (${result.duplicateCount} duplicates, ${result.invalidCount} invalid).")
            } else {
                _batchState.value = _batchState.value.copy(isParsing = false)
                postBanner("Could not read selected file.")
            }
        }
    }

    fun toggleBatchItemSelected(index: Int) {
        val current = _batchState.value.items
        val updated = current.map { if (it.index == index) it.copy(isSelected = !it.isSelected) else it }
        _batchState.value = _batchState.value.copy(items = updated)
    }

    fun setAllBatchSelected(selected: Boolean) {
        val updated = _batchState.value.items.map { it.copy(isSelected = selected) }
        _batchState.value = _batchState.value.copy(items = updated)
    }

    fun setBatchItemQuality(index: Int, quality: VideoQuality) {
        if (!settings.value.developerProEnabled && quality.requiresPro) {
            postBanner("Developer Pro Mode required for ${quality.label}.")
            return
        }
        val updated = _batchState.value.items.map {
            if (it.index == index) it.copy(selectedQuality = quality) else it
        }
        _batchState.value = _batchState.value.copy(items = updated)
    }

    fun setBatchBulkQuality(quality: VideoQuality) {
        if (!settings.value.developerProEnabled && quality.requiresPro) {
            postBanner("Developer Pro Mode required for ${quality.label}.")
            return
        }
        val updated = _batchState.value.items.map { it.copy(selectedQuality = quality) }
        _batchState.value = _batchState.value.copy(bulkQuality = quality, items = updated)
    }

    fun setBatchFolder(uri: Uri?, displayName: String) {
        _batchState.value = _batchState.value.copy(
            folderUri = uri?.toString(),
            folderDisplay = displayName,
        )
    }

    fun runBulkBatchMetadataAnalysis() {
        val selected = _batchState.value.items.filter { it.isSelected }
        if (selected.isEmpty()) {
            postBanner("Select at least one batch item to analyze.")
            return
        }
        viewModelScope.launch {
            _batchState.value = _batchState.value.copy(
                isBulkAnalyzing = true,
                bulkAnalyzeCompleted = 0,
                bulkAnalyzeTotal = selected.size,
            )
            val semaphore = Semaphore(8)
            var done = 0
            val titleUpdates = mutableMapOf<Int, String>()
            withContext(Dispatchers.IO) {
                selected.take(200).map { item -> // Cap live pre-analysis preview batch to keep network polite
                    async {
                        semaphore.withPermit {
                            val res = adapterRegistry.resolve(item.url)
                            synchronized(titleUpdates) {
                                if (res.title.isNotBlank()) titleUpdates[item.index] = res.title
                                done++
                                _batchState.value = _batchState.value.copy(bulkAnalyzeCompleted = done)
                            }
                        }
                    }
                }.awaitAll()
            }
            val merged = _batchState.value.items.map { item ->
                titleUpdates[item.index]?.let { item.copy(title = it) } ?: item
            }
            _batchState.value = _batchState.value.copy(items = merged, isBulkAnalyzing = false)
            postBanner("Analyzed ${titleUpdates.size} selected URLs.")
        }
    }

    fun addSelectedBatchToQueue() {
        val selected = _batchState.value.items.filter { it.isSelected }
        if (selected.isEmpty()) {
            postBanner("No batch URLs selected.")
            return
        }
        viewModelScope.launch {
            val s = settings.value
            val destUri = _batchState.value.folderUri ?: s.defaultFolderUri
            val destDisplay = if (_batchState.value.folderUri != null) {
                _batchState.value.folderDisplay
            } else {
                s.defaultFolderDisplay
            }
            val now = System.currentTimeMillis()
            val entities = selected.mapIndexed { idx, item ->
                val q = if (!s.developerProEnabled && item.selectedQuality.requiresPro) {
                    VideoQuality.P1080
                } else {
                    item.selectedQuality
                }
                DownloadTaskEntity(
                    url = item.url,
                    normalizedUrl = item.normalizedUrl,
                    title = item.title,
                    sourceSite = item.sourceSite,
                    selectedQuality = q.name,
                    outputFormat = s.defaultFormat.name,
                    threadCount = s.threadConcurrency,
                    sortOrder = now + idx,
                    status = DownloadStatus.QUEUED.name,
                    destinationFolderUri = destUri,
                    destinationDisplay = destDisplay,
                )
            }
            repository.insertTasks(entities)
            coordinator.triggerScheduler()
            _batchState.value = BatchUiState(bulkQuality = _batchState.value.bulkQuality)
            _destination.value = AppDestination.QUEUE
            postBanner("Added ${entities.size} videos to download queue.")
        }
    }

    // History & Player
    fun setHistorySearch(q: String) {
        _historySearch.value = q
    }

    fun deleteHistoryEntry(id: Long) {
        viewModelScope.launch { repository.deleteHistoryEntry(id) }
    }

    fun openPlayerForTask(task: DownloadTaskEntity) {
        val path = task.localFilePath ?: return
        val res = if (task.verifiedWidth > 0 && task.verifiedHeight > 0) {
            "${task.verifiedWidth}x${task.verifiedHeight}"
        } else {
            task.qualityEnum.label
        }
        _playerMedia.value = PlayerMediaRequest(
            title = task.title,
            pathOrUri = path,
            resolution = res,
            format = task.formatEnum.ext.uppercase(),
        )
    }

    fun openPlayerForHistory(entry: HistoryEntryEntity) {
        _playerMedia.value = PlayerMediaRequest(
            title = entry.title,
            pathOrUri = entry.filePathOrUri,
            resolution = entry.resolution,
            format = entry.format,
        )
    }

    fun closePlayer() {
        _playerMedia.value = null
    }

    fun openOrShareMediaFile(pathOrUri: String) {
        runCatching {
            val uri = if (pathOrUri.startsWith("content://")) {
                Uri.parse(pathOrUri)
            } else {
                val file = File(pathOrUri)
                FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Open Video File").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            postBanner("Saved at: $pathOrUri")
        }
    }

    fun openUrlInBrowser(url: String) {
        if (!SecurityUtils.isValidWebUrl(url)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        }.onFailure {
            postBanner("No browser available to open URL.")
        }
    }

    // Supported Sites
    fun setSitesSearch(q: String) {
        _sitesSearch.value = q
    }

    fun setSitesCategory(cat: String) {
        _sitesCategory.value = cat
    }

    fun runSiteCompatibilityTest(site: SiteCompatibilityEntity) {
        viewModelScope.launch {
            _testingSiteKey.value = site.domainKey
            val probeUrl = site.sampleTestUrl
            val host = SecurityUtils.extractHost(probeUrl)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url(probeUrl).head().build()
                    app.okHttpClient.newCall(req).execute().use { resp ->
                        Pair(resp.code, resp.isSuccessful)
                    }
                }.getOrElse { ex ->
                    Pair(-1, false)
                }
            }
            val (code, ok) = result
            val msg = if (code > 0) {
                "HTTP $code from $host (${if (ok) "Reachable" else "Restricted/Challenge"})"
            } else {
                "Network probe failed or offline ($host)"
            }
            val nextStatus = when {
                ok && site.statusEnum == CompatibilityStatus.VERIFIED -> CompatibilityStatus.VERIFIED
                code in setOf(200, 206, 301, 302, 403, 405) -> site.statusEnum
                else -> site.statusEnum
            }
            repository.updateSiteTestResult(site.domainKey, nextStatus, msg)
            _testingSiteKey.value = null
            postBanner("${site.displayName}: $msg")
        }
    }

    // Settings & Cookie Vault
    fun updateDefaultFolder(uri: Uri?, display: String) {
        viewModelScope.launch {
            prefsRepo.updateFolder(uri?.toString(), display)
            _storageStatus.value = storageManager.checkDestinationStatus(uri?.toString())
        }
    }

    fun updateDefaultQuality(q: VideoQuality) = viewModelScope.launch { prefsRepo.updateQuality(q) }
    fun updateDefaultFormat(f: OutputFormat) = viewModelScope.launch { prefsRepo.updateFormat(f) }
    fun updateMaxSimultaneous(n: Int) = viewModelScope.launch {
        prefsRepo.updateMaxSimultaneous(n)
        coordinator.triggerScheduler()
    }
    fun updateThreadConcurrency(n: Int) = viewModelScope.launch { prefsRepo.updateThreadConcurrency(n) }
    fun updateSpeedLimitKbps(kbps: Int) = viewModelScope.launch { prefsRepo.updateSpeedLimitKbps(kbps) }
    fun updateAutoRetries(n: Int) = viewModelScope.launch { prefsRepo.updateAutoRetryCount(n) }
    fun updateSchedule(enabled: Boolean, start: Int, end: Int) =
        viewModelScope.launch { prefsRepo.updateSchedule(enabled, start, end) }
    fun updateNotifications(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateNotifications(enabled) }
    fun updateClipboardMonitor(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateClipboardMonitor(enabled) }
    fun updateAnimationsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateAnimationsEnabled(enabled) }
    fun updateBackgroundService(enabled: Boolean) = viewModelScope.launch { prefsRepo.updateBackgroundService(enabled) }
    fun setDeveloperProMode(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setDeveloperProMode(enabled)
        postBanner(if (enabled) "Developer Pro Mode activated (2K/4K/8K & diagnostics unlocked)." else "Switched to Normal User Mode (1080p cap).")
    }

    fun saveSiteCookie(domainKey: String, cookie: String) {
        cookieVault.saveSiteCookie(domainKey, cookie)
        postBanner(if (cookie.isBlank()) "Cleared saved session cookie for $domainKey." else "Saved encrypted session cookie for $domainKey.")
    }

    fun hasSiteCookie(domainKey: String): Boolean = cookieVault.hasSiteCookie(domainKey)

    fun clearAppCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = storageManager.clearCacheBytes()
            withContext(Dispatchers.Main) {
                Toast.makeText(app, "Cleared ${DownloadCoordinator.formatBytes(freed)} cache.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch { repository.clearLogs() }
    }

    fun exportHistoryCsvToUri(destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val entries = repository.getHistoryOnce()
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            val csv = buildString {
                appendLine("Title,SourceSite,Resolution,Format,SizeBytes,Verified,CompletedAt,Location")
                entries.forEach { e ->
                    val safeTitle = e.title.replace("\"", "\"\"")
                    val date = fmt.format(Date(e.completedAt))
                    appendLine("\"$safeTitle\",\"${e.sourceSite}\",\"${e.resolution}\",\"${e.format}\",${e.fileSizeBytes},${e.verified},\"$date\",\"${e.filePathOrUri}\"")
                }
            }
            app.contentResolver.openOutputStream(destUri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            postBanner("Exported ${entries.size} history entries to CSV.")
        }
    }

    fun exportDiagnosticReportToUri(destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val recentLogs = repository.getRecentLogsOnce()
            val s = settings.value
            val st = storageStatus.value
            val report = buildString {
                appendLine("=== Universal HD Video Downloader Pro - Diagnostic Report ===")
                appendLine("App Version: 1.0.0 Pro")
                appendLine("Mode: ${s.appMode.label}")
                appendLine("Android SDK: ${android.os.Build.VERSION.SDK_INT} (${android.os.Build.MODEL})")
                appendLine("Storage: ${st.displayLabel} | Writable=${st.isWritable} | Free=${DownloadCoordinator.formatBytes(st.freeBytes)}")
                appendLine("Settings: MaxConcurrent=${s.maxSimultaneousDownloads}, Threads=${s.threadConcurrency}, SpeedLimit=${s.speedLimitKbps} KB/s")
                appendLine()
                appendLine("=== Recent Sanitized Logs (${recentLogs.size}) ===")
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                recentLogs.forEach { l ->
                    appendLine("[${fmt.format(Date(l.timestamp))}] [${l.level}] [${l.source}] ${SecurityUtils.redactSensitive(l.message)}")
                }
            }
            app.contentResolver.openOutputStream(destUri)?.use { it.write(report.toByteArray(Charsets.UTF_8)) }
            postBanner("Diagnostic report exported (sensitive tokens redacted).")
        }
    }
}
