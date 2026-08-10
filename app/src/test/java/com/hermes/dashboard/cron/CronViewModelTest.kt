package com.hermes.dashboard.cron

import com.hermes.dashboard.MainDispatcherRule
import com.hermes.dashboard.data.CachedSnapshot
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.data.SnapshotSource
import com.hermes.dashboard.monitoring.MonitorErrorKind
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import com.hermes.dashboard.workspace.MutationConnectivity
import com.hermes.dashboard.workspace.ProjectsResponse
import com.hermes.dashboard.workspace.WorkspaceTask
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CronViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun failedRefreshKeepsTheLastSnapshotAndMarksItStale() = runTest {
        var now = 1_000L
        val repository = FakeCronRepository(CronSnapshot(jobs = listOf(CronJob(name = "Briefing"))))
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
            nowMillis = { now },
            pollIntervalMillis = 30_000L,
        )
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()
        repository.failure = IOException("Tailnet unavailable")
        now += 60_000L
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Briefing", state.snapshot?.jobs?.single()?.name)
        assertEquals(MonitorErrorKind.OFFLINE, state.error?.kind)
        assertNotNull(state.lastUpdatedMillis)
        assertFalse(state.refreshing)
        assertTrue(state.isStale(nowMillis = now, staleAfterMillis = 30_000L))
    }

    @Test
    fun pollingRunsOnlyWhileTheMonitorIsActive() = runTest {
        val repository = FakeCronRepository(CronSnapshot())
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
            pollIntervalMillis = 1_000L,
        )
        advanceUntilIdle()

        viewModel.setActive(true)
        runCurrent()
        assertEquals(1, repository.calls)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(2, repository.calls)

        viewModel.setActive(false)
        runCurrent()
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(2, repository.calls)
    }

    @Test
    fun cachedSnapshotLoadsWithoutStartingBackgroundPolling() = runTest {
        val repository = FakeCronRepository(CronSnapshot())
        val cached = CronSnapshot(jobs = listOf(CronJob(name = "Cached briefing")))
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
            nowMillis = { 5_000L },
            snapshotCache = FakeCronSnapshotCache(CachedSnapshot(cached, 1_000L)),
        )

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Cached briefing", state.snapshot?.jobs?.single()?.name)
        assertEquals(1_000L, state.lastUpdatedMillis)
        assertEquals(SnapshotSource.CACHE, state.source)
        assertEquals(0, repository.calls)
        assertTrue(state.isStale(nowMillis = 5_000L, staleAfterMillis = 1_000L))
    }

    @Test
    fun cronWritesAreBlockedBeforeDispatchWhenTheDeviceIsOffline() = runTest {
        val connectivity = object : MutationConnectivity {
            override val isOnline = MutableStateFlow(false)
        }
        var triggerCalls = 0
        val repository = object : CronRepository {
            override suspend fun load(): CronSnapshot = CronSnapshot(
                jobs = listOf(CronJob(id = "job-1", name = "Briefing")),
            )

            override suspend fun trigger(jobId: String): CronJob {
                triggerCalls += 1
                return CronJob(id = jobId, name = "Briefing")
            }
        }
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
            mutationConnectivity = connectivity,
        )
        advanceUntilIdle()

        viewModel.trigger(CronJob(id = "job-1", name = "Briefing"))
        advanceUntilIdle()

        assertEquals(0, triggerCalls)
        assertFalse(viewModel.actionState.value.isOnline)
        assertEquals("Writes are disabled while the device is offline", viewModel.actionState.value.error)
    }

    @Test
    fun mutationRefreshWaitsForAnActiveReadAndThenLoadsAuthoritativeState() = runTest {
        val readStarted = CompletableDeferred<Unit>()
        val releaseRead = CompletableDeferred<Unit>()
        var snapshot = CronSnapshot(jobs = listOf(CronJob(id = "job-1", name = "Before")))
        var loadCalls = 0
        val repository = object : CronRepository {
            override suspend fun load(): CronSnapshot {
                loadCalls += 1
                if (loadCalls == 1) {
                    val captured = snapshot
                    readStarted.complete(Unit)
                    withContext(NonCancellable) { releaseRead.await() }
                    return captured
                }
                return snapshot
            }

            override suspend fun trigger(jobId: String): CronJob {
                snapshot = CronSnapshot(jobs = listOf(CronJob(id = jobId, name = "After")))
                return snapshot.jobs.single()
            }
        }
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
        )
        advanceUntilIdle()

        viewModel.refresh()
        runCurrent()
        assertTrue(readStarted.isCompleted)

        viewModel.trigger(CronJob(id = "job-1", name = "Before"))
        runCurrent()
        releaseRead.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, loadCalls)
        assertEquals("After", viewModel.uiState.value.snapshot?.jobs?.single()?.name)
    }

    @Test
    fun ambiguousMutationFailureStillRefreshesAuthoritativeState() = runTest {
        var snapshot = CronSnapshot(jobs = listOf(CronJob(id = "job-1", name = "Before")))
        var loadCalls = 0
        val repository = object : CronRepository {
            override suspend fun load(): CronSnapshot {
                loadCalls += 1
                return snapshot
            }

            override suspend fun trigger(jobId: String): CronJob {
                snapshot = CronSnapshot(jobs = listOf(CronJob(id = jobId, name = "After timeout")))
                throw IOException("timeout after dispatch")
            }
        }
        val viewModel = CronViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = CronRepositoryFactory { repository },
        )
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.trigger(CronJob(id = "job-1", name = "Before"))
        advanceUntilIdle()

        assertEquals(2, loadCalls)
        assertEquals("After timeout", viewModel.uiState.value.snapshot?.jobs?.single()?.name)
        assertEquals("timeout after dispatch", viewModel.actionState.value.error)
    }

    @Test
    fun endpointChangeCanLoadImmediatelyWhileTheOldRequestFinishes() = runTest {
        val oldRequestStarted = CompletableDeferred<Unit>()
        val releaseOldRequest = CompletableDeferred<Unit>()
        val oldRepository = object : CronRepository {
            override suspend fun load(): CronSnapshot {
                oldRequestStarted.complete(Unit)
                withContext(NonCancellable) { releaseOldRequest.await() }
                return CronSnapshot(jobs = listOf(CronJob(name = "Old")))
            }
        }
        val newRepository = FakeCronRepository(
            CronSnapshot(jobs = listOf(CronJob(name = "New"))),
        )
        val endpointStore = FakeEndpointStore("https://old.example.ts.net")
        val viewModel = CronViewModel(
            endpointStore = endpointStore,
            repositoryFactory = CronRepositoryFactory { origin ->
                if (origin.contains("old")) oldRepository else newRepository
            },
        )
        advanceUntilIdle()

        viewModel.refresh()
        runCurrent()
        assertTrue(oldRequestStarted.isCompleted)

        endpointStore.save("https://new.example.ts.net")
        runCurrent()
        viewModel.refresh()
        runCurrent()

        assertEquals("New", viewModel.uiState.value.snapshot?.jobs?.single()?.name)

        releaseOldRequest.complete(Unit)
        advanceUntilIdle()
        assertEquals("New", viewModel.uiState.value.snapshot?.jobs?.single()?.name)
    }
}

