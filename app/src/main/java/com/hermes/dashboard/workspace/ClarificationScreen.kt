package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ClarificationScreen(
    task: WorkspaceTask,
    mutation: MutationUiState,
    onAnswer: (String, String) -> Unit,
) {
    val question = task.clarificationQuestion?.takeIf { it.isNotBlank() } ?: return
    var answer by rememberSaveable(task.id, question) { mutableStateOf("") }
    var idempotencyKey by rememberSaveable(task.id, question) {
        mutableStateOf(newIdempotencyKey("clarification-answer"))
    }
    var attempted by rememberSaveable(task.id, question) { mutableStateOf(false) }

    LaunchedEffect(answer) {
        if (!attempted) idempotencyKey = newIdempotencyKey("clarification-answer")
    }

    DetailCard(title = "Clarification requested") {
        Text(question, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Answering returns this task to blocked state; it does not approve or complete work.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TaskStateEvidenceSnapshot(task)
        OutlinedTextField(
            value = answer,
            onValueChange = {
                answer = it
                attempted = false
            },
            label = { Text("Answer") },
            minLines = 3,
            enabled = !mutation.isBusy,
            modifier = Modifier.fillMaxWidth(),
            supportingText = {
                if (attempted && answer.isBlank()) {
                    Text("An answer is required", color = MaterialTheme.colorScheme.error)
                }
            },
        )
        mutation.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                attempted = true
                if (answer.isNotBlank()) onAnswer(answer, idempotencyKey)
            },
            enabled = mutation.isOnline &&
                !mutation.isBusy &&
                task.revision.matches(Regex("[0-9a-f]{64}")),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (mutation.isBusy) "Sending…" else "Send exact answer")
        }
    }
}
