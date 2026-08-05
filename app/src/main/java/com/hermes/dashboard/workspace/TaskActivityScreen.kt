package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun TaskActivityScreen(
    state: ReadState<List<ActivityEvent>>,
    taskId: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Activity",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        when (state) {
            ReadState.NotRequested,
            ReadState.Loading,
            -> LoadingMessage("activity", Modifier.padding(vertical = 32.dp))

            is ReadState.Error -> StateMessage(
                title = "Activity unavailable",
                detail = state.issue.message,
                modifier = Modifier.padding(vertical = 12.dp),
            )

            is ReadState.Data -> {
                state.issue?.let { IssueBanner(it) }
                ProjectExecutionTimeline(
                    events = state.value.filter { it.taskId == taskId },
                    emptyMessage = "No activity is available for this task.",
                )
            }
        }
    }
}
