package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppDestination
import com.example.ui.components.AppSidebar
import com.example.ui.components.BottomStatusBar
import com.example.ui.components.icon
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.BatchDownloadScreen
import com.example.ui.screens.DownloaderScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MediaPlayerOverlay
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SupportedSitesScreen
import com.example.ui.theme.AppBackground
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.PrimaryPurple
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PurpleTint
import com.example.ui.theme.SecondaryPurple
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SidebarBackground
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.UniversalDownloaderTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            UniversalDownloaderTheme(animationsEnabled = settings.animationsEnabled) {
                UniversalDownloaderRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                viewModel.updateUrlInput(shared)
                viewModel.navigateTo(AppDestination.DOWNLOADER)
            }
        }
    }
}

@Composable
fun UniversalDownloaderRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val filteredQueueTasks by viewModel.filteredQueueTasks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val sites by viewModel.sites.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val totalSpeedBps by viewModel.totalSpeedBps.collectAsStateWithLifecycle()
    val activeCount by viewModel.activeCount.collectAsStateWithLifecycle()
    val storageStatus by viewModel.storageStatus.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val sharePassword by viewModel.sharePasswordInput.collectAsStateWithLifecycle()
    val selectedQuality by viewModel.selectedQuality.collectAsStateWithLifecycle()
    val selectedFormat by viewModel.selectedFormat.collectAsStateWithLifecycle()
    val selectedThreads by viewModel.selectedThreads.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzingUrl.collectAsStateWithLifecycle()
    val analyzedPreview by viewModel.analyzedPreview.collectAsStateWithLifecycle()
    val batchState by viewModel.batchState.collectAsStateWithLifecycle()
    val queueFilter by viewModel.queueFilter.collectAsStateWithLifecycle()
    val queueSearch by viewModel.queueSearch.collectAsStateWithLifecycle()
    val selectedQueueIds by viewModel.selectedQueueIds.collectAsStateWithLifecycle()
    val historySearch by viewModel.historySearch.collectAsStateWithLifecycle()
    val sitesSearch by viewModel.sitesSearch.collectAsStateWithLifecycle()
    val sitesCategory by viewModel.sitesCategory.collectAsStateWithLifecycle()
    val testingSiteKey by viewModel.testingSiteKey.collectAsStateWithLifecycle()
    val playerMedia by viewModel.playerMedia.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    // Request POST_NOTIFICATIONS at runtime on Android 13+ when notifications are enabled
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(settings.notificationsEnabled) {
        if (settings.notificationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Auto-dismiss fade-in notification banner
    LaunchedEffect(bannerMessage) {
        if (bannerMessage != null) {
            delay(4000L)
            viewModel.dismissBanner()
        }
    }

    if (destination != AppDestination.DOWNLOADER && playerMedia == null) {
        BackHandler {
            viewModel.navigateTo(AppDestination.DOWNLOADER)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp

            if (isExpanded) {
                // Desktop-faithful persistent left Sidebar + Main Content + Bottom Status Bar
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AppSidebar(
                            current = destination,
                            isDeveloperPro = settings.developerProEnabled,
                            activeCount = activeCount,
                            onSelect = viewModel::navigateTo,
                            onProCardClick = { viewModel.navigateTo(AppDestination.SETTINGS) },
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            DestinationContent(
                                destination = destination,
                                viewModel = viewModel,
                                tasks = tasks,
                                filteredQueueTasks = filteredQueueTasks,
                                history = history,
                                logs = logs,
                                sites = sites,
                                settings = settings,
                                storageStatus = storageStatus,
                                urlInput = urlInput,
                                sharePassword = sharePassword,
                                selectedQuality = selectedQuality,
                                selectedFormat = selectedFormat,
                                selectedThreads = selectedThreads,
                                isAnalyzing = isAnalyzing,
                                analyzedPreview = analyzedPreview,
                                batchState = batchState,
                                queueFilter = queueFilter,
                                queueSearch = queueSearch,
                                selectedQueueIds = selectedQueueIds,
                                historySearch = historySearch,
                                sitesSearch = sitesSearch,
                                sitesCategory = sitesCategory,
                                testingSiteKey = testingSiteKey,
                            )
                        }
                    }
                    BottomStatusBar(
                        activeCount = activeCount,
                        totalSpeedBps = totalSpeedBps,
                        storageStatus = storageStatus,
                        isDeveloperPro = settings.developerProEnabled,
                        applyNavPadding = true,
                    )
                }
            } else {
                // Compact Mobile Shell: Collapsible Drawer for all 7 pages + Top App Bar + Status Bar + Primary Bottom Nav
                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = SidebarBackground,
                            modifier = Modifier.width(248.dp),
                        ) {
                            AppSidebar(
                                current = destination,
                                isDeveloperPro = settings.developerProEnabled,
                                activeCount = activeCount,
                                onSelect = {
                                    viewModel.navigateTo(it)
                                    scope.launch { drawerState.close() }
                                },
                                onProCardClick = {
                                    viewModel.navigateTo(AppDestination.SETTINGS)
                                    scope.launch { drawerState.close() }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                ) {
                    Scaffold(
                        containerColor = AppBackground,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            Surface(
                                color = SidebarBackground,
                                border = BorderStroke(1.dp, SubtleBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { scope.launch { drawerState.open() } },
                                            modifier = Modifier.testTag("open_drawer_button"),
                                        ) {
                                            Icon(Icons.Default.Menu, contentDescription = "Open navigation menu", tint = PrimaryText)
                                        }
                                        Column {
                                            Text(
                                                text = "Universal HD Video Downloader Pro",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = PrimaryText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = destination.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SecondaryPurple,
                                            )
                                        }
                                    }
                                    Surface(
                                        color = PurpleTint,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, PrimaryPurple.copy(alpha = 0.6f)),
                                    ) {
                                        Text(
                                            text = if (settings.developerProEnabled) "PRO" else "1080p",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SecondaryPurple,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            Column(modifier = Modifier.fillMaxWidth().background(SidebarBackground)) {
                                BottomStatusBar(
                                    activeCount = activeCount,
                                    totalSpeedBps = totalSpeedBps,
                                    storageStatus = storageStatus,
                                    isDeveloperPro = settings.developerProEnabled,
                                    applyNavPadding = false,
                                )
                                val compactTabs = listOf(
                                    AppDestination.DOWNLOADER,
                                    AppDestination.BATCH,
                                    AppDestination.QUEUE,
                                    AppDestination.HISTORY,
                                    AppDestination.SETTINGS,
                                )
                                NavigationBar(
                                    containerColor = SidebarBackground,
                                    modifier = Modifier.navigationBarsPadding(),
                                ) {
                                    compactTabs.forEach { tab ->
                                        val selected = destination == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { viewModel.navigateTo(tab) },
                                            icon = { Icon(tab.icon(), contentDescription = tab.label, modifier = Modifier.size(20.dp)) },
                                            label = {
                                                Text(
                                                    text = if (tab == AppDestination.BATCH) "Batch" else tab.label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = SecondaryPurple,
                                                selectedTextColor = PrimaryText,
                                                indicatorColor = PurpleTint,
                                                unselectedIconColor = SecondaryText,
                                                unselectedTextColor = SecondaryText,
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            DestinationContent(
                                destination = destination,
                                viewModel = viewModel,
                                tasks = tasks,
                                filteredQueueTasks = filteredQueueTasks,
                                history = history,
                                logs = logs,
                                sites = sites,
                                settings = settings,
                                storageStatus = storageStatus,
                                urlInput = urlInput,
                                sharePassword = sharePassword,
                                selectedQuality = selectedQuality,
                                selectedFormat = selectedFormat,
                                selectedThreads = selectedThreads,
                                isAnalyzing = isAnalyzing,
                                analyzedPreview = analyzedPreview,
                                batchState = batchState,
                                queueFilter = queueFilter,
                                queueSearch = queueSearch,
                                selectedQueueIds = selectedQueueIds,
                                historySearch = historySearch,
                                sitesSearch = sitesSearch,
                                sitesCategory = sitesCategory,
                                testingSiteKey = testingSiteKey,
                            )
                        }
                    }
                }
            }
        }

        // Fade-in Toast Notification Banner
        AnimatedVisibility(
            visible = bannerMessage != null,
            enter = fadeIn(tween(if (settings.animationsEnabled) 180 else 0)),
            exit = fadeOut(tween(if (settings.animationsEnabled) 160 else 0)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 16.dp, end = 16.dp),
        ) {
            Surface(
                color = ElevatedPanel,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, PrimaryPurple),
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = bannerMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = PrimaryText,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = viewModel::dismissBanner) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss notification", tint = SecondaryText, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Built-in Media3 Video Player Overlay
        playerMedia?.let { mediaReq ->
            MediaPlayerOverlay(
                media = mediaReq,
                onClose = viewModel::closePlayer,
                onOpenLocation = viewModel::openOrShareMediaFile,
            )
        }
    }
}

@Composable
private fun DestinationContent(
    destination: AppDestination,
    viewModel: MainViewModel,
    tasks: List<com.example.data.db.DownloadTaskEntity>,
    filteredQueueTasks: List<com.example.data.db.DownloadTaskEntity>,
    history: List<com.example.data.db.HistoryEntryEntity>,
    logs: List<com.example.data.db.DiagnosticLogEntity>,
    sites: List<com.example.data.db.SiteCompatibilityEntity>,
    settings: com.example.data.prefs.UserSettings,
    storageStatus: com.example.engine.StorageStatus,
    urlInput: String,
    sharePassword: String,
    selectedQuality: com.example.model.VideoQuality,
    selectedFormat: com.example.model.OutputFormat,
    selectedThreads: Int,
    isAnalyzing: Boolean,
    analyzedPreview: com.example.adapters.SiteResolutionResult?,
    batchState: com.example.ui.viewmodel.BatchUiState,
    queueFilter: com.example.ui.viewmodel.QueueFilter,
    queueSearch: String,
    selectedQueueIds: Set<Long>,
    historySearch: String,
    sitesSearch: String,
    sitesCategory: String,
    testingSiteKey: String?,
) {
    val dur = if (settings.animationsEnabled) 180 else 0
    AnimatedContent(
        targetState = destination,
        transitionSpec = { fadeIn(tween(dur)) togetherWith fadeOut(tween(dur)) },
        label = "page_transition",
    ) { page ->
        when (page) {
            AppDestination.DOWNLOADER -> DownloaderScreen(
                urlInput = urlInput,
                sharePassword = sharePassword,
                selectedQuality = selectedQuality,
                selectedFormat = selectedFormat,
                selectedThreads = selectedThreads,
                isAnalyzing = isAnalyzing,
                analyzedPreview = analyzedPreview,
                tasks = tasks,
                settings = settings,
                onUrlChange = viewModel::updateUrlInput,
                onSharePasswordChange = viewModel::updateSharePassword,
                onSelectQuality = viewModel::selectQuality,
                onSelectFormat = viewModel::selectFormat,
                onSelectThreads = viewModel::selectThreads,
                onAnalyze = viewModel::analyzeUrlInput,
                onAddToQueue = viewModel::addUrlsToQueue,
                onImportUrlsFromFile = { uri ->
                    viewModel.importBatchFile(uri)
                    viewModel.navigateTo(AppDestination.BATCH)
                },
                onStartAll = viewModel::startAll,
                onPauseAll = viewModel::pauseAll,
                onClearCompleted = viewModel::clearCompleted,
                onStartTask = viewModel::startTask,
                onPauseTask = viewModel::pauseTask,
                onRetryTask = viewModel::retryTask,
                onCancelTask = viewModel::cancelTask,
                onPlayTask = viewModel::openPlayerForTask,
                onOpenLocation = viewModel::openOrShareMediaFile,
                onRemoveTask = viewModel::removeTask,
                onOpenBrowser = viewModel::openUrlInBrowser,
            )
            AppDestination.BATCH -> BatchDownloadScreen(
                state = batchState,
                settings = settings,
                onRawTextChange = viewModel::updateBatchText,
                onParseText = viewModel::parseBatchText,
                onImportFile = viewModel::importBatchFile,
                onToggleItem = viewModel::toggleBatchItemSelected,
                onSelectAll = viewModel::setAllBatchSelected,
                onSetItemQuality = viewModel::setBatchItemQuality,
                onSetBulkQuality = viewModel::setBatchBulkQuality,
                onSetBatchFolder = viewModel::setBatchFolder,
                onBulkAnalyze = viewModel::runBulkBatchMetadataAnalysis,
                onAddSelectedToQueue = viewModel::addSelectedBatchToQueue,
            )
            AppDestination.QUEUE -> QueueScreen(
                tasks = filteredQueueTasks,
                activeFilter = queueFilter,
                searchQuery = queueSearch,
                selectedIds = selectedQueueIds,
                onFilterChange = viewModel::setQueueFilter,
                onSearchChange = viewModel::setQueueSearch,
                onToggleSelect = viewModel::toggleQueueSelection,
                onSelectAll = viewModel::selectAllFilteredQueue,
                onClearSelection = viewModel::clearQueueSelection,
                onBulkPause = viewModel::bulkPauseSelected,
                onBulkRetry = viewModel::bulkRetrySelected,
                onBulkDelete = viewModel::bulkDeleteSelected,
                onRetryAllFailed = viewModel::retryAllFailed,
                onSetPriority = viewModel::setTaskPriority,
                onMoveOrder = viewModel::moveTaskOrder,
                onStartTask = viewModel::startTask,
                onPauseTask = viewModel::pauseTask,
                onRetryTask = viewModel::retryTask,
                onCancelTask = viewModel::cancelTask,
                onPlayTask = viewModel::openPlayerForTask,
                onOpenLocation = viewModel::openOrShareMediaFile,
                onRemoveTask = viewModel::removeTask,
                onOpenBrowser = viewModel::openUrlInBrowser,
            )
            AppDestination.HISTORY -> HistoryScreen(
                entries = history,
                searchQuery = historySearch,
                onSearchChange = viewModel::setHistorySearch,
                onPlayEntry = viewModel::openPlayerForHistory,
                onOpenLocation = viewModel::openOrShareMediaFile,
                onDeleteEntry = viewModel::deleteHistoryEntry,
                onExportCsv = viewModel::exportHistoryCsvToUri,
            )
            AppDestination.SUPPORTED_SITES -> SupportedSitesScreen(
                sites = sites,
                searchQuery = sitesSearch,
                categoryFilter = sitesCategory,
                testingSiteKey = testingSiteKey,
                onSearchChange = viewModel::setSitesSearch,
                onCategoryChange = viewModel::setSitesCategory,
                onTestSite = viewModel::runSiteCompatibilityTest,
                onOpenSampleInBrowser = viewModel::openUrlInBrowser,
            )
            AppDestination.SETTINGS -> SettingsScreen(
                settings = settings,
                storageStatus = storageStatus,
                hasTeraBoxCookie = viewModel.hasSiteCookie("terabox"),
                hasDiskWalaCookie = viewModel.hasSiteCookie("diskwala"),
                onFolderPicked = viewModel::updateDefaultFolder,
                onDefaultQualityChange = viewModel::updateDefaultQuality,
                onDefaultFormatChange = viewModel::updateDefaultFormat,
                onMaxSimultaneousChange = viewModel::updateMaxSimultaneous,
                onThreadConcurrencyChange = viewModel::updateThreadConcurrency,
                onSpeedLimitChange = viewModel::updateSpeedLimitKbps,
                onAutoRetriesChange = viewModel::updateAutoRetries,
                onScheduleChange = viewModel::updateSchedule,
                onNotificationsChange = viewModel::updateNotifications,
                onClipboardMonitorChange = viewModel::updateClipboardMonitor,
                onAnimationsChange = viewModel::updateAnimationsEnabled,
                onBackgroundServiceChange = viewModel::updateBackgroundService,
                onDeveloperProChange = viewModel::setDeveloperProMode,
                onSaveSiteCookie = viewModel::saveSiteCookie,
                onClearCache = viewModel::clearAppCache,
            )
            AppDestination.ABOUT -> AboutScreen(
                settings = settings,
                storageStatus = storageStatus,
                logs = logs,
                onClearLogs = viewModel::clearDiagnosticLogs,
                onExportDiagnostics = viewModel::exportDiagnosticReportToUri,
            )
        }
    }
}
