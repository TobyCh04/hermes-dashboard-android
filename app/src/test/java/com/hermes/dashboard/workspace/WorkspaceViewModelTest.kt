package com.hermes.dashboard.workspace

import com.hermes.dashboard.MainDispatcherRule
import com.hermes.dashboard.cron.CronSnapshot
import com.hermes.dashboard.data.CachedSnapshot
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.data.SnapshotSource
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun initialSourcesRemainIndependentWhenWorkersAreUnavailable() = runTest {
        val repository = FakeWorkspaceRepository().apply {
            projectsResult = { ProjectsResponse(projects = listOf(project())) }
            missionsResult = { listOf(mission()) }
            tasksResult = { listOf(task(status = "review")) }
            workersResult = { throw IOException("coordinator unreachable") }
        }
        val viewModel = createViewModel(repository)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.projects is ReadState.Data)
        assertTrue(state.missions is ReadState.Data)
        assertTrue(state.tasks is ReadState.Data)
        assertTrue(state.workers is ReadState.Error)
        assertEquals(ReadIssueKind.OFFLINE, (state.workers as ReadState.Error).issue.kind)
        assertTrue(state.hasPartialData)
        assertTrue(state.workerUnavailable)
        assertEquals(listOf("task_1"), state.approvalTasks.map { it.id })
    }

    @Test
    fun failedRefreshKeepsLastProjectSnapshotAndMarksItStale() = runTest {
        var now = 1_000L
        val repository = FakeWorkspaceRepository().apply {
            projectsResult = { ProjectsResponse(projects = listOf(project())) }
        }
        val viewModel = createViewModel(repository, nowMillis = { now })
        advanceUntilIdle()

        repository.projectsResult = { throw IOException("network down") }
        now += WorkspaceViewModel.STALE_AFTER_MILLIS + 1
        viewModel.refreshProjects()
        advanceUntilIdle()

        val projects = viewModel.uiState.value.projects as ReadState.Data
        assertEquals("project_1", projects.value.projects.single().id)
        assertEquals(ReadIssueKind.OFFLINE, projects.issue?.kind)
        assertFalse(projects.refreshing)
        assertTrue(projects.isStale(now))
    }

    @Test
    fun cachedProjectsAndTasksRemainVisibleWhenInitialLiveReadsFail() = runTest {
        val repository = FakeWorkspaceRepository().apply {
            projectsResult = { throw IOException("network down") }
            tasksResult = { throw IOException("network down") }
        }
        val cache = FakeSnapshotCache(
            projects = CachedSnapshot(
                ProjectsResponse(projects = listOf(project(name = "Cached project"))),
                cachedAtMillis = 1_000L,
            ),
            tasks = CachedSnapshot(
                listOf(task(status = "review")),
                cachedAtMillis = 2_000L,
            ),
        )
        val connectivity = object : MutationConnectivity {
            override val isOnline = MutableStateFlow(false)
        }
        val viewModel = WorkspaceViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = WorkspaceRepositoryFactory { repository },
            nowMillis = { 5_000L },
            mutationConnectivity = connectivity,
            snapshotCache = cache,
        )

        advanceUntilIdle()

        val projects = viewModel.uiState.value.projects as ReadState.Data
        val tasks = viewModel.uiState.value.tasks as ReadState.Data
        assertEquals("Cached project", projects.value.projects.single().name)
        assertEquals(1_000L, projects.fetchedAtMillis)
        assertEquals(SnapshotSource.CACHE, projects.source)
        assertEquals(ReadIssueKind.OFFLINE, projects.issue?.kind)
        assertEquals("task_1", tasks.value.single().id)
        assertEquals(2_000L, tasks.fetchedAtMillis)
        assertEquals(SnapshotSource.CACHE, tasks.source)
        assertEquals(ReadIssueKind.OFFLINE, tasks.issue?.kind)
        assertFalse(viewModel.uiState.value.mutation.isOnline)
        assertEquals(1, repository.projectCalls)
        assertEquals(1, repository.taskCalls)
    }

    @Test
    fun taskSelectionLoadsDetailAndFiltersGlobalActivityClientSide() = runTest {
        val repository = FakeWorkspaceRepository().apply {
            tasksResult = { listOf(task()) }
            taskDetailResult = { id -> task(id = id, status = "review") }
            activityResult = {
                listOf(
                    activity(id = "event_1", taskId = "task_1"),
                    activity(id = "event_2", taskId = "other_task"),
                )
            }
        }
        val viewModel = createViewModel(repository)
        advanceUntilIdle()

        viewModel.loadTask("task_1")
        advanceUntilIdle()

        val detail = viewModel.uiState.value.taskDetails.getValue("task_1") as ReadState.Data
        assertEquals("review", detail.value.status)
        assertEquals(listOf("event_1"), viewModel.uiState.value.activityFor("task_1").map { it.id })
        assertEquals(1, repository.activityCalls)
    }

    @Test
    fun projectSelectionLoadsOverviewOnlyForLinkedMission() = runTest {
        val repository = FakeWorkspaceRepository().apply {
            projectOverviewResult = { missionId -> overview(missionId) }
        }
        val viewModel = createViewModel(repository)
        advanceUntilIdle()

        viewModel.loadProjectOverview("mis_1")
        advanceUntilIdle()

        val overview = viewModel.uiState.value.projectOverviews.getValue("mis_1") as ReadState.Data
        assertEquals("mis_1", overview.value.missionId)
        assertEquals(listOf("mis_1"), repository.overviewCalls)
    }

    @Test
    fun missingEndpointLeavesEveryReadNotRequested() = runTest {
        val endpointStore = FakeEndpointStore(null)
        val repository = FakeWorkspaceRepository()
        val createdOrigins = mutableListOf<String>()
        val viewModel = WorkspaceViewModel(
            endpointStore = endpointStore,
            repositoryFactory = WorkspaceRepositoryFactory { origin ->
                createdOrigins += origin
                repository
            },
        )

        advanceUntilIdle()

        assertEquals(EndpointReadiness.MISSING, viewModel.uiState.value.endpointReadiness)
        assertTrue(viewModel.uiState.value.projects is ReadState.NotRequested)
        assertTrue(createdOrigins.isEmpty())
    }

    @Test
    fun endpointChangeCannotBeOverwrittenBySlowRefreshFromPreviousOrigin() = runTest {
        val oldRepository = FakeWorkspaceRepository().apply {
            projectsResult = {
                ProjectsResponse(projects = listOf(project(id = "old", name = "Old endpoint")))
            }
        }
        val newRepository = FakeWorkspaceRepository().apply {
            projectsResult = {
                ProjectsResponse(projects = listOf(project(id = "new", name = "New endpoint")))
            }
        }
        val endpointStore = FakeEndpointStore("https://old.example.ts.net")
        val viewModel = WorkspaceViewModel(
            endpointStore = endpointStore,
            repositoryFactory = WorkspaceRepositoryFactory { origin ->
                if (origin.contains("old")) oldRepository else newRepository
            },
        )
        advanceUntilIdle()

        val releaseOldRefresh = CompletableDeferred<Unit>()
        oldRepository.projectsResult = {
            withContext(NonCancellable) { releaseOldRefresh.await() }
            ProjectsResponse(projects = listOf(project(id = "late-old", name = "Late old data")))
        }
        viewModel.refreshProjects()
        runCurrent()

        endpointStore.save("https://new.example.ts.net")
        runCurrent()
        releaseOldRefresh.complete(Unit)
        advanceUntilIdle()

        val projects = viewModel.uiState.value.projects as ReadState.Data
        assertEquals("new", projects.value.projects.single().id)
        assertEquals("https://new.example.ts.net", viewModel.uiState.value.endpointOrigin)
    }

    @Test
    fun taskFiltersCombineMissionAndStatusWithoutMutatingSourceData() {
        val tasks = listOf(
            task(id = "active", missionId = "mis_1", status = "in_progress"),
            task(id = "review", missionId = "mis_1", status = "review"),
            task(id = "done", missionId = "mis_2", status = "done"),
        )
        val filters = TaskFilterState(
            missionId = "mis_1",
            status = TaskStatusFilter.NEEDS_ATTENTION,
        )

        assertEquals(listOf("review"), tasks.filteredBy(filters).map { it.id })
        assertEquals(3, tasks.size)
    }

    @Test
    fun stalePlanConflictAdoptsTheServerProjectAndRevision() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val repository = FakeWorkspaceRepository().apply {
                projectsResult = { ProjectsResponse(projects = listOf(project())) }
            }
            val connectivity = object : MutationConnectivity {
                override val isOnline = MutableStateFlow(true)
            }
            val viewModel = WorkspaceViewModel(
                endpointStore = FakeEndpointStore(server.url("/").toString()),
                repositoryFactory = WorkspaceRepositoryFactory { repository },
                mutationRepositoryFactory = TaskMutationRepositoryFactory { origin ->
                    TaskMutationRepository(origin, connectivity)
                },
                mutationConnectivity = connectivity,
                nowMillis = { 5_000L },
            )
            advanceUntilIdle()
            server.enqueue(
                MockResponse()
                    .setResponseCode(409)
                    .setBody(
                        """{
                          "detail": {
                            "code": "stale_project_revision",
                            "message": "Plan Markdown changed on disk; reload before saving",
                            "expected_sha256": "${"a".repeat(64)}",
                            "current_sha256": "${"b".repeat(64)}",
                            "current_project": {
                              "project_id": "project_1",
                              "name": "Server plan",
                              "status": "in_progress",
                              "progress": 64,
                              "details": {}
                            }
                          }
                        }""".trimIndent(),
                    ),
            )

            viewModel.updateProjectPlan(
                projectId = "project_1",
                request = ProjectPlanUpdateRequest(
                    name = "Stale Android draft",
                    sourceSha256 = "a".repeat(64),
                    idempotencyKey = "android-plan-save-conflict",
                ),
            )
            runCurrent()
            val request = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/api/projects/project_1/plan", request?.path)

            var attempts = 0
            while (viewModel.uiState.value.mutation.conflict == null && attempts < 200) {
                advanceUntilIdle()
                if (viewModel.uiState.value.mutation.conflict == null) {
                    withContext(Dispatchers.IO) { Thread.sleep(5) }
                }
                attempts += 1
            }

            val state = viewModel.uiState.value
            val plan = state.projectPlans.getValue("project_1") as ReadState.Data
            assertEquals("stale_project_revision", state.mutation.conflict?.code)
            assertEquals("Server plan", plan.value.project.name)
            assertEquals("b".repeat(64), plan.value.sync.sha256)
        } finally {
            server.shutdown()
        }
    }

    private fun createViewModel(
        repository: FakeWorkspaceRepository,
        nowMillis: () -> Long = { 1_000L },
    ): WorkspaceViewModel = WorkspaceViewModel(
        endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
        repositoryFactory = WorkspaceRepositoryFactory { repository },
        nowMillis = nowMillis,
    )

    private fun project(
        id: String = "project_1",
        name: String = "Hermes Dashboard",
    ) = ProjectSummary(
        id = id,
        name = name,
        status = "in_progress",
        progress = 62,
        phase = "Android",
        nextStep = "Build workspace reads",
        missionId = "mis_1",
    )

    private fun mission() = Mission(id = "mis_1", title = "Workspace", status = "ready")

    private fun task(
        id: String = "task_1",
        missionId: String = "mis_1",
        status: String = "in_progress",
    ) = WorkspaceTask(id = id, missionId = missionId, title = "Task $id", status = status)

    private fun activity(id: String, taskId: String) = ActivityEvent(
        id = id,
        taskId = taskId,
        eventType = "task updated",
        message = "Updated",
    )

    private fun overview(missionId: String) = ProjectOverview(
        missionId = missionId,
        mission = Mission(id = missionId, title = "Workspace"),
    )
}

