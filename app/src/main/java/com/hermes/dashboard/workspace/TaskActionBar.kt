package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.hermesColors

private enum class TaskActionKind {
    APPROVE,
    REJECT,
    RETRY,
    PAUSE,
    RESUME,
    DEPENDENCIES,
    DELETE,
}

private data class PendingTaskAction(
    val kind: TaskActionKind,
    val idempotencyKey: String,
    val dependencies: List<String> = emptyList(),
)

@Composable
fun TaskActionBar(
    task: WorkspaceTask,
    allTasks: List<WorkspaceTask>,
    mutation: MutationUiState,
    onPause: (Boolean, String) -> Unit,
    onDependencies: (List<String>, String) -> Unit,
    onRetry: (String, String) -> Unit,
    onDecision: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var pendingKind by rememberSaveable(task.id) { mutableStateOf<String?>(null) }
    var pendingKey by rememberSaveable(task.id) { mutableStateOf("") }
    var note by rememberSaveable(task.id) { mutableStateOf("") }
    var selectedDependencies by rememberSaveable(task.id) {
        mutableStateOf(task.dependencies)
    }
    val pending = pendingKind?.let { name ->
        TaskActionKind.entries.firstOrNull { it.name == name }?.let { kind ->
            PendingTaskAction(kind, pendingKey, selectedDependencies)
        }
    }
    val revisionReady = task.revision.matches(Regex("[0-9a-f]{64}"))
    val writesEnabled = mutation.isOnline && !mutation.isBusy && revisionReady

    fun open(kind: TaskActionKind) {
        pendingKind = kind.name
        pendingKey = newIdempotencyKey(kind.name.lowercase())
        note = ""
        selectedDependencies = task.dependencies.filter { dependencyId ->
            allTasks.firstOrNull { it.id == dependencyId }?.isUnfinished() == true
        }
    }

    LaunchedEffect(mutation.message) {
        if (mutation.message != null) pendingKind = null
    }

    DetailCard(title = "Human actions") {
        TaskStateEvidenceSnapshot(task)
        if (!mutation.isOnline) {
            Text(
                "Writes are disabled while offline.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!revisionReady) {
            Text(
                "Refresh this task to obtain a server revision before changing it.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        mutation.message?.let {
            Text(it, color = MaterialTheme.hermesColors.success, style = MaterialTheme.typography.bodySmall)
        }
        mutation.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (task.status in setOf("review", "waiting_for_approval") && task.clarificationQuestion.isNullOrBlank()) {
            Button(
                onClick = { open(TaskActionKind.APPROVE) },
                enabled = writesEnabled && task.verificationSummary.passed,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Review and approve")
            }
            if (!task.verificationSummary.passed) {
                Text(
                    "Approval is locked until every required verification passes. Android never sends force approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(
                onClick = { open(TaskActionKind.REJECT) },
                enabled = writesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Review and reject")
            }
        }
        if (task.status == "failed") {
            Button(
                onClick = { open(TaskActionKind.RETRY) },
                enabled = writesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Review and retry")
            }
            if (task.attemptCount >= task.maxAttempts) {
                Text(
                    "This is an explicit human retry and may exceed the automatic attempt budget.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (task.status == "blocked") {
            OutlinedButton(
                onClick = { open(if (task.paused) TaskActionKind.RESUME else TaskActionKind.PAUSE) },
                enabled = writesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (task.paused) "Review and resume" else "Review and pause")
            }
            OutlinedButton(
                onClick = { open(TaskActionKind.DEPENDENCIES) },
                enabled = writesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Review dependency changes")
            }
            if (task.attemptCount == 0 && task.assignedWorkerId == null) {
                OutlinedButton(
                    onClick = { open(TaskActionKind.DELETE) },
                    enabled = writesEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Review deletion")
                }
            }
        }
        if (task.status !in setOf("review", "waiting_for_approval", "failed", "blocked")) {
            Text(
                "No human mutation is valid from ${humanize(task.status)}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pending?.let { action ->
        val presentation = presentationFor(action.kind)
        ApprovalConfirmationSheet(
            task = task,
            title = presentation.title,
            warning = presentation.warning,
            confirmLabel = presentation.confirmLabel,
            note = note,
            onNoteChange = { note = it },
            noteRequired = action.kind in setOf(TaskActionKind.REJECT, TaskActionKind.RETRY),
            confirmEnabled = writesEnabled && mutation.conflict == null,
            inFlight = mutation.isBusy,
            error = mutation.error,
            onConfirm = {
                when (action.kind) {
                    TaskActionKind.APPROVE -> onDecision("approve", note, action.idempotencyKey)
                    TaskActionKind.REJECT -> onDecision("reject", note, action.idempotencyKey)
                    TaskActionKind.RETRY -> onRetry(note, action.idempotencyKey)
                    TaskActionKind.PAUSE -> onPause(true, action.idempotencyKey)
                    TaskActionKind.RESUME -> onPause(false, action.idempotencyKey)
                    TaskActionKind.DEPENDENCIES -> onDependencies(
                        selectedDependencies,
                        action.idempotencyKey,
                    )
                    TaskActionKind.DELETE -> onDelete(action.idempotencyKey)
                }
            },
            onDismiss = { pendingKind = null },
            extraContent = if (action.kind == TaskActionKind.DEPENDENCIES) {
                {
                    DependencySelection(
                        task = task,
                        allTasks = allTasks,
                        selected = selectedDependencies,
                        onSelectedChange = { selectedDependencies = it },
                        enabled = !mutation.isBusy,
                    )
                }
            } else {
                null
            },
        )
    }
}

private data class ActionPresentation(
    val title: String,
    val warning: String,
    val confirmLabel: String,
)

private fun presentationFor(kind: TaskActionKind): ActionPresentation = when (kind) {
    TaskActionKind.APPROVE -> ActionPresentation(
        "Approve verified work?",
        "Only this human decision can move review work to done. Recheck the evidence snapshot below.",
        "Approve verified work",
    )
    TaskActionKind.REJECT -> ActionPresentation(
        "Reject this review?",
        "The task returns to failed. Record a specific reason so the next attempt has evidence to act on.",
        "Reject review",
    )
    TaskActionKind.RETRY -> ActionPresentation(
        "Queue another attempt?",
        "This increments the attempt count. The app will not retry this action automatically.",
        "Queue exact retry",
    )
    TaskActionKind.PAUSE -> ActionPresentation(
        "Pause blocked work?",
        "Paused work cannot be claimed even if its dependencies later clear.",
        "Pause task",
    )
    TaskActionKind.RESUME -> ActionPresentation(
        "Resume blocked work?",
        "The coordinator may make it claimable immediately when dependencies are satisfied.",
        "Resume task",
    )
    TaskActionKind.DEPENDENCIES -> ActionPresentation(
        "Replace dependencies?",
        "This replaces the full dependency set and can change whether the task is claimable.",
        "Apply dependency set",
    )
    TaskActionKind.DELETE -> ActionPresentation(
        "Delete unstarted task?",
        "Deletion is permanent and is accepted only for unstarted, unassigned blocked work.",
        "Delete task",
    )
}

@Composable
private fun DependencySelection(
    task: WorkspaceTask,
    allTasks: List<WorkspaceTask>,
    selected: List<String>,
    onSelectedChange: (List<String>) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Full dependency set", style = MaterialTheme.typography.titleSmall)
        val choices = allTasks.unfinishedDependencyCandidates(task.id)
        var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
        val selectedOutsidePreview = selected.any { selectedId ->
            choices.any { it.id == selectedId } && choices.indexOfFirst { it.id == selectedId } >= DEPENDENCY_PREVIEW_COUNT
        }
        val visibleChoices = if (!expanded && selectedOutsidePreview) {
            (choices.take(DEPENDENCY_PREVIEW_COUNT) + selected.mapNotNull { id -> choices.find { it.id == id } })
                .distinctBy(WorkspaceTask::id)
        } else {
            choices.collapsiblePreview(expanded, DEPENDENCY_PREVIEW_COUNT)
        }
        if (choices.isEmpty()) {
            Text("No other tasks are available.", style = MaterialTheme.typography.bodySmall)
        } else {
            visibleChoices.forEach { candidate ->
                val checked = candidate.id in selected
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = checked,
                            enabled = enabled,
                            role = Role.Checkbox,
                            onValueChange = { isChecked ->
                                onSelectedChange(
                                    if (isChecked) {
                                        (selected + candidate.id).distinct()
                                    } else {
                                        selected - candidate.id
                                    },
                                )
                            },
                        )
                        .padding(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(candidate.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                humanize(candidate.status),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            CollapsibleListToggle(
                totalCount = choices.size,
                previewCount = DEPENDENCY_PREVIEW_COUNT,
                expanded = expanded,
                onToggle = { expanded = !expanded },
                tag = "dependency_selection_toggle",
            )
        }
    }
}
