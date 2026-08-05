package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private enum class TaskDetailSection(val label: String) {
    OVERVIEW("Overview"),
    EVIDENCE("Evidence"),
    ACTIVITY("Activity"),
}

@Composable
fun TaskDetailScreen(
    taskId: String,
    taskState: ReadState<WorkspaceTask>,
    fallbackTask: WorkspaceTask?,
    allTasks: List<WorkspaceTask>,
    activityState: ReadState<List<ActivityEvent>>,
    endpointOrigin: String?,
    onRefresh: () -> Unit,
) {
    val task = taskState.valueOrNull() ?: fallbackTask
    var selectedSectionName by rememberSaveable(taskId) {
        mutableStateOf(TaskDetailSection.OVERVIEW.name)
    }
    val selectedSection = TaskDetailSection.entries.firstOrNull { it.name == selectedSectionName }
        ?: TaskDetailSection.OVERVIEW

    if (task == null) {
        when (taskState) {
            is ReadState.Error -> StateMessage(
                title = "Task detail unavailable",
                detail = taskState.issue.message,
                onRetry = onRefresh,
            )

            else -> LoadingMessage("task detail")
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("task_detail_screen"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = task.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(if (task.paused) "paused" else task.status)
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskDetailSection.entries.forEach { section ->
                    FilterChip(
                        selected = selectedSection == section,
                        onClick = { selectedSectionName = section.name },
                        label = { Text(section.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item { SnapshotFreshness("Task detail", taskState) }

        if (taskState is ReadState.Error) {
            item { IssueBanner(taskState.issue) }
        } else if (taskState is ReadState.Data) {
            taskState.issue?.let { issue -> item { IssueBanner(issue) } }
            if (taskState.refreshing) {
                item {
                    Text(
                        text = "Refreshing task detail…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        when (selectedSection) {
            TaskDetailSection.OVERVIEW -> item {
                TaskOverview(task = task, allTasks = allTasks, onRefresh = onRefresh)
            }

            TaskDetailSection.EVIDENCE -> item {
                TaskEvidence(task = task, endpointOrigin = endpointOrigin)
            }

            TaskDetailSection.ACTIVITY -> item {
                TaskActivityScreen(state = activityState, taskId = task.id)
            }
        }
    }
}

@Composable
private fun TaskOverview(
    task: WorkspaceTask,
    allTasks: List<WorkspaceTask>,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        task.description?.takeIf { it.isNotBlank() }?.let { description ->
            DetailCard(title = "Instructions") {
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
        }

        DetailCard(title = "Execution") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailFact("Attempts", "${task.attemptCount}/${task.maxAttempts}", Modifier.weight(1f))
                DetailFact("Machine", task.machine ?: "Not set", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailFact("Branch", task.branch ?: "Not set", Modifier.weight(1f))
                DetailFact(
                    "Repository",
                    coordinatorLabel(task.repository),
                    Modifier.weight(1f),
                )
            }
        }

        DetailCard(title = "Worker state") {
            val worker = task.assignedWorker
            Text(
                text = worker?.name ?: task.assignedWorkerId ?: "Unassigned",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = worker?.let { "${it.machine ?: "Unknown machine"} • ${humanize(it.status)}" }
                    ?: "No worker summary is available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            task.lease?.let { lease ->
                Text(
                    text = "Lease expires ${formatTimestamp(lease.expiresAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        DetailCard(title = "Dependencies") {
            if (task.dependencies.isEmpty()) {
                Text("No dependencies", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val titles = allTasks.associateBy(WorkspaceTask::id)
                task.dependencies.forEach { dependencyId ->
                    Text(
                        text = titles[dependencyId]?.title ?: "Task …${dependencyId.takeLast(8)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        task.clarificationQuestion?.takeIf { it.isNotBlank() }?.let { question ->
            DetailCard(title = "Clarification") {
                Text(question)
                Text(
                    text = task.clarificationAnswer?.takeIf { it.isNotBlank() }
                        ?: "Awaiting an answer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        task.error?.let { error ->
            DetailCard(title = "Error") {
                Text(
                    text = jsonDisplay(error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        task.result?.let { result ->
            DetailCard(title = "Result") {
                Text(
                    text = jsonDisplay(result).take(800),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Text(
            text = "Created ${formatTimestamp(task.createdAt)} • Updated ${formatTimestamp(task.updatedAt)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
            Text("Refresh task")
        }
    }
}

@Composable
private fun TaskEvidence(task: WorkspaceTask, endpointOrigin: String?) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DetailCard(title = "Verification results") {
            val summary = task.verificationSummary
            Text(
                text = if (summary.passed) "All required checks passed" else "Verification incomplete",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.passed) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
            if (summary.missing.isNotEmpty()) {
                Text("Missing: ${summary.missing.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.failing.isNotEmpty()) {
                Text("Failing: ${summary.failing.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.pending.isNotEmpty()) {
                Text("Pending: ${summary.pending.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.results.isEmpty()) {
                Text(
                    "No verification results submitted.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                summary.results.forEach { result ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = result.name,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                StatusPill(result.status)
                            }
                            result.summary?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = formatTimestamp(result.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        DetailCard(title = "Artifacts") {
            if (task.artifacts.isEmpty()) {
                Text(
                    "No artifacts submitted.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                task.artifacts.forEach { artifact ->
                    val downloadUrl = endpointOrigin?.let { origin ->
                        resolveArtifactDownloadUrl(origin, artifact.downloadUrl)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 1.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = artifact.kind,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = listOfNotNull(
                                    artifact.sizeBytes?.let(::formatBytes),
                                    artifact.createdAt?.let(::formatTimestamp),
                                ).joinToString(" • ").ifBlank { "Artifact metadata available" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (downloadUrl != null) {
                                Button(
                                    onClick = { uriHandler.openUri(downloadUrl) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Download artifact")
                                }
                            } else {
                                Text(
                                    text = "Download unavailable (URI-only reference)",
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
private fun DetailCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}

@Composable
private fun DetailFact(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun coordinatorLabel(value: String?): String {
    if (value.isNullOrBlank()) return "Not set"
    return value.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
}

private fun jsonDisplay(value: kotlinx.serialization.json.JsonElement): String =
    (value as? JsonPrimitive)?.contentOrNull ?: value.toString()

private fun formatBytes(bytes: Long): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_048_576 -> "${bytes / 1_024} KB"
    bytes < 1_073_741_824 -> "${bytes / 1_048_576} MB"
    else -> "${bytes / 1_073_741_824} GB"
}
