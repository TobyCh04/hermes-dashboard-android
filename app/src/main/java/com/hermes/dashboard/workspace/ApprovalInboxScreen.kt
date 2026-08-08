package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
fun ApprovalInboxScreen(
    tasksState: ReadState<List<WorkspaceTask>>,
    onRefresh: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    var inboxExpanded by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("approval_inbox_screen"),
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
                        text = "Approval inbox",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Coordinator-backed • review and clarification actions are available in task detail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            }
        }

        when (tasksState) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> item { LoadingMessage("approval inbox", Modifier.padding(vertical = 48.dp)) }

            is ReadState.Error -> item {
                StateMessage(
                    title = "Approval inbox unavailable",
                    detail = tasksState.issue.message,
                    onRetry = onRefresh,
                )
            }

            is ReadState.Data -> {
                tasksState.issue?.let { issue -> item { IssueBanner(issue) } }
                val pending = tasksState.value.filter(WorkspaceTask::needsHumanAction)
                if (pending.isEmpty()) {
                    item {
                        StateMessage(
                            title = "Inbox clear",
                            detail = "No tasks currently require review or clarification.",
                        )
                    }
                } else {
                    items(
                        pending.collapsiblePreview(inboxExpanded, LIST_PREVIEW_COUNT),
                        key = WorkspaceTask::id,
                    ) { task ->
                        TaskCard(task = task, onClick = { onOpenTask(task.id) })
                    }
                    item {
                        CollapsibleListToggle(
                            totalCount = pending.size,
                            previewCount = LIST_PREVIEW_COUNT,
                            expanded = inboxExpanded,
                            onToggle = { inboxExpanded = !inboxExpanded },
                            tag = "approval_inbox_toggle",
                        )
                    }
                }
            }
        }
    }
}
