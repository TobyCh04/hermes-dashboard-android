package com.hermes.dashboard.syncthing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.hermes.dashboard.monitoring.EndpointPollingViewModel
import com.hermes.dashboard.settings.EndpointStore

class SyncthingViewModel(
    endpointStore: EndpointStore,
    repositoryFactory: SyncthingRepositoryFactory,
    nowMillis: () -> Long = System::currentTimeMillis,
    pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
) : EndpointPollingViewModel<SyncthingSnapshot, SyncthingRepository>(
    endpointStore = endpointStore,
    repositoryFactory = repositoryFactory::create,
    monitorLabel = "Syncthing",
    pollIntervalMillis = pollIntervalMillis,
    nowMillis = nowMillis,
) {
    override suspend fun load(repository: SyncthingRepository): SyncthingSnapshot = repository.load()

    companion object {
        const val POLL_INTERVAL_MILLIS = 15_000L
        const val STALE_AFTER_MILLIS = 60_000L
    }
}

class SyncthingViewModelFactory(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: SyncthingRepositoryFactory,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SyncthingViewModel::class.java))
        return SyncthingViewModel(endpointStore, repositoryFactory) as T
    }
}
