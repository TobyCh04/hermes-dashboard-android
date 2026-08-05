package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
            items(missions, key = Mission::id) { mission ->
                FilterChip(
                    selected = filters.missionId == mission.id,
                    onClick = { onFiltersChanged(filters.copy(missionId = mission.id)) },
                    label = { Text(mission.title, maxLines = 1) },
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
