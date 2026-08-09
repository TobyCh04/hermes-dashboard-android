package com.hermes.dashboard.cron

import androidx.lifecycle.viewModelScope

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.monitoring.EndpointPollingViewModel
import com.hermes.dashboard.settings.EndpointStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CronActionUiState(
    val inFlightJobId: String? = null,
    val action: String? = null,
    val message: String? = null,
    val error: String? = null,
) {
    val isBusy: Boolean
        get() = inFlightJobId != null
}

class CronViewModel(
    endpointStore: EndpointStore,
    repositoryFactory: CronRepositoryFactory,
    nowMillis: () -> Long = System::currentTimeMillis,
    pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
    snapshotCache: SnapshotCache = SnapshotCache.None,
) : EndpointPollingViewModel<CronSnapshot, CronRepository>(
    endpointStore = endpointStore,
    repositoryFactory = repositoryFactory::create,
    monitorLabel = "Cron",
    pollIntervalMillis = pollIntervalMillis,
    nowMillis = nowMillis,
    cacheReader = snapshotCache::readCron,
    cacheWriter = snapshotCache::writeCron,
) {
    private val mutableActionState = MutableStateFlow(CronActionUiState())
    val actionState: StateFlow<CronActionUiState> = mutableActionState.asStateFlow()

    override suspend fun load(repository: CronRepository): CronSnapshot = repository.load()

    fun pause(job: CronJob) {
        runAction(job, "pause") { setPaused(jobId(job), paused = true) }
    }

    fun resume(job: CronJob) {
        runAction(job, "resume") { setPaused(jobId(job), paused = false) }
    }

    fun trigger(job: CronJob) {
        runAction(job, "trigger") { trigger(jobId(job)) }
    }

    fun remove(job: CronJob) {
        runAction(job, "remove") { remove(jobId(job)) }
    }

    private fun runAction(job: CronJob, action: String, block: suspend CronRepository.() -> Any) {
        val active = activeRepositoryOrNull()
        val id = jobId(job)
        if (active == null) {
            mutableActionState.value = CronActionUiState(error = "Configure a dashboard endpoint first")
            return
        }
        if (mutableActionState.value.isBusy) return
        mutableActionState.value = CronActionUiState(inFlightJobId = id, action = action)
        viewModelScope.launch {
            try {
                block(active)
                if (!repositoryIsCurrent(active)) {
                    mutableActionState.value = CronActionUiState()
                    return@launch
                }
                mutableActionState.value = CronActionUiState(
                    message = when (action) {
                        "pause" -> "Cron job paused"
                        "resume" -> "Cron job resumed"
                        "trigger" -> "Cron job queued to run"
                        else -> "Cron job removed"
                    },
                )
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (!repositoryIsCurrent(active)) return@launch
                mutableActionState.value = CronActionUiState(error = error.message ?: "Cron action failed")
                // Cron mutations are not uniformly idempotent. A timeout, conflict, or server
                // error can therefore leave the coordinator changed even though the request
                // failed locally. Always reconcile with the authoritative snapshot.
                refresh()
            }
        }
    }

    private fun jobId(job: CronJob): String = job.id.ifBlank { job.name }

    companion object {
        const val POLL_INTERVAL_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 2 * 60_000L
    }
}

class CronViewModelFactory(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: CronRepositoryFactory,
    private val snapshotCache: SnapshotCache = SnapshotCache.None,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CronViewModel::class.java))
        return CronViewModel(endpointStore, repositoryFactory, snapshotCache = snapshotCache) as T
    }
}
