package com.hermes.dashboard.workspace

import com.hermes.dashboard.network.ApiContract
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface WorkspaceRepository {
    suspend fun loadProjects(): ProjectsResponse
    suspend fun loadMissions(): List<Mission>
    suspend fun loadTasks(): List<WorkspaceTask>
    suspend fun loadWorkers(): List<Worker>
    suspend fun loadTask(taskId: String): WorkspaceTask
    suspend fun loadActivity(limit: Int = 200): List<ActivityEvent>
    suspend fun loadProjectOverview(missionId: String): ProjectOverview
}

class DegradedProjectsResponseException(
    val reason: String,
    val response: ProjectsResponse,
) : IllegalStateException(
    "Coordinator returned degraded project data: $reason. " +
        "This app requires a compatible coordinator; check the backend version and retry.",
)

fun interface WorkspaceRepositoryFactory {
    fun create(origin: String): WorkspaceRepository
}

class RetrofitWorkspaceRepository @OptIn(ExperimentalSerializationApi::class) constructor(
    origin: String,
    client: OkHttpClient = defaultWorkspaceClient(),
    json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    },
) : WorkspaceRepository {
    private val api = Retrofit.Builder()
        .baseUrl("${origin.removeSuffix("/")}/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(WorkspaceApi::class.java)

    override suspend fun loadProjects(): ProjectsResponse = io {
        api.projects().also { response ->
            response.degradedReason?.let { reason ->
                throw DegradedProjectsResponseException(reason, response)
            }
        }
    }

    override suspend fun loadMissions(): List<Mission> = io { api.missions().missions }

    override suspend fun loadTasks(): List<WorkspaceTask> = io { api.tasks().tasks }

    override suspend fun loadWorkers(): List<Worker> = io { api.workers().workers }

    override suspend fun loadTask(taskId: String): WorkspaceTask = io { api.task(taskId) }

    override suspend fun loadActivity(limit: Int): List<ActivityEvent> =
        io { api.activity(limit).events }

    override suspend fun loadProjectOverview(missionId: String): ProjectOverview =
        io { api.projectOverview(missionId) }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private interface WorkspaceApi {
        @GET(ApiContract.Projects.LIST)
        suspend fun projects(): ProjectsResponse

        @GET(ApiContract.ControlPlane.MISSIONS)
        suspend fun missions(): MissionResponse

        @GET(ApiContract.ControlPlane.TASKS)
        suspend fun tasks(): TaskResponse

        @GET(ApiContract.ControlPlane.WORKERS)
        suspend fun workers(): WorkerResponse

        @GET(ApiContract.ControlPlane.TASK_DETAIL)
        suspend fun task(@Path("task_id") taskId: String): WorkspaceTask

        @GET(ApiContract.ControlPlane.ACTIVITY)
        suspend fun activity(@Query("limit") limit: Int): ActivityResponse

        @GET(ApiContract.ControlPlane.PROJECT_OVERVIEW)
        suspend fun projectOverview(@Path("mission_id") missionId: String): ProjectOverview
    }
}

fun resolveArtifactDownloadUrl(origin: String, downloadUrl: String?): String? {
    if (downloadUrl.isNullOrBlank()) return null

    return runCatching {
        val base = URI("${origin.removeSuffix("/")}/")
        val resolved = base.resolve(downloadUrl)
        val supportedScheme = resolved.scheme.equals("http", ignoreCase = true) ||
            resolved.scheme.equals("https", ignoreCase = true)
        val sameOrigin = supportedScheme &&
            resolved.scheme.equals(base.scheme, ignoreCase = true) &&
            resolved.host.equals(base.host, ignoreCase = true) &&
            resolved.effectivePort() == base.effectivePort() &&
            resolved.userInfo == null

        resolved.takeIf { sameOrigin }?.toString()
    }.getOrNull()
}

private fun URI.effectivePort(): Int = when {
    port >= 0 -> port
    scheme.equals("https", ignoreCase = true) -> 443
    scheme.equals("http", ignoreCase = true) -> 80
    else -> -1
}

private fun defaultWorkspaceClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()
