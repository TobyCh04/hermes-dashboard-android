package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.hermes.dashboard.data.snapshotAgeLabel

enum class ProjectBoardFilter(val label: String) {
    UNFINISHED("Unfinished"),
    FINISHED("Finished"),
}

fun isProjectFinished(status: String?): Boolean =
    status?.trim()?.lowercase().let { it == "completed" || it == "complete" }

fun List<ProjectSummary>.filteredBy(filter: ProjectBoardFilter): List<ProjectSummary> = filter { project ->
    isProjectFinished(project.status) == (filter == ProjectBoardFilter.FINISHED)
}

@Composable
fun ProjectListScreen(
    projectsState: ReadState<ProjectsResponse>,
    approvalCount: Int,
    hasPartialData: Boolean,
    workerUnavailable: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenApprovals: () -> Unit,
) {
    var selectedFilterName by rememberSaveable { mutableStateOf(ProjectBoardFilter.UNFINISHED.name) }
    val boardFilter = ProjectBoardFilter.entries
        .firstOrNull { it.name == selectedFilterName }
        ?: ProjectBoardFilter.UNFINISHED
    val allProjects = (projectsState as? ReadState.Data)?.value?.projects.orEmpty()
    val unfinishedCount = allProjects.filteredBy(ProjectBoardFilter.UNFINISHED).size
    val finishedCount = allProjects.filteredBy(ProjectBoardFilter.FINISHED).size
    var projectsExpanded by rememberSaveable { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 300.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Projects",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = projectTimestampLabel(projectsState),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = onRefresh) { Text("Refresh") }
                }
                ProjectBoardFilterDropdown(
                    selected = boardFilter,
                    unfinishedCount = unfinishedCount,
                    finishedCount = finishedCount,
                    onSelected = { selectedFilterName = it.name },
                )
                Button(
                    onClick = onOpenApprovals,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Approval inbox ($approvalCount)")
                }
                if (hasPartialData) {
                    WorkspaceNotice(
                        title = "Partial workspace data",
                        detail = "Available project and task data is preserved while failed sources retry.",
                    )
                }
                if (workerUnavailable) {
                    WorkspaceNotice(
                        title = "Worker state unavailable",
                        detail = "Projects remain usable. Worker assignment and heartbeat details may be incomplete.",
                    )
                }
            }
        }

        when (projectsState) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item(span = { GridItemSpan(maxLineSpan) }) {
                LoadingMessage("projects", Modifier.padding(vertical = 64.dp))
            }

            is ReadState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                StateMessage(
                    title = if (projectsState.issue.kind == ReadIssueKind.OFFLINE) {
                        "Workspace offline"
                    } else {
                        "Projects unavailable"
                    },
                    detail = projectsState.issue.message,
                    onRetry = onRetry,
                )
            }

            is ReadState.Data -> {
                projectsState.issue?.let { issue ->
                    item(span = { GridItemSpan(maxLineSpan) }) { IssueBanner(issue) }
                }
                val visibleProjects = projectsState.value.projects.filteredBy(boardFilter)
                if (visibleProjects.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (projectsState.value.projects.isEmpty()) {
                            StateMessage(
                                title = "No projects",
                                detail = "The coordinator returned an empty project list.",
                            )
                        } else {
                            StateMessage(
                                title = if (boardFilter == ProjectBoardFilter.FINISHED) {
                                    "No finished projects"
                                } else {
                                    "No unfinished projects"
                                },
                                detail = if (boardFilter == ProjectBoardFilter.FINISHED) {
                                    "Completed projects will appear here."
                                } else {
                                    "Every project is finished. Use the filter above to review past projects."
                                },
                            )
                        }
                    }
                } else {
                    items(
                        items = visibleProjects.collapsiblePreview(projectsExpanded, LIST_PREVIEW_COUNT),
                        key = ProjectSummary::id,
                    ) { project ->
                        ProjectSummaryCard(
                            project = project,
                            onClick = { onOpenProject(project.id) },
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        CollapsibleListToggle(
                            totalCount = visibleProjects.size,
                            previewCount = LIST_PREVIEW_COUNT,
                            expanded = projectsExpanded,
                            onToggle = { projectsExpanded = !projectsExpanded },
                            tag = "project_list_toggle",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectBoardFilterDropdown(
    selected: ProjectBoardFilter,
    unfinishedCount: Int,
    finishedCount: Int,
    onSelected: (ProjectBoardFilter) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("project_board_filter"),
        ) {
            val selectedCount = if (selected == ProjectBoardFilter.FINISHED) finishedCount else unfinishedCount
            Text("Board: ${selected.label} ($selectedCount)")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ProjectBoardFilter.entries.forEach { filter ->
                val count = if (filter == ProjectBoardFilter.FINISHED) finishedCount else unfinishedCount
                DropdownMenuItem(
                    text = { Text("${filter.label} ($count)") },
                    onClick = {
                        expanded = false
                        onSelected(filter)
                    },
                    modifier = Modifier.testTag("project_board_filter_${filter.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun WorkspaceNotice(title: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun projectTimestampLabel(state: ReadState<ProjectsResponse>): String = when (state) {
    is ReadState.Data -> buildString {
        val nowMillis = System.currentTimeMillis()
        append(
            snapshotAgeLabel(
                label = "Projects",
                source = state.source,
                capturedAtMillis = state.fetchedAtMillis,
                nowMillis = nowMillis,
                refreshing = state.refreshing,
                stale = state.isStale(nowMillis),
            ),
        )
        state.value.updatedAt?.let {
            append(" • Server ")
            append(formatTimestamp(it))
        }
    }

    ReadState.Loading -> "Refreshing project status"
    ReadState.NotRequested -> "Waiting for endpoint"
    is ReadState.Error -> "No current project snapshot"
}
