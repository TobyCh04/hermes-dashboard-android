package com.hermes.dashboard.cron

import androidx.lifecycle.viewModelScope

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.monitoring.EndpointPollingViewModel
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.workspace.MutationConnectivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class CronActionUiState(
    val isOnline: Boolean = true,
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
    private val mutationConnectivity: MutationConnectivity? = null,
) : EndpointPollingViewModel<CronSnapshot, CronRepository>(
    endpointStore = endpointStore,
    repositoryFactory = repositoryFactory::create,
    monitorLabel = "Cron",
    pollIntervalMillis = pollIntervalMillis,
    nowMillis = nowMillis,
    cacheReader = snapshotCache::readCron,
    cacheWriter = snapshotCache::writeCron,
) {
    private val mutableActionState = MutableStateFlow(
        CronActionUiState(isOnline = mutationConnectivity?.isOnline?.value ?: true),
    )
    val actionState: StateFlow<CronActionUiState> = mutableActionState.asStateFlow()

    init {
        mutationConnectivity?.let { connectivity ->
            viewModelScope.launch {
                connectivity.isOnline.collectLatest { isOnline ->
                    mutableActionState.value = mutableActionState.value.copy(isOnline = isOnline)
                }
            }
        }
    }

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
            mutableActionState.value = CronActionUiState(
                isOnline = currentOnline(),
                error = "Configure a dashboard endpoint first",
            )
            return
        }
        if (mutableActionState.value.isBusy) return
        if (!currentOnline()) {
            mutableActionState.value = CronActionUiState(
                isOnline = false,
                error = OFFLINE_WRITE_MESSAGE,
            )
            return
        }
        mutableActionState.value = CronActionUiState(
            isOnline = true,
            inFlightJobId = id,
            action = action,
        )
        viewModelScope.launch {
            try {
                if (!currentOnline()) {
                    mutableActionState.value = CronActionUiState(
                        isOnline = false,
                        error = OFFLINE_WRITE_MESSAGE,
                    )
                    return@launch
                }
                block(active)
                if (!repositoryIsCurrent(active)) {
                    mutableActionState.value = CronActionUiState(isOnline = currentOnline())
                    return@launch
                }
                mutableActionState.value = CronActionUiState(
                    isOnline = currentOnline(),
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
                mutableActionState.value = CronActionUiState(
                    isOnline = currentOnline(),
                    error = error.message ?: "Cron action failed",
                )
                // Cron mutations are not uniformly idempotent. A timeout, conflict, or server
                // error can therefore leave the coordinator changed even though the request
                // failed locally. Always reconcile with the authoritative snapshot.
                refresh()
            }
        }
    }

    private fun jobId(job: CronJob): String = job.id.ifBlank { job.name }

    private fun currentOnline(): Boolean = mutationConnectivity?.isOnline?.value ?: true

    companion object {
        const val POLL_INTERVAL_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 2 * 60_000L
        const val OFFLINE_WRITE_MESSAGE = "Writes are disabled while the device is offline"
    }
}

class CronViewModelFactory(
    private val endpointStore: EndpointStore,
    private val repositoryFactory: CronRepositoryFactory,
    private val snapshotCache: SnapshotCache = SnapshotCache.None,
    private val mutationConnectivity: MutationConnectivity? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(CronViewModel::class.java))
        return CronViewModel(
            endpointStore,
            repositoryFactory,
            snapshotCache = snapshotCache,
            mutationConnectivity = mutationConnectivity,
        ) as T
    }
}
