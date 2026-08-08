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
    val validation = validateTaskCreateDraft(draft, projects, workers)

    LaunchedEffect(mutation.lastCreatedTaskId) {
        mutation.lastCreatedTaskId?.let(onTaskCreated)
    }

    fun updateDraft(next: TaskCreateDraft) {
        draft = next
        attempted = false
        idempotencyKey = newIdempotencyKey("create-task")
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
                onSelected = { project -> updateDraft(draft.copy(projectId = project.id)) },
            )
            FieldError(validation.errors["project"], attempted)
        }

        item {
            WorkerPicker(
                selected = workers.firstOrNull { it.id == draft.workerId },
                workers = workers,
                onSelected = { worker -> updateDraft(draft.copy(workerId = worker.id)) },
            )
            FieldError(validation.errors["worker"], attempted)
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
            OutlinedTextField(
                value = draft.requiredVerifications,
                onValueChange = { updateDraft(draft.copy(requiredVerifications = it)) },
                label = { Text("Required verifications") },
                supportingText = {
                    Text(
                        validation.errors["requiredVerifications"]
                            ?: "Comma- or line-separated coordinator verification names.",
                        color = if (attempted && validation.errors.containsKey("requiredVerifications")) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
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
                Text(it, color = MaterialTheme.colorScheme.primary)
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
                    if (validation.isValid) onSubmit(validation.toRequest(idempotencyKey))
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
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                selected?.let { "${it.name} • ${it.machine ?: "no machine"}" } ?: "Choose worker",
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
