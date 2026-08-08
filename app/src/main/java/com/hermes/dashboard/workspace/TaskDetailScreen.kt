package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
    mutation: MutationUiState,
    onRefresh: () -> Unit,
    onPause: (Boolean, String) -> Unit,
    onDependencies: (List<String>, String) -> Unit,
    onRetry: (String, String) -> Unit,
    onDecision: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onAnswerClarification: (String, String) -> Unit,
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TaskOverview(task = task, allTasks = allTasks, onRefresh = onRefresh)
                    if (!task.clarificationQuestion.isNullOrBlank() && task.clarificationAnswer.isNullOrBlank()) {
                        ClarificationScreen(
                            task = task,
                            mutation = mutation,
                            onAnswer = onAnswerClarification,
                        )
                    }
                    TaskActionBar(
                        task = task,
                        allTasks = allTasks,
                        mutation = mutation,
                        onPause = onPause,
                        onDependencies = onDependencies,
                        onRetry = onRetry,
                        onDecision = onDecision,
                        onDelete = onDelete,
                    )
                }
            }

            TaskDetailSection.EVIDENCE -> item {
                ArtifactList(
                    task = task,
                    endpointOrigin = endpointOrigin,
                    mutation = mutation,
                    onRefresh = onRefresh,
                )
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
    var dependenciesExpanded by rememberSaveable(task.id) { mutableStateOf(false) }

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
                task.dependencies
                    .collapsiblePreview(dependenciesExpanded, DEPENDENCY_PREVIEW_COUNT)
                    .forEach { dependencyId ->
                    Text(
                        text = titles[dependencyId]?.title ?: "Task …${dependencyId.takeLast(8)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                CollapsibleListToggle(
                    totalCount = task.dependencies.size,
                    previewCount = DEPENDENCY_PREVIEW_COUNT,
                    expanded = dependenciesExpanded,
                    onToggle = { dependenciesExpanded = !dependenciesExpanded },
                    tag = "task_dependencies_toggle",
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
internal fun DetailCard(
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

private fun jsonDisplay(value: kotlinx.serialization.json.JsonElement): String =
    (value as? JsonPrimitive)?.contentOrNull ?: value.toString()

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1_024 -> "$bytes B"
    bytes < 1_048_576 -> "${bytes / 1_024} KB"
    bytes < 1_073_741_824 -> "${bytes / 1_048_576} MB"
    else -> "${bytes / 1_073_741_824} GB"
}
