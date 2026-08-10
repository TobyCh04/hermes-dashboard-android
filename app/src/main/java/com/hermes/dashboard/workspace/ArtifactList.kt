package com.hermes.dashboard.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.hermes.dashboard.HermesDashboardApplication
import com.hermes.dashboard.hermesColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun ArtifactList(
    task: WorkspaceTask,
    endpointOrigin: String?,
    mutation: MutationUiState,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val application = context.applicationContext as HermesDashboardApplication
    val scheduler = remember(application, endpointOrigin) {
        ArtifactUploadScheduler(
            context = application,
            connectivity = application.container.mutationConnectivity,
            endpointOrigin = endpointOrigin.orEmpty(),
        )
    }
    val downloadManager = remember(application) {
        ArtifactDownloadManager(application, application.container.mutationConnectivity)
    }
    val workManager = remember(application) { WorkManager.getInstance(application) }
    val uploadTag = remember(task.id) { ArtifactUploadScheduler.tagForTask(task.id) }
    var uploads by remember(task.id) { mutableStateOf(emptyList<WorkInfo>()) }
    var uploadPollToken by remember(task.id) { mutableIntStateOf(0) }
    val latestUpload = uploads.lastOrNull()
    var localMessage by remember(task.id) { mutableStateOf<String?>(null) }
    var resultsExpanded by rememberSaveable(task.id) { mutableStateOf(false) }
    var artifactsExpanded by rememberSaveable(task.id) { mutableStateOf(false) }

    LaunchedEffect(uploadTag, uploadPollToken) {
        while (isActive) {
            uploads = runCatching {
                withContext(Dispatchers.IO) {
                    workManager.getWorkInfosByTag(uploadTag).get()
                }
            }.getOrDefault(emptyList())
            if (uploads.isEmpty() || uploads.all { it.state.isFinished }) break
            delay(500)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            localMessage = try {
                scheduler.enqueue(task, uri)
                uploadPollToken += 1
                "Upload queued with recoverable exact-replay semantics."
            } catch (error: Throwable) {
                error.message ?: "Could not queue upload"
            }
        }
    }

    LaunchedEffect(latestUpload?.id, latestUpload?.state) {
        if (latestUpload?.state == WorkInfo.State.SUCCEEDED) onRefresh()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DetailCard(title = "Verification results") {
            val summary = task.verificationSummary
            Text(
                text = if (summary.passed) "All required checks passed" else "Verification incomplete",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.passed) MaterialTheme.hermesColors.success else MaterialTheme.colorScheme.error,
            )
            if (summary.missing.isNotEmpty()) {
                Text("Missing: ${summary.missing.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.failing.isNotEmpty()) {
                Text("Failing: ${summary.failing.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.pending.isNotEmpty()) {
                Text("Pending: ${summary.pending.joinToString()}", style = MaterialTheme.typography.bodySmall)
            }
            if (summary.results.isEmpty()) {
                Text("No verification results submitted.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                summary.results
                    .collapsiblePreview(resultsExpanded, EVIDENCE_PREVIEW_COUNT)
                    .forEach { result -> VerificationResultCard(result) }
                CollapsibleListToggle(
                    totalCount = summary.results.size,
                    previewCount = EVIDENCE_PREVIEW_COUNT,
                    expanded = resultsExpanded,
                    onToggle = { resultsExpanded = !resultsExpanded },
                    tag = "verification_results_toggle",
                )
            }
        }

        DetailCard(title = "Artifacts") {
            TaskStateEvidenceSnapshot(task)
            if (task.artifacts.isEmpty()) {
                Text("No artifacts submitted.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                task.artifacts
                    .collapsiblePreview(artifactsExpanded, EVIDENCE_PREVIEW_COUNT)
                    .forEach { artifact ->
                        ArtifactCard(
                            artifact = artifact,
                            downloadEnabled = mutation.isOnline && endpointOrigin != null,
                            onDownload = {
                                localMessage = try {
                                    downloadManager.enqueue(endpointOrigin.orEmpty(), artifact)
                                    "Download queued."
                                } catch (error: Throwable) {
                                    error.message ?: "Could not queue download"
                                }
                            },
                        )
                    }
                CollapsibleListToggle(
                    totalCount = task.artifacts.size,
                    previewCount = EVIDENCE_PREVIEW_COUNT,
                    expanded = artifactsExpanded,
                    onToggle = { artifactsExpanded = !artifactsExpanded },
                    tag = "artifacts_toggle",
                )
            }
            latestUpload?.let { work -> UploadWorkStatus(work) }
            localMessage?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (latestUpload?.state == WorkInfo.State.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Button(
                onClick = {
                    picker.launch(
                        arrayOf(
                            "text/*",
                            "application/json",
                            "application/pdf",
                            "application/zip",
                            "application/vnd.android.package-archive",
                            "image/png",
                            "image/jpeg",
                        ),
                    )
                },
                enabled = mutation.isOnline &&
                    !mutation.isBusy &&
                    task.revision.matches(Regex("[0-9a-f]{64}")),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Upload task evidence")
            }
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                Text("Refresh evidence")
            }
            if (!mutation.isOnline) {
                Text(
                    "Uploads and downloads are disabled while offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun VerificationResultCard(result: VerificationResult) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    result.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusPill(result.status)
            }
            result.summary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                formatTimestamp(result.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ArtifactCard(
    artifact: Artifact,
    downloadEnabled: Boolean,
    onDownload: () -> Unit,
) {
    val fileName = (artifact.metadata["filename"] as? JsonPrimitive)?.contentOrNull
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                fileName ?: artifact.kind,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                listOfNotNull(
                    artifact.sizeBytes?.let(::formatBytes),
                    artifact.createdAt?.let(::formatTimestamp),
                    artifact.sha256?.take(12)?.let { "sha256 $it…" },
                ).joinToString(" • ").ifBlank { "Artifact metadata available" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onDownload,
                enabled = downloadEnabled && artifact.downloadUrl != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Download artifact")
            }
        }
    }
}

@Composable
private fun UploadWorkStatus(work: WorkInfo) {
    val text = when (work.state) {
        WorkInfo.State.ENQUEUED -> "Upload queued; WorkManager will recover after interruption."
        WorkInfo.State.BLOCKED -> "Upload waiting for network constraints."
        WorkInfo.State.RUNNING -> "Uploading evidence… attempt ${work.runAttemptCount + 1}"
        WorkInfo.State.SUCCEEDED -> "Upload complete; evidence refreshed."
        WorkInfo.State.FAILED -> work.outputData.getString(ArtifactUploadWorker.KEY_ERROR)
            ?: "Upload failed safely. Refresh the task before trying again."
        WorkInfo.State.CANCELLED -> "Upload cancelled."
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (work.state == WorkInfo.State.FAILED) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}
