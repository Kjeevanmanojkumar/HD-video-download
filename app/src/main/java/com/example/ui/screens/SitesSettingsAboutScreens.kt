package com.example.ui.screens

import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.example.adapters.DiskWalaAdapter
import com.example.adapters.TeraBoxAdapter
import com.example.data.db.DiagnosticLogEntity
import com.example.data.db.SiteCompatibilityEntity
import com.example.data.prefs.UserSettings
import com.example.engine.DownloadCoordinator
import com.example.engine.StorageStatus
import com.example.model.CompatibilityStatus
import com.example.model.OutputFormat
import com.example.model.VideoQuality
import com.example.ui.components.CompactDropdownSelector
import com.example.ui.theme.BorderColor
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorTint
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
import com.example.ui.theme.SuccessTint
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningTint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SupportedSitesScreen(
    sites: List<SiteCompatibilityEntity>,
    searchQuery: String,
    categoryFilter: String,
    testingSiteKey: String?,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onTestSite: (SiteCompatibilityEntity) -> Unit,
    onOpenSampleInBrowser: (String) -> Unit,
) {
    val categories = listOf("All") + sites.map { it.category }.distinct()
    val q = searchQuery.trim().lowercase()
    val filtered = sites.filter { s ->
        val matchesCat = categoryFilter == "All" || s.category == categoryFilter
        val matchesSearch = q.isEmpty() ||
            s.displayName.lowercase().contains(q) ||
            s.methodSummary.lowercase().contains(q) ||
            s.notes.lowercase().contains(q)
        matchesCat && matchesSearch
    }
    val dateFmt = SimpleDateFormat("MMM dd HH:mm", Locale.US)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text("Supported Sites & Diagnostics", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                Text(
                    "Honest compatibility matrix: verified direct/manifest adapters, optional cookie support, and browser fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SecondaryText,
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search websites or download methods...", color = MutedText) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search sites", tint = SecondaryText) },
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
                modifier = Modifier.fillMaxWidth().testTag("sites_search_input"),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    val selected = cat == categoryFilter
                    FilterChip(
                        selected = selected,
                        onClick = { onCategoryChange(cat) },
                        label = { Text(cat) },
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
                    )
                }
            }
        }

        items(filtered, key = { it.domainKey }) { site ->
            val st = site.statusEnum
            val (badgeColor, badgeBg) = when (st) {
                CompatibilityStatus.VERIFIED -> SuccessGreen to SuccessTint
                CompatibilityStatus.PARTIAL -> WarningAmber to WarningTint
                CompatibilityStatus.UNSUPPORTED -> ErrorRed to ErrorTint
            }
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(site.displayName, style = MaterialTheme.typography.titleSmall, color = PrimaryText)
                            Text(site.category, style = MaterialTheme.typography.labelSmall, color = SecondaryPurple)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeBg)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(st.label, style = MaterialTheme.typography.labelSmall, color = badgeColor)
                        }
                    }

                    Text(site.methodSummary, style = MonoMetricStyle, color = PrimaryText)
                    Text(site.notes, style = MaterialTheme.typography.bodySmall, color = SecondaryText)

                    if (site.lastTestedAt != null && !site.lastResultMessage.isNullOrBlank()) {
                        Text(
                            "Last test (${dateFmt.format(Date(site.lastTestedAt))}): ${site.lastResultMessage}",
                            style = MonoMetricStyle,
                            color = SecondaryPurple,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onTestSite(site) },
                            enabled = testingSiteKey == null,
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("test_site_${site.domainKey}"),
                        ) {
                            if (testingSiteKey == site.domainKey) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = SecondaryPurple)
                            } else {
                                Icon(Icons.Default.NetworkCheck, contentDescription = "Test compatibility", tint = SecondaryPurple, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Test Diagnostics", color = PrimaryText)
                        }

                        OutlinedButton(
                            onClick = { onOpenSampleInBrowser(site.sampleTestUrl) },
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = "Open site", tint = SecondaryText, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Browser", color = PrimaryText)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    settings: UserSettings,
    storageStatus: StorageStatus,
    hasTeraBoxCookie: Boolean,
    hasDiskWalaCookie: Boolean,
    onFolderPicked: (Uri?, String) -> Unit,
    onDefaultQualityChange: (VideoQuality) -> Unit,
    onDefaultFormatChange: (OutputFormat) -> Unit,
    onMaxSimultaneousChange: (Int) -> Unit,
    onThreadConcurrencyChange: (Int) -> Unit,
    onSpeedLimitChange: (Int) -> Unit,
    onAutoRetriesChange: (Int) -> Unit,
    onScheduleChange: (Boolean, Int, Int) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onClipboardMonitorChange: (Boolean) -> Unit,
    onAnimationsChange: (Boolean) -> Unit,
    onBackgroundServiceChange: (Boolean) -> Unit,
    onDeveloperProChange: (Boolean) -> Unit,
    onSaveSiteCookie: (String, String) -> Unit,
    onClearCache: () -> Unit,
) {
    val context = LocalContext.current
    var teraCookieInput by remember { mutableStateOf("") }
    var diskWalaCookieInput by remember { mutableStateOf("") }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Custom Folder"
            onFolderPicked(uri, name)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                Text("Configure storage destinations, concurrency, animations, cookies, and Pro Mode.", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
            }
        }

        // Developer Pro vs Normal User Mode Card
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (settings.developerProEnabled) PrimaryPurple else BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = "Developer Pro Mode",
                        tint = if (settings.developerProEnabled) SecondaryPurple else WarningAmber,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.developerProEnabled) "Developer Pro Mode Active" else "Normal User Mode (1080p Max)",
                            style = MaterialTheme.typography.titleMedium,
                            color = PrimaryText,
                        )
                        Text(
                            text = "Unlocks 2K/4K/8K selection, scheduling, and diagnostics via local signed configuration. Does not bypass third-party DRM or paywalls.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SecondaryText,
                        )
                    }
                    Switch(
                        checked = settings.developerProEnabled,
                        onCheckedChange = onDeveloperProChange,
                        colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryPurple),
                        modifier = Modifier.testTag("developer_pro_switch"),
                    )
                }
            }
        }

        // Storage Destination
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Download Destination", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    Text(
                        "Current: ${storageStatus.displayLabel} • Free: ${DownloadCoordinator.formatBytes(storageStatus.freeBytes)}",
                        style = MonoMetricStyle,
                        color = if (storageStatus.isWritable) SuccessGreen else ErrorRed,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { folderPicker.launch(null) },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("pick_default_folder_btn"),
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "Choose folder", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choose Folder (SD/USB/Internal)")
                        }
                        if (settings.defaultFolderUri != null) {
                            OutlinedButton(
                                onClick = { onFolderPicked(null, "Internal App Downloads") },
                                border = BorderStroke(1.dp, BorderColor),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Reset", color = PrimaryText)
                            }
                        }
                    }
                }
            }
        }

        // Defaults & Concurrency
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Engine & Performance", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactDropdownSelector(
                            label = "Default Quality",
                            selectedText = settings.defaultQuality.label,
                            options = VideoQuality.availableForMode(settings.developerProEnabled),
                            optionLabel = { it.label },
                            onSelect = onDefaultQualityChange,
                            testTag = "settings_default_quality",
                            modifier = Modifier.weight(1f),
                        )
                        CompactDropdownSelector(
                            label = "Default Format",
                            selectedText = settings.defaultFormat.ext.uppercase(),
                            options = OutputFormat.entries,
                            optionLabel = { it.ext.uppercase() },
                            onSelect = onDefaultFormatChange,
                            testTag = "settings_default_format",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Text("Max Simultaneous Downloads: ${settings.maxSimultaneousDownloads}", style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                    Slider(
                        value = settings.maxSimultaneousDownloads.toFloat(),
                        onValueChange = { onMaxSimultaneousChange(it.toInt()) },
                        valueRange = 1f..6f,
                        steps = 4,
                        colors = SliderDefaults.colors(thumbColor = SecondaryPurple, activeTrackColor = PrimaryPurple),
                    )

                    Text("Connection / Fragment Concurrency: ${settings.threadConcurrency} threads", style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                    Slider(
                        value = settings.threadConcurrency.toFloat(),
                        onValueChange = { onThreadConcurrencyChange(it.toInt()) },
                        valueRange = 1f..16f,
                        steps = 14,
                        colors = SliderDefaults.colors(thumbColor = SecondaryPurple, activeTrackColor = PrimaryPurple),
                    )

                    val speedLabel = if (settings.speedLimitKbps == 0) "Unlimited" else "${settings.speedLimitKbps} KB/s"
                    Text("Download Speed Limit: $speedLabel", style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Unlimited", 512 to "512 KB/s", 2048 to "2 MB/s", 5120 to "5 MB/s").forEach { (kbps, label) ->
                            FilterChip(
                                selected = settings.speedLimitKbps == kbps,
                                onClick = { onSpeedLimitChange(kbps) },
                                label = { Text(label) },
                            )
                        }
                    }

                    Text("Automatic Retries: ${settings.autoRetryCount}", style = MaterialTheme.typography.bodyMedium, color = PrimaryText)
                    Slider(
                        value = settings.autoRetryCount.toFloat(),
                        onValueChange = { onAutoRetriesChange(it.toInt()) },
                        valueRange = 0f..8f,
                        steps = 7,
                        colors = SliderDefaults.colors(thumbColor = SecondaryPurple, activeTrackColor = PrimaryPurple),
                    )
                }
            }
        }

        // Behavior, Schedule & Animations
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Behavior & Interface", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    SettingsToggleRow("Enable UI Animations (120-250ms)", settings.animationsEnabled, onAnimationsChange, "toggle_animations")
                    SettingsToggleRow("Clipboard URL Monitoring", settings.clipboardMonitorEnabled, onClipboardMonitorChange, "toggle_clipboard")
                    SettingsToggleRow("Download Notifications", settings.notificationsEnabled, onNotificationsChange, "toggle_notifications")
                    SettingsToggleRow("Background Foreground Service", settings.backgroundServiceEnabled, onBackgroundServiceChange, "toggle_bg_service")
                    SettingsToggleRow(
                        "Download Schedule (${settings.scheduleStartHour}:00 - ${settings.scheduleEndHour}:00)",
                        settings.scheduleEnabled,
                        { enabled -> onScheduleChange(enabled, settings.scheduleStartHour, settings.scheduleEndHour) },
                        "toggle_schedule",
                    )
                    if (settings.scheduleEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactDropdownSelector(
                                label = "Start Hour",
                                selectedText = "${settings.scheduleStartHour}:00",
                                options = (0..23).toList(),
                                optionLabel = { "$it:00" },
                                onSelect = { onScheduleChange(true, it, settings.scheduleEndHour) },
                                testTag = "schedule_start_hour",
                                modifier = Modifier.weight(1f),
                            )
                            CompactDropdownSelector(
                                label = "End Hour",
                                selectedText = "${settings.scheduleEndHour}:00",
                                options = (0..23).toList(),
                                optionLabel = { "$it:00" },
                                onSelect = { onScheduleChange(true, settings.scheduleStartHour, it) },
                                testTag = "schedule_end_hour",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onClearCache,
                        border = BorderStroke(1.dp, BorderColor),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("clear_cache_btn"),
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "Clear cache", tint = SecondaryText, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Temporary Cache", color = PrimaryText)
                    }
                }
            }
        }

        // Protected Session Cookies (TeraBox & DiskWala)
        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Cookie, contentDescription = "Session Cookies", tint = SecondaryPurple, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Optional Authorized Session Cookies", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    }
                    Text(
                        "Stored locally using Android Keystore AES-256 encryption and sent exclusively to matching TeraBox or DiskWala hosts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SecondaryText,
                    )

                    OutlinedTextField(
                        value = teraCookieInput,
                        onValueChange = { teraCookieInput = it },
                        label = {
                            Text(
                                if (hasTeraBoxCookie) "TeraBox Cookie (Saved - enter new to replace)" else "TeraBox Cookie (e.g. ndus=...)",
                                color = SecondaryText,
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = InputBackground,
                            unfocusedContainerColor = InputBackground,
                            focusedBorderColor = PrimaryPurple,
                            unfocusedBorderColor = BorderColor,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveSiteCookie(TeraBoxAdapter.COOKIE_KEY, teraCookieInput)
                                teraCookieInput = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Save TeraBox Cookie") }
                        if (hasTeraBoxCookie) {
                            TextButton(onClick = { onSaveSiteCookie(TeraBoxAdapter.COOKIE_KEY, "") }) {
                                Text("Clear", color = ErrorRed)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = diskWalaCookieInput,
                        onValueChange = { diskWalaCookieInput = it },
                        label = {
                            Text(
                                if (hasDiskWalaCookie) "DiskWala Cookie (Saved - enter new to replace)" else "DiskWala Session Cookie (Optional)",
                                color = SecondaryText,
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = InputBackground,
                            unfocusedContainerColor = InputBackground,
                            focusedBorderColor = PrimaryPurple,
                            unfocusedBorderColor = BorderColor,
                            focusedTextColor = PrimaryText,
                            unfocusedTextColor = PrimaryText,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveSiteCookie(DiskWalaAdapter.COOKIE_KEY, diskWalaCookieInput)
                                diskWalaCookieInput = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Save DiskWala Cookie") }
                        if (hasDiskWalaCookie) {
                            TextButton(onClick = { onSaveSiteCookie(DiskWalaAdapter.COOKIE_KEY, "") }) {
                                Text("Clear", color = ErrorRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = PrimaryText, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = PrimaryText, checkedTrackColor = PrimaryPurple),
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
fun AboutScreen(
    settings: UserSettings,
    storageStatus: StorageStatus,
    logs: List<DiagnosticLogEntity>,
    onClearLogs: () -> Unit,
    onExportDiagnostics: (Uri) -> Unit,
) {
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) onExportDiagnostics(uri) }
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("About & Diagnostics", style = MaterialTheme.typography.headlineMedium, color = PrimaryText)
                Text("Universal HD Video Downloader Pro • Version 1.0.0 Pro", style = MaterialTheme.typography.bodySmall, color = SecondaryPurple)
            }
        }

        item {
            Surface(
                color = PanelBackground,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Application & Engine Telemetry", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
                    Text("Application Version: 1.0.0 Pro (Android Adaptive)", style = MonoMetricStyle, color = SecondaryText)
                    Text("Download Engine: OkHttp 4.10 Multi-Range + HLS/DASH + MediaMuxer", style = MonoMetricStyle, color = SecondaryText)
                    Text("Media Playback & Verification: Jetpack Media3 1.5.1 + MediaExtractor", style = MonoMetricStyle, color = SecondaryText)
                    Text("Mode: ${settings.appMode.label}", style = MonoMetricStyle, color = SecondaryPurple)
                    Text("System: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.MODEL}", style = MonoMetricStyle, color = SecondaryText)
                    Text("Storage: ${storageStatus.displayLabel} (${DownloadCoordinator.formatBytes(storageStatus.freeBytes)} free)", style = MonoMetricStyle, color = SecondaryText)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open-Source Notices: Jetpack Compose, Material 3, Room, DataStore, Media3 ExoPlayer, OkHttp, Coil.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { exportLauncher.launch("uhd_diagnostic_report.txt") },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple, contentColor = PrimaryText),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("export_diagnostics_btn"),
                        ) { Text("Export Diagnostic Report") }
                        OutlinedButton(
                            onClick = onClearLogs,
                            border = BorderStroke(1.dp, BorderColor),
                            shape = RoundedCornerShape(8.dp),
                        ) { Text("Clear Logs", color = PrimaryText) }
                    }
                }
            }
        }

        item {
            Text("Recent Sanitized Logs (${logs.size})", style = MaterialTheme.typography.titleMedium, color = PrimaryText)
        }

        if (logs.isEmpty()) {
            item {
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("No diagnostic logs recorded yet.", color = SecondaryText)
                    }
                }
            }
        } else {
            items(logs.take(100), key = { it.id }) { log ->
                val color = when (log.level) {
                    "ERROR" -> ErrorRed
                    "WARN" -> WarningAmber
                    else -> SecondaryPurple
                }
                Surface(
                    color = PanelBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            "[${fmt.format(Date(log.timestamp))}] [${log.level}] ${log.source}",
                            style = MonoMetricStyle,
                            color = color,
                        )
                        Text(log.message, style = MaterialTheme.typography.bodySmall, color = PrimaryText)
                    }
                }
            }
        }
    }
}
