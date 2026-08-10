package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.hermesColors

@Composable
fun TaskCreateScreen(
    initialProject: ProjectSummary?,
    projectsState: ReadState<ProjectsResponse>,
    workersState: ReadState<List<Worker>>,
    tasksState: ReadState<List<WorkspaceTask>>,
    mutation: MutationUiState,
    onRefresh: () -> Unit,
    onSubmit: (TaskCreateRequest) -> Unit,
    onTaskCreated: (String) -> Unit,
    initialTitle: String = "",
    initialDescription: String = "",
    fromPlanStepLabel: String? = null,
    planDetailsByProject: Map<String, PlanDetails> = emptyMap(),
    onSubmitFromStep: (String, String, Int, TaskCreateRequest) -> Unit = { _, _, _, _ -> },
) {
    val projects = projectsState.valueOrNull()?.projects.orEmpty()
    val workers = workersState.valueOrNull().orEmpty()
    val tasks = tasksState.valueOrNull().orEmpty()
    var draft by remember(initialProject?.id, initialTitle, initialDescription) {
        mutableStateOf(
            TaskCreateDraft(
                title = initialTitle,
                description = initialDescription,
                projectId = initialProject?.id.orEmpty(),
            ),
        )
    }
    var idempotencyKey by remember(initialProject?.id) {
        mutableStateOf(newIdempotencyKey("create-task"))
    }
    var attempted by rememberSaveable(initialProject?.id) { mutableStateOf(false) }
    var selectedStepKey by rememberSaveable(initialProject?.id) { mutableStateOf<String?>(null) }
    val validation = validateTaskCreateDraft(draft, projects, workers)
    val preferredWorker = preferredTaskWorker(workers)
    val selectedWorker = workers.firstOrNull { it.id == draft.workerId }
    val modelCatalog = selectedWorker?.modelCatalog() ?: WorkerModelCatalog()
    val stepChoices = planDetailsByProject[draft.projectId].orEmpty()
        .flatMap { (phaseKey, phase) ->
            phase.steps
                .filterNot { step -> step.status.isTerminalPlanStepStatus() }
                .map { step -> PlanStepChoice(phaseKey, step) }
        }
    val selectedStepChoice = selectedStepKey?.let { key ->
        stepChoices.firstOrNull { it.key == key }
    }

    LaunchedEffect(mutation.lastCreatedTaskId) {
        mutation.lastCreatedTaskId?.let(onTaskCreated)
    }

    fun updateDraft(next: TaskCreateDraft) {
        draft = next
        attempted = false
        idempotencyKey = newIdempotencyKey("create-task")
    }

    LaunchedEffect(draft.workerId, preferredWorker?.id) {
        if (draft.workerId.isBlank() && preferredWorker != null) {
            updateDraft(draft.selectWorker(preferredWorker))
        }
    }

    LaunchedEffect(selectedWorker?.id, modelCatalog) {
        val sanitized = selectedWorker?.let(draft::selectWorker)
            ?: draft.copy(modelId = "", reasoningLevel = "")
        if (sanitized != draft) updateDraft(sanitized)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("task_create_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (fromPlanStepLabel == null) "Create task" else "Create task from plan step",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (fromPlanStepLabel == null) {
                        "The coordinator owns repository paths, worker routing, and the review gate. Android only submits the requested task metadata."
                    } else {
                        "Linked plan step: $fromPlanStepLabel. Its detailed notes have been copied into the task instructions; edit them if needed before submitting."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when (projectsState) {
            is ReadState.Error -> item { IssueBanner(projectsState.issue) }
            ReadState.Loading -> item { LoadingMessage("projects", Modifier.padding(vertical = 12.dp)) }
            else -> Unit
        }
        when (workersState) {
            is ReadState.Error -> item { IssueBanner(workersState.issue) }
            ReadState.Loading -> item { LoadingMessage("workers", Modifier.padding(vertical = 12.dp)) }
            else -> Unit
        }

        item {
            ProjectPicker(
                selected = projects.firstOrNull { it.id == draft.projectId },
                projects = projects,
                onSelected = { project ->
                    selectedStepKey = null
                    updateDraft(draft.copy(projectId = project.id))
                },
            )
            FieldError(validation.errors["project"], attempted)
        }

        if (fromPlanStepLabel == null && stepChoices.isNotEmpty()) {
            item {
                PlanStepPicker(
                    choices = stepChoices,
                    selected = selectedStepChoice,
                    onSelected = { choice ->
                        if (choice == null) {
                            selectedStepKey = null
                        } else {
                            selectedStepKey = choice.key
                            updateDraft(
                                draft.copy(
                                    title = choice.step.name,
                                    description = choice.step.notes.orEmpty(),
                                ),
                            )
                        }
                    },
                )
            }
        }

        item {
            WorkerPicker(
                selected = selectedWorker,
                workers = workers,
                onSelected = { worker -> updateDraft(draft.selectWorker(worker)) },
            )
            FieldError(validation.errors["worker"], attempted)
        }

        item {
            ModelPicker(
                worker = selectedWorker,
                models = modelCatalog.models,
                selected = modelCatalog.models.firstOrNull { it.id == draft.modelId },
                onSelected = { model -> updateDraft(draft.copy(modelId = model?.id.orEmpty())) },
            )
        }

        item {
            ReasoningPicker(
                worker = selectedWorker,
                levels = modelCatalog.reasoningLevels,
                selected = draft.reasoningLevel.takeIf(modelCatalog.reasoningLevels::contains),
                onSelected = { level -> updateDraft(draft.copy(reasoningLevel = level.orEmpty())) },
            )
        }

        item {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { updateDraft(draft.copy(title = it)) },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { FieldError(validation.errors["title"], attempted) },
            )
        }

        item {
            OutlinedTextField(
                value = draft.description,
                onValueChange = { updateDraft(draft.copy(description = it)) },
                label = { Text("Instructions") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { FieldError(validation.errors["description"], attempted) },
            )
        }

        item {
            VerificationPicker(
                selected = draft.requiredVerifications,
                error = validation.errors["requiredVerifications"],
                showError = attempted,
                onSelected = { updateDraft(draft.copy(requiredVerifications = it)) },
            )
        }

        item {
            OutlinedTextField(
                value = draft.maxAttempts,
                onValueChange = { updateDraft(draft.copy(maxAttempts = it)) },
                label = { Text("Automatic attempt limit") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { FieldError(validation.errors["maxAttempts"], attempted) },
            )
        }

        if (tasks.isNotEmpty()) {
            item {
                DependencyPicker(
                    taskId = null,
                    tasks = tasks,
                    selected = draft.dependencyIds,
                    onSelected = { ids -> updateDraft(draft.copy(dependencyIds = ids)) },
                )
            }
        }

        validation.project?.let { project ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Server routing", style = MaterialTheme.typography.titleMedium)
                        Text("Repository: ${coordinatorLabel(project.repository)}")
                        Text("Branch: ${project.branch.ifBlank { "default" }}")
                        Text("Worktree: ${coordinatorLabel(project.worktree)}")
                    }
                }
            }
        }

        item {
            mutation.message?.let {
                Text(it, color = MaterialTheme.hermesColors.success)
            }
            mutation.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            if (!mutation.isOnline) {
                Text(
                    "Task creation is disabled while offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(
                onClick = {
                    attempted = true
                    val projectId = validation.project?.id
                    if (validation.isValid && projectId != null) {
                        val request = validation.toRequest(idempotencyKey)
                        val choice = selectedStepChoice
                        if (fromPlanStepLabel == null && choice != null) {
                            onSubmitFromStep(projectId, choice.phaseKey, choice.step.id, request)
                        } else {
                            onSubmit(request)
                        }
                    }
                },
                enabled = mutation.isOnline && !mutation.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_task_button"),
            ) {
                Text(if (mutation.isBusy) "Submitting…" else "Create task")
            }
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Text("Refresh server choices")
            }
        }
    }
}

