package com.hermes.dashboard.cron

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.hermesColors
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
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class CronAction(
    val confirmationTitle: String,
    val confirmationButton: String,
    val confirmationDetail: String,
) {
    TRIGGER(
        confirmationTitle = "Run cron job?",
        confirmationButton = "Run now",
        confirmationDetail = "This starts the job immediately. A network timeout can leave its run outcome unknown, so Cron will refresh after the request.",
    ),
    PAUSE(
        confirmationTitle = "Pause cron job?",
        confirmationButton = "Pause",
        confirmationDetail = "The coordinator will keep the job but stop future scheduled runs until it is resumed.",
    ),
    RESUME(
        confirmationTitle = "Resume cron job?",
        confirmationButton = "Resume",
        confirmationDetail = "The coordinator will restore future scheduled runs for this job.",
    ),
    REMOVE(
        confirmationTitle = "Remove cron job?",
        confirmationButton = "Remove",
        confirmationDetail = "The coordinator will remove this job from its schedule.",
    ),
}

private data class CronActionCandidate(
    val job: CronJob,
    val action: CronAction,
)

private val cronActionButtonModifier = Modifier
    .width(76.dp)
    .height(40.dp)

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
    var confirmationCandidate by remember { mutableStateOf<CronActionCandidate?>(null) }
    var confirmationWarning by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(actionState.isBusy, actionState.isOnline) {
        if (actionState.isBusy || !actionState.isOnline) confirmationCandidate = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyCronContent(
            state = state,
            onRefresh = onRefresh,
            actionState = actionState,
            confirmationWarning = confirmationWarning,
            jobsExpanded = jobsExpanded,
            onJobsExpandedChanged = { jobsExpanded = it },
            onActionRequested = { job, action ->
                if (!actionState.isBusy && actionState.isOnline) {
                    confirmationWarning = null
                    confirmationCandidate = CronActionCandidate(job, action)
                }
            },
        )
        confirmationCandidate?.let { candidate ->
            CronActionConfirmationDialog(
                candidate = candidate,
                actionState = actionState,
                onDismiss = { confirmationCandidate = null },
                onConfirm = {
                    if (!actionState.isBusy && actionState.isOnline) {
                        val latestJob = state.snapshot?.jobs
                            ?.firstOrNull { it.identity == candidate.job.identity }
                        confirmationCandidate = null
                        if (latestJob == null || latestJob != candidate.job) {
                            confirmationWarning =
                                "Cron job changed while confirmation was open. Refreshing its state."
                            onRefresh()
                        } else {
                            confirmationWarning = null
                            when (candidate.action) {
                                CronAction.TRIGGER -> onTrigger(latestJob)
                                CronAction.PAUSE -> onPause(latestJob)
                                CronAction.RESUME -> onResume(latestJob)
                                CronAction.REMOVE -> onRemove(latestJob)
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun CronActionConfirmationDialog(
    candidate: CronActionCandidate,
    actionState: CronActionUiState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val busy = actionState.isBusy
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(candidate.action.confirmationTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(candidate.job.name, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Schedule: ${candidate.job.schedule?.label ?: "Schedule not reported"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = candidate.action.confirmationDetail,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy && actionState.isOnline,
                modifier = Modifier.testTag("cron_confirmation_confirm"),
            ) {
                Text(candidate.action.confirmationButton)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        },
    )
}

@Composable
private fun LazyCronContent(
    state: MonitorUiState<CronSnapshot>,
    onRefresh: () -> Unit,
    actionState: CronActionUiState,
    confirmationWarning: String?,
    jobsExpanded: Boolean,
    onJobsExpandedChanged: (Boolean) -> Unit,
    onActionRequested: (CronJob, CronAction) -> Unit,
) {
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("cron_monitor_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            MonitorHeader(
                title = "Cron",
                detail = "Coordinator schedules and recent outcomes. Drag a job left or use Actions.",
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
            item { Text(message, color = MaterialTheme.hermesColors.success) }
        }
        actionState.error?.let { error ->
            item { Text(error, color = MaterialTheme.colorScheme.error) }
        }
        if (!actionState.isOnline) {
            item {
                Text(
                    "Cron writes are disabled while the device is offline.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        confirmationWarning?.let { warning ->
            item { Text(warning, color = MaterialTheme.colorScheme.error) }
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
                            onActionRequested = onActionRequested,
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
    onActionRequested: (CronJob, CronAction) -> Unit,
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
    val revealWidth = 252.dp
    val revealWidthPx = with(density) { revealWidth.toPx() }
    val axisSlopPx = with(density) { 4.dp.toPx() }
    var offsetPx by rememberSaveable(job.identity) { mutableFloatStateOf(0f) }
    var actionsMenuExpanded by rememberSaveable(job.identity) { mutableStateOf(false) }
    val actionsVisible = offsetPx < -1f
    val writesEnabled = !actionState.isBusy && actionState.isOnline
    val pauseOrResume = if (job.enabledState == false) CronAction.RESUME else CronAction.PAUSE

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cron_job_${job.identity}")
            .pointerInput(job.identity, revealWidthPx) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    var accumulatedX = 0f
                    var accumulatedY = 0f
                    var draggingHorizontally = false
                    var tracking = true

                    while (tracking) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == firstDown.id } ?: break
                        val deltaX = change.position.x - change.previousPosition.x
                        val deltaY = change.position.y - change.previousPosition.y

                        if (draggingHorizontally) {
                            offsetPx = (offsetPx + deltaX).coerceIn(-revealWidthPx, 0f)
                            change.consume()
                        } else {
                            accumulatedX += deltaX
                            accumulatedY += deltaY
                            val horizontalDistance = abs(accumulatedX)
                            val verticalDistance = abs(accumulatedY)
                            when {
                                horizontalDistance >= axisSlopPx && horizontalDistance > verticalDistance -> {
                                    draggingHorizontally = true
                                    // Apply the whole movement accumulated before direction lock so
                                    // the card remains under the finger instead of jumping after slop.
                                    offsetPx = (offsetPx + accumulatedX).coerceIn(-revealWidthPx, 0f)
                                    change.consume()
                                }

                                verticalDistance >= axisSlopPx && verticalDistance > horizontalDistance -> {
                                    tracking = false
                                }
                            }
                        }

                        if (!change.pressed) tracking = false
                    }
                }
            },
    ) {
        if (actionsVisible) {
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { if (writesEnabled) onActionRequested(job, CronAction.TRIGGER) },
                    enabled = writesEnabled,
                    modifier = cronActionButtonModifier.testTag("cron_action_trigger_${job.identity}"),
                    contentPadding = ButtonDefaults.ContentPadding,
                ) { Text("Run now", style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    onClick = { if (writesEnabled) onActionRequested(job, pauseOrResume) },
                    enabled = writesEnabled,
                    modifier = cronActionButtonModifier.testTag("cron_action_pause_${job.identity}"),
                    contentPadding = ButtonDefaults.ContentPadding,
                ) { Text(if (pauseOrResume == CronAction.RESUME) "Resume" else "Pause", style = MaterialTheme.typography.labelSmall) }
                TextButton(
                    onClick = { if (writesEnabled) onActionRequested(job, CronAction.REMOVE) },
                    enabled = writesEnabled,
                    modifier = cronActionButtonModifier.testTag("cron_action_remove_${job.identity}"),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Remove", style = MaterialTheme.typography.labelSmall) }
            }
        }

        StatusCard(
            title = job.name,
            status = enabledLabel,
            tone = tone,
            modifier = Modifier
                .offset { IntOffset(offsetPx.roundToInt(), 0) }
                .testTag("cron_job_content_${job.identity}"),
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
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(
                    onClick = { actionsMenuExpanded = true },
                    enabled = writesEnabled,
                    modifier = Modifier.testTag("cron_actions_menu_${job.identity}"),
                ) { Text("Actions") }
                DropdownMenu(
                    expanded = actionsMenuExpanded,
                    onDismissRequest = { actionsMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Run now") },
                        onClick = {
                            actionsMenuExpanded = false
                            onActionRequested(job, CronAction.TRIGGER)
                        },
                        enabled = writesEnabled,
                        modifier = Modifier.testTag("cron_menu_trigger_${job.identity}"),
                    )
                    DropdownMenuItem(
                        text = { Text(if (pauseOrResume == CronAction.RESUME) "Resume" else "Pause") },
                        onClick = {
                            actionsMenuExpanded = false
                            onActionRequested(job, pauseOrResume)
                        },
                        enabled = writesEnabled,
                        modifier = Modifier.testTag("cron_menu_pause_${job.identity}"),
                    )
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            actionsMenuExpanded = false
                            onActionRequested(job, CronAction.REMOVE)
                        },
                        enabled = writesEnabled,
                        modifier = Modifier.testTag("cron_menu_remove_${job.identity}"),
                    )
                }
            }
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
