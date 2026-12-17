package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.data.prefs.UserSettings
import com.example.model.VideoQuality
import com.example.ui.components.CompactDropdownSelector
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.InputBackground
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.MutedText
import com.example.ui.theme.PanelBackground
import com.example.ui.theme.PrimaryPurple
import com.example.ui.theme.PrimaryText
import com.example.ui.theme.SecondaryPurple
import com.example.ui.theme.SecondaryText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.BatchUiState

@Composable
fun BatchDownloadScreen(
    state: BatchUiState,
    settings: UserSettings,
    onRawTextChange: (String) -> Unit,
    onParseText: () -> Unit,
    onImportFile: (Uri) -> Unit,
    onToggleItem: (Int) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onSetItemQuality: (Int, VideoQuality) -> Unit,
    onSetBulkQuality: (VideoQuality) -> Unit,
    onSetBatchFolder: (Uri?, String) -> Unit,
    onBulkAnalyze: () -> Unit,
    onAddSelectedToQueue: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportFile(uri) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Custom Folder"
            onSetBatchFolder(uri, name)
        }
    }

    val selectedCount = state.items.count { it.isSelected }
    val availableQualities = VideoQuality.availableForMode(settings.developerProEnabled)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Batch Download", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                Text(
                    "Import TXT/CSV lists or paste up to 10,000+ URLs with deduplication and bulk analysis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            }
        }

        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = state.rawText,
                        onValueChange = onRawTextChange,
                        placeholder = {
                            Text(
                                "Paste 100 to 10,000 URLs (one URL per line) or import a TXT/CSV file...",
                                color = MutedText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        minLines = 4,
                        maxLines = 8,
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
                            .testTag("batch_url_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("text/plain", "text/csv", "*/*")) },
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("batch_import_file_btn"),
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = "Import TXT or CSV", tint = SecondaryText, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import TXT/CSV", color = PrimaryText)
                        }

                        Button(
                            onClick = onParseText,
                            enabled = !state.isParsing && state.rawText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("batch_parse_btn"),
                        ) {
                            Text("Parse URLs")
                        }
                    }

                    if (state.isParsing) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                            color = PrimaryPurple,
                            trackColor = InputBackground,
                        )
                        Text(
                            text = "Parsing links in background... (${state.parseProgressCount} lines processed)",
                            style = MonoMetricStyle,
                            color = SecondaryPurple,
                        )
                    }

                    if (state.totalLinesRead > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(InputBackground)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Valid: ${state.items.size}", style = MonoMetricStyle, color = SuccessGreen)
                            Text("Duplicates: ${state.duplicateCount}", style = MonoMetricStyle, color = WarningAmber)
                            Text("Invalid: ${state.invalidCount}", style = MonoMetricStyle, color = ErrorRed)
                        }
                    }
                }
            }
        }

        if (state.items.isNotEmpty()) {
            item {
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CompactDropdownSelector(
                                label = "Bulk Quality",
                                selectedText = state.bulkQuality.label,
                                options = availableQualities,
                                optionLabel = { it.label },
                                onSelect = onSetBulkQuality,
                                testTag = "batch_bulk_quality",
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { folderPicker.launch(null) },
                                border = BorderStroke(1.dp, BorderColor),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.height(48.dp).testTag("batch_folder_btn"),
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = "Bulk folder", tint = SecondaryText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(state.folderDisplay, color = PrimaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        if (state.isBulkAnalyzing) {
                            val pct = if (state.bulkAnalyzeTotal > 0) {
                                state.bulkAnalyzeCompleted.toFloat() / state.bulkAnalyzeTotal.toFloat()
                            } else 0f
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = SecondaryPurple,
                                trackColor = InputBackground,
                            )
                            Text(
                                "Analyzing metadata (${state.bulkAnalyzeCompleted}/${state.bulkAnalyzeTotal})...",
                                style = MonoMetricStyle,
                                color = SecondaryPurple,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onSelectAll(selectedCount < state.items.size) },
                                border = BorderStroke(1.dp, BorderColor),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (selectedCount == state.items.size) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                    contentDescription = "Toggle select all",
                                    tint = SecondaryPurple,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (selectedCount == state.items.size) "None" else "All", color = PrimaryText)
                            }

                            OutlinedButton(
                                onClick = onBulkAnalyze,
                                enabled = !state.isBulkAnalyzing && selectedCount > 0,
                                border = BorderStroke(1.dp, BorderColor),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("batch_analyze_btn"),
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Bulk analyze", tint = SecondaryPurple, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Analyze", color = PrimaryText)
                            }

                            Button(
                                onClick = onAddSelectedToQueue,
                                enabled = selectedCount > 0,
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).testTag("batch_add_queue_btn"),
                            ) {
                                Icon(Icons.Default.AddTask, contentDescription = "Add selected to queue", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Queue ($selectedCount)")
                            }
                        }
                    }
                }
            }

            // Virtualized LazyColumn supports 10,000+ lightweight rows smoothly without UI lag
            items(state.items, key = { it.index }) { item ->
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.isSelected,
                            onCheckedChange = { onToggleItem(item.index) },
                            colors = CheckboxDefaults.colors(checkedColor = PrimaryPurple),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "#${item.index} • ${item.title}",
                                style = MaterialTheme.typography.titleSmall,
                                color = PrimaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.sourceSite} • ${item.url}",
                                style = MonoMetricStyle,
                                color = SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        CompactDropdownSelector(
                            label = "Quality",
                            selectedText = item.selectedQuality.label,
                            options = availableQualities,
                            optionLabel = { it.label },
                            onSelect = { onSetItemQuality(item.index, it) },
                            testTag = "batch_item_quality_${item.index}",
                            modifier = Modifier.width(126.dp),
                        )
                    }
                }
            }
        }
    }
}
