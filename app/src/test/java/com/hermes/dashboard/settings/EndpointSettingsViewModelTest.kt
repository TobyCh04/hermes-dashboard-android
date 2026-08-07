package com.hermes.dashboard.settings

import com.hermes.dashboard.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EndpointSettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun validMagicDnsHostnameIsSavedAndReportedHealthy() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeEndpointStore()
        val checker = FakeEndpointHealthChecker(EndpointHealth.Healthy)
        val viewModel = EndpointSettingsViewModel(store, checker)

        viewModel.onInputChanged("coordinator.example.ts.net")
        viewModel.saveAndTest()
        advanceUntilIdle()

        assertEquals("https://coordinator.example.ts.net", store.savedOrigin)
        assertEquals("https://coordinator.example.ts.net", checker.checkedOrigin)
        assertEquals("https://coordinator.example.ts.net", viewModel.uiState.value.input)
        assertEquals(ConnectionState.Healthy, viewModel.uiState.value.connectionState)
        assertNull(viewModel.uiState.value.validationMessage)
    }

    @Test
    fun configuredDefaultOriginPrefillsWithoutPersistingIt() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeEndpointStore()
        val viewModel = EndpointSettingsViewModel(
            endpointStore = store,
            healthChecker = FakeEndpointHealthChecker(EndpointHealth.Healthy),
            defaultOrigin = "https://coordinator.example.ts.net",
        )

        advanceUntilIdle()

        assertEquals("https://coordinator.example.ts.net", viewModel.uiState.value.input)
        assertNull(store.savedOrigin)
        assertNull(viewModel.uiState.value.savedOrigin)
        assertEquals(ConnectionState.NotChecked, viewModel.uiState.value.connectionState)
    }

    @Test
    fun savedOriginTakesPrecedenceOverConfiguredDefault() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeEndpointStore("https://saved.example.ts.net")
        val viewModel = EndpointSettingsViewModel(
            endpointStore = store,
            healthChecker = FakeEndpointHealthChecker(EndpointHealth.Healthy),
            defaultOrigin = "https://default.example.ts.net",
        )

        advanceUntilIdle()

        assertEquals("https://saved.example.ts.net", viewModel.uiState.value.input)
        assertEquals("https://saved.example.ts.net", viewModel.uiState.value.savedOrigin)
    }

    @Test
    fun unavailableEndpointRemainsSavedAndShowsFailure() = runTest(mainDispatcherRule.dispatcher) {
        val unavailable = EndpointHealth.Unavailable("Dashboard returned HTTP 503.")
        val store = FakeEndpointStore()
        val viewModel = EndpointSettingsViewModel(
            endpointStore = store,
            healthChecker = FakeEndpointHealthChecker(unavailable),
        )

        viewModel.onInputChanged("http://coordinator.example.ts.net:8099")
        viewModel.saveAndTest()
        advanceUntilIdle()

        assertEquals("http://coordinator.example.ts.net:8099", store.savedOrigin)
        assertEquals(
            ConnectionState.Unavailable("Dashboard returned HTTP 503."),
            viewModel.uiState.value.connectionState,
        )
    }

    @Test
    fun invalidEndpointIsNotPersistedOrChecked() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeEndpointStore()
        val checker = FakeEndpointHealthChecker(EndpointHealth.Healthy)
        val viewModel = EndpointSettingsViewModel(store, checker)

        viewModel.onInputChanged("https://user:secret@coordinator.example.ts.net")
        viewModel.saveAndTest()
        advanceUntilIdle()

        assertNull(store.savedOrigin)
        assertNull(checker.checkedOrigin)
        assertEquals(
            "Credentials are not allowed in the dashboard origin.",
            viewModel.uiState.value.validationMessage,
        )
        assertEquals(ConnectionState.NotChecked, viewModel.uiState.value.connectionState)
    }

    private class FakeEndpointStore(initialOrigin: String? = null) : EndpointStore {
        private val originFlow = MutableStateFlow(initialOrigin)
        override val endpoint: Flow<String?> = originFlow
        var savedOrigin: String? = null
            private set

        override suspend fun save(origin: String) {
            savedOrigin = origin
            originFlow.value = origin
        }
    }

    private class FakeEndpointHealthChecker(
        private val result: EndpointHealth,
    ) : EndpointHealthChecker {
        var checkedOrigin: String? = null
            private set

        override suspend fun check(origin: String): EndpointHealth {
            checkedOrigin = origin
            return result
        }
    }
}
