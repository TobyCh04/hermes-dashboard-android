package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun CronScreen(state: ReadState<CronResponse>, onRefresh: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitoringHeader(
                title = "Cron",
                detail = "Scheduled jobs from the coordinator. Read only.",
                onRefresh = onRefresh,
            )
        }
        item { SnapshotFreshness("Cron", state) }
        when (state) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("Cron jobs", Modifier.padding(vertical = 48.dp)) }

            is ReadState.Error -> item {
                StateMessage(
                    title = "Cron unavailable",
                    detail = state.issue.message,
                    onRetry = onRefresh,
                )
            }

            is ReadState.Data -> {
                state.issue?.let { issue -> item { IssueBanner(issue) } }
                if (state.value.jobs.isEmpty()) {
                    item { StateMessage("No Cron jobs", "The coordinator returned an empty schedule.") }
                } else {
                    items(state.value.jobs, key = CronJob::name) { job ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = job.name,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    StatusPill(job.status)
                                }
                                Text(
                                    text = job.schedule?.display
                                        ?: job.schedule?.expr
                                        ?: "Schedule not reported",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "Next ${formatTimestamp(job.nextRunAt)} • Last ${formatTimestamp(job.lastRunAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
fun SyncthingScreen(state: ReadState<SyncthingSnapshot>, onRefresh: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitoringHeader(
                title = "Syncthing",
                detail = "Coordinator sync health. Paths and device addresses stay server metadata.",
                onRefresh = onRefresh,
            )
        }
        item { SnapshotFreshness("Syncthing", state) }
        when (state) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("Syncthing", Modifier.padding(vertical = 48.dp)) }

            is ReadState.Error -> item {
                StateMessage(
                    title = "Syncthing unavailable",
                    detail = state.issue.message,
                    onRetry = onRefresh,
                )
            }

            is ReadState.Data -> {
                state.issue?.let { issue -> item { IssueBanner(issue) } }
                val snapshot = state.value
                if (!snapshot.available) {
                    item {
                        StateMessage(
                            title = "Syncthing unavailable",
                            detail = snapshot.error ?: "The coordinator could not read Syncthing status.",
                            onRetry = onRefresh,
                        )
                    }
                } else {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(14.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                MonitoringMetric(
                                    "Devices",
                                    snapshot.devices.count { it.connected }.toString(),
                                    Modifier.weight(1f),
                                )
                                MonitoringMetric(
                                    "Folders",
                                    snapshot.folders.size.toString(),
                                    Modifier.weight(1f),
                                )
                                MonitoringMetric(
                                    "Need files",
                                    snapshot.folders.sumOf { it.needFiles }.toString(),
                                    Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    items(snapshot.folders, key = SyncthingFolder::id) { folder ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = folder.displayName,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    StatusPill(if (folder.paused) "paused" else folder.state)
                                }
                                Text(
                                    text = "${folder.globalFiles} files • ${folder.needFiles} needed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun MonitoringHeader(title: String, detail: String, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onRefresh) { Text("Refresh") }
    }
}

@Composable
private fun MonitoringMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
