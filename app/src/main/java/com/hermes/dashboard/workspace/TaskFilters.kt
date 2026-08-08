package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class TaskStatusFilter(val label: String) {
    ALL("All states"),
    ACTIVE("Active"),
    NEEDS_ATTENTION("Needs attention"),
    BLOCKED("Blocked"),
    COMPLETED("Completed"),
    FAILED("Failed"),
}

data class TaskFilterState(
    val missionId: String? = null,
    val status: TaskStatusFilter = TaskStatusFilter.ALL,
)

private val TERMINAL_TASK_STATUSES = setOf("done", "completed", "failed", "cancelled", "deleted")

/** Dependency candidates must still be capable of clearing in the future. */
fun WorkspaceTask.isUnfinished(): Boolean =
    status.trim().lowercase() !in TERMINAL_TASK_STATUSES

fun List<WorkspaceTask>.unfinishedDependencyCandidates(currentTaskId: String? = null): List<WorkspaceTask> =
    filter { task -> task.id != currentTaskId && task.isUnfinished() }

fun List<WorkspaceTask>.filteredBy(filters: TaskFilterState): List<WorkspaceTask> = filter { task ->
    val missionMatches = filters.missionId == null || task.missionId == filters.missionId
    val statusMatches = when (filters.status) {
        TaskStatusFilter.ALL -> true
        TaskStatusFilter.ACTIVE -> task.status in setOf(
            "ready",
            "queued",
            "claimed",
            "in_progress",
            "running",
        ) && !task.paused
        TaskStatusFilter.NEEDS_ATTENTION -> task.needsHumanAction
        TaskStatusFilter.BLOCKED -> task.status == "blocked" || task.paused
        TaskStatusFilter.COMPLETED -> task.status in setOf("done", "completed")
        TaskStatusFilter.FAILED -> task.status in setOf("failed", "cancelled")
    }
    missionMatches && statusMatches
}

@Composable
fun TaskFilters(
    missions: List<Mission>,
    filters: TaskFilterState,
    onFiltersChanged: (TaskFilterState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var missionsExpanded by rememberSaveable { mutableStateOf(false) }
    val missionPreview = missions.collapsiblePreview(missionsExpanded, DEPENDENCY_PREVIEW_COUNT)
    val selectedMissionOutsidePreview = filters.missionId != null &&
        missionPreview.none { it.id == filters.missionId }
    val visibleMissions = if (selectedMissionOutsidePreview && !missionsExpanded) {
        (missionPreview + missions.filter { it.id == filters.missionId }).distinctBy(Mission::id)
    } else {
        missionPreview
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Mission",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = filters.missionId == null,
                    onClick = { onFiltersChanged(filters.copy(missionId = null)) },
                    label = { Text("All missions") },
                )
            }
            items(
                items = visibleMissions,
                key = Mission::id,
            ) { mission ->
                FilterChip(
                    selected = filters.missionId == mission.id,
                    onClick = { onFiltersChanged(filters.copy(missionId = mission.id)) },
                    label = { Text(mission.title, maxLines = 1) },
                )
            }
            item {
                CollapsibleListToggle(
                    totalCount = missions.size,
                    previewCount = DEPENDENCY_PREVIEW_COUNT,
                    expanded = missionsExpanded,
                    onToggle = { missionsExpanded = !missionsExpanded },
                    tag = "mission_filter_toggle",
                )
            }
        }

        Text(
            text = "Task state",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TaskStatusFilter.entries, key = TaskStatusFilter::name) { status ->
                FilterChip(
                    selected = filters.status == status,
                    onClick = { onFiltersChanged(filters.copy(status = status)) },
                    label = { Text(status.label) },
                )
            }
        }
    }
}