private class FakeEndpointStore(initialOrigin: String?) : EndpointStore {
    private val mutableEndpoint = MutableStateFlow(initialOrigin)
    override val endpoint: Flow<String?> = mutableEndpoint

    override suspend fun save(origin: String) {
        mutableEndpoint.value = origin
    }
}

private class FakeWorkspaceRepository : WorkspaceRepository {
    var projectsResult: suspend () -> ProjectsResponse = { ProjectsResponse() }
    var missionsResult: suspend () -> List<Mission> = { emptyList() }
    var tasksResult: suspend () -> List<WorkspaceTask> = { emptyList() }
    var workersResult: suspend () -> List<Worker> = { emptyList() }
    var taskDetailResult: suspend (String) -> WorkspaceTask = { id ->
        WorkspaceTask(id = id, title = "Task $id")
    }
    var activityResult: suspend () -> List<ActivityEvent> = { emptyList() }
    var projectOverviewResult: suspend (String) -> ProjectOverview = { missionId ->
        ProjectOverview(missionId = missionId)
    }

    var activityCalls = 0
    var projectCalls = 0
    var taskCalls = 0
    val overviewCalls = mutableListOf<String>()

    override suspend fun loadProjects(): ProjectsResponse {
        projectCalls += 1
        return projectsResult()
    }
    override suspend fun loadMissions(): List<Mission> = missionsResult()
    override suspend fun loadTasks(): List<WorkspaceTask> {
        taskCalls += 1
        return tasksResult()
    }
    override suspend fun loadWorkers(): List<Worker> = workersResult()
    override suspend fun loadTask(taskId: String): WorkspaceTask = taskDetailResult(taskId)

