package com.hermes.dashboard.workspace

import com.hermes.dashboard.network.ApiContract
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path

interface MutationConnectivity {
    val isOnline: StateFlow<Boolean>
}

fun interface TaskMutationRepositoryFactory {
    fun create(origin: String): TaskMutationRepository
}

class OfflineMutationException : IllegalStateException("Writes are disabled while the device is offline")

open class MutationHttpException(
    val statusCode: Int,
    override val message: String,
) : IOException(message)

class MutationConflictException(
    val code: String,
    override val message: String,
    val currentRevision: String?,
    val currentTask: WorkspaceTask?,
    val expectedSha256: String? = null,
    val currentSha256: String? = null,
    val currentProject: ProjectSummary? = null,
    val expectedRevision: String? = null,
    val verificationSummary: VerificationSummary? = null,
    val operation: String? = null,
) : IllegalStateException(message) {
    val displayMessage: String
        get() = buildString {
            append(message)
            currentTask?.let { append(" Current state: ${it.status}.") }
            verificationSummary?.let { summary ->
                val blockedGates = listOf(
                    summary.missing,
                    summary.failing,
                    summary.pending,
                ).flatten().distinct()
                if (blockedGates.isNotEmpty()) {
                    append(" Verification gates: ${blockedGates.joinToString()}.")
                }
            }
            append(" Review the server state before submitting a new action.")
        }
}

enum class ArtifactUploadDisposition { RETRY, FAIL }

object ArtifactUploadRetryPolicy {
    fun classify(error: Throwable): ArtifactUploadDisposition = when (error) {
        is OfflineMutationException,
        is MutationConflictException,
        -> ArtifactUploadDisposition.FAIL
        is MutationHttpException -> if (error.statusCode >= 500) {
            ArtifactUploadDisposition.RETRY
        } else {
            ArtifactUploadDisposition.FAIL
        }
        is IOException -> ArtifactUploadDisposition.RETRY
        else -> ArtifactUploadDisposition.FAIL
    }
}

data class ArtifactUploadPayload(
    val fileName: String,
    val contentType: String,
    val body: RequestBody,
    val kind: String,
    val sha256: String,
    val metadata: String,
    val expectedRevision: String,
    val idempotencyKey: String,
)

