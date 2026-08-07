package com.hermes.dashboard.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hermes.dashboard.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConnectionState {
    data object NotChecked : ConnectionState
    data object Checking : ConnectionState
    data object Healthy : ConnectionState
    data class Unavailable(val message: String) : ConnectionState
}

data class EndpointSettingsUiState(
    val input: String = "",
    val savedOrigin: String? = null,
    val validationMessage: String? = null,
    val connectionState: ConnectionState = ConnectionState.NotChecked,
    val storedEndpointLoaded: Boolean = false,
)

class EndpointSettingsViewModel(
    private val endpointStore: EndpointStore,
    private val healthChecker: EndpointHealthChecker,
    defaultOrigin: String? = BuildConfig.DEFAULT_ENDPOINT_ORIGIN,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(EndpointSettingsUiState())
    val uiState: StateFlow<EndpointSettingsUiState> = mutableUiState.asStateFlow()

    private val configuredDefaultOrigin = defaultOrigin
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    private var inputWasEdited = false

    init {
        viewModelScope.launch {
            endpointStore.endpoint.collect { savedOrigin ->
                mutableUiState.update { current ->
                    current.copy(
                        input = if (inputWasEdited) {
                            current.input
                        } else {
                            savedOrigin ?: current.input.ifEmpty { configuredDefaultOrigin.orEmpty() }
                        },
                        savedOrigin = savedOrigin,
                        storedEndpointLoaded = true,
                    )
                }
            }
        }
    }

    fun onInputChanged(value: String) {
        inputWasEdited = true
        mutableUiState.update {
            it.copy(
                input = value,
                validationMessage = null,
                connectionState = ConnectionState.NotChecked,
            )
        }
    }

    fun saveAndTest() {
        val normalized = EndpointOrigin.normalize(mutableUiState.value.input)
        if (normalized.isFailure) {
            mutableUiState.update {
                it.copy(
                    validationMessage = normalized.exceptionOrNull()?.message,
                    connectionState = ConnectionState.NotChecked,
                )
            }
            return
        }

        val origin = normalized.getOrThrow()
        mutableUiState.update {
            it.copy(
                input = origin,
                validationMessage = null,
                connectionState = ConnectionState.Checking,
            )
        }

        viewModelScope.launch {
            try {
                endpointStore.save(origin)
                mutableUiState.update { it.copy(savedOrigin = origin) }
                when (val health = healthChecker.check(origin)) {
                    EndpointHealth.Healthy -> mutableUiState.update {
                        it.copy(connectionState = ConnectionState.Healthy)
                    }

                    is EndpointHealth.Unavailable -> mutableUiState.update {
                        it.copy(
                            connectionState = ConnectionState.Unavailable(health.message),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableUiState.update {
                    it.copy(
                        connectionState = ConnectionState.Unavailable(
                            "Couldn't save or test the dashboard origin.",
                        ),
                    )
                }
            }
        }
    }
}