private class FakeCronRepository(private val response: CronSnapshot) : CronRepository {
    var calls = 0
    var failure: Throwable? = null

    override suspend fun load(): CronSnapshot {
        calls += 1
        failure?.let { throw it }
        return response
    }
}

private class FakeEndpointStore(initialOrigin: String?) : EndpointStore {
    private val mutableEndpoint = MutableStateFlow(initialOrigin)
    override val endpoint: Flow<String?> = mutableEndpoint

    override suspend fun save(origin: String) {
        mutableEndpoint.value = origin
    }
}

private class FakeCronSnapshotCache(
    private val cron: CachedSnapshot<CronSnapshot>?,
) : SnapshotCache {
    override suspend fun readProjects(origin: String): CachedSnapshot<ProjectsResponse>? = null
    override suspend fun writeProjects(origin: String, value: ProjectsResponse, cachedAtMillis: Long) = Unit
    override suspend fun readTasks(origin: String): CachedSnapshot<List<WorkspaceTask>>? = null
    override suspend fun writeTasks(origin: String, value: List<WorkspaceTask>, cachedAtMillis: Long) = Unit
    override suspend fun readCron(origin: String) = cron
    override suspend fun writeCron(origin: String, value: CronSnapshot, cachedAtMillis: Long) = Unit
    override suspend fun readSyncthing(origin: String): CachedSnapshot<SyncthingSnapshot>? = null
    override suspend fun writeSyncthing(origin: String, value: SyncthingSnapshot, cachedAtMillis: Long) = Unit
}
