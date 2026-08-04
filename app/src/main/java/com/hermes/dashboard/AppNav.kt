package com.hermes.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.hermes.dashboard.settings.EndpointSettingsScreen
import com.hermes.dashboard.settings.EndpointSettingsViewModel

private const val ENDPOINT_SETTINGS_ROUTE = "endpoint-settings"

@Composable
fun AppNav(container: AppContainer) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ENDPOINT_SETTINGS_ROUTE,
    ) {
        composable(ENDPOINT_SETTINGS_ROUTE) {
            val settingsViewModel: EndpointSettingsViewModel = viewModel(
                factory = EndpointSettingsViewModelFactory(container),
            )
            val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

            EndpointSettingsScreen(
                uiState = uiState,
                onEndpointChanged = settingsViewModel::onInputChanged,
                onSaveAndTest = settingsViewModel::saveAndTest,
            )
        }
    }
}

private class EndpointSettingsViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(EndpointSettingsViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return EndpointSettingsViewModel(
            endpointStore = container.endpointStore,
            healthChecker = container.endpointHealthChecker,
        ) as T
    }
}