@Composable
private fun ProjectPicker(
    selected: ProjectSummary?,
    projects: List<ProjectSummary>,
    onSelected: (ProjectSummary) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var projectsExpanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                selected?.name ?: "Choose project",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            projects.collapsiblePreview(projectsExpanded, LIST_PREVIEW_COUNT).forEach { project ->
                DropdownMenuItem(
                    text = { Text(project.name) },
                    onClick = {
                        expanded = false
                        onSelected(project)
                    },
                )
            }
            CollapsibleListToggle(
                totalCount = projects.size,
                previewCount = LIST_PREVIEW_COUNT,
                expanded = projectsExpanded,
                onToggle = { projectsExpanded = !projectsExpanded },
                tag = "project_picker_toggle",
            )
        }
    }
    Text("Project", style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun WorkerPicker(
    selected: Worker?,
    workers: List<Worker>,
    onSelected: (Worker) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var workersExpanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("worker_picker"),
        ) {
            Text(
                selected?.let(::workerPickerLabel) ?: "Choose worker",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            workers.collapsiblePreview(workersExpanded, LIST_PREVIEW_COUNT).forEach { worker ->
                DropdownMenuItem(
                    text = { Text("${worker.name} • ${worker.machine ?: "no machine"}") },
                    onClick = {
                        expanded = false
                        onSelected(worker)
                    },
                )
            }
            CollapsibleListToggle(
                totalCount = workers.size,
                previewCount = LIST_PREVIEW_COUNT,
                expanded = workersExpanded,
                onToggle = { workersExpanded = !workersExpanded },
                tag = "worker_picker_toggle",
            )
        }
    }
    Text("Target worker", style = MaterialTheme.typography.labelSmall)
}

