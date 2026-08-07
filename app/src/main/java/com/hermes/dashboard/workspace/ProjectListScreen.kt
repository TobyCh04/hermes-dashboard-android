package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.data.snapshotAgeLabel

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
                if (projectsState.value.projects.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        StateMessage(
                            title = "No projects",
                            detail = "The coordinator returned an empty project list.",
                        )
                    }
                } else {
                    items(
                        items = projectsState.value.projects,
                        key = ProjectSummary::id,
                    ) { project ->
                        ProjectSummaryCard(
                            project = project,
                            onClick = { onOpenProject(project.id) },
                        )
                    }
                }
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
