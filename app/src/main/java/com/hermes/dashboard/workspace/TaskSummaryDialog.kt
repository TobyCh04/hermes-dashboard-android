package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

fun interface TaskSummaryContentLoader {
    suspend fun load(origin: String, artifact: Artifact): String
}

internal const val TASK_SUMMARY_MAX_BYTES = 512 * 1024
private const val TASK_SUMMARY_LIMIT_MESSAGE = "Task summary exceeds the 512 KiB limit"

class HttpTaskSummaryContentLoader(
    client: OkHttpClient = defaultTaskSummaryClient(),
) : TaskSummaryContentLoader {
    private val client = boundedTaskSummaryClient(client)

    override suspend fun load(origin: String, artifact: Artifact): String {
        val url = resolveArtifactDownloadUrl(origin, artifact.downloadUrl)
            ?: throw IllegalArgumentException("Task summary download URL is not on the configured dashboard origin")
        val request = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.Builder().noCache().noStore().build())
            .build()

        return client.newCall(request).awaitTaskSummary()
    }
}

private suspend fun Call.awaitTaskSummary(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.readTaskSummary() }
                if (continuation.isActive) continuation.resumeWith(result)
            }
        },
    )
}

private fun Response.readTaskSummary(): String = use { response ->
    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
    val body = response.body ?: throw IOException("Task summary response had no body")
    if (body.contentLength() > TASK_SUMMARY_MAX_BYTES) {
        throw IOException(TASK_SUMMARY_LIMIT_MESSAGE)
    }
    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
    val initialCapacity = body.contentLength()
        .takeIf { it in 1..TASK_SUMMARY_MAX_BYTES.toLong() }
        ?.toInt()
        ?: 8_192
    val bytes = body.byteStream().use { input ->
        val output = ByteArrayOutputStream(initialCapacity)
        val buffer = ByteArray(8_192)
        var total = 0
        while (true) {
            val remaining = TASK_SUMMARY_MAX_BYTES + 1 - total
            val count = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (count == -1) break
            total += count
            if (total > TASK_SUMMARY_MAX_BYTES) {
                throw IOException(TASK_SUMMARY_LIMIT_MESSAGE)
            }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    bytes.toString(charset)
}

internal val DefaultTaskSummaryContentLoader: TaskSummaryContentLoader by lazy {
    HttpTaskSummaryContentLoader()
}

@Composable
internal fun TaskSummaryDialog(
    artifact: Artifact,
    taskTitle: String,
    endpointOrigin: String?,
    loader: TaskSummaryContentLoader,
    onDismiss: () -> Unit,
) {
    var retryToken by remember(artifact.id, artifact.downloadUrl) { mutableIntStateOf(0) }
    var state by remember(artifact.id, artifact.downloadUrl, endpointOrigin) {
        mutableStateOf<TaskSummaryLoadState>(TaskSummaryLoadState.Loading)
    }

    LaunchedEffect(artifact.id, artifact.downloadUrl, endpointOrigin, retryToken) {
        state = TaskSummaryLoadState.Loading
        state = try {
            if (artifact.downloadUrl.isNullOrBlank()) {
                throw IllegalStateException("Task summary bytes are not available.")
            }
            val origin = endpointOrigin?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException("Coordinator endpoint is not configured.")
            TaskSummaryLoadState.Content(loader.load(origin, artifact))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            TaskSummaryLoadState.Error(
                error.message?.takeIf { it.isNotBlank() } ?: "Could not load task summary.",
            )
        }
    }

    AlertDialog(
        modifier = Modifier.testTag("task_summary_dialog"),
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Task summary")
                Text(
                    text = taskTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(scrollState)
                    .testTag("task_summary_body"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (val current = state) {
                    TaskSummaryLoadState.Loading -> {
                        CircularProgressIndicator()
                        Text("Loading task summary…")
                    }

                    is TaskSummaryLoadState.Error -> {
                        Text(
                            text = "Could not load task summary",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = current.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = { retryToken += 1 }) { Text("Retry") }
                    }

                    is TaskSummaryLoadState.Content -> {
                        Text(
                            text = current.text,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

private sealed interface TaskSummaryLoadState {
    data object Loading : TaskSummaryLoadState
    data class Content(val text: String) : TaskSummaryLoadState
    data class Error(val message: String) : TaskSummaryLoadState
}

internal fun boundedTaskSummaryClient(client: OkHttpClient): OkHttpClient = client.newBuilder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

private fun defaultTaskSummaryClient(): OkHttpClient = boundedTaskSummaryClient(OkHttpClient())
