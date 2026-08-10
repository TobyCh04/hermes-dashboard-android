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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.hermes.dashboard.hermesColors
import kotlinx.serialization.json.JsonObject

private data class ProjectPlanDraft(
    val name: String,
    val status: String,
    val progress: String,
    val phase: String,
    val nextStep: String,
    val deadline: String,
    val category: String,
    val details: PlanDetails,
    val rawDetails: JsonObject,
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
            details = project?.details?.toPlanDetails().orEmpty(),
            rawDetails = project?.details ?: JsonObject(emptyMap()),
        )
    }
}

/**
 * Draft normalized the way a save round-trips through the coordinator: fields are
 * trimmed like the save request does, and the live task projection (task status,
 * title, missing flag) is stripped. Two drafts with the same normalized content
 * differ only in whitespace or joined task fields, so this is how the screen tells
 * its own save apart from an external plan change.
 */
private fun ProjectPlanDraft.normalizedForSyncComparison(): ProjectPlanDraft = copy(
    name = name.trim(),
    status = status.trim(),
    progress = progress.trim(),
    phase = phase.trim(),
    nextStep = nextStep.trim(),
    deadline = deadline.trim(),
    category = category.trim(),
    details = details.toPersisted(),
    rawDetails = rawDetails.withPlanDetails(details.toPersisted()),
)

