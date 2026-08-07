package com.hermes.dashboard.monitoring

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hermes.dashboard.settings.EndpointStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

enum class MonitorErrorKind {
    OFFLINE,
    SERVER,
    INVALID_DATA,
    UNKNOWN,
}

data class MonitorError(
    val kind: MonitorErrorKind,
    val message: String,
    val detail: String? = null,
)

data class MonitorUiState<T>(
    val endpointConfigured: Boolean = false,
    val snapshot: T? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val lastUpdatedMillis: Long? = null,
    val error: MonitorError? = null,
) {
    fun isStale(nowMillis: Long, staleAfterMillis: Long): Boolean {
        val updated = lastUpdatedMillis ?: return snapshot != null
        return snapshot != null && (error != null || nowMillis - updated >= staleAfterMillis)
    }
}

abstract class EndpointPollingViewModel<T, R>(
    endpointStore: EndpointStore,
    private val repositoryFactory: (String) -> R,
    private val monitorLabel: String,
    private val pollIntervalMillis: Long,
    private val nowMillis: () -> Long,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(MonitorUiState<T>())
    val uiState: StateFlow<MonitorUiState<T>> = mutableUiState.asStateFlow()

    private val activeReadGenerations = mutableSetOf<Long>()
    private var repository: R? = null
    private var repositoryGeneration = 0L
    private var monitorActive = false
    private var pollingJob: Job? = null

    init {
        viewModelScope.launch {
            endpointStore.endpoint.distinctUntilChanged().collectLatest { savedOrigin ->
                repositoryGeneration += 1
                pollingJob?.cancel()
                pollingJob = null

                val origin = savedOrigin?.trim()?.takeIf(String::isNotEmpty)
                repository = origin?.let(repositoryFactory)
                mutableUiState.value = MonitorUiState(endpointConfigured = origin != null)

                if (monitorActive) startPolling()
            }
        }
    }

    fun refresh() {
        val activeRepository = repository ?: return
        val generation = repositoryGeneration
        viewModelScope.launch { readOnce(activeRepository, generation) }
    }

    fun setActive(active: Boolean) {
        if (monitorActive == active) return
        monitorActive = active
        if (active) {
            startPolling()
        } else {
            pollingJob?.cancel()
            pollingJob = null
        }
    }

    protected abstract suspend fun load(repository: R): T

    private fun startPolling() {
        val activeRepository = repository ?: return
        if (pollingJob?.isActive == true) return
        val generation = repositoryGeneration
        pollingJob = viewModelScope.launch {
            while (currentCoroutineContext().isActive && monitorActive) {
                readOnce(activeRepository, generation)
                delay(pollIntervalMillis)
            }
        }
    }

    private suspend fun readOnce(activeRepository: R, generation: Long) {
        if (generation != repositoryGeneration || activeRepository !== repository) return
        if (!activeReadGenerations.add(generation)) return
        try {
            if (generation != repositoryGeneration || activeRepository !== repository) return
            val previous = mutableUiState.value
            mutableUiState.value = previous.copy(
                loading = previous.snapshot == null,
                refreshing = previous.snapshot != null,
                error = null,
            )

            try {
                val value = load(activeRepository)
                if (generation != repositoryGeneration || activeRepository !== repository) return
                mutableUiState.value = MonitorUiState(
                    endpointConfigured = true,
                    snapshot = value,
                    lastUpdatedMillis = nowMillis(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (generation != repositoryGeneration || activeRepository !== repository) return
                val latest = mutableUiState.value
                mutableUiState.value = latest.copy(
                    loading = false,
                    refreshing = false,
                    error = error.toMonitorError(monitorLabel),
                )
            }
        } finally {
            activeReadGenerations.remove(generation)
        }
    }
}

private fun Throwable.toMonitorError(label: String): MonitorError {
    val kind = when (this) {
        is IOException -> MonitorErrorKind.OFFLINE
        is HttpException -> MonitorErrorKind.SERVER
        is SerializationException -> MonitorErrorKind.INVALID_DATA
        else -> MonitorErrorKind.UNKNOWN
    }
    val message = when (kind) {
        MonitorErrorKind.OFFLINE -> "Couldn’t reach $label through the saved Tailnet endpoint."
        MonitorErrorKind.SERVER -> "The coordinator couldn’t load $label."
        MonitorErrorKind.INVALID_DATA -> "The coordinator returned $label data this app couldn’t read."
        MonitorErrorKind.UNKNOWN -> "$label is unavailable."
    }
    return MonitorError(kind = kind, message = message, detail = this.message)
}
