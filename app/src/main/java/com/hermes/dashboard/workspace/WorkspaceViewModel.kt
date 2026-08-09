package com.hermes.dashboard.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.data.SnapshotSource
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
    PROJECT_PLAN("project plan"),
}

data class ReadIssue(
    val source: ReadSource,
    val kind: ReadIssueKind,
    val message: String,
    val occurredAtMillis: Long,
    val detail: String? = null,
)

data class MutationUiState(
    val isOnline: Boolean = true,
    val inFlightAction: String? = null,
    val message: String? = null,
    val error: String? = null,
    val conflict: MutationConflictException? = null,
    val lastCreatedTaskId: String? = null,
) {
    val isBusy: Boolean
        get() = inFlightAction != null
}

sealed interface ReadState<out T> {
    data object NotRequested : ReadState<Nothing>
    data object Loading : ReadState<Nothing>

    data class Data<T>(
        val value: T,
        val fetchedAtMillis: Long,
        val source: SnapshotSource = SnapshotSource.LIVE,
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
    val projectPlans: Map<String, ReadState<ProjectPlanResponse>> = emptyMap(),
    val mutation: MutationUiState = MutationUiState(),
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

private data class PlanTaskCreationResult(
    val task: WorkspaceTask,
    val plan: ProjectPlanUpdateResponse,
)

class WorkspaceViewModel(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: WorkspaceRepositoryFactory,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val mutationRepositoryFactory: TaskMutationRepositoryFactory? = null,
    private val mutationConnectivity: MutationConnectivity? = null,
    private val snapshotCache: SnapshotCache = SnapshotCache.None,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = mutableUiState.asStateFlow()

    private var repository: WorkspaceRepository? = null
    private var mutationRepository: TaskMutationRepository? = null
    private var repositoryGeneration: Long = 0L

    init {
        mutationConnectivity?.let { connectivity ->
            viewModelScope.launch {
                connectivity.isOnline.collectLatest { online ->
                    mutableUiState.update { state ->
                        state.copy(mutation = state.mutation.copy(isOnline = online))
                    }
                }
            }
        }
        viewModelScope.launch {
            endpointStore.endpoint.distinctUntilChanged().collectLatest { savedOrigin ->
                repositoryGeneration += 1
                val generation = repositoryGeneration
                val origin = savedOrigin?.trim()?.takeIf { it.isNotEmpty() }
                if (origin == null) {
                    repository = null
                    mutationRepository = null
                    mutableUiState.value = WorkspaceUiState(
                        endpointReadiness = EndpointReadiness.MISSING,
                        mutation = MutationUiState(
                            isOnline = mutationConnectivity?.isOnline?.value ?: true,
                        ),
                    )
                } else {
                    val nextRepository = repositoryFactory.create(origin)
                    repository = nextRepository
                    mutationRepository = mutationRepositoryFactory?.create(origin)
                    mutableUiState.value = WorkspaceUiState(
                        endpointReadiness = EndpointReadiness.READY,
                        endpointOrigin = origin,
                        mutation = MutationUiState(
                            isOnline = mutationConnectivity?.isOnline?.value ?: true,
                        ),
                    )
                    loadCachedWorkspace(origin, nextRepository, generation)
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

    fun clearMutationMessage() {
        mutableUiState.update { state ->
            state.copy(
                mutation = state.mutation.copy(
                    message = null,
                    error = null,
                    conflict = null,
                    lastCreatedTaskId = null,
                ),
            )
        }
    }

    fun loadProjectPlan(projectId: String, force: Boolean = false) {
        val readRepository = repository ?: return
        val writeRepository = mutationRepository ?: return
        val generation = repositoryGeneration
        if (!force && mutableUiState.value.projectPlans[projectId] is ReadState.Data) return
        viewModelScope.launch {
            read(
                activeRepository = readRepository,
                generation = generation,
                source = ReadSource.PROJECT_PLAN,
                current = {
                    mutableUiState.value.projectPlans[projectId] ?: ReadState.NotRequested
                },
                updateState = { next ->
                    mutableUiState.update { state ->
                        state.copy(projectPlans = state.projectPlans + (projectId to next))
                    }
                },
                loader = { writeRepository.loadProjectPlan(projectId) },
            )
        }
    }

    fun createTask(request: TaskCreateRequest) {
        runMutation(
            action = "create task",
            successMessage = "Task created and queued for worker review",
            block = { active -> active.createTask(request) },
            onSuccess = { task ->
                applyTask(task)
                mutableUiState.update { state ->
                    state.copy(mutation = state.mutation.copy(lastCreatedTaskId = task.id))
                }
            },
        )
    }

    fun createTaskFromPlan(
        projectId: String,
        phaseKey: String,
        stepId: Int,
        request: TaskCreateRequest,
    ) {
        runMutation(
            action = "create and link task",
            successMessage = "Task created and linked to the plan step",
            block = { active ->
                // Read the current revision before creating the task so an old Android
                // plan screen cannot create a task against an already-stale plan.
                val currentPlan = active.loadProjectPlan(projectId)
                currentPlan.requireTaskCreationStep(phaseKey, stepId)
                val task = active.createTask(request)
                try {
                    val linkRequest = currentPlan.linkTaskToStep(phaseKey, stepId, task)
                    PlanTaskCreationResult(
                        task = task,
                        plan = active.updateProjectPlan(projectId, linkRequest),
                    )
                } catch (error: Throwable) {
                    throw IllegalStateException(
                        "Task ${task.id} was created, but the plan step could not be linked: ${error.message}",
                        error,
                    )
                }
            },
            onSuccess = { result ->
                applyTask(result.task)
                applyProjectPlanResponse(projectId, result.plan)
                mutableUiState.update { state ->
                    state.copy(mutation = state.mutation.copy(lastCreatedTaskId = result.task.id))
                }
            },
        )
    }

    fun updateProjectPlan(projectId: String, request: ProjectPlanUpdateRequest) {
        runMutation(
            action = "save plan",
            successMessage = "Project plan saved",
            block = { active -> active.updateProjectPlan(projectId, request) },
            onSuccess = { response -> applyProjectPlanResponse(projectId, response) },
            onConflict = { active, conflict ->
                if (conflict.currentProject != null) {
                    applyProjectPlanConflict(projectId, conflict)
                } else {
                    val refreshed = runCatching { active.loadProjectPlan(projectId) }.getOrNull()
                    if (active === mutationRepository && refreshed != null) {
                        applyLoadedProjectPlan(projectId, refreshed)
                    }
                }
            },
        )
    }

    fun pauseTask(task: WorkspaceTask, paused: Boolean, idempotencyKey: String) {
        runTaskMutation(if (paused) "pause task" else "resume task", task.id) { active ->
            active.pauseTask(
                task.id,
                TaskPauseRequest(paused, task.requireRevision(), idempotencyKey),
            )
        }
    }

    fun updateDependencies(task: WorkspaceTask, dependencies: List<String>, idempotencyKey: String) {
        runTaskMutation("change dependencies", task.id) { active ->
            active.updateDependencies(
                task.id,
                TaskDependenciesRequest(dependencies.distinct(), task.requireRevision(), idempotencyKey),
            )
        }
    }

    fun answerClarification(task: WorkspaceTask, answer: String, idempotencyKey: String) {
        runTaskMutation("answer clarification", task.id) { active ->
            active.answerClarification(
                task.id,
                TaskClarificationAnswerRequest(answer.trim(), task.requireRevision(), idempotencyKey),
            )
        }
    }

    fun retryTask(task: WorkspaceTask, note: String, idempotencyKey: String) {
        runTaskMutation("retry task", task.id) { active ->
            active.retryTask(
                task.id,
                TaskRetryRequest(note.trim(), task.requireRevision(), idempotencyKey),
            )
        }
    }

    fun decideTask(task: WorkspaceTask, action: String, note: String, idempotencyKey: String) {
        require(action == "approve" || action == "reject")
        runTaskMutation("$action task", task.id) { active ->
            active.decideTask(
                task.id,
                TaskDecisionRequest(
                    action = action,
                    note = note.trim(),
                    rerun = false,
                    forceApprove = false,
                    expectedRevision = task.requireRevision(),
                    idempotencyKey = idempotencyKey,
                ),
            )
        }
    }

    fun deleteTask(
        task: WorkspaceTask,
        idempotencyKey: String,
        afterDelete: () -> Unit = {},
    ) {
        runMutation(
            action = "delete task",
            successMessage = "Unstarted task deleted",
            block = { active ->
                active.deleteTask(
                    task.id,
                    TaskDeleteRequest(task.requireRevision(), idempotencyKey),
                )
            },
            onSuccess = {
                mutableUiState.update { state ->
                    val tasks = (state.tasks as? ReadState.Data)?.let { current ->
                        current.copy(value = current.value.filterNot { it.id == task.id })
                    } ?: state.tasks
                    state.copy(tasks = tasks, taskDetails = state.taskDetails - task.id)
                }
                afterDelete()
            },
        )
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

    private suspend fun loadCachedWorkspace(
        origin: String,
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) {
        val cachedProjects = readCache { snapshotCache.readProjects(origin) }
        if (cachedProjects != null && isCurrentRepository(activeRepository, generation)) {
            mutableUiState.update { state ->
                state.copy(
                    projects = ReadState.Data(
                        value = cachedProjects.value,
                        fetchedAtMillis = cachedProjects.cachedAtMillis,
                        source = SnapshotSource.CACHE,
                    ),
                )
            }
        }

        val cachedTasks = readCache { snapshotCache.readTasks(origin) }
        if (cachedTasks != null && isCurrentRepository(activeRepository, generation)) {
            mutableUiState.update { state ->
                state.copy(
                    tasks = ReadState.Data(
                        value = cachedTasks.value,
                        fetchedAtMillis = cachedTasks.cachedAtMillis,
                        source = SnapshotSource.CACHE,
                    ),
                )
            }
        }
    }

    private suspend fun <T> readCache(loader: suspend () -> T): T? = try {
        loader()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    private suspend fun readProjects(
        activeRepository: WorkspaceRepository,
        generation: Long,
    ) {
        val origin = mutableUiState.value.endpointOrigin ?: return
        read(
            activeRepository = activeRepository,
            generation = generation,
            source = ReadSource.PROJECTS,
            current = { mutableUiState.value.projects },
            updateState = { next -> mutableUiState.update { it.copy(projects = next) } },
            loader = activeRepository::loadProjects,
            cacheWriter = { value, fetchedAtMillis ->
                snapshotCache.writeProjects(origin, value, fetchedAtMillis)
            },
        )
    }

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
    ) {
        val origin = mutableUiState.value.endpointOrigin ?: return
        read(
            activeRepository = activeRepository,
            generation = generation,
            source = ReadSource.TASKS,
            current = { mutableUiState.value.tasks },
            updateState = { next -> mutableUiState.update { it.copy(tasks = next) } },
            loader = activeRepository::loadTasks,
            cacheWriter = { value, fetchedAtMillis ->
                snapshotCache.writeTasks(origin, value, fetchedAtMillis)
            },
        )
    }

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
        cacheWriter: (suspend (T, Long) -> Unit)? = null,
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
            val fetchedAtMillis = nowMillis()
            updateState(
                ReadState.Data(
                    value = value,
                    fetchedAtMillis = fetchedAtMillis,
                    source = SnapshotSource.LIVE,
                ),
            )
            try {
                cacheWriter?.invoke(value, fetchedAtMillis)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // A disposable cache failure must never hide a valid live response.
            }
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

    private fun runTaskMutation(
        action: String,
        taskId: String,
        block: suspend (TaskMutationRepository) -> WorkspaceTask,
    ) {
        runMutation(
            action = action,
            successMessage = "Task state and evidence refreshed",
            block = { active ->
                block(active).also { task -> check(task.id == taskId) }
            },
            onSuccess = ::applyTask,
        )
    }

    private fun <T> runMutation(
        action: String,
        successMessage: String,
        block: suspend (TaskMutationRepository) -> T,
        onSuccess: (T) -> Unit = {},
        onConflict: (suspend (TaskMutationRepository, MutationConflictException) -> Unit)? = null,
    ) {
        val active = mutationRepository
        if (active == null) {
            mutableUiState.update { state ->
                state.copy(mutation = state.mutation.copy(error = "Configure a dashboard endpoint first"))
            }
            return
        }
        if (mutableUiState.value.mutation.isBusy) return
        mutableUiState.update { state ->
            state.copy(
                mutation = state.mutation.copy(
                    inFlightAction = action,
                    message = null,
                    error = null,
                    conflict = null,
                ),
            )
        }
        val generation = repositoryGeneration
        viewModelScope.launch {
            try {
                val result = block(active)
                if (active !== mutationRepository || generation != repositoryGeneration) return@launch
                onSuccess(result)
                mutationMissionId(result)?.let { missionId ->
                    repository?.takeIf { isCurrentRepository(it, generation) }?.let { readRepository ->
                        readProjectOverview(readRepository, generation, missionId)
                    }
                }
                mutableUiState.update { state ->
                    state.copy(
                        mutation = state.mutation.copy(
                            inFlightAction = null,
                            message = successMessage,
                            error = null,
                            conflict = null,
                        ),
                    )
                }
                repository?.let { readRepository ->
                    readActivity(readRepository, generation)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (conflict: MutationConflictException) {
                if (active !== mutationRepository || generation != repositoryGeneration) return@launch
                if (onConflict == null) conflict.currentTask?.let(::applyTask)
                mutableUiState.update { state ->
                    state.copy(
                        mutation = state.mutation.copy(
                            inFlightAction = null,
                            error = conflict.displayMessage,
                            conflict = conflict,
                        ),
                    )
                }
                onConflict?.invoke(active, conflict)
            } catch (error: Throwable) {
                if (active !== mutationRepository || generation != repositoryGeneration) return@launch
                val message = when (error) {
                    is OfflineMutationException -> error.message.orEmpty()
                    is MutationHttpException -> error.message
                    is IOException -> "Request interrupted. The outcome may be unknown; retry only the exact pending action."
                    else -> error.message ?: "Mutation failed"
                }
                mutableUiState.update { state ->
                    state.copy(
                        mutation = state.mutation.copy(
                            inFlightAction = null,
                            error = message,
                        ),
                    )
                }
            }
        }
    }

    private fun applyProjectPlanResponse(projectId: String, response: ProjectPlanUpdateResponse) {
        mutableUiState.update { state ->
            val previousPlan = state.projectPlans[projectId]?.valueOrNull()
            val plan = ProjectPlanResponse(
                project = response.project,
                markdown = previousPlan?.markdown,
                path = previousPlan?.path,
                relativePath = previousPlan?.relativePath,
                sync = PlanSync(status = "synced", source = "markdown", sha256 = response.sourceSha256),
            )
            val projects = (state.projects as? ReadState.Data)?.let { current ->
                current.copy(
                    value = current.value.copy(
                        projects = current.value.projects.map { project ->
                            if (project.id == projectId) response.project else project
                        },
                    ),
                )
            } ?: state.projects
            state.copy(
                projects = projects,
                projectPlans = state.projectPlans + (
                    projectId to ReadState.Data(plan, nowMillis())
                    ),
            )
        }
    }

    private fun applyProjectPlanConflict(projectId: String, conflict: MutationConflictException) {
        val project = conflict.currentProject ?: return
        mutableUiState.update { state ->
            val previousPlan = state.projectPlans[projectId]?.valueOrNull()
            val plan = ProjectPlanResponse(
                project = project,
                markdown = previousPlan?.markdown,
                path = previousPlan?.path,
                relativePath = previousPlan?.relativePath,
                sync = PlanSync(
                    status = "synced",
                    source = previousPlan?.sync?.source,
                    sha256 = conflict.currentSha256,
                ),
            )
            state.withProjectPlan(projectId, plan)
        }
    }

    private fun applyLoadedProjectPlan(projectId: String, plan: ProjectPlanResponse) {
        mutableUiState.update { state -> state.withProjectPlan(projectId, plan) }
    }

    private fun WorkspaceUiState.withProjectPlan(
        projectId: String,
        plan: ProjectPlanResponse,
    ): WorkspaceUiState {
        val nextProjects = (projects as? ReadState.Data)?.let { current ->
            current.copy(
                value = current.value.copy(
                    projects = current.value.projects.map { project ->
                        if (project.id == projectId) plan.project else project
                    },
                ),
            )
        } ?: projects
        return copy(
            projects = nextProjects,
            projectPlans = projectPlans + (projectId to ReadState.Data(plan, nowMillis())),
        )
    }

    private fun applyTask(task: WorkspaceTask) {
        mutableUiState.update { state ->
            val tasks = (state.tasks as? ReadState.Data)?.let { current ->
                val existing = current.value.any { it.id == task.id }
                current.copy(
                    value = if (existing) {
                        current.value.map { item -> if (item.id == task.id) task else item }
                    } else {
                        listOf(task) + current.value
                    },
                    fetchedAtMillis = nowMillis(),
                    issue = null,
                )
            } ?: ReadState.Data(listOf(task), nowMillis())
            state.copy(
                tasks = tasks,
                taskDetails = state.taskDetails + (
                    task.id to ReadState.Data(task, nowMillis())
                    ),
            )
        }
    }

    private fun <T> mutationMissionId(result: T): String? = when (result) {
        is WorkspaceTask -> result.missionId
        is TaskDeleteResponse -> result.task.missionId
        else -> null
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
    private val mutationRepositoryFactory: TaskMutationRepositoryFactory? = null,
    private val mutationConnectivity: MutationConnectivity? = null,
    private val snapshotCache: SnapshotCache = SnapshotCache.None,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(WorkspaceViewModel::class.java))
        return WorkspaceViewModel(
            endpointStore = endpointStore,
            repositoryFactory = repositoryFactory,
            mutationRepositoryFactory = mutationRepositoryFactory,
            mutationConnectivity = mutationConnectivity,
            snapshotCache = snapshotCache,
        ) as T
    }
}

private fun WorkspaceTask.requireRevision(): String {
    check(revision.matches(Regex("[0-9a-f]{64}"))) {
        "Refresh the task before changing it"
    }
    return revision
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
        detail = this.message?.takeIf { it.isNotBlank() },
    )
}
