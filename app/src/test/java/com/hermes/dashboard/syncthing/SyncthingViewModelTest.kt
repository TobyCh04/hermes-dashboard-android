package com.hermes.dashboard.syncthing

import com.hermes.dashboard.MainDispatcherRule
import com.hermes.dashboard.settings.EndpointStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncthingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun daemonUnavailableIsAValidFreshSnapshotRatherThanATransportFailure() = runTest {
        val repository = FakeSyncthingRepository(
            SyncthingSnapshot(available = false, message = "daemon stopped"),
        )
        val viewModel = SyncthingViewModel(
            endpointStore = FakeEndpointStore("https://coordinator.example.ts.net"),
            repositoryFactory = SyncthingRepositoryFactory { repository },
        )
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.snapshot?.available ?: true)
        assertEquals("daemon stopped", state.snapshot?.availabilityError)
        assertNull(state.error)
        assertTrue(state.endpointConfigured)
    }

    @Test
    fun missingEndpointDoesNotStartPolling() = runTest {
        val repository = FakeSyncthingRepository(SyncthingSnapshot(available = true))
        val viewModel = SyncthingViewModel(
            endpointStore = FakeEndpointStore(null),
            repositoryFactory = SyncthingRepositoryFactory { repository },
            pollIntervalMillis = 1_000L,
        )
        advanceUntilIdle()

        viewModel.setActive(true)
        advanceUntilIdle()

        assertEquals(0, repository.calls)
        assertFalse(viewModel.uiState.value.endpointConfigured)
    }
}

private class FakeSyncthingRepository(private val response: SyncthingSnapshot) : SyncthingRepository {
    var calls = 0

    override suspend fun load(): SyncthingSnapshot {
        calls += 1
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
