package com.hermes.dashboard.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hermes.dashboard.settings.EndpointStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

enum class EndpointReadiness {
    LOADING,
    MISSING,
    READY,
}

enum class ReadIssueKind {
    OFFLINE,
    SERVER,
    INVALID_DATA,
    UNKNOWN,
}

enum class ReadSource(val label: String) {
    PROJECTS("projects"),
    MISSIONS("missions"),
    TASKS("tasks"),
    WORKERS("worker state"),
    TASK_DETAIL("task detail"),
    ACTIVITY("activity"),
    PROJECT_OVERVIEW("project timeline"),
    CRON("Cron"),
    SYNCTHING("Syncthing"),
}

data class ReadIssue(
    val source: ReadSource,
    val kind: ReadIssueKind,
    val message: String,
    val occurredAtMillis: Long,
    val detail: String? = null,
)

sealed interface ReadState<out T> {
    data object NotRequested : ReadState<Nothing>
    data object Loading : ReadState<Nothing>

    data class Data<T>(
        val value: T,
        val fetchedAtMillis: Long,
        val refreshing: Boolean = false,
        val issue: ReadIssue? = null,
    ) : ReadState<T> {
        fun isStale(
            nowMillis: Long,
            staleAfterMillis: Long = WorkspaceViewModel.STALE_AFTER_MILLIS,
        ): Boolean = issue != null || nowMillis - fetchedAtMillis >= staleAfterMillis
    }

    data class Error(val issue: ReadIssue) : ReadState<Nothing>
}

data class WorkspaceUiState(
    val endpointReadiness: EndpointReadiness = EndpointReadiness.LOADING,
    val endpointOrigin: String? = null,
    val projects: ReadState<ProjectsResponse> = ReadState.NotRequested,
    val missions: ReadState<List<Mission>> = ReadState.NotRequested,
    val tasks: ReadState<List<WorkspaceTask>> = ReadState.NotRequested,
    val workers: ReadState<List<Worker>> = ReadState.NotRequested,
    val activity: ReadState<List<ActivityEvent>> = ReadState.NotRequested,
    val projectOverviews: Map<String, ReadState<ProjectOverview>> = emptyMap(),
    val taskDetails: Map<String, ReadState<WorkspaceTask>> = emptyMap(),
    val cron: ReadState<CronResponse> = ReadState.NotRequested,
    val syncthing: ReadState<SyncthingSnapshot> = ReadState.NotRequested,
) {
    val hasPartialData: Boolean
        get() {
            val sources = listOf(projects, missions, tasks, workers)
            val hasData = sources.any { it is ReadState.Data }
            val hasUnavailableSource = sources.any {
                it is ReadState.Error || (it is ReadState.Data && it.issue != null)
            }
            return hasData && hasUnavailableSource
        }

    val workerUnavailable: Boolean
        get() = when (val state = workers) {
            is ReadState.Error -> true
            is ReadState.Data -> state.value.isEmpty() || state.issue != null
            else -> false
        }

    val approvalTasks: List<WorkspaceTask>
        get() = (tasks as? ReadState.Data)?.value.orEmpty().filter { it.needsHumanAction }

    fun activityFor(taskId: String): List<ActivityEvent> =
        (activity as? ReadState.Data)?.value.orEmpty().filter { it.taskId == taskId }
}