private fun workerPickerLabel(worker: Worker): String =
    "${worker.name} • ${worker.machine ?: "no machine"}"

@Composable
private fun ModelPicker(
    worker: Worker?,
    models: List<WorkerModelOption>,
    selected: WorkerModelOption?,
    onSelected: (WorkerModelOption?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val enabled = worker != null && models.isNotEmpty()
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("model_picker"),
        ) {
            Text(
                selected?.label ?: "Worker default",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            DropdownMenuItem(
                text = { Text("Worker default") },
                onClick = {
                    expanded = false
                    onSelected(null)
                },
            )
            models.forEach { model ->
                DropdownMenuItem(
                    text = {
                        Text(
                            model.label,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelected(model)
                    },
                )
            }
        }
    }
    Text("Model", style = MaterialTheme.typography.labelSmall)
    Text(
        when {
            worker == null -> "Choose a worker to load its model catalog."
            models.isEmpty() -> "No approved model catalog is available from this worker."
            else -> "${models.size} models detected on ${worker.name}."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ReasoningPicker(
    worker: Worker?,
    levels: List<String>,
    selected: String?,
    onSelected: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val enabled = worker != null && levels.isNotEmpty()
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reasoning_picker"),
        ) {
            Text(selected ?: "Worker default")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            DropdownMenuItem(
                text = { Text("Worker default") },
                onClick = {
                    expanded = false
                    onSelected(null)
                },
            )
            levels.forEach { level ->
                DropdownMenuItem(
                    text = { Text(level) },
                    onClick = {
                        expanded = false
                        onSelected(level)
                    },
                )
            }
        }
    }
    Text("Reasoning level", style = MaterialTheme.typography.labelSmall)
    Text(
        if (worker != null && levels.isNotEmpty()) {
            "Applied to this task only; the worker's global profile is unchanged."
        } else {
            "No reasoning catalog is available from the selected worker."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun VerificationPicker(
    selected: List<String>,
    error: String?,
    showError: Boolean,
    onSelected: (List<String>) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("verification_picker"),
        ) {
            Text(
                if (selected.isEmpty()) {
                    "Choose required verifications"
                } else {
                    "${selected.size} selected • ${selected.joinToString()}"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            REQUIRED_VERIFICATION_OPTIONS.forEach { verification ->
                val checked = verification in selected
                DropdownMenuItem(
                    text = { Text(verification) },
                    leadingIcon = {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                        )
                    },
                    onClick = { onSelected(toggleRequiredVerification(selected, verification)) },
                    modifier = Modifier.testTag("verification_option_${verification.replace(' ', '_')}"),
                )
            }
            DropdownMenuItem(
                text = { Text("Done") },
                onClick = { expanded = false },
                modifier = Modifier.testTag("verification_picker_done"),
            )
        }
    }
    Text("Required verifications", style = MaterialTheme.typography.labelSmall)
    Text(
        error ?: "Select every coordinator gate the worker must report before approval.",
        style = MaterialTheme.typography.bodySmall,
        color = if (showError && error != null) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

/** A selectable plan step for the task-create picker: fills title and instructions. */
data class PlanStepChoice(
    val phaseKey: String,
    val step: PlanStep,
) {
    val key: String
        get() = "$phaseKey|${step.id}"

    val isLinked: Boolean
        get() = !step.taskId.isNullOrBlank()

    val label: String
        get() = "${planPhaseLabel(phaseKey)} — ${step.name}"
}

/** Human label for a plan phase key, mirroring the web plan dialog's phaseLabel. */
internal fun planPhaseLabel(key: String): String {
    val stripped = key
        .replace(Regex("^phase\\d+_?", RegexOption.IGNORE_CASE), "")
        .replace('_', ' ')
        .trim()
    if (stripped.isEmpty()) return key
    return Regex("\\b\\w").replace(stripped) { match -> match.value.uppercase() }
}

@Composable
private fun PlanStepPicker(
    choices: List<PlanStepChoice>,
    selected: PlanStepChoice?,
    onSelected: (PlanStepChoice?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("plan_step_picker"),
        ) {
            Text(
                selected?.label ?: "No plan step — manual title",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            DropdownMenuItem(
                text = { Text("No plan step — manual title") },
                onClick = {
                    expanded = false
                    onSelected(null)
                },
            )
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (choice.isLinked) "${choice.label} • task linked" else choice.label,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    enabled = !choice.isLinked,
                    onClick = {
                        expanded = false
                        onSelected(choice)
                    },
                )
            }
        }
    }
    Text(
        "Plan step (optional): fills the title and instructions from the step, and links the new task back to it",
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun DependencyPicker(
    taskId: String?,
    tasks: List<WorkspaceTask>,
    selected: List<String>,
    onSelected: (List<String>) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Dependencies", style = MaterialTheme.typography.titleMedium)
            Text(
                "Select existing tasks that must clear before this task can run.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val dependencyChoices = tasks.unfinishedDependencyCandidates(taskId)
            var expanded by rememberSaveable { mutableStateOf(false) }
            val selectedOutsidePreview = selected.any { selectedId ->
                dependencyChoices.any { it.id == selectedId } &&
                    dependencyChoices.indexOfFirst { it.id == selectedId } >= DEPENDENCY_PREVIEW_COUNT
            }
            val visibleDependencyChoices = if (!expanded && selectedOutsidePreview) {
                (dependencyChoices.take(DEPENDENCY_PREVIEW_COUNT) +
                    selected.mapNotNull { id -> dependencyChoices.find { it.id == id } })
                    .distinctBy(WorkspaceTask::id)
            } else {
                dependencyChoices.collapsiblePreview(expanded, DEPENDENCY_PREVIEW_COUNT)
            }
            visibleDependencyChoices.forEach { task ->
                    FilterChip(
                        selected = task.id in selected,
                        onClick = {
                            onSelected(
                                if (task.id in selected) selected - task.id else (selected + task.id).distinct(),
                            )
                        },
                        label = {
                            Text(
                                "${task.title} • ${humanize(task.status)}",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            CollapsibleListToggle(
                totalCount = dependencyChoices.size,
                previewCount = DEPENDENCY_PREVIEW_COUNT,
                expanded = expanded,
                onToggle = { expanded = !expanded },
                tag = "dependency_picker_toggle",
            )
        }
    }
}

@Composable
private fun FieldError(message: String?, visible: Boolean) {
    if (visible && message != null) {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}
