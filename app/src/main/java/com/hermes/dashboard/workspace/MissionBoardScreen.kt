package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun MissionBoardScreen(
    project: ProjectSummary?,
    missionsState: ReadState<List<Mission>>,
    tasksState: ReadState<List<WorkspaceTask>>,
    workersState: ReadState<List<Worker>>,
    overviewState: ReadState<ProjectOverview>,
    onRefresh: () -> Unit,
    onCreateTask: () -> Unit,
    onEditPlan: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    if (project == null) {
        StateMessage(
            title = "Project unavailable",
            detail = "This project is no longer in the coordinator projection. Refresh Workspace.",
            onRetry = onRefresh,
        )
        return
    }

    val missions = missionsState.valueOrNull().orEmpty()
    val tasks = tasksState.valueOrNull().orEmpty()
    val workers = workersState.valueOrNull().orEmpty()
    var selectedMissionId by rememberSaveable(project.id) { mutableStateOf(project.missionId) }
    var selectedStatusName by rememberSaveable(project.id) {
        mutableStateOf(TaskStatusFilter.ALL.name)
    }
    var tasksExpanded by rememberSaveable(project.id) { mutableStateOf(false) }
    val filters = TaskFilterState(
        missionId = selectedMissionId,
        status = TaskStatusFilter.entries.firstOrNull { it.name == selectedStatusName }
            ?: TaskStatusFilter.ALL,
    )
    val filteredTasks = tasks.filteredBy(filters)
    val missionById = missions.associateBy(Mission::id)
    val workerById = workers.associateBy(Worker::id)
    val selectedMission = selectedMissionId?.let(missionById::get)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mission_board_screen"),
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
                        text = project.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${project.progress}% • ${project.phase ?: "Phase not set"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEditPlan,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Edit plan")
                }
                Button(
                    onClick = onCreateTask,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("New task")
                }
            }
        }

        project.nextStep?.takeIf { it.isNotBlank() }?.let { nextStep ->
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Next step", style = MaterialTheme.typography.labelMedium)
                        Text(nextStep, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            MissionSummary(
                mission = selectedMission,
                linkedMissionId = project.missionId,
                missionsState = missionsState,
            )
        }

        item {
            ProjectOverviewSection(
                state = overviewState,
                workersState = workersState,
            )
        }

        item { SnapshotFreshness("Tasks", tasksState) }

        item {
            TaskFilters(
                missions = missions,
                filters = filters,
                onFiltersChanged = { updated ->
                    selectedMissionId = updated.missionId
                    selectedStatusName = updated.status.name
                },
            )
        }

        when (tasksState) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("tasks", Modifier.padding(vertical = 40.dp)) }

            is ReadState.Error -> item {
                StateMessage(
                    title = "Tasks unavailable",
                    detail = tasksState.issue.message,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }

            is ReadState.Data -> {
                tasksState.issue?.let { issue -> item { IssueBanner(issue) } }
                if (filteredTasks.isEmpty()) {
                    item {
                        StateMessage(
                            title = "No matching tasks",
                            detail = "Change the mission or task-state filter.",
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                } else {
                    items(
                        filteredTasks.collapsiblePreview(tasksExpanded, LIST_PREVIEW_COUNT),
                        key = WorkspaceTask::id,
                    ) { task ->
                        TaskCard(
                            task = task,
                            missionTitle = task.missionId?.let(missionById::get)?.title,
                            worker = task.assignedWorkerId?.let(workerById::get),
                            onClick = { onOpenTask(task.id) },
                        )
                    }
                    item {
                        CollapsibleListToggle(
                            totalCount = filteredTasks.size,
                            previewCount = LIST_PREVIEW_COUNT,
                            expanded = tasksExpanded,
                            onToggle = { tasksExpanded = !tasksExpanded },
                            tag = "mission_board_tasks_toggle",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MissionSummary(
    mission: Mission?,
    linkedMissionId: String?,
    missionsState: ReadState<List<Mission>>,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Mission", style = MaterialTheme.typography.labelMedium)
            when {
                linkedMissionId == null -> {
                    Text("No mission linked", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Showing tasks across all missions. Linkage remains server-owned.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                mission != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = mission.title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        StatusPill(mission.status)
                    }
                    mission.description?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                missionsState is ReadState.Error -> {
                    Text("Mission metadata unavailable")
                    Text(
                        missionsState.issue.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                else -> Text("Loading mission…")
            }
        }
    }
}

@Composable
private fun ProjectOverviewSection(
    state: ReadState<ProjectOverview>,
    workersState: ReadState<List<Worker>>,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Execution",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            when (state) {
                ReadState.NotRequested -> Text(
                    "No linked execution overview.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ReadState.Loading -> LoadingMessage("project timeline", Modifier.padding(vertical = 20.dp))
                is ReadState.Error -> IssueBanner(state.issue)
                is ReadState.Data -> {
                    state.issue?.let { IssueBanner(it) }
                    SnapshotFreshness("Execution", state)
                    val health = state.value.health
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HealthMetric("Active", health.counts.active, Modifier.weight(1f))
                        HealthMetric("Blocked", health.counts.blocked, Modifier.weight(1f))
                        HealthMetric("Done", health.counts.completed, Modifier.weight(1f))
                        HealthMetric("Failed", health.counts.failed, Modifier.weight(1f))
                    }
                    val worker = state.value.currentWorker
                    Text(
                        text = when {
                            worker != null -> "Worker: ${worker.name} • ${humanize(worker.status)}"
                            workersState is ReadState.Error -> "Worker state unavailable"
                            workersState.valueOrNull().isNullOrEmpty() -> "No worker available"
                            else -> "No worker assigned to this mission"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Timeline", style = MaterialTheme.typography.labelLarge)
                    ProjectExecutionTimeline(
                        events = state.value.timeline,
                        emptyMessage = "No execution events for this mission.",
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthMetric(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
