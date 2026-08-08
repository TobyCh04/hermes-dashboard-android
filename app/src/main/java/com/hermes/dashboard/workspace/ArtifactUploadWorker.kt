package com.hermes.dashboard.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.hermes.dashboard.HermesDashboardApplication
import com.hermes.dashboard.settings.EndpointOrigin
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

class ArtifactUploadScheduler(
    private val context: Context,
    private val connectivity: MutationConnectivity,
    private val endpointOrigin: String,
) {
    fun enqueue(task: WorkspaceTask, uri: Uri, kind: String = "evidence"): String {
        if (!connectivity.isOnline.value) throw OfflineMutationException()
        val normalizedOrigin = EndpointOrigin.normalize(endpointOrigin).getOrElse { throw it }
        require(task.revision.matches(Regex("[0-9a-f]{64}"))) {
            "Refresh the task before uploading evidence"
        }
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        val key = newIdempotencyKey("artifact-upload")
        val request = OneTimeWorkRequestBuilder<ArtifactUploadWorker>()
            .setInputData(
                ArtifactUploadWorker.artifactUploadInputData(
                    taskId = task.id,
                    expectedRevision = task.revision,
                    uri = uri.toString(),
                    kind = kind,
                    idempotencyKey = key,
                    endpointOrigin = normalizedOrigin,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(tagForTask(task.id))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "artifact-upload-$key",
            ExistingWorkPolicy.KEEP,
            request,
        )
        return request.id.toString()
    }

    companion object {
        fun tagForTask(taskId: String): String = "artifact-upload-task-$taskId"
    }
}

class ArtifactUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return failed("Missing task ID")
        val revision = inputData.getString(KEY_EXPECTED_REVISION) ?: return failed("Missing task revision")
        val idempotencyKey = inputData.getString(KEY_IDEMPOTENCY_KEY) ?: return failed("Missing idempotency key")
        val kind = inputData.getString(KEY_KIND) ?: "evidence"
        val uri = inputData.getString(KEY_URI)?.let(Uri::parse) ?: return failed("Missing artifact URI")
        val app = applicationContext as? HermesDashboardApplication
            ?: run {
                releasePersistedPermission(uri)
                return failed("Application container is unavailable")
            }
        val origin = endpointOrigin(inputData)
            ?: run {
                releasePersistedPermission(uri)
                return failed("Upload endpoint is missing or invalid")
            }

        var retrying = false
        return try {
            val selected = inspectSelectedArtifact(applicationContext, uri)
            setProgress(workDataOf(KEY_PROGRESS to "hashing"))
            val digest = sha256(applicationContext, uri)
            val requestBody = ContentUriRequestBody(
                context = applicationContext,
                uri = uri,
                contentType = selected.contentType,
                size = selected.size,
            )
            setProgress(workDataOf(KEY_PROGRESS to "uploading"))
            val response = app.container.taskMutationRepositoryFactory.create(origin).uploadArtifact(
                taskId,
                ArtifactUploadPayload(
                    fileName = selected.fileName,
                    contentType = selected.contentType,
                    body = requestBody,
                    kind = kind,
                    sha256 = digest,
                    metadata = buildJsonObject {
                        put("source", "android")
                        put("description", "Evidence selected from Android")
                    }.toString(),
                    expectedRevision = revision,
                    idempotencyKey = idempotencyKey,
                ),
            )
            Result.success(
                workDataOf(
                    KEY_ARTIFACT_ID to response.artifact.id,
                    KEY_RESULT_REVISION to response.task.revision,
                    KEY_PROGRESS to "complete",
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val disposition = ArtifactUploadRetryPolicy.classify(error)
            if (disposition == ArtifactUploadDisposition.RETRY && runAttemptCount < MAX_RETRIES) {
                retrying = true
                Result.retry()
            } else {
                failed(error.message ?: "Artifact upload failed")
            }
        } finally {
            if (!retrying) releasePersistedPermission(uri)
        }
    }

    private fun failed(message: String): Result = Result.failure(workDataOf(KEY_ERROR to message.take(1000)))

    private fun releasePersistedPermission(uri: Uri) {
        runCatching {
            // A provider may reject a grant it did not issue; cleanup is best effort.
            applicationContext.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_EXPECTED_REVISION = "expected_revision"
        const val KEY_URI = "uri"
        const val KEY_KIND = "kind"
        const val KEY_IDEMPOTENCY_KEY = "idempotency_key"
        const val KEY_ENDPOINT_ORIGIN = "endpoint_origin"
        const val KEY_ARTIFACT_ID = "artifact_id"
        const val KEY_RESULT_REVISION = "result_revision"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        private const val MAX_RETRIES = 5
        private const val MAX_ARTIFACT_BYTES = 50L * 1024L * 1024L

        private val ALLOWED_EXTENSIONS = setOf(
            "apk", "csv", "diff", "html", "jpeg", "jpg", "json", "log", "md",
            "patch", "pdf", "png", "txt", "xml", "zip",
        )
        private val ALLOWED_CONTENT_TYPES = setOf(
            "application/json", "application/pdf", "application/vnd.android.package-archive",
            "application/xml", "application/zip", "image/jpeg", "image/png", "text/csv",
            "text/html", "text/markdown", "text/plain", "text/x-diff", "text/xml",
        )

        internal fun endpointOrigin(data: Data): String? = data
            .getString(KEY_ENDPOINT_ORIGIN)
            ?.let { EndpointOrigin.normalize(it).getOrNull() }

        internal fun artifactUploadInputData(
            taskId: String,
            expectedRevision: String,
            uri: String,
            kind: String,
            idempotencyKey: String,
            endpointOrigin: String,
        ): Data = workDataOf(
            KEY_TASK_ID to taskId,
            KEY_EXPECTED_REVISION to expectedRevision,
            KEY_URI to uri,
            KEY_KIND to kind,
            KEY_IDEMPOTENCY_KEY to idempotencyKey,
            KEY_ENDPOINT_ORIGIN to endpointOrigin,
        )

        internal fun inspectSelectedArtifact(context: Context, uri: Uri): SelectedArtifact {
            val resolver = context.contentResolver
            var name: String? = null
            var size: Long? = null
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                        if (!cursor.isNull(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE))) {
                            size = cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE))
                        }
                    }
                }
            val fileName = name?.trim().orEmpty()
            require(fileName.isNotEmpty() && fileName.length <= 200 && '/' !in fileName && '\\' !in fileName) {
                "Artifact filename is unsafe"
            }
            val extension = fileName.substringAfterLast('.', "").lowercase()
            require(extension in ALLOWED_EXTENSIONS) { "Artifact file type is not allowed" }
            val contentType = resolver.getType(uri)?.substringBefore(';')?.lowercase().orEmpty()
            require(contentType in ALLOWED_CONTENT_TYPES) { "Artifact content type is not allowed" }
            require(size == null || size!! <= MAX_ARTIFACT_BYTES) { "Artifact is larger than 50 MiB" }
            return SelectedArtifact(fileName, contentType, size)
        }

        internal fun sha256(context: Context, uri: Uri): String {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw FileNotFoundException("Cannot open selected artifact")
            stream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= MAX_ARTIFACT_BYTES) { "Artifact is larger than 50 MiB" }
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

data class SelectedArtifact(
    val fileName: String,
    val contentType: String,
    val size: Long?,
)

private class ContentUriRequestBody(
    private val context: Context,
    private val uri: Uri,
    private val contentType: String,
    private val size: Long?,
) : RequestBody() {
    override fun contentType() = contentType.toMediaTypeOrNull()
    override fun contentLength(): Long = size ?: -1L

    override fun writeTo(sink: BufferedSink) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw FileNotFoundException("Cannot reopen selected artifact")
        input.source().use(sink::writeAll)
    }
}