class TaskMutationRepository @OptIn(ExperimentalSerializationApi::class) constructor(
    origin: String,
    private val connectivity: MutationConnectivity,
    client: OkHttpClient = defaultMutationClient(),
    private val json: Json = mutationJson(),
) {
    private val api: TaskMutationApi = Retrofit.Builder()
        .baseUrl("${origin.removeSuffix("/")}/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TaskMutationApi::class.java)

    suspend fun createTask(request: TaskCreateRequest): WorkspaceTask = mutate {
        api.createTask(request)
    }

    suspend fun loadProjectPlan(projectId: String): ProjectPlanResponse = withContext(Dispatchers.IO) {
        api.projectPlan(projectId)
    }

    suspend fun updateProjectPlan(
        projectId: String,
        request: ProjectPlanUpdateRequest,
    ): ProjectPlanUpdateResponse = mutate {
        api.updateProjectPlan(projectId, request)
    }

    suspend fun pauseTask(taskId: String, request: TaskPauseRequest): WorkspaceTask = mutate {
        api.pauseTask(taskId, request)
    }

    suspend fun updateDependencies(
        taskId: String,
        request: TaskDependenciesRequest,
    ): WorkspaceTask = mutate {
        api.updateDependencies(taskId, request)
    }

    suspend fun answerClarification(
        taskId: String,
        request: TaskClarificationAnswerRequest,
    ): WorkspaceTask = mutate {
        api.answerClarification(taskId, request)
    }

    suspend fun retryTask(taskId: String, request: TaskRetryRequest): WorkspaceTask = mutate {
        api.retryTask(taskId, request)
    }

    suspend fun decideTask(taskId: String, request: TaskDecisionRequest): WorkspaceTask = mutate {
        api.decideTask(taskId, request)
    }

    suspend fun deleteTask(taskId: String, request: TaskDeleteRequest): TaskDeleteResponse = mutate {
        api.deleteTask(taskId, request)
    }

    suspend fun uploadArtifact(
        taskId: String,
        upload: ArtifactUploadPayload,
    ): ArtifactUploadResponse = mutate {
        val text = "text/plain".toMediaType()
        api.uploadArtifact(
            taskId = taskId,
            file = MultipartBody.Part.createFormData(
                "file",
                upload.fileName,
                upload.body,
            ),
            kind = upload.kind.toRequestBody(text),
            sha256 = upload.sha256.toRequestBody(text),
            metadata = upload.metadata.toRequestBody(text),
            expectedRevision = upload.expectedRevision.toRequestBody(text),
            idempotencyKey = upload.idempotencyKey.toRequestBody(text),
        )
    }

    private suspend fun <T> mutate(block: suspend () -> T): T {
        if (!connectivity.isOnline.value) throw OfflineMutationException()
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (error: HttpException) {
            throw decodeHttpFailure(error)
        }
    }

    private fun decodeHttpFailure(error: HttpException): Throwable {
        val raw = runCatching { error.response()?.errorBody()?.string() }.getOrNull().orEmpty()
        val detail = runCatching {
            json.parseToJsonElement(raw).jsonObject["detail"]
        }.getOrNull()
        val detailObject = detail as? JsonObject
        val message = detail?.detailMessage()
            ?: "Server rejected the mutation (HTTP ${error.code()})"
        if (error.code() == 409 && detailObject != null) {
            val currentTask = detailObject["current_task"]?.let { element ->
                runCatching { json.decodeFromJsonElement<WorkspaceTask>(element) }.getOrNull()
            }
            val currentProject = detailObject["current_project"]?.let { element ->
                runCatching { json.decodeFromJsonElement<ProjectSummary>(element) }.getOrNull()
            }
            return MutationConflictException(
                code = detailObject.string("code")
                    ?: if (setOf("required", "missing", "failing", "pending", "results").any(detailObject::containsKey)) {
                        "verification_gate_failed"
                    } else {
                        "server_conflict"
                    },
                message = message,
                currentRevision = detailObject.string("current_revision") ?: currentTask?.revision,
                currentTask = currentTask,
                expectedSha256 = detailObject.string("expected_sha256"),
                currentSha256 = detailObject.string("current_sha256"),
                currentProject = currentProject,
                expectedRevision = detailObject.string("expected_revision"),
                verificationSummary = detailObject.takeIf {
                    setOf("required", "missing", "failing", "pending", "results").any(it::containsKey)
                }?.let { element ->
                    runCatching { json.decodeFromJsonElement<VerificationSummary>(element) }.getOrNull()
                },
                operation = detailObject.string("operation"),
            )
        }
        return MutationHttpException(error.code(), message)
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonElement.detailMessage(): String? = when (this) {
        is JsonObject -> string("message")
            ?: string("detail")
            ?: string("error")
            ?: string("msg")
            ?: toString().takeIf { it != "{}" }
        is JsonArray -> mapNotNull { item ->
            item.detailMessage() ?: item.toString().takeIf { it != "{}" }
        }.joinToString("; ").takeIf(String::isNotBlank)
        is JsonPrimitive -> contentOrNull?.trim()?.takeIf(String::isNotBlank)
    }
}

fun newIdempotencyKey(action: String): String =
    "android-${action.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}-${UUID.randomUUID()}"

@OptIn(ExperimentalSerializationApi::class)
private fun mutationJson(): Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

private fun defaultMutationClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .callTimeout(90, TimeUnit.SECONDS)
    .build()

private interface TaskMutationApi {
    @POST(ApiContract.ControlPlane.TASKS)
    suspend fun createTask(@Body request: TaskCreateRequest): WorkspaceTask

    @GET(ApiContract.Projects.PLAN)
    suspend fun projectPlan(@Path("project_id") projectId: String): ProjectPlanResponse

    @PUT(ApiContract.Projects.PLAN)
    suspend fun updateProjectPlan(
        @Path("project_id") projectId: String,
        @Body request: ProjectPlanUpdateRequest,
    ): ProjectPlanUpdateResponse

    @PATCH(ApiContract.ControlPlane.PAUSE)
    suspend fun pauseTask(
        @Path("task_id") taskId: String,
        @Body request: TaskPauseRequest,
    ): WorkspaceTask

    @PATCH(ApiContract.ControlPlane.DEPENDENCIES)
    suspend fun updateDependencies(
        @Path("task_id") taskId: String,
        @Body request: TaskDependenciesRequest,
    ): WorkspaceTask

    @POST(ApiContract.ControlPlane.CLARIFICATION_ANSWER)
    suspend fun answerClarification(
        @Path("task_id") taskId: String,
        @Body request: TaskClarificationAnswerRequest,
    ): WorkspaceTask

    @POST(ApiContract.ControlPlane.RETRY)
    suspend fun retryTask(
        @Path("task_id") taskId: String,
        @Body request: TaskRetryRequest,
    ): WorkspaceTask

    @POST(ApiContract.ControlPlane.DECISION)
    suspend fun decideTask(
        @Path("task_id") taskId: String,
        @Body request: TaskDecisionRequest,
    ): WorkspaceTask

    @HTTP(method = "DELETE", path = ApiContract.ControlPlane.TASK_DELETE, hasBody = true)
    suspend fun deleteTask(
        @Path("task_id") taskId: String,
        @Body request: TaskDeleteRequest,
    ): TaskDeleteResponse

    @Multipart
    @POST(ApiContract.ControlPlane.HUMAN_ARTIFACT_UPLOAD)
    suspend fun uploadArtifact(
        @Path("task_id") taskId: String,
        @Part file: MultipartBody.Part,
        @Part("kind") kind: RequestBody,
        @Part("sha256") sha256: RequestBody,
        @Part("metadata") metadata: RequestBody,
        @Part("expected_revision") expectedRevision: RequestBody,
        @Part("idempotency_key") idempotencyKey: RequestBody,
    ): ArtifactUploadResponse
}
