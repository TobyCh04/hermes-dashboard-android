package com.hermes.dashboard

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.hermes.dashboard.cron.CronViewModel
import com.hermes.dashboard.cron.CronViewModelFactory
import com.hermes.dashboard.navigation.DeepLinks
import com.hermes.dashboard.settings.EndpointSettingsScreen
import com.hermes.dashboard.settings.EndpointSettingsViewModel
import com.hermes.dashboard.syncthing.SyncthingViewModel
import com.hermes.dashboard.syncthing.SyncthingViewModelFactory
import com.hermes.dashboard.workspace.WorkspaceActions
import com.hermes.dashboard.workspace.WorkspaceDashboard
import com.hermes.dashboard.workspace.WorkspaceViewModel
import com.hermes.dashboard.workspace.WorkspaceViewModelFactory

private const val ENDPOINT_SETTINGS_ROUTE = "endpoint-settings"
private const val DASHBOARD_ROUTE = DeepLinks.DASHBOARD_DESTINATION

@Composable
fun AppNav(
    container: AppContainer,
    deepLinkIntent: Intent? = null,
    onDashboardOpened: () -> Unit = {},
) {
    val navController = rememberNavController()

    LaunchedEffect(deepLinkIntent) {
        deepLinkIntent?.data?.let { navController.handleDeepLink(deepLinkIntent) }
    }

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
                    onDashboardOpened()
                    navController.navigate(DASHBOARD_ROUTE) {
                        popUpTo(ENDPOINT_SETTINGS_ROUTE) { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(
            route = DeepLinks.DASHBOARD_ROUTE_PATTERN,
            arguments = listOf(
                navArgument("projectId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("taskId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
            deepLinks = listOf(
                navDeepLink { uriPattern = DeepLinks.DASHBOARD_URI_PATTERN },
                navDeepLink { uriPattern = DeepLinks.PROJECT_URI_PATTERN },
                navDeepLink { uriPattern = DeepLinks.TASK_URI_PATTERN },
            ),
        ) { backStackEntry ->
            val initialWorkspaceRoute = DeepLinks.workspaceRoute(
                projectId = backStackEntry.arguments?.getString("projectId"),
                taskId = backStackEntry.arguments?.getString("taskId"),
            )
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                factory = WorkspaceViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.workspaceRepositoryFactory,
                    mutationRepositoryFactory = container.taskMutationRepositoryFactory,
                    mutationConnectivity = container.mutationConnectivity,
                    snapshotCache = container.snapshotCache,
                ),
            )
            val uiState by workspaceViewModel.uiState.collectAsStateWithLifecycle()
            val cronViewModel: CronViewModel = viewModel(
                factory = CronViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.cronRepositoryFactory,
                    snapshotCache = container.snapshotCache,
                    mutationConnectivity = container.mutationConnectivity,
                ),
            )
            val cronState by cronViewModel.uiState.collectAsStateWithLifecycle()
            val cronActionState by cronViewModel.actionState.collectAsStateWithLifecycle()
            val syncthingViewModel: SyncthingViewModel = viewModel(
                factory = SyncthingViewModelFactory(
                    endpointStore = container.endpointStore,
                    repositoryFactory = container.syncthingRepositoryFactory,
                    snapshotCache = container.snapshotCache,
                ),
            )
            val syncthingState by syncthingViewModel.uiState.collectAsStateWithLifecycle()

            WorkspaceDashboard(
                uiState = uiState,
                cronState = cronState,
                cronActionState = cronActionState,
                syncthingState = syncthingState,
                initialRoute = initialWorkspaceRoute,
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
                    pauseCron = cronViewModel::pause,
                    resumeCron = cronViewModel::resume,
                    triggerCron = cronViewModel::trigger,
                    removeCron = cronViewModel::remove,
                    refreshSyncthing = syncthingViewModel::refresh,
                    setSyncthingActive = syncthingViewModel::setActive,
                    loadProjectPlan = workspaceViewModel::loadProjectPlan,
                    refreshProjectPlan = { projectId ->
                        workspaceViewModel.loadProjectPlan(projectId, force = true)
                    },
                    createTask = workspaceViewModel::createTask,
                    createTaskFromPlan = workspaceViewModel::createTaskFromPlan,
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
