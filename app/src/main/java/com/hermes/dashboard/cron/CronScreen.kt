package com.hermes.dashboard.cron

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.hermes.dashboard.monitoring.formatMonitorTimestamp

@Composable
fun CronScreen(
    state: MonitorUiState<CronSnapshot>,
    onRefresh: () -> Unit,
    onActiveChanged: (Boolean) -> Unit = {},
) {
    MonitorLifecycleEffect(onActiveChanged)

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("cron_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitorHeader(
                title = "Cron",
                detail = "Coordinator schedules and recent outcomes. Read only.",
                refreshing = state.refreshing,
                onRefresh = onRefresh,
            )
        }
        item {
            LastUpdatedLabel(
                state = state,
                staleAfterMillis = CronViewModel.STALE_AFTER_MILLIS,
                label = "Cron",
            )
        }

        if (!state.endpointConfigured) {
            item {
                ErrorState(
                    title = "Endpoint required",
                    message = "Save the coordinator’s Tailnet endpoint before loading Cron.",
                )
            }
        } else {
            state.error?.let { error ->
                item {
                    ErrorState(
                        title = if (state.snapshot == null) "Cron unavailable" else "Cron data is stale",
                        message = error.message,
                        detail = error.detail,
                        compact = state.snapshot != null,
                        onRetry = onRefresh,
                    )
                }
            }

            val snapshot = state.snapshot
            when {
                snapshot == null && state.loading -> item { LoadingMonitor("Cron jobs") }
                snapshot == null && state.error == null -> item { LoadingMonitor("Cron jobs") }
                snapshot != null && snapshot.jobs.isEmpty() -> item {
                    StatusCard(
                        title = "No scheduled jobs",
                        status = "Empty",
                        tone = StatusTone.NEUTRAL,
                    ) {
                        Text(
                            "The coordinator returned an empty Cron job list.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                snapshot != null -> {
                    itemsIndexed(
                        items = snapshot.jobs,
                        key = { index, job -> "$index:${job.name}" },
                    ) { _, job ->
                        CronJobCard(job)
                    }
                }
            }
        }
    }
}

@Composable
private fun CronJobCard(job: CronJob) {
    val enabledLabel = when (job.enabledState) {
        true -> "Enabled"
        false -> "Disabled"
        null -> "Enabled unknown"
    }
    val tone = when {
        job.outcomeIsError -> StatusTone.ERROR
        job.enabledState == true -> StatusTone.GOOD
        else -> StatusTone.NEUTRAL
    }
    StatusCard(title = job.name, status = enabledLabel, tone = tone) {
        Text(
            text = job.schedule?.label ?: "Schedule not reported",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "State: ${job.status.humanized()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Next run: ${formatMonitorTimestamp(job.nextRunAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Last run: ${formatMonitorTimestamp(job.lastRunAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (job.outcomeIsError) {
                "Error: ${job.outcomeSummary}"
            } else {
                "Result: ${job.outcomeSummary}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (job.outcomeIsError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
private fun LoadingMonitor(label: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Loading $label…", style = MaterialTheme.typography.titleSmall)
        Text(
            "The current screen will refresh automatically while visible.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun String.humanized(): String = replace('_', ' ')
    .trim()
    .replaceFirstChar { it.uppercase() }
