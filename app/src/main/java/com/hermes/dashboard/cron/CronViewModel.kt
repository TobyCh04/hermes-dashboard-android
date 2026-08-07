package com.hermes.dashboard.cron

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.hermes.dashboard.monitoring.EndpointPollingViewModel
import com.hermes.dashboard.settings.EndpointStore

class CronViewModel(
    endpointStore: EndpointStore,
    repositoryFactory: CronRepositoryFactory,
    nowMillis: () -> Long = System::currentTimeMillis,
    pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
) : EndpointPollingViewModel<CronSnapshot, CronRepository>(
    endpointStore = endpointStore,
    repositoryFactory = repositoryFactory::create,
    monitorLabel = "Cron",
    pollIntervalMillis = pollIntervalMillis,
    nowMillis = nowMillis,
) {
    override suspend fun load(repository: CronRepository): CronSnapshot = repository.load()

    companion object {
        const val POLL_INTERVAL_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 2 * 60_000L
    }
}

class CronViewModelFactory(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: CronRepositoryFactory,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CronViewModel::class.java))
        return CronViewModel(endpointStore, repositoryFactory) as T
    }
}
