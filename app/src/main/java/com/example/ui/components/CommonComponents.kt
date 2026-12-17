package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.db.DownloadTaskEntity
import com.example.engine.DownloadCoordinator
import com.example.engine.StorageStatus
import com.example.model.AppDestination
import com.example.model.DownloadStatus
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorTint
import com.example.ui.theme.InfoBlue
import com.example.ui.theme.InputBackground
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.MutedText
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.PrimaryPurple
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.PurpleTint
import com.example.ui.theme.SecondaryPurple
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SidebarBackground
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessTint
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningTint

fun AppDestination.icon(): ImageVector = when (this) {
    AppDestination.DOWNLOADER -> Icons.Default.Download
    AppDestination.BATCH -> Icons.Default.Layers
    AppDestination.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    AppDestination.HISTORY -> Icons.Default.History
    AppDestination.SUPPORTED_SITES -> Icons.Default.Language
    AppDestination.SETTINGS -> Icons.Default.Settings
    AppDestination.ABOUT -> Icons.Default.Info
}

@Composable
fun AppSidebar(
    current: AppDestination,
    isDeveloperPro: Boolean,
    activeCount: Int,
    onSelect: (AppDestination) -> Unit,
    onProCardClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val animEnabled = LocalAnimationsEnabled.current
    Column(
        modifier = modifier
            .width(228.dp)
            .fillMaxHeight()
            .background(SidebarBackground)
            .border(width = 1.dp, color = SubtleBorder)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        // Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(PrimaryPurple),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Universal HD Video Downloader Pro",
                    tint = PrimaryText,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "HD Video Pro",
                    style = MaterialTheme.typography.titleMedium,
                    color = PrimaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "v1.0.0 Pro Engine",
                    style = MaterialTheme.typography.labelSmall,
                    color = SecondaryText,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        AppDestination.entries.forEach { dest ->
            val selected = dest == current
            val bgColor by animateColorAsState(
                targetValue = if (selected) PurpleTint else Color.Transparent,
                animationSpec = tween(durationMillis = if (animEnabled) 160 else 0),
                label = "nav_bg_${dest.name}",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) PrimaryText else SecondaryText,
                animationSpec = tween(durationMillis = if (animEnabled) 160 else 0),
                label = "nav_fg_${dest.name}",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .then(
                        if (selected) Modifier.border(1.dp, PrimaryPurple.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        else Modifier
                    )
                    .clickable { onSelect(dest) }
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("nav_${dest.name.lowercase()}"),
            ) {
                Icon(
                    imageVector = dest.icon(),
                    contentDescription = dest.label,
                    tint = if (selected) SecondaryPurple else contentColor,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = dest.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (dest == AppDestination.QUEUE && activeCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(PrimaryPurple)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = activeCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = PrimaryText,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Pro Version Information Panel
        Surface(
            color = PanelBackground,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (isDeveloperPro) PrimaryPurple.copy(alpha = 0.7f) else BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onProCardClick() }
                .testTag("sidebar_pro_panel"),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = "Pro Version",
                        tint = if (isDeveloperPro) SecondaryPurple else WarningAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isDeveloperPro) "Developer Pro" else "Normal Mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isDeveloperPro) {
                        "2K / 4K / 8K, 10k batching & diagnostics unlocked."
                    } else {
                        "1080p ceiling active. Tap to manage Pro Mode."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            }
        }
    }
}

@Composable
fun BottomStatusBar(
    activeCount: Int,
    totalSpeedBps: Long,
    storageStatus: StorageStatus,
    isDeveloperPro: Boolean,
    applyNavPadding: Boolean = true,
) {
    Surface(
        color = SidebarBackground,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyNavPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (activeCount > 0) SuccessGreen else MutedText),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Active: $activeCount",
                        style = MonoMetricStyle,
                        color = PrimaryText,
                    )
                }
                Text(
                    text = "${DownloadCoordinator.formatBytes(totalSpeedBps)}/s",
                    style = MonoMetricStyle,
                    color = SecondaryPurple,
                )
                Text(
                    text = "Free: ${DownloadCoordinator.formatBytes(storageStatus.freeBytes)}",
                    style = MonoMetricStyle,
                    color = SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (isDeveloperPro) "PRO" else "STD",
                style = MaterialTheme.typography.labelSmall,
                color = if (isDeveloperPro) SecondaryPurple else SecondaryText,
            )
        }
    }
}

