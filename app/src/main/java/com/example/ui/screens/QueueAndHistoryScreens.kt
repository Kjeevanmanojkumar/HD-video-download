package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.DownloadTaskEntity
import com.example.data.db.HistoryEntryEntity
import com.example.engine.DownloadCoordinator
import com.example.model.DownloadPriority
import com.example.ui.components.DownloadTaskCard
import com.example.ui.components.formatDuration
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.InputBackground
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.MutedText
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.PrimaryPurple
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PurpleTint
import com.example.ui.theme.SecondaryPurple
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.QueueFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QueueScreen(
    tasks: List<DownloadTaskEntity>,
    activeFilter: QueueFilter,
    searchQuery: String,
    selectedIds: Set<Long>,
    onFilterChange: (QueueFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectAll: (List<Long>) -> Unit,
    onClearSelection: () -> Unit,
    onBulkPause: () -> Unit,
    onBulkRetry: () -> Unit,
    onBulkDelete: () -> Unit,
    onRetryAllFailed: () -> Unit,
    onSetPriority: (DownloadTaskEntity, DownloadPriority) -> Unit,
    onMoveOrder: (DownloadTaskEntity, Boolean) -> Unit,
    onStartTask: (Long) -> Unit,
    onPauseTask: (Long) -> Unit,
    onRetryTask: (Long) -> Unit,
    onCancelTask: (Long) -> Unit,
    onPlayTask: (DownloadTaskEntity) -> Unit,
    onOpenLocation: (String) -> Unit,
    onRemoveTask: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Queue Manager", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                    Text("${tasks.size} matching items", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
                OutlinedButton(
                    onClick = onRetryAllFailed,
                    border = BorderStroke(1.dp, BorderColor),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("retry_all_failed_btn"),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Retry Failed", tint = SecondaryPurple, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Retry Failed", color = PrimaryText)
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search queue by title, host, or URL...", color = MutedText) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search queue", tint = SecondaryText) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = InputBackground,
                    unfocusedContainerColor = InputBackground,
                    focusedBorderColor = PrimaryPurple,
                    unfocusedBorderColor = BorderColor,
                    focusedTextColor = PrimaryText,
                    unfocusedTextColor = PrimaryText,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("queue_search_input"),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QueueFilter.entries) { filter ->
                    val selected = filter == activeFilter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PurpleTint,
                            selectedLabelColor = PrimaryText,
                            containerColor = PanelBackground,
                            labelColor = SecondaryText,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = BorderColor,
                            selectedBorderColor = PrimaryPurple,
                        ),
                        modifier = Modifier.testTag("queue_filter_${filter.name.lowercase()}"),
                    )
                }
            }
        }

        if (selectedIds.isNotEmpty()) {
            item {
                Surface(
                    color = PurpleTint,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PrimaryPurple),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${selectedIds.size} selected", style = MaterialTheme.typography.titleSmall, color = PrimaryText)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { onSelectAll(tasks.map { it.id }) }) { Text("All", color = SecondaryPurple) }
                            TextButton(onClick = onBulkPause) { Text("Pause", color = PrimaryText) }
                            TextButton(onClick = onBulkRetry) { Text("Retry", color = SuccessGreen) }
                            TextButton(onClick = onBulkDelete) { Text("Delete", color = ErrorRed) }
                            TextButton(onClick = onClearSelection) { Text("Clear", color = SecondaryText) }
                        }
                    }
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
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No downloads match this filter.", color = SecondaryText)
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
                    leadingContent = {
                        Checkbox(
                            checked = task.id in selectedIds,
                            onCheckedChange = { onToggleSelect(task.id) },
                            colors = CheckboxDefaults.colors(checkedColor = PrimaryPurple),
                        )
                    },
                    extraControls = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Priority:", style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                            DownloadPriority.entries.forEach { p ->
                                FilterChip(
                                    selected = task.priorityEnum == p,
                                    onClick = { onSetPriority(task, p) },
                                    label = { Text(p.label, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onMoveOrder(task, true) }) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", tint = SecondaryText, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onMoveOrder(task, false) }) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", tint = SecondaryText, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun HistoryScreen(
    entries: List<HistoryEntryEntity>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onPlayEntry: (HistoryEntryEntity) -> Unit,
    onOpenLocation: (String) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onExportCsv: (Uri) -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) onExportCsv(uri) }

    val q = searchQuery.trim().lowercase()
    val filtered = entries.filter {
        q.isEmpty() || it.title.lowercase().contains(q) || it.sourceSite.lowercase().contains(q)
    }
    val dateFmt = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Download History", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                    Text("${filtered.size} verified completed downloads", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                }
                Button(
                    onClick = { exportLauncher.launch("download_history.csv") },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("export_history_btn"),
                ) {
                    Text("Export CSV")
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search completed history...", color = MutedText) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search history", tint = SecondaryText) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = InputBackground,
                    unfocusedContainerColor = InputBackground,
                    focusedBorderColor = PrimaryPurple,
                    unfocusedBorderColor = BorderColor,
                    focusedTextColor = PrimaryText,
                    unfocusedTextColor = PrimaryText,
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("history_search_input"),
            )
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Default.DownloadDone, contentDescription = "No history", tint = MutedText, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No completed downloads yet.", color = SecondaryText)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 78.dp, height = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(InputBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!entry.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = entry.thumbnailUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                            } else {
                                Icon(Icons.Default.VideoFile, contentDescription = "Video", tint = SuccessGreen)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = PrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${entry.sourceSite} • ${entry.resolution} • ${entry.format} • ${DownloadCoordinator.formatBytes(entry.fileSizeBytes)}",
                                style = MonoMetricStyle,
                                color = SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${dateFmt.format(Date(entry.completedAt))}${if (entry.durationMs > 0) " • ${formatDuration(entry.durationMs)}" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
                            )
                        }
                        IconButton(onClick = { onPlayEntry(entry) }, modifier = Modifier.testTag("history_play_${entry.id}")) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play video", tint = SuccessGreen)
                        }
                        IconButton(onClick = { onOpenLocation(entry.filePathOrUri) }, modifier = Modifier.testTag("history_open_${entry.id}")) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Open file location", tint = SecondaryText)
                        }
                        IconButton(onClick = { onDeleteEntry(entry.id) }, modifier = Modifier.testTag("history_delete_${entry.id}")) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove history entry", tint = MutedText)
                        }
                    }
                }
            }
        }
    }
}
