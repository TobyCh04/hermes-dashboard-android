package com.hermes.dashboard.monitoring

import com.hermes.dashboard.MainDispatcherRule
import com.hermes.dashboard.cron.CronRepository
import com.hermes.dashboard.cron.CronRepositoryFactory
import com.hermes.dashboard.cron.CronSnapshot
import com.hermes.dashboard.cron.CronViewModel
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.syncthing.SyncthingRepository
import com.hermes.dashboard.syncthing.SyncthingRepositoryFactory
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import com.hermes.dashboard.syncthing.SyncthingViewModel
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MonitorIsolationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun bothMonitorsUseTheSameSavedOriginAndOneFailureDoesNotHideTheOther() = runTest {
        val origin = "https://coordinator.example.ts.net"
        val endpointStore = FakeEndpointStore(origin)
        val createdOrigins = mutableListOf<String>()
        val cronViewModel = CronViewModel(
            endpointStore = endpointStore,
            repositoryFactory = CronRepositoryFactory { createdOrigin ->
                createdOrigins += "cron:$createdOrigin"
                FailingCronRepository
            },
        )
        val syncthingViewModel = SyncthingViewModel(
            endpointStore = endpointStore,
            repositoryFactory = SyncthingRepositoryFactory { createdOrigin ->
                createdOrigins += "syncthing:$createdOrigin"
                AvailableSyncthingRepository
            },
        )
        advanceUntilIdle()

        cronViewModel.refresh()
        syncthingViewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("cron:$origin", "syncthing:$origin"), createdOrigins)
        assertNotNull(cronViewModel.uiState.value.error)
        assertNull(cronViewModel.uiState.value.snapshot)
        assertNull(syncthingViewModel.uiState.value.error)
        assertEquals(true, syncthingViewModel.uiState.value.snapshot?.available)
    }
}

private object FailingCronRepository : CronRepository {
    override suspend fun load(): CronSnapshot = throw IOException("Cron unavailable")
}

private object AvailableSyncthingRepository : SyncthingRepository {
    override suspend fun load(): SyncthingSnapshot = SyncthingSnapshot(available = true)
}

private class FakeEndpointStore(initialOrigin: String?) : EndpointStore {
    private val mutableEndpoint = MutableStateFlow(initialOrigin)
    override val endpoint: Flow<String?> = mutableEndpoint

    override suspend fun save(origin: String) {
        mutableEndpoint.value = origin
    }
}