@Composable
fun <T> CompactDropdownSelector(
    label: String,
    selectedText: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            color = InputBackground,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, BorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .testTag(testTag),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = label, style = MaterialTheme.typography.labelSmall, color = MutedText)
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = "Select $label",
                    tint = SecondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = ElevatedPanel,
        ) {
            options.forEach { item ->
                DropdownMenuItem(
                    text = { Text(optionLabel(item), color = PrimaryText, style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}

@Composable
fun DownloadTaskCard(
    task: DownloadTaskEntity,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onPlay: () -> Unit,
    onOpenLocation: () -> Unit,
    onRemove: () -> Unit,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    extraControls: (@Composable () -> Unit)? = null,
) {
    val animEnabled = LocalAnimationsEnabled.current
    var detailsExpanded by remember { mutableStateOf(false) }

    val status = task.statusEnum
    val barColor = when (status) {
        DownloadStatus.COMPLETED -> SuccessGreen
        DownloadStatus.FAILED, DownloadStatus.UNSUPPORTED, DownloadStatus.CANCELLED -> ErrorRed
        DownloadStatus.PAUSED, DownloadStatus.RETRYING -> WarningAmber
        else -> PrimaryPurple
    }
    val statusBg = when (status) {
        DownloadStatus.COMPLETED -> SuccessTint
        DownloadStatus.FAILED, DownloadStatus.UNSUPPORTED, DownloadStatus.CANCELLED -> ErrorTint
        DownloadStatus.PAUSED, DownloadStatus.RETRYING -> WarningTint
        else -> PurpleTint
    }

    val animatedProgress by animateFloatAsState(
        targetValue = task.progressFraction,
        animationSpec = tween(durationMillis = if (animEnabled) 180 else 0),
        label = "progress_${task.id}",
    )

    Surface(
        color = PanelBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_task_card_${task.id}"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (leadingContent != null) {
                    leadingContent()
                    Spacer(Modifier.width(6.dp))
                }
                // Video Thumbnail
                Box(
                    modifier = Modifier
                        .size(width = 82.dp, height = 50.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(InputBackground)
                        .border(1.dp, SubtleBorder, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!task.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = task.thumbnailUrl,
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.VideoFile,
                            contentDescription = "Video thumbnail",
                            tint = SecondaryPurple,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    if (task.durationMs > 0L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = formatDuration(task.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = PrimaryText,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = PrimaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = task.sourceSite,
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text("•", style = MaterialTheme.typography.labelSmall, color = MutedText)
                        Text(
                            text = "${task.qualityEnum.label} • ${task.formatEnum.ext.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SecondaryPurple,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Status Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    if (status == DownloadStatus.COMPLETED) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Completed",
                            tint = SuccessGreen,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    } else if (status == DownloadStatus.FAILED || status == DownloadStatus.UNSUPPORTED) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Error",
                            tint = ErrorRed,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = barColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Progress Bar
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = barColor,
                trackColor = InputBackground,
            )

            Spacer(Modifier.height(6.dp))

            // Metrics & Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val pct = (animatedProgress * 100f).toInt()
                val sizeStr = if (task.totalBytes > 0L) {
                    "${DownloadCoordinator.formatBytes(task.downloadedBytes)} / ${DownloadCoordinator.formatBytes(task.totalBytes)}"
                } else {
                    DownloadCoordinator.formatBytes(task.downloadedBytes)
                }
                val speedEta = if (status == DownloadStatus.DOWNLOADING && task.speedBytesPerSec > 0L) {
                    val etaPart = if (task.etaSeconds > 0L) " • ETA ${formatEta(task.etaSeconds)}" else ""
                    " • ${DownloadCoordinator.formatBytes(task.speedBytesPerSec)}/s$etaPart"
                } else ""

                Text(
                    text = "$pct% • $sizeStr$speedEta",
                    style = MonoMetricStyle,
                    color = SecondaryText,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.ANALYZING, DownloadStatus.MERGING, DownloadStatus.CONVERTING, DownloadStatus.VERIFYING, DownloadStatus.RETRYING -> {
                            IconButton(onClick = onPause, modifier = Modifier.testTag("pause_btn_${task.id}")) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause", tint = PrimaryText, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_btn_${task.id}")) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = ErrorRed, modifier = Modifier.size(18.dp))
                            }
                        }
                        DownloadStatus.PAUSED, DownloadStatus.READY, DownloadStatus.QUEUED -> {
                            IconButton(onClick = onStartOrResume, modifier = Modifier.testTag("start_btn_${task.id}")) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Start or Resume", tint = PrimaryPurple, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_btn_${task.id}")) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = SecondaryText, modifier = Modifier.size(18.dp))
                            }
                        }
                        DownloadStatus.COMPLETED -> {
                            IconButton(onClick = onPlay, modifier = Modifier.testTag("play_btn_${task.id}")) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play video", tint = SuccessGreen, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = onOpenLocation, modifier = Modifier.testTag("open_loc_btn_${task.id}")) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Open file location", tint = SecondaryText, modifier = Modifier.size(18.dp))
                            }
                        }
                        DownloadStatus.FAILED, DownloadStatus.CANCELLED, DownloadStatus.UNSUPPORTED -> {
                            IconButton(onClick = onRetry, modifier = Modifier.testTag("retry_btn_${task.id}")) {
                                Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = WarningAmber, modifier = Modifier.size(18.dp))
                            }
                            if (task.requiresBrowserFallback) {
                                IconButton(onClick = onOpenBrowser, modifier = Modifier.testTag("browser_btn_${task.id}")) {
                                    Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in browser", tint = InfoBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    IconButton(onClick = { detailsExpanded = !detailsExpanded }) {
                        Icon(
                            imageVector = if (detailsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "View details",
                            tint = SecondaryText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.testTag("remove_btn_${task.id}")) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = MutedText, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (!task.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${task.errorCode ?: "ERROR"}: ${task.errorMessage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRed,
                )
            }

            AnimatedVisibility(
                visible = detailsExpanded,
                enter = if (animEnabled) expandVertically(tween(180)) + fadeIn(tween(180)) else fadeIn(tween(0)),
                exit = if (animEnabled) shrinkVertically(tween(150)) + fadeOut(tween(150)) else fadeOut(tween(0)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(InputBackground)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("URL: ${task.url}", style = MonoMetricStyle, color = SecondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Destination: ${task.destinationDisplay} (${task.localFilePath ?: "Staging"})", style = MonoMetricStyle, color = SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Threads: ${task.threadCount} • Protocol: ${task.streamType} • Priority: ${task.priorityEnum.label}", style = MonoMetricStyle, color = SecondaryText)
                    if (task.verifiedWidth > 0 && task.verifiedHeight > 0) {
                        Text("Verified Media: ${task.verifiedWidth}x${task.verifiedHeight} • Audio: ${if (task.hasAudioTrack) "Yes" else "No"}", style = MonoMetricStyle, color = SuccessGreen)
                    }
                    if (extraControls != null) {
                        Spacer(Modifier.height(4.dp))
                        extraControls()
                    }
                }
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
}

fun formatEta(sec: Long): String {
    if (sec < 0L) return "--"
    val m = sec / 60L
    val s = sec % 60L
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}