@Composable
fun ProjectPlanScreen(
    projectId: String,
    fallbackProject: ProjectSummary?,
    planState: ReadState<ProjectPlanResponse>,
    mutation: MutationUiState,
    onRefresh: () -> Unit,
    onSave: (ProjectPlanUpdateRequest) -> Unit,
    onCreateTaskFromStep: (String, Int) -> Unit = { _, _ -> },
    onDirtyChanged: (Boolean) -> Unit = {},
    onClearMutationMessage: () -> Unit = {},
) {
    val plan = planState.valueOrNull()
    val sourceSha = plan?.sync?.sha256
    var draft by remember(projectId) {
        mutableStateOf(ProjectPlanDraft.from(plan?.project ?: fallbackProject))
    }
    var dirty by remember(projectId) { mutableStateOf(false) }
    var sourceChanged by remember(projectId) { mutableStateOf(false) }
    var lastSeenSha by remember(projectId) { mutableStateOf<String?>(null) }
    var idempotencyKey by remember(projectId) {
        mutableStateOf(newIdempotencyKey("project-plan-save"))
    }
    var attempted by rememberSaveable(projectId) { mutableStateOf(false) }

    // Track plan progress like the web plan dialog: while the screen is clean, every
    // polled plan snapshot is adopted. With unsaved edits, only joined task projection
    // fields are merged so status/title/missing-state changes still flow in live without
    // touching locally edited plan content. A plan-file revision change surfaces a reload
    // warning; if its persisted content matches the draft, it is our own save landing.
    LaunchedEffect(planState) {
        val currentPlan = planState.valueOrNull() ?: return@LaunchedEffect
        val sha = currentPlan.sync.sha256
        val incoming = ProjectPlanDraft.from(currentPlan.project)
        val revisionChanged = sha != null && sha != lastSeenSha
        val draftWithLiveTaskProjection = draft.copy(
            details = draft.details.mergeTaskProjectionsFrom(incoming.details),
        )
        lastSeenSha = sha
        when {
            !dirty -> {
                draft = incoming
                sourceChanged = false
                attempted = false
                idempotencyKey = newIdempotencyKey("project-plan-save")
            }
            revisionChanged &&
                incoming.normalizedForSyncComparison() == draft.normalizedForSyncComparison() -> {
                draft = incoming
                dirty = false
                sourceChanged = false
                attempted = false
                idempotencyKey = newIdempotencyKey("project-plan-save")
            }
            revisionChanged -> {
                draft = draftWithLiveTaskProjection
                sourceChanged = true
            }
            else -> draft = draftWithLiveTaskProjection
        }
    }
    LaunchedEffect(dirty, sourceSha) {
        onDirtyChanged(dirty && sourceSha != null)
    }

    val progress = draft.progress.toIntOrNull()
    val planConflict = mutation.conflict?.code == "stale_project_revision"
    val hasSourceConflict = sourceChanged || planConflict
    val validationError = when {
        draft.name.isBlank() -> "Project name is required"
        progress == null || progress !in 0..100 -> "Progress must be an integer from 0 to 100"
        else -> null
    }
    val cronControlsFeatureComplete = draft.details.hasCompleteCronControlsFeature()

    fun updateDraft(next: ProjectPlanDraft) {
        draft = next
        dirty = true
        attempted = false
        idempotencyKey = newIdempotencyKey("project-plan-save")
    }

    fun updatePhase(key: String, phase: PlanPhase) {
        updateDraft(draft.copy(details = draft.details.toMutableMap().apply { put(key, phase) }))
    }

    fun nextStepId(): Int = draft.details.values
        .flatMap { it.steps }
        .maxOfOrNull { it.id }
        ?.plus(1)
        ?: 1

    fun reloadPlan() {
        plan?.let { currentPlan ->
            draft = ProjectPlanDraft.from(currentPlan.project)
            lastSeenSha = currentPlan.sync.sha256
        }
        dirty = false
        sourceChanged = false
        attempted = false
        idempotencyKey = newIdempotencyKey("project-plan-save")
        onClearMutationMessage()
        onRefresh()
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
                    "Project plan",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Steps refresh live as their linked tasks progress. Step notes become task instructions when you create a task from a step, and the link is synchronized back to the coordinator plan.",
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
                        "Source: ${planState.value.relativePath ?: "coordinator project plan"} • revision ${sourceSha?.take(12) ?: "missing"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (hasSourceConflict) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_source_changed_warning"),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "The plan changed on the server while you were editing. Reload it before saving to avoid overwriting the external change.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = ::reloadPlan) {
                            Text("Reload plan")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { updateDraft(draft.copy(name = it)) },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_plan_name"),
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

        item {
            Card(modifier = Modifier.fillMaxWidth().testTag("plan_steps_card")) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Plan steps and linked tasks", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Use notes for the concrete instructions a worker task needs. Cron controls, such as pausing/removing a schedule or manually triggering it, can be captured here as explicit feature steps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (draft.details.isEmpty()) {
                        Text("No structured phases yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    draft.details.forEach { (phaseKey, phase) ->
                        PlanPhaseEditor(
                            phaseKey = phaseKey,
                            phase = phase,
                            onPhaseChanged = { updatePhase(phaseKey, it) },
                            onRemovePhase = {
                                updateDraft(draft.copy(details = draft.details - phaseKey))
                            },
                            onAddStep = {
                                updatePhase(
                                    phaseKey,
                                    phase.copy(
                                        steps = phase.steps + PlanStep(
                                            id = nextStepId(),
                                            name = "New step",
                                        ),
                                    ),
                                )
                            },
                            onCreateTask = { step -> onCreateTaskFromStep(phaseKey, step.id) },
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            updateDraft(draft.copy(details = draft.details.withCronControlsFeature()))
                        },
                        enabled = !cronControlsFeatureComplete,
                        modifier = Modifier.fillMaxWidth().testTag("add_cron_controls_feature"),
                    ) {
                        Text(
                            if (cronControlsFeatureComplete) {
                                "Cron controls feature steps added"
                            } else {
                                "Add cron controls feature steps"
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val key = nextPhaseKey(draft.details)
                            updateDraft(
                                draft.copy(
                                    details = draft.details + (
                                        key to PlanPhase(
                                            status = "pending",
                                            steps = listOf(PlanStep(nextStepId(), "New step")),
                                        )
                                        ),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("add_plan_phase"),
                    ) { Text("Add phase") }
                }
            }
        }

        plan?.markdown?.takeIf { it.isNotBlank() }?.let { markdown ->
            item {
                DetailCard(title = "Synchronized Markdown preview") {
                    Text(markdown.take(12_000), style = MaterialTheme.typography.bodySmall)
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
            mutation.message?.let { Text(it, color = MaterialTheme.hermesColors.success) }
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
                    if (!hasSourceConflict && validationError == null && sourceSha != null) {
                        onSave(
                            ProjectPlanUpdateRequest(
                                name = draft.name.trim(),
                                status = draft.status.trim().ifBlank { null },
                                progress = progress,
                                phase = draft.phase.trim().ifBlank { null },
                                nextStep = draft.nextStep.trim().ifBlank { null },
                                deadline = draft.deadline.trim().ifBlank { null },
                                category = draft.category.trim().ifBlank { null },
                                details = draft.rawDetails.withPlanDetails(draft.details.toPersisted()),
                                sourceSha256 = sourceSha,
                                idempotencyKey = idempotencyKey,
                            ),
                        )
                    }
                },
                enabled = mutation.isOnline &&
                    !mutation.isBusy &&
                    sourceSha != null &&
                    !hasSourceConflict,
                modifier = Modifier.fillMaxWidth().testTag("save_project_plan"),
            ) { Text(if (mutation.isBusy) "Saving…" else "Save project plan") }
            OutlinedButton(onClick = ::reloadPlan, modifier = Modifier.fillMaxWidth()) {
                Text("Reload plan")
            }
        }
    }
}

@Composable
private fun PlanPhaseEditor(
    phaseKey: String,
    phase: PlanPhase,
    onPhaseChanged: (PlanPhase) -> Unit,
    onRemovePhase: () -> Unit,
    onAddStep: () -> Unit,
    onCreateTask: (PlanStep) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("plan_phase_$phaseKey")) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(phaseKey, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = phase.status,
                onValueChange = { onPhaseChanged(phase.copy(status = it)) },
                label = { Text("Phase status") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            phase.steps.forEach { step ->
                PlanStepEditor(
                    phaseKey = phaseKey,
                    step = step,
                    onStepChanged = { next ->
                        onPhaseChanged(phase.copy(steps = phase.steps.map { if (it.id == step.id) next else it }))
                    },
                    onCreateTask = { onCreateTask(step) },
                    onUnlinkTask = {
                        onPhaseChanged(
                            phase.copy(
                                steps = phase.steps.map {
                                    if (it.id == step.id) {
                                        it.copy(taskId = null, taskStatus = null, taskTitle = null)
                                    } else {
                                        it
                                    }
                                },
                            ),
                        )
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddStep, modifier = Modifier.weight(1f)) {
                    Text("Add step")
                }
                OutlinedButton(onClick = onRemovePhase, modifier = Modifier.weight(1f)) {
                    Text("Remove phase")
                }
            }
        }
    }
}

@Composable
private fun PlanStepEditor(
    phaseKey: String,
    step: PlanStep,
    onStepChanged: (PlanStep) -> Unit,
    onCreateTask: () -> Unit,
    onUnlinkTask: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("plan_step_${phaseKey}_${step.id}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = step.name,
                onValueChange = { onStepChanged(step.copy(name = it)) },
                label = { Text("Step") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = step.status,
                onValueChange = { onStepChanged(step.copy(status = it)) },
                label = { Text("Step status") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = step.notes.orEmpty(),
                onValueChange = { onStepChanged(step.copy(notes = it.ifBlank { null })) },
                label = { Text("Detailed notes / task instructions") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
                supportingText = {
                    Text("These notes prefill the task description when a task is created from this step.")
                },
            )
            step.taskId?.takeIf { it.isNotBlank() }?.let { taskId ->
                Text(
                    text = if (step.taskMissing) {
                        "Linked task missing on the coordinator"
                    } else {
                        "Linked task: ${step.taskTitle ?: taskId} • ${humanize(step.taskStatus ?: "linked")}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (step.taskMissing) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                OutlinedButton(onClick = onUnlinkTask, modifier = Modifier.fillMaxWidth()) {
                    Text("Unlink task")
                }
            }
            OutlinedButton(
                onClick = onCreateTask,
                enabled = step.name.isNotBlank() &&
                    step.taskId.isNullOrBlank() &&
                    !step.status.isTerminalPlanStepStatus(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (step.taskId.isNullOrBlank()) "Create task from step" else "Task already linked")
            }
        }
    }
}

private fun nextPhaseKey(details: PlanDetails): String {
    var index = details.size + 1
    var candidate = "phase-$index"
    while (candidate in details) {
        index += 1
        candidate = "phase-$index"
    }
    return candidate
}
