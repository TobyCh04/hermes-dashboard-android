package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.hermesColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApprovalConfirmationSheet(
    task: WorkspaceTask,
    title: String,
    warning: String,
    confirmLabel: String,
    note: String,
    onNoteChange: (String) -> Unit,
    noteRequired: Boolean,
    confirmEnabled: Boolean,
    inFlight: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    extraContent: @Composable (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(warning, style = MaterialTheme.typography.bodyMedium)
            TaskStateEvidenceSnapshot(task)
            extraContent?.invoke()
            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (noteRequired) "Reason (required)" else "Review note") },
                minLines = 2,
                enabled = !inFlight,
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = onConfirm,
                enabled = confirmEnabled && !inFlight && (!noteRequired || note.isNotBlank()),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (inFlight) "Submitting…" else confirmLabel)
            }
            OutlinedButton(
                onClick = onDismiss,
                enabled = !inFlight,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancel")
            }
        }
    }
}

@Composable
fun TaskStateEvidenceSnapshot(task: WorkspaceTask) {
    val summary = task.verificationSummary
    DetailCard(title = "Current server snapshot") {
        Text(
            text = "State: ${humanize(if (task.paused) "paused" else task.status)}",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Revision: ${task.revision.take(12).ifBlank { "missing — refresh required" }}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = if (summary.passed) {
                "Required verification: passed"
            } else {
                "Required verification: ${listOf(
                    summary.missing.takeIf { it.isNotEmpty() }?.let { "missing ${it.joinToString()}" },
                    summary.failing.takeIf { it.isNotEmpty() }?.let { "failed ${it.joinToString()}" },
                    summary.pending.takeIf { it.isNotEmpty() }?.let { "pending ${it.joinToString()}" },
                ).filterNotNull().joinToString("; ").ifBlank { "incomplete" }}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (summary.passed) MaterialTheme.hermesColors.success else MaterialTheme.colorScheme.error,
        )
        Text(
            text = "Evidence: ${summary.results.size} verification result(s), ${task.artifacts.size} artifact(s)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
