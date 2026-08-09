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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun ApprovalInboxScreen(
    tasksState: ReadState<List<WorkspaceTask>>,
    onRefresh: () -> Unit,
    onOpenTask: (String) -> Unit,
    endpointOrigin: String? = null,
    taskSummaryLoader: TaskSummaryContentLoader = DefaultTaskSummaryContentLoader,
) {
    var inboxExpanded by rememberSaveable { mutableStateOf(false) }
    var summaryArtifact by remember { mutableStateOf<Artifact?>(null) }
    var summaryTaskTitle by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("approval_inbox_screen"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Approval inbox",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Coordinator-backed • review the request, current progress, and task summary before deciding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            }
        }

        when (tasksState) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("approval inbox", Modifier.padding(vertical = 48.dp)) }

            is ReadState.Error -> item {
                StateMessage(
                    title = "Approval inbox unavailable",
                    detail = tasksState.issue.message,
                    onRetry = onRefresh,
                )
            }

            is ReadState.Data -> {
                tasksState.issue?.let { issue -> item { IssueBanner(issue) } }
                val pending = tasksState.value.filter(WorkspaceTask::needsHumanAction)
                if (pending.isEmpty()) {
                    item {
                        StateMessage(
                            title = "Inbox clear",
                            detail = "No tasks currently require review or clarification.",
                        )
                    }
                } else {
                    items(
                        pending.collapsiblePreview(inboxExpanded, LIST_PREVIEW_COUNT),
                        key = WorkspaceTask::id,
                    ) { task ->
                        ApprovalTaskCard(
                            task = task,
                            onOpenTask = { onOpenTask(task.id) },
                            onViewTaskSummary = { artifact ->
                                summaryArtifact = artifact
                                summaryTaskTitle = task.title
                            },
                        )
                    }
                    item {
                        CollapsibleListToggle(
                            totalCount = pending.size,
                            previewCount = LIST_PREVIEW_COUNT,
                            expanded = inboxExpanded,
                            onToggle = { inboxExpanded = !inboxExpanded },
                            tag = "approval_inbox_toggle",
                        )
                    }
                }
            }
        }
    }

    summaryArtifact?.let { artifact ->
        TaskSummaryDialog(
            artifact = artifact,
            taskTitle = summaryTaskTitle,
            endpointOrigin = endpointOrigin,
            loader = taskSummaryLoader,
            onDismiss = { summaryArtifact = null },
        )
    }
}

@Composable
private fun ApprovalTaskCard(
    task: WorkspaceTask,
    onOpenTask: () -> Unit,
    onViewTaskSummary: (Artifact) -> Unit,
) {
    val clarification = task.isClarificationRequest()
    val reviewSummary = task.reviewSummaryArtifact()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("approval_task_${task.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = task.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusPill(
                    if (clarification) {
                        "needs clarification"
                    } else if (task.status == "waiting_for_approval") {
                        "awaiting approval"
                    } else {
                        "review"
                    },
                )
            }

            task.description?.takeIf { it.isNotBlank() }?.let { description ->
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            ApprovalRequest(task = task, clarification = clarification)

            reviewSummary?.let { artifact ->
                ApprovalReviewSummary(
                    task = task,
                    artifact = artifact,
                    onViewTaskSummary = { onViewTaskSummary(artifact) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ApprovalMetric(
                    label = "Worker",
                    value = task.assignedWorker?.name ?: "—",
                    modifier = Modifier.weight(1f),
                )
                ApprovalMetric(
                    label = "Attempt",
                    value = task.attemptLabel(),
                    modifier = Modifier.weight(1f),
                )
                ApprovalMetric(
                    label = "Verify",
                    value = task.verificationSummary.approvalLabel(),
                    modifier = Modifier.weight(1f),
                )
            }

            VerificationGateSummary(task.verificationSummary)

            OutlinedButton(
                onClick = onOpenTask,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open task detail")
            }
        }
    }
}

@Composable
private fun ApprovalRequest(task: WorkspaceTask, clarification: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (clarification) {
                    "Worker needs an answer"
                } else {
                    "Worker is asking approval to"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = task.approvalRequestText(clarification),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ApprovalReviewSummary(
    task: WorkspaceTask,
    artifact: Artifact,
    onViewTaskSummary: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Current progress",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = task.approvalProgress(),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Human review",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (artifact.isTaskSummary()) {
                        "Read the task summary for the committed diff, verification evidence, and the remaining approve or reject decision."
                    } else {
                        "Open task detail to download the ${artifact.reviewSummaryLabel()} with the committed diff, verification evidence, and the remaining decision."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (artifact.isTaskSummary()) {
                OutlinedButton(
                    onClick = onViewTaskSummary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("view_task_summary_${task.id}"),
                ) {
                    Text("View task summary")
                }
            }
        }
    }
}

@Composable
private fun ApprovalMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun VerificationGateSummary(summary: VerificationSummary) {
    if (summary.required.isEmpty() || summary.passed) return
    val entries = listOfNotNull(
        summary.missing.takeIf { it.isNotEmpty() }?.let { "Missing: ${it.joinToString()}" },
        summary.pending.takeIf { it.isNotEmpty() }?.let { "Pending: ${it.joinToString()}" },
        summary.failing.takeIf { it.isNotEmpty() }?.let { "Failed: ${it.joinToString()}" },
    )
    if (entries.isEmpty()) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("Verification gates", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            entries.forEach { entry -> Text(entry, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun WorkspaceTask.isClarificationRequest(): Boolean =
    !clarificationQuestion.isNullOrBlank() &&
        status == "waiting_for_approval" &&
        clarificationAnswer.isNullOrBlank()

private fun WorkspaceTask.approvalRequestText(clarification: Boolean): String = when {
    clarification -> clarificationQuestion.orEmpty().trim()
    !approvalAction.isNullOrBlank() -> approvalAction.orEmpty().trim()
    else -> result.stringValue("approval_action")
        ?: result.stringValue("requested_action")
        ?: result.stringValue("action")
        ?: "No explicit action was supplied; inspect the result and evidence before deciding."
}

private fun WorkspaceTask.approvalProgress(): String =
    result.stringValue("agent_output")?.takeLast(800)
        ?: latestActivity?.message?.trim()?.takeIf { it.isNotEmpty() }
        ?: "The worker returned no progress summary."

private fun WorkspaceTask.reviewSummaryArtifact(): Artifact? =
    artifacts.firstOrNull(Artifact::isReviewSummaryArtifact)

private fun Artifact.isReviewSummaryArtifact(): Boolean =
    role() in setOf("task_summary", "hermes_review_summary", "hermes_agent_report")

private fun Artifact.isTaskSummary(): Boolean = role() == "task_summary"

private fun Artifact.reviewSummaryLabel(): String =
    if (isTaskSummary()) "task summary" else "review summary"

private fun Artifact.role(): String? =
    (metadata["role"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

private fun JsonElement?.stringValue(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)
        ?.takeIf(JsonPrimitive::isString)
        ?.contentOrNull
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

private fun WorkspaceTask.attemptLabel(): String = when {
    maxAttempts > 0 -> "$attemptCount / $maxAttempts"
    else -> attemptCount.toString()
}

private fun VerificationSummary.approvalLabel(): String = when {
    required.isEmpty() -> "No gate"
    passed -> "Passed"
    failing.isNotEmpty() -> "Failing"
    missing.isNotEmpty() -> "Missing"
    else -> "Pending"
}
