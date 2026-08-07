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
import com.hermes.dashboard.cron.CronViewModel
import com.hermes.dashboard.cron.CronViewModelFactory
import com.hermes.dashboard.settings.EndpointSettingsScreen
import com.hermes.dashboard.settings.EndpointSettingsViewModel
import com.hermes.dashboard.syncthing.SyncthingViewModel
import com.hermes.dashboard.syncthing.SyncthingViewModelFactory
import com.hermes.dashboard.workspace.WorkspaceActions
import com.hermes.dashboard.workspace.WorkspaceDashboard
import com.hermes.dashboard.workspace.WorkspaceViewModel
import com.hermes.dashboard.workspace.WorkspaceViewModelFactory

private const val ENDPOINT_SETTINGS_ROUTE = "endpoint-settings"
private const val DASHBOARD_ROUTE = "dashboard"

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
                onOpenDashboard = {
                    navController.navigate(DASHBOARD_ROUTE) {
                        popUpTo(ENDPOINT_SETTINGS_ROUTE) { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(DASHBOARD_ROUTE) {
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                factory = WorkspaceViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.workspaceRepositoryFactory,
                    mutationRepositoryFactory = container.taskMutationRepositoryFactory,
                    mutationConnectivity = container.mutationConnectivity,
                ),
            )
            val uiState by workspaceViewModel.uiState.collectAsStateWithLifecycle()
            val cronViewModel: CronViewModel = viewModel(
                factory = CronViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.cronRepositoryFactory,
                ),
            )
            val cronState by cronViewModel.uiState.collectAsStateWithLifecycle()
            val syncthingViewModel: SyncthingViewModel = viewModel(
                factory = SyncthingViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.syncthingRepositoryFactory,
                ),
            )
            val syncthingState by syncthingViewModel.uiState.collectAsStateWithLifecycle()

            WorkspaceDashboard(
                uiState = uiState,
                cronState = cronState,
                syncthingState = syncthingState,
                actions = WorkspaceActions(
                    refreshWorkspace = workspaceViewModel::refreshWorkspace,
                    refreshProjects = workspaceViewModel::refreshProjects,
                    refreshMissions = workspaceViewModel::refreshMissions,
                    refreshTasks = workspaceViewModel::refreshTasks,
                    refreshWorkers = workspaceViewModel::refreshWorkers,
                    loadProjectOverview = workspaceViewModel::loadProjectOverview,
                    refreshProjectOverview = { missionId ->
                        workspaceViewModel.loadProjectOverview(missionId, force = true)
                    },
                    loadTask = workspaceViewModel::loadTask,
                    refreshTask = { taskId -> workspaceViewModel.loadTask(taskId, force = true) },
                    refreshCron = cronViewModel::refresh,
                    setCronActive = cronViewModel::setActive,
                    refreshSyncthing = syncthingViewModel::refresh,
                    setSyncthingActive = syncthingViewModel::setActive,
                    loadProjectPlan = workspaceViewModel::loadProjectPlan,
                    refreshProjectPlan = { projectId ->
                        workspaceViewModel.loadProjectPlan(projectId, force = true)
                    },
                    createTask = workspaceViewModel::createTask,
                    updateProjectPlan = workspaceViewModel::updateProjectPlan,
                    pauseTask = workspaceViewModel::pauseTask,
                    updateDependencies = workspaceViewModel::updateDependencies,
                    answerClarification = workspaceViewModel::answerClarification,
                    retryTask = workspaceViewModel::retryTask,
                    decideTask = workspaceViewModel::decideTask,
                    deleteTask = workspaceViewModel::deleteTask,
                    clearMutationMessage = workspaceViewModel::clearMutationMessage,
                    openEndpointSettings = {
                        if (!navController.popBackStack(ENDPOINT_SETTINGS_ROUTE, inclusive = false)) {
                            navController.navigate(ENDPOINT_SETTINGS_ROUTE) { launchSingleTop = true }
                        }
                    },
                ),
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
