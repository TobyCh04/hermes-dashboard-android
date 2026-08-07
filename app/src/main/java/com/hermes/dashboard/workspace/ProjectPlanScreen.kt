package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class ProjectPlanDraft(
    val name: String,
    val status: String,
    val progress: String,
    val phase: String,
    val nextStep: String,
    val deadline: String,
    val category: String,
) {
    companion object {
        fun from(project: ProjectSummary?): ProjectPlanDraft = ProjectPlanDraft(
            name = project?.name.orEmpty(),
            status = project?.status.orEmpty(),
            progress = project?.progress?.toString().orEmpty(),
            phase = project?.phase.orEmpty(),
            nextStep = project?.nextStep.orEmpty(),
            deadline = project?.deadline.orEmpty(),
            category = project?.category.orEmpty(),
        )
    }
}

@Composable
fun ProjectPlanScreen(
    projectId: String,
    fallbackProject: ProjectSummary?,
    planState: ReadState<ProjectPlanResponse>,
    mutation: MutationUiState,
    onRefresh: () -> Unit,
    onSave: (ProjectPlanUpdateRequest) -> Unit,
) {
    val plan = planState.valueOrNull()
    val sourceSha = plan?.sync?.sha256
    var draft by remember(projectId) {
        mutableStateOf(ProjectPlanDraft.from(plan?.project ?: fallbackProject))
    }
    var idempotencyKey by remember(projectId) {
        mutableStateOf(newIdempotencyKey("project-plan-save"))
    }
    var attempted by rememberSaveable(projectId) { mutableStateOf(false) }

    LaunchedEffect(sourceSha) {
        plan?.project?.let { project ->
            draft = ProjectPlanDraft.from(project)
            attempted = false
            idempotencyKey = newIdempotencyKey("project-plan-save")
        }
    }

    val progress = draft.progress.toIntOrNull()
    val validationError = when {
        draft.name.isBlank() -> "Project name is required"
        progress == null || progress !in 0..100 -> "Progress must be an integer from 0 to 100"
        else -> null
    }

    fun updateDraft(next: ProjectPlanDraft) {
        draft = next
        attempted = false
        idempotencyKey = newIdempotencyKey("project-plan-save")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("project_plan_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Edit project plan",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "This updates the coordinator-owned project projection and its synchronized .hermes/plans document. It never edits a worker worktree.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when (planState) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("project plan", Modifier.padding(vertical = 24.dp)) }
            is ReadState.Error -> item {
                StateMessage(
                    title = "Project plan unavailable",
                    detail = planState.issue.message,
                    modifier = Modifier.padding(vertical = 12.dp),
                    onRetry = onRefresh,
                )
            }
            is ReadState.Data -> {
                planState.issue?.let { issue -> item { IssueBanner(issue) } }
                item {
                    Text(
                        "Source: ${planState.value.relativePath ?: planState.value.path ?: "coordinator project plan"} • revision ${sourceSha?.take(12) ?: "missing"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { updateDraft(draft.copy(name = it)) },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            OutlinedTextField(
                value = draft.status,
                onValueChange = { updateDraft(draft.copy(status = it)) },
                label = { Text("Status") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.progress,
                    onValueChange = { updateDraft(draft.copy(progress = it)) },
                    label = { Text("Progress (0–100)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.category,
                    onValueChange = { updateDraft(draft.copy(category = it)) },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            OutlinedTextField(
                value = draft.phase,
                onValueChange = { updateDraft(draft.copy(phase = it)) },
                label = { Text("Phase") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            OutlinedTextField(
                value = draft.nextStep,
                onValueChange = { updateDraft(draft.copy(nextStep = it)) },
                label = { Text("Next step") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            OutlinedTextField(
                value = draft.deadline,
                onValueChange = { updateDraft(draft.copy(deadline = it)) },
                label = { Text("Deadline") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Use the coordinator's existing date format.") },
            )
        }

        plan?.markdown?.takeIf { it.isNotBlank() }?.let { markdown ->
            item {
                DetailCard(title = "Synchronized Markdown preview") {
                    Text(
                        markdown.take(12_000),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (markdown.length > 12_000) {
                        Text(
                            "Preview truncated on Android.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            if (attempted && validationError != null) {
                Text(validationError, color = MaterialTheme.colorScheme.error)
            }
            mutation.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            mutation.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!mutation.isOnline) {
                Text(
                    "Plan writes are disabled while offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    attempted = true
                    if (validationError == null && sourceSha != null) {
                        onSave(
                            ProjectPlanUpdateRequest(
                                name = draft.name.trim(),
                                status = draft.status.trim().ifBlank { null },
                                progress = progress,
                                phase = draft.phase.trim().ifBlank { null },
                                nextStep = draft.nextStep.trim().ifBlank { null },
                                deadline = draft.deadline.trim().ifBlank { null },
                                category = draft.category.trim().ifBlank { null },
                                sourceSha256 = sourceSha,
                                idempotencyKey = idempotencyKey,
                            ),
                        )
                    }
                },
                enabled = mutation.isOnline && !mutation.isBusy && sourceSha != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_project_plan"),
            ) {
                Text(if (mutation.isBusy) "Saving…" else "Save project plan")
            }
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Text("Reload plan")
            }
        }
    }
}