    override suspend fun loadActivity(limit: Int): List<ActivityEvent> {
        activityCalls += 1
        return activityResult()
    }

    override suspend fun loadProjectOverview(missionId: String): ProjectOverview {
        overviewCalls += missionId
        return projectOverviewResult(missionId)
    }
}

private class FakeSnapshotCache(
    private val projects: CachedSnapshot<ProjectsResponse>? = null,
    private val tasks: CachedSnapshot<List<WorkspaceTask>>? = null,
) : SnapshotCache {
    override suspend fun readProjects(origin: String) = projects
    override suspend fun writeProjects(origin: String, value: ProjectsResponse, cachedAtMillis: Long) = Unit
    override suspend fun readTasks(origin: String) = tasks
    override suspend fun writeTasks(origin: String, value: List<WorkspaceTask>, cachedAtMillis: Long) = Unit
    override suspend fun readCron(origin: String): CachedSnapshot<CronSnapshot>? = null
    override suspend fun writeCron(origin: String, value: CronSnapshot, cachedAtMillis: Long) = Unit
    override suspend fun readSyncthing(origin: String): CachedSnapshot<SyncthingSnapshot>? = null
    override suspend fun writeSyncthing(origin: String, value: SyncthingSnapshot, cachedAtMillis: Long) = Unit
}
