package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.adapters.ResolutionStatus
import com.example.adapters.SiteResolutionResult
import com.example.data.db.DownloadTaskEntity
import com.example.data.prefs.UserSettings
import com.example.engine.DownloadCoordinator
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.ui.components.CompactDropdownSelector
import com.example.ui.components.DownloadTaskCard
import com.example.ui.components.formatDuration
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.InputBackground
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.MutedText
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.PrimaryPurple
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryPurple
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen

@Composable
fun DownloaderScreen(
    urlInput: String,
    sharePassword: String,
    selectedQuality: VideoQuality,
    selectedFormat: OutputFormat,
    selectedThreads: Int,
    isAnalyzing: Boolean,
    analyzedPreview: SiteResolutionResult?,
    tasks: List<DownloadTaskEntity>,
    settings: UserSettings,
    onUrlChange: (String) -> Unit,
    onSharePasswordChange: (String) -> Unit,
    onSelectQuality: (VideoQuality) -> Unit,
    onSelectFormat: (OutputFormat) -> Unit,
    onSelectThreads: (Int) -> Unit,
    onAnalyze: () -> Unit,
    onAddToQueue: (Boolean) -> Unit,
    onImportUrlsFromFile: (Uri) -> Unit,
    onStartAll: () -> Unit,
    onPauseAll: () -> Unit,
    onClearCompleted: () -> Unit,
    onStartTask: (Long) -> Unit,
    onPauseTask: (Long) -> Unit,
    onRetryTask: (Long) -> Unit,
    onCancelTask: (Long) -> Unit,
    onPlayTask: (DownloadTaskEntity) -> Unit,
    onOpenLocation: (String) -> Unit,
    onRemoveTask: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
) {
    val context = LocalContext.current
    val animEnabled = LocalAnimationsEnabled.current
    var showPasscodeField by remember { mutableStateOf(false) }

    val fileImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportUrlsFromFile(uri)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("downloader_list"),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header + Batch Queue Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Downloader",
                        style = MaterialTheme.typography.headlineMedium,
                        color = PrimaryText,
                    )
                    Text(
                        text = "Paste single or multiple video URLs, choose quality, and download.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )
                }
            }
        }

        // URL Input & Selectors Panel
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = onUrlChange,
                        placeholder = {
                            Text(
                                "Paste video URL(s) here (one per line for multiple URLs)...",
                                color = MutedText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        minLines = 2,
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = InputBackground,
                            unfocusedContainerColor = InputBackground,
                            focusedBorderColor = PrimaryPurple,
                            unfocusedBorderColor = BorderColor,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("downloader_url_input"),
                    )

                    // Quick input utilities
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                if (clip.isNotBlank()) {
                                    val next = if (urlInput.isBlank()) clip else "$urlInput\n$clip"
                                    onUrlChange(next)
                                }
                            },
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("paste_clipboard_button"),
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste from clipboard", modifier = Modifier.size(16.dp), tint = SecondaryText)
                            Spacer(Modifier.width(6.dp))
                            Text("Paste", color = PrimaryText, style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = { fileImportLauncher.launch(arrayOf("text/plain", "text/csv", "*/*")) },
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("import_file_button"),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = "Import file", modifier = Modifier.size(16.dp), tint = SecondaryText)
                            Spacer(Modifier.width(6.dp))
                            Text("Import", color = PrimaryText, style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = { showPasscodeField = !showPasscodeField },
                            border = BorderStroke(1.dp, if (showPasscodeField) PrimaryPurple else BorderColor),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("toggle_passcode_button"),
                        ) {
                            Icon(Icons.Default.Key, contentDescription = "Share password", modifier = Modifier.size(16.dp), tint = SecondaryPurple)
                            Spacer(Modifier.width(6.dp))
                            Text("Code", color = PrimaryText, style = MaterialTheme.typography.labelLarge)
                        }

                        Spacer(Modifier.weight(1f))

                        Button(
                            onClick = onAnalyze,
                            enabled = !isAnalyzing && urlInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = InputBackground, contentColor = SecondaryPurple),
                            border = BorderStroke(1.dp, PrimaryPurple.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("analyze_url_button"),
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = SecondaryPurple,
                                )
                            } else {
                                Icon(Icons.Default.Search, contentDescription = "Analyze URL", modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Analyze", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    AnimatedVisibility(visible = showPasscodeField) {
                        OutlinedTextField(
                            value = sharePassword,
                            onValueChange = onSharePasswordChange,
                            label = { Text("Optional Share Extraction Password (e.g. TeraBox)", color = SecondaryText) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = InputBackground,
                                unfocusedContainerColor = InputBackground,
                                focusedBorderColor = PrimaryPurple,
                                unfocusedBorderColor = BorderColor,
                                focusedTextColor = PrimaryText,
                                unfocusedTextColor = PrimaryText,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Quality, Format, Thread Selectors
                    val availableQualities = if (analyzedPreview != null && analyzedPreview.options.isNotEmpty()) {
                        val detected = analyzedPreview.options.map { it.quality }.distinct()
                        (detected + listOf(VideoQuality.BEST, VideoQuality.AUDIO_ONLY))
                            .distinct()
                            .filter { settings.developerProEnabled || !it.requiresPro }
                    } else {
                        VideoQuality.availableForMode(settings.developerProEnabled)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactDropdownSelector(
                            label = if (settings.developerProEnabled) "Quality (Pro)" else "Quality (1080p cap)",
                            selectedText = selectedQuality.label,
                            options = availableQualities,
                            optionLabel = { q -> if (q.requiresPro) "${q.label} ★" else q.label },
                            onSelect = onSelectQuality,
                            testTag = "quality_selector",
                            modifier = Modifier.weight(1.3f),
                        )
                        CompactDropdownSelector(
                            label = "Format",
                            selectedText = selectedFormat.ext.uppercase(),
                            options = OutputFormat.entries,
                            optionLabel = { it.ext.uppercase() },
                            onSelect = onSelectFormat,
                            testTag = "format_selector",
                            modifier = Modifier.weight(0.9f),
                        )
                        CompactDropdownSelector(
                            label = "Threads",
                            selectedText = "$selectedThreads",
                            options = listOf(1, 2, 4, 8, 12, 16),
                            optionLabel = { "$it threads" },
                            onSelect = onSelectThreads,
                            testTag = "thread_selector",
                            modifier = Modifier.weight(0.9f),
                        )
                    }

                    // Primary Add to Queue + Queue Toolbar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onAddToQueue(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_and_download_button"),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download Now", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download Now", style = MaterialTheme.typography.labelLarge)
                        }

                        OutlinedButton(
                            onClick = { onAddToQueue(false) },
                            border = BorderStroke(1.dp, PrimaryPurple),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_to_queue_button"),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add to Queue", tint = SecondaryPurple, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Queue", color = PrimaryText, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Analyzed URL Preview Card
        item {
            AnimatedVisibility(
                visible = analyzedPreview != null,
                enter = fadeIn(tween(if (animEnabled) 180 else 0)),
                exit = fadeOut(tween(if (animEnabled) 150 else 0)),
            ) {
                analyzedPreview?.let { res ->
                    Surface(
                        color = PanelBackground,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (res.status == ResolutionStatus.RESOLVED) SuccessGreen.copy(alpha = 0.6f)
                            else ErrorRed.copy(alpha = 0.6f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!res.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = res.thumbnailUrl,
                                    contentDescription = res.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 48.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PrimaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val metaLine = buildString {
                                    append(res.adapterName)
                                    append(" • ")
                                    append(res.sourceSite)
                                    if (res.durationMs > 0L) append(" • ${formatDuration(res.durationMs)}")
                                    val firstSize = res.options.firstOrNull()?.estimatedSizeBytes ?: 0L
                                    if (firstSize > 0L) append(" • ${DownloadCoordinator.formatBytes(firstSize)}")
                                }
                                Text(text = metaLine, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                                if (res.errorMessage != null) {
                                    Text(text = res.errorMessage, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                                }
                            }
                            if (res.requiresBrowserFallback) {
                                TextButton(onClick = { onOpenBrowser(urlInput.lines().firstOrNull().orEmpty()) }) {
                                    Text("Browser", color = SecondaryPurple)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Queue Action Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Live Queue (${tasks.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = PrimaryText,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onStartAll,
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("start_all_button"),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Start All", tint = SuccessGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Start All", color = PrimaryText, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onPauseAll,
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("pause_all_button"),
                ) {
                    Icon(Icons.Default.Pause, contentDescription = "Pause All", tint = SecondaryText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pause All", color = PrimaryText, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onClearCompleted,
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("clear_completed_button"),
                ) {
                    Icon(Icons.Default.ClearAll, contentDescription = "Clear Completed", tint = SecondaryText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear", color = PrimaryText, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (tasks.isEmpty()) {
            item {
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = "Empty queue",
                                tint = MutedText,
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Queue is empty",
                                style = MaterialTheme.typography.titleMedium,
                                color = PrimaryText,
                            )
                            Text(
                                text = "Paste a direct MP4, HLS (.m3u8), DASH (.mpd), Archive, Drive, Dropbox, TeraBox, or DiskWala URL above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SecondaryText,
                            )
                        }
                    }
                }
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                DownloadTaskCard(
                    task = task,
                    onStartOrResume = { onStartTask(task.id) },
                    onPause = { onPauseTask(task.id) },
                    onRetry = { onRetryTask(task.id) },
                    onCancel = { onCancelTask(task.id) },
                    onPlay = { onPlayTask(task) },
                    onOpenLocation = { task.localFilePath?.let(onOpenLocation) },
                    onRemove = { onRemoveTask(task.id) },
                    onOpenBrowser = { onOpenBrowser(task.url) },
                )
            }
        }
    }
}
