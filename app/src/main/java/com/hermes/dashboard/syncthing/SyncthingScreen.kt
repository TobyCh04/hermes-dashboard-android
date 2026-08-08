package com.hermes.dashboard.syncthing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.monitoring.ErrorState
import com.hermes.dashboard.monitoring.LastUpdatedLabel
import com.hermes.dashboard.monitoring.MonitorHeader
import com.hermes.dashboard.monitoring.MonitorLifecycleEffect
import com.hermes.dashboard.monitoring.MonitorUiState
import com.hermes.dashboard.monitoring.StatusCard
import com.hermes.dashboard.monitoring.StatusTone
import com.hermes.dashboard.monitoring.formatMonitorBytes
import com.hermes.dashboard.monitoring.formatMonitorTimestamp
import com.hermes.dashboard.workspace.CollapsibleListToggle
import com.hermes.dashboard.workspace.LIST_PREVIEW_COUNT
import com.hermes.dashboard.workspace.collapsiblePreview
import kotlin.math.roundToInt

@Composable
fun SyncthingScreen(
    state: MonitorUiState<SyncthingSnapshot>,
    onRefresh: () -> Unit,
    onActiveChanged: (Boolean) -> Unit = {},
) {
    MonitorLifecycleEffect(onActiveChanged)
    var devicesExpanded by rememberSaveable { mutableStateOf(false) }
    var foldersExpanded by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("syncthing_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitorHeader(
                title = "Syncthing",
                detail = "Daemon, device, and folder health from the coordinator. Read only.",
                refreshing = state.refreshing,
                onRefresh = onRefresh,
            )
        }
        item {
            LastUpdatedLabel(
                state = state,
                staleAfterMillis = SyncthingViewModel.STALE_AFTER_MILLIS,
                label = "Syncthing",
            )
        }

        if (!state.endpointConfigured) {
            item {
                ErrorState(
                    title = "Endpoint required",
                    message = "Save the coordinator’s Tailnet endpoint before loading Syncthing.",
                )
            }
        } else {
            state.error?.let { error ->
                item {
                    ErrorState(
                        title = if (state.snapshot == null) "Syncthing unavailable" else "Syncthing data is stale",
                        message = error.message,
                        detail = error.detail,
                        compact = state.snapshot != null,
                        onRetry = onRefresh,
                    )
                }
            }

            val snapshot = state.snapshot
            when {
                snapshot == null && state.error == null -> item { LoadingMonitor() }
                snapshot != null -> {
                    item { DaemonCard(snapshot, onRefresh) }
                    val hasReportedDetails = snapshot.available == true ||
                        snapshot.devices.isNotEmpty() ||
                        snapshot.folders.isNotEmpty() ||
                        snapshot.local != null ||
                        snapshot.displayedLastSyncAt != null
                    if (hasReportedDetails) {
                        item { SyncOverview(snapshot) }
                        item { SectionTitle("Devices") }
                        if (snapshot.devices.isEmpty()) {
                            item { EmptyStatusCard("No devices reported") }
                        } else {
                            itemsIndexed(
                                items = snapshot.devices.collapsiblePreview(devicesExpanded, LIST_PREVIEW_COUNT),
                                key = { index, device -> "$index:${device.id}" },
                            ) { _, device -> DeviceCard(device) }
                            item {
                                CollapsibleListToggle(
                                    totalCount = snapshot.devices.size,
                                    previewCount = LIST_PREVIEW_COUNT,
                                    expanded = devicesExpanded,
                                    onToggle = { devicesExpanded = !devicesExpanded },
                                    tag = "syncthing_devices_toggle",
                                )
                            }
                        }
                        item { SectionTitle("Folders") }
                        if (snapshot.folders.isEmpty()) {
                            item { EmptyStatusCard("No folders reported") }
                        } else {
                            itemsIndexed(
                                items = snapshot.folders.collapsiblePreview(foldersExpanded, LIST_PREVIEW_COUNT),
                                key = { index, folder -> "$index:${folder.id}" },
                            ) { _, folder -> FolderCard(folder, snapshot.displayedLastSyncAt) }
                            item {
                                CollapsibleListToggle(
                                    totalCount = snapshot.folders.size,
                                    previewCount = LIST_PREVIEW_COUNT,
                                    expanded = foldersExpanded,
                                    onToggle = { foldersExpanded = !foldersExpanded },
                                    tag = "syncthing_folders_toggle",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DaemonCard(snapshot: SyncthingSnapshot, onRefresh: () -> Unit) {
    val availabilityStatus = when (snapshot.available) {
        true -> "Daemon available"
        false -> "Daemon unavailable"
        null -> "Availability unknown"
    }
    val availabilityTone = when (snapshot.available) {
        true -> StatusTone.GOOD
        false -> StatusTone.ERROR
        null -> StatusTone.NEUTRAL
    }
    StatusCard(
        title = "Syncthing daemon",
        status = availabilityStatus,
        tone = availabilityTone,
    ) {
        if (snapshot.available == true) {
            val uptime = snapshot.local?.uptime
            Text(
                text = uptime?.let { "Uptime ${formatDuration(it)}" } ?: "Uptime not reported",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            snapshot.availabilityError?.let { serviceError ->
                ErrorState(
                    title = "Service warning",
                    message = serviceError,
                    compact = true,
                    onRetry = onRefresh,
                )
            }
        } else if (snapshot.available == false) {
            ErrorState(
                title = "Service response",
                message = snapshot.availabilityError ?: "The coordinator could not read Syncthing status.",
                compact = true,
                onRetry = onRefresh,
            )
        } else {
            snapshot.availabilityError?.let { serviceError ->
                ErrorState(
                    title = "Service warning",
                    message = serviceError,
                    compact = true,
                    onRetry = onRefresh,
                )
            } ?: Text(
                text = "Daemon availability was not included in this response.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SyncOverview(snapshot: SyncthingSnapshot) {
    val connected = snapshot.devices.count { it.connected == true }
    val folderErrors = snapshot.folders.count { it.errorSummary != null }
    val pendingFiles = snapshot.folders.sumOf { it.needFiles ?: 0 }
    val hasUnknownProgress = snapshot.folders.any { it.progressFraction == null }
    val status = when {
        folderErrors > 0 -> "Folder errors"
        pendingFiles > 0 -> "Syncing"
        hasUnknownProgress -> "Partial data"
        else -> "Up to date"
    }
    val tone = when {
        folderErrors > 0 -> StatusTone.ERROR
        pendingFiles > 0 -> StatusTone.WARNING
        hasUnknownProgress -> StatusTone.NEUTRAL
        else -> StatusTone.GOOD
    }
    StatusCard(title = "Sync overview", status = status, tone = tone) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Metric("Connected", "$connected/${snapshot.devices.size}", Modifier.weight(1f))
            Metric("Folders", snapshot.folders.size.toString(), Modifier.weight(1f))
            Metric("Pending", pendingFiles.toString(), Modifier.weight(1f))
        }
        Text(
            text = "Last sync: ${formatMonitorTimestamp(snapshot.displayedLastSyncAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DeviceCard(device: SyncthingDevice) {
    val status = when {
        device.paused -> "Paused"
        device.connected == true -> "Connected"
        device.connected == false -> "Disconnected"
        else -> "Connectivity unknown"
    }
    val tone = when {
        device.paused -> StatusTone.WARNING
        device.connected == true -> StatusTone.GOOD
        device.connected == false -> StatusTone.ERROR
        else -> StatusTone.NEUTRAL
    }
    StatusCard(title = device.displayName, status = status, tone = tone) {
        val details = buildList {
            device.type?.takeIf(String::isNotBlank)?.let(::add)
            if (device.connected == true && device.rate > 0) add("${formatMonitorBytes(device.rate)}/s")
            if (device.inBytes > 0) add("Received ${formatMonitorBytes(device.inBytes)}")
            if (device.outBytes > 0) add("Sent ${formatMonitorBytes(device.outBytes)}")
        }
        Text(
            text = details.joinToString(" • ").ifBlank { "No transfer activity reported" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FolderCard(folder: SyncthingFolder, fallbackLastSyncAt: String?) {
    val error = folder.errorSummary
    val status = when {
        error != null -> "Error"
        folder.paused -> "Paused"
        else -> folder.state.humanized()
    }
    val tone = when {
        error != null -> StatusTone.ERROR
        folder.paused -> StatusTone.WARNING
        folder.needFiles == null -> StatusTone.NEUTRAL
        folder.needFiles > 0 -> StatusTone.WARNING
        else -> StatusTone.GOOD
    }
    val progress = folder.progressFraction
    StatusCard(title = folder.displayName, status = status, tone = tone) {
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "${(progress * 100).roundToInt()}% synced",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        } else {
            Text("Sync progress not reported", style = MaterialTheme.typography.bodySmall)
        }
        Text(
            text = buildString {
                append("${folder.globalFiles?.toString() ?: "—"} files")
                append(" • ${folder.needFiles?.toString() ?: "—"} pending")
                folder.needBytes?.takeIf { it > 0 }?.let { pendingBytes ->
                    append(" • ${formatMonitorBytes(pendingBytes)}")
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Folder last sync: ${formatMonitorTimestamp(folder.displayedLastSyncAt ?: fallbackLastSyncAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        error?.let {
            ErrorState(title = "Folder error", message = it, compact = true)
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun EmptyStatusCard(title: String) {
    StatusCard(title = title, status = "Empty")
}

@Composable
private fun LoadingMonitor() {
    Text(
        text = "Loading Syncthing status…",
        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
        style = MaterialTheme.typography.titleSmall,
    )
}

private fun formatDuration(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s"
    seconds < 3_600 -> "${seconds / 60}m"
    seconds < 86_400 -> "${seconds / 3_600}h ${seconds % 3_600 / 60}m"
    else -> "${seconds / 86_400}d ${seconds % 86_400 / 3_600}h"
}

private fun String.humanized(): String = replace('_', ' ')
    .trim()
    .replaceFirstChar { it.uppercase() }