class WorkspaceViewModel(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: WorkspaceRepositoryFactory,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = mutableUiState.asStateFlow()

    private var repository: WorkspaceRepository? = null
    private var repositoryGeneration: Long = 0L

    init {
        viewModelScope.launch {
            endpointStore.endpoint.distinctUntilChanged().collectLatest { savedOrigin ->
                repositoryGeneration += 1
                val generation = repositoryGeneration
                val origin = savedOrigin?.trim()?.takeIf { it.isNotEmpty() }
                if (origin == null) {
                    repository = null
                    mutableUiState.value = WorkspaceUiState(
                        endpointReadiness = EndpointReadiness.MISSING,
                    )
                } else {
                    val nextRepository = repositoryFactory.create(origin)
                    repository = nextRepository
                    mutableUiState.value = WorkspaceUiState(
                        endpointReadiness = EndpointReadiness.READY,
                        endpointOrigin = origin,
                    )
                    loadInitialWorkspace(nextRepository, generation)
                }
            }
        }
    }

    fun refreshWorkspace() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { loadInitialWorkspace(activeRepository, generation) }
    }

    fun refreshProjects() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { readProjects(activeRepository, generation) }
    }

    fun refreshMissions() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { readMissions(activeRepository, generation) }
    }

    fun refreshTasks() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { readTasks(activeRepository, generation) }
    }

    fun refreshWorkers() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { readWorkers(activeRepository, generation) }
    }

    fun loadTask(taskId: String, force: Boolean = false) {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        val detailState = mutableUiState.value.taskDetails[taskId]
        val shouldLoadDetail = force || detailState !is ReadState.Data
        val shouldLoadActivity = force || mutableUiState.value.activity !is ReadState.Data
        if (!shouldLoadDetail && !shouldLoadActivity) return

        viewModelScope.launch {
            coroutineScope {
                val reads = buildList {
                    if (shouldLoadDetail) add(async { readTask(activeRepository, generation, taskId) })
                    if (shouldLoadActivity) add(async { readActivity(activeRepository, generation) })
                }
                reads.awaitAll()
            }
        }
    }

    fun loadProjectOverview(missionId: String, force: Boolean = false) {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        if (!force && mutableUiState.value.projectOverviews[missionId] is ReadState.Data) return
        viewModelScope.launch { readProjectOverview(activeRepository, generation, missionId) }
    }

    fun loadCron(force: Boolean = false) {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        if (!force && mutableUiState.value.cron is ReadState.Data) return
        viewModelScope.launch {
            read(
                activeRepository = activeRepository,
                generation = generation,
                source = ReadSource.CRON,
                current = { mutableUiState.value.cron },
                updateState = { next -> mutableUiState.update { it.copy(cron = next) } },
                loader = activeRepository::loadCron,
            )
        }
    }

    fun loadSyncthing(force: Boolean = false) {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        if (!force && mutableUiState.value.syncthing is ReadState.Data) return
        viewModelScope.launch {
            read(
                activeRepository = activeRepository,
                generation = generation,
                source = ReadSource.SYNCTHING,
                current = { mutableUiState.value.syncthing },
                updateState = { next -> mutableUiState.update { it.copy(syncthing = next) } },
                loader = activeRepository::loadSyncthing,
            )
        }
    }

    private suspend fun loadInitialWorkspace(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = coroutineScope {
        listOf(
            async { readProjects(activeRepository, generation) },
            async { readMissions(activeRepository, generation) },
            async { readTasks(activeRepository, generation) },
            async { readWorkers(activeRepository, generation) },
        ).awaitAll()
    }

    private suspend fun readProjects(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.PROJECTS,
        current = { mutableUiState.value.projects },
        updateState = { next -> mutableUiState.update { it.copy(projects = next) } },
        loader = activeRepository::loadProjects,
    )

    private suspend fun readMissions(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.MISSIONS,
        current = { mutableUiState.value.missions },
        updateState = { next -> mutableUiState.update { it.copy(missions = next) } },
        loader = activeRepository::loadMissions,
    )

    private suspend fun readTasks(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.TASKS,
        current = { mutableUiState.value.tasks },
        updateState = { next -> mutableUiState.update { it.copy(tasks = next) } },
        loader = activeRepository::loadTasks,
    )

    private suspend fun readWorkers(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.WORKERS,
        current = { mutableUiState.value.workers },
        updateState = { next -> mutableUiState.update { it.copy(workers = next) } },
        loader = activeRepository::loadWorkers,
    )

    private suspend fun readTask(
        activeRepository: WorkspaceRepository,
        generation: Long,
        taskId: String,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.TASK_DETAIL,
        current = { mutableUiState.value.taskDetails[taskId] ?: ReadState.NotRequested },
        updateState = { next ->
            mutableUiState.update { state ->
                state.copy(taskDetails = state.taskDetails + (taskId to next))
            }
        },
        loader = { activeRepository.loadTask(taskId) },
    )

    private suspend fun readActivity(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.ACTIVITY,
        current = { mutableUiState.value.activity },
        updateState = { next -> mutableUiState.update { it.copy(activity = next) } },
        loader = { activeRepository.loadActivity(ACTIVITY_LIMIT) },
    )

    private suspend fun readProjectOverview(
        activeRepository: WorkspaceRepository,
        generation: Long,
        missionId: String,
    ) = read(
        activeRepository = activeRepository,
        generation = generation,
        source = ReadSource.PROJECT_OVERVIEW,
        current = { mutableUiState.value.projectOverviews[missionId] ?: ReadState.NotRequested },
        updateState = { next ->
            mutableUiState.update { state ->
                state.copy(projectOverviews = state.projectOverviews + (missionId to next))
            }
        },
        loader = { activeRepository.loadProjectOverview(missionId) },
    )

    private suspend fun <T> read(
        activeRepository: WorkspaceRepository,
        generation: Long,
        source: ReadSource,
        current: () -> ReadState<T>,
        updateState: (ReadState<T>) -> Unit,
        loader: suspend () -> T,
    ) {
        if (!isCurrentRepository(activeRepository, generation)) return
        val previous = current()
        if (previous is ReadState.Loading || (previous is ReadState.Data && previous.refreshing)) {
            return
        }
        updateState(
            if (previous is ReadState.Data) {
                previous.copy(refreshing = true, issue = null)
            } else {
                ReadState.Loading
            },
        )

        try {
            val value = loader()
            if (!isCurrentRepository(activeRepository, generation)) return
            updateState(ReadState.Data(value = value, fetchedAtMillis = nowMillis()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (!isCurrentRepository(activeRepository, generation)) return
            val issue = error.toReadIssue(source, nowMillis())
            val latest = current()
            updateState(
                if (latest is ReadState.Data) {
                    latest.copy(refreshing = false, issue = issue)
                } else {
                    ReadState.Error(issue)
                },
            )
        }
    }

    private fun isCurrentRepository(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ): Boolean = generation == repositoryGeneration && activeRepository === repository

    companion object {
        const val STALE_AFTER_MILLIS = 5 * 60 * 1_000L
        private const val ACTIVITY_LIMIT = 200
    }
}

class WorkspaceViewModelFactory(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: WorkspaceRepositoryFactory,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(WorkspaceViewModel::class.java))
        return WorkspaceViewModel(endpointStore, repositoryFactory) as T
    }
}

private fun Throwable.toReadIssue(source: ReadSource, nowMillis: Long): ReadIssue {
    val kind = when (this) {
        is IOException -> ReadIssueKind.OFFLINE
        is HttpException -> ReadIssueKind.SERVER
        is SerializationException -> ReadIssueKind.INVALID_DATA
        else -> ReadIssueKind.UNKNOWN
    }
    val message = when (kind) {
        ReadIssueKind.OFFLINE -> "Couldn’t reach the coordinator. Check Tailnet and the saved endpoint."
        ReadIssueKind.SERVER -> "The coordinator couldn’t load ${source.label}."
        ReadIssueKind.INVALID_DATA -> "The coordinator returned ${source.label} data this app couldn’t read."
        ReadIssueKind.UNKNOWN -> "${source.label.replaceFirstChar { it.uppercase() }} is unavailable."
    }
    return ReadIssue(
        source = source,
        kind = kind,
        message = message,
        occurredAtMillis = nowMillis,
        detail = message?.takeIf { it.isNotBlank() },
    )
}
