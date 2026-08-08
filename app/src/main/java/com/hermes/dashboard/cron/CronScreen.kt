package com.hermes.dashboard.cron

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight

import com.hermes.dashboard.monitoring.ErrorState
import com.hermes.dashboard.monitoring.LastUpdatedLabel
import com.hermes.dashboard.monitoring.MonitorHeader
import com.hermes.dashboard.monitoring.MonitorLifecycleEffect
import com.hermes.dashboard.monitoring.MonitorUiState
import com.hermes.dashboard.monitoring.StatusCard
import com.hermes.dashboard.monitoring.StatusTone
import com.hermes.dashboard.monitoring.formatMonitorTimestamp
import com.hermes.dashboard.workspace.CollapsibleListToggle
import com.hermes.dashboard.workspace.LIST_PREVIEW_COUNT
import com.hermes.dashboard.workspace.collapsiblePreview
import kotlin.math.roundToInt

@Composable
fun CronScreen(
    state: MonitorUiState<CronSnapshot>,
    onRefresh: () -> Unit,
    onActiveChanged: (Boolean) -> Unit = {},
    actionState: CronActionUiState = CronActionUiState(),
    onPause: (CronJob) -> Unit = {},
    onResume: (CronJob) -> Unit = {},
    onTrigger: (CronJob) -> Unit = {},
    onRemove: (CronJob) -> Unit = {},
) {
    MonitorLifecycleEffect(onActiveChanged)
    var jobsExpanded by rememberSaveable { mutableStateOf(false) }
    var removalCandidate by remember { mutableStateOf<CronJob?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyCronContent(
            state = state,
            onRefresh = onRefresh,
            actionState = actionState,
            jobsExpanded = jobsExpanded,
            onJobsExpandedChanged = { jobsExpanded = it },
            onPause = onPause,
            onResume = onResume,
            onTrigger = onTrigger,
            onRemoveRequested = { removalCandidate = it },
        )
        removalCandidate?.let { job ->
            AlertDialog(
                onDismissRequest = { removalCandidate = null },
                title = { Text("Remove cron job?") },
                text = { Text("${job.name} will be removed from the coordinator schedule.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            removalCandidate = null
                            onRemove(job)
                        },
                    ) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { removalCandidate = null }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun LazyCronContent(
    state: MonitorUiState<CronSnapshot>,
    onRefresh: () -> Unit,
    actionState: CronActionUiState,
    jobsExpanded: Boolean,
    onJobsExpandedChanged: (Boolean) -> Unit,
    onPause: (CronJob) -> Unit,
    onResume: (CronJob) -> Unit,
    onTrigger: (CronJob) -> Unit,
    onRemoveRequested: (CronJob) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("cron_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitorHeader(
                title = "Cron",
                detail = "Coordinator schedules and recent outcomes. Drag a job left for actions.",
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
        actionState.message?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.primary) }
        }
        actionState.error?.let { error ->
            item { Text(error, color = MaterialTheme.colorScheme.error) }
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
                    items(
                        items = snapshot.jobs.collapsiblePreview(jobsExpanded, LIST_PREVIEW_COUNT),
                        key = { job -> job.identity },
                    ) { job ->
                        CronJobCard(
                            job = job,
                            actionState = actionState,
                            onPause = onPause,
                            onResume = onResume,
                            onTrigger = onTrigger,
                            onRemoveRequested = onRemoveRequested,
                        )
                    }
                    item {
                        CollapsibleListToggle(
                            totalCount = snapshot.jobs.size,
                            previewCount = LIST_PREVIEW_COUNT,
                            expanded = jobsExpanded,
                            onToggle = { onJobsExpandedChanged(!jobsExpanded) },
                            tag = "cron_jobs_toggle",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CronJobCard(
    job: CronJob,
    actionState: CronActionUiState,
    onPause: (CronJob) -> Unit,
    onResume: (CronJob) -> Unit,
    onTrigger: (CronJob) -> Unit,
    onRemoveRequested: (CronJob) -> Unit,
) {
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
    val density = LocalDensity.current
    val revealWidth = 260.dp
    val revealWidthPx = with(density) { revealWidth.toPx() }
    val revealThresholdPx = with(density) { 56.dp.toPx() }
    var offsetPx by rememberSaveable(job.identity) { mutableFloatStateOf(0f) }
    val actionsVisible = offsetPx < -1f
    val busy = actionState.inFlightJobId == job.identity

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cron_job_${job.identity}"),
    ) {
        if (actionsVisible) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { if (!busy) onTrigger(job) },
                    enabled = !busy,
                ) { Text("Run now") }
                TextButton(
                    onClick = {
                        if (!busy) {
                            if (job.enabledState == false) onResume(job) else onPause(job)
                        }
                    },
                    enabled = !busy,
                ) { Text(if (job.enabledState == false) "Resume" else "Pause") }
                TextButton(
                    onClick = { if (!busy) onRemoveRequested(job) },
                    enabled = !busy,
                ) { Text("Remove") }
            }
        }

        StatusCard(
            title = job.name,
            status = enabledLabel,
            tone = tone,
            modifier = Modifier
                .offset { IntOffset(offsetPx.roundToInt(), 0) }
                .pointerInput(job.identity) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            offsetPx = (offsetPx + dragAmount).coerceIn(-revealWidthPx, 0f)
                        },
                        onDragEnd = {
                            offsetPx = if (offsetPx <= -revealThresholdPx) -revealWidthPx else 0f
                        },
                        onDragCancel = { offsetPx = 0f },
                    )
                },
        ) {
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

private val CronJob.identity: String
    get() = id.ifBlank { name }

private fun String.humanized(): String = replace('_', ' ')
    .trim()
    .replaceFirstChar { it.uppercase() }
