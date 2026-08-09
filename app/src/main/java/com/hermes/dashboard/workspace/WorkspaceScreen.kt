package com.hermes.dashboard.workspace

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hermes.dashboard.cron.CronActionUiState
import com.hermes.dashboard.cron.CronJob
import com.hermes.dashboard.cron.CronScreen
import com.hermes.dashboard.cron.CronSnapshot
import com.hermes.dashboard.data.snapshotAgeLabel
import com.hermes.dashboard.monitoring.MonitorUiState
import com.hermes.dashboard.syncthing.SyncthingScreen
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val WORKSPACE_ROUTE = "workspace"
private const val PROJECT_ROUTE = "workspace/project/{projectId}"
private const val PROJECT_PLAN_ROUTE = "workspace/project/{projectId}/plan"
private const val TASK_CREATE_ROUTE = "workspace/task-create/{projectId}?phaseKey={phaseKey}&stepId={stepId}"
private const val APPROVAL_ROUTE = "workspace/approvals"
private const val TASK_ROUTE = "workspace/task/{taskId}"
private const val CRON_ROUTE = "cron"
private const val SYNCTHING_ROUTE = "syncthing"
private const val WIDE_NAVIGATION_THRESHOLD_DP = 720
private const val PLAN_REFRESH_INTERVAL_MILLIS = 3_000L

data class WorkspaceActions(
    val refreshWorkspace: () -> Unit = {},
    val refreshProjects: () -> Unit = {},
    val refreshMissions: () -> Unit = {},
    val refreshTasks: () -> Unit = {},
    val refreshWorkers: () -> Unit = {},
    val loadProjectOverview: (String) -> Unit = {},
    val refreshProjectOverview: (String) -> Unit = {},
    val loadTask: (String) -> Unit = {},
    val refreshTask: (String) -> Unit = {},
    val refreshCron: () -> Unit = {},
    val setCronActive: (Boolean) -> Unit = {},
    val pauseCron: (CronJob) -> Unit = {},
    val resumeCron: (CronJob) -> Unit = {},
    val triggerCron: (CronJob) -> Unit = {},
    val removeCron: (CronJob) -> Unit = {},
    val refreshSyncthing: () -> Unit = {},
    val setSyncthingActive: (Boolean) -> Unit = {},
    val loadProjectPlan: (String) -> Unit = {},
    val refreshProjectPlan: (String) -> Unit = {},
    val createTask: (TaskCreateRequest) -> Unit = {},
    val createTaskFromPlan: (String, String, Int, TaskCreateRequest) -> Unit = { _, _, _, _ -> },
    val updateProjectPlan: (String, ProjectPlanUpdateRequest) -> Unit = { _, _ -> },
    val pauseTask: (WorkspaceTask, Boolean, String) -> Unit = { _, _, _ -> },
    val updateDependencies: (WorkspaceTask, List<String>, String) -> Unit = { _, _, _ -> },
    val answerClarification: (WorkspaceTask, String, String) -> Unit = { _, _, _ -> },
    val retryTask: (WorkspaceTask, String, String) -> Unit = { _, _, _ -> },
    val decideTask: (WorkspaceTask, String, String, String) -> Unit = { _, _, _, _ -> },
    val deleteTask: (WorkspaceTask, String, () -> Unit) -> Unit = { _, _, _ -> },
    val clearMutationMessage: () -> Unit = {},
    val openEndpointSettings: () -> Unit = {},
)

private enum class DashboardArea(
    val route: String,
    val label: String,
    val shortLabel: String,
) {
    WORKSPACE(WORKSPACE_ROUTE, "Workspace", "W"),
    CRON(CRON_ROUTE, "Cron", "C"),
    SYNCTHING(SYNCTHING_ROUTE, "Syncthing", "S"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceDashboard(
    uiState: WorkspaceUiState,
    modifier: Modifier = Modifier,
    cronState: MonitorUiState<CronSnapshot> = MonitorUiState(),
    cronActionState: CronActionUiState = CronActionUiState(),
    syncthingState: MonitorUiState<SyncthingSnapshot> = MonitorUiState(),
    actions: WorkspaceActions = WorkspaceActions(),
    initialRoute: String = WORKSPACE_ROUTE,
) {
    val navController = rememberNavController()
    var planDirty by rememberSaveable { mutableStateOf(false) }
    var showDiscardPlanDialog by rememberSaveable { mutableStateOf(false) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route ?: WORKSPACE_ROUTE
    val currentArea = if (route.startsWith(WORKSPACE_ROUTE)) {
        DashboardArea.WORKSPACE
    } else {
        DashboardArea.entries.firstOrNull { it.route == route } ?: DashboardArea.WORKSPACE
    }
    val canNavigateBack = route != WORKSPACE_ROUTE && route.startsWith(WORKSPACE_ROUTE)
    LaunchedEffect(route) {
        if (route != PROJECT_PLAN_ROUTE) planDirty = false
    }
    BackHandler(enabled = route == PROJECT_PLAN_ROUTE && planDirty) {
        showDiscardPlanDialog = true
    }
    val title = when (route) {
        PROJECT_ROUTE -> "Mission board"
        PROJECT_PLAN_ROUTE -> "Project plan"
        TASK_CREATE_ROUTE -> "Create task"
        APPROVAL_ROUTE -> "Approval inbox"
        TASK_ROUTE -> "Task detail"
        CRON_ROUTE -> "Cron"
        SYNCTHING_ROUTE -> "Syncthing"
        else -> "Workspace"
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= WIDE_NAVIGATION_THRESHOLD_DP.dp
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (currentArea == DashboardArea.WORKSPACE) {
                                    "Coordinator-backed"
                                } else {
                                    "Read-only monitor"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        if (canNavigateBack) {
                            TextButton(
                                onClick = {
                                    if (route == PROJECT_PLAN_ROUTE && planDirty) {
                                        showDiscardPlanDialog = true
                                    } else {
                                        navController.popBackStack()
                                    }
                                },
                            ) {
                                Text("Back")
                            }
                        }
                    },
                    actions = {
                        TextButton(onClick = actions.openEndpointSettings) {
                            Text("Endpoint")
                        }
                    },
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    PrimaryNavigationBar(
                        currentArea = currentArea,
                        onAreaSelected = { area -> navigateToArea(navController, area) },
                    )
                }
            },
        ) { contentPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            ) {
                if (useNavigationRail) {
                    PrimaryNavigationRail(
                        currentArea = currentArea,
                        onAreaSelected = { area -> navigateToArea(navController, area) },
                    )
                }
                WorkspaceNavHost(
                    navController = navController,
                    uiState = uiState,
                    cronState = cronState,
                    cronActionState = cronActionState,
                    syncthingState = syncthingState,
                    actions = actions,
                    initialRoute = initialRoute,
                    onPlanDirtyChanged = { planDirty = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
        if (showDiscardPlanDialog) {
            AlertDialog(
                onDismissRequest = { showDiscardPlanDialog = false },
                title = { Text("Discard project plan edits?") },
                text = { Text("Your unsaved project plan changes will be lost.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDiscardPlanDialog = false
                            planDirty = false
                            navController.popBackStack()
                        },
                    ) {
                        Text("Discard")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDiscardPlanDialog = false }) {
                        Text("Keep editing")
                    }
                },
            )
        }
    }
}

@Composable
private fun PrimaryNavigationBar(
    currentArea: DashboardArea,
    onAreaSelected: (DashboardArea) -> Unit,
) {
    NavigationBar(modifier = Modifier.testTag("primary_navigation_bar")) {
        DashboardArea.entries.forEach { area ->
            NavigationBarItem(
                selected = currentArea == area,
                onClick = { onAreaSelected(area) },
                icon = { Text(area.shortLabel, fontWeight = FontWeight.Bold) },
                label = { Text(area.label) },
            )
        }
    }
}

@Composable
private fun PrimaryNavigationRail(
    currentArea: DashboardArea,
    onAreaSelected: (DashboardArea) -> Unit,
) {
    NavigationRail(
        modifier = Modifier
            .width(92.dp)
            .fillMaxHeight()
            .testTag("primary_navigation_rail"),
    ) {
        DashboardArea.entries.forEach { area ->
            NavigationRailItem(
                selected = currentArea == area,
                onClick = { onAreaSelected(area) },
                icon = { Text(area.shortLabel, fontWeight = FontWeight.Bold) },
                label = { Text(area.label) },
            )
        }
    }
}

private fun navigateToArea(navController: NavHostController, area: DashboardArea) {
    if (area == DashboardArea.WORKSPACE) {
        if (!navController.popBackStack(WORKSPACE_ROUTE, inclusive = false)) {
            navController.navigate(WORKSPACE_ROUTE) { launchSingleTop = true }
        }
        return
    }
    navController.navigate(area.route) {
        popUpTo(WORKSPACE_ROUTE) { inclusive = false }
        launchSingleTop = true
    }
}

@Composable
private fun WorkspaceNavHost(
    navController: NavHostController,
    uiState: WorkspaceUiState,
    cronState: MonitorUiState<CronSnapshot>,
    cronActionState: CronActionUiState,
    syncthingState: MonitorUiState<SyncthingSnapshot>,
    actions: WorkspaceActions,
    initialRoute: String,
    onPlanDirtyChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = initialRoute,
        modifier = modifier,
    ) {
        composable(WORKSPACE_ROUTE) {
            WorkspaceScreen(
                uiState = uiState,
                onRefresh = actions.refreshWorkspace,
                onRetryProjects = actions.refreshProjects,
                onOpenProject = { projectId ->
                    navController.navigate("workspace/project/${Uri.encode(projectId)}")
                },
                onOpenApprovals = { navController.navigate(APPROVAL_ROUTE) },
            )
        }
        composable(PROJECT_ROUTE) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            val project = uiState.projects.valueOrNull()?.projects?.firstOrNull { it.id == projectId }
            val missionId = project?.missionId
            LaunchedEffect(missionId) {
                missionId?.let(actions.loadProjectOverview)
            }
            MissionBoardScreen(
                project = project,
                missionsState = uiState.missions,
                tasksState = uiState.tasks,
                workersState = uiState.workers,
                overviewState = missionId?.let(uiState.projectOverviews::get)
                    ?: ReadState.NotRequested,
                onRefresh = {
                    actions.refreshMissions()
                    actions.refreshTasks()
                    actions.refreshWorkers()
                    missionId?.let(actions.refreshProjectOverview)
                },
                onCreateTask = {
                    navController.navigate("workspace/task-create/${Uri.encode(projectId)}")
                },
                onEditPlan = {
                    navController.navigate("workspace/project/${Uri.encode(projectId)}/plan")
                },
                onOpenTask = { taskId ->
                    navController.navigate("workspace/task/${Uri.encode(taskId)}")
                },
            )
        }
        composable(PROJECT_PLAN_ROUTE) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            val project = uiState.projects.valueOrNull()?.projects?.firstOrNull { it.id == projectId }
            // Track plan progress like the web plan dialog: poll the coordinator plan
            // while this screen is visible so linked task statuses stay live.
            LaunchedEffect(projectId) {
                actions.loadProjectPlan(projectId)
                while (isActive) {
                    delay(PLAN_REFRESH_INTERVAL_MILLIS)
                    actions.refreshProjectPlan(projectId)
                }
            }
            ProjectPlanScreen(
                projectId = projectId,
                fallbackProject = project,
                planState = uiState.projectPlans[projectId] ?: ReadState.NotRequested,
                mutation = uiState.mutation,
                onRefresh = { actions.refreshProjectPlan(projectId) },
                onSave = { request -> actions.updateProjectPlan(projectId, request) },
                onClearMutationMessage = actions.clearMutationMessage,
                onCreateTaskFromStep = { phaseKey, stepId ->
                    navController.navigate(
                        "workspace/task-create/${Uri.encode(projectId)}?phaseKey=${Uri.encode(phaseKey)}&stepId=$stepId",
                    )
                },
                onDirtyChanged = onPlanDirtyChanged,
            )
        }
        composable(
            route = TASK_CREATE_ROUTE,
            arguments = listOf(
                navArgument("phaseKey") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("stepId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val projectId = entry.arguments?.getString("projectId").orEmpty()
            val project = uiState.projects.valueOrNull()?.projects?.firstOrNull { it.id == projectId }
            val phaseKey = entry.arguments?.getString("phaseKey")
            val stepId = entry.arguments?.getString("stepId")?.toIntOrNull()
            val planStep = phaseKey?.let { key ->
                uiState.projectPlans[projectId]?.valueOrNull()?.project?.details
                    ?.toPlanDetails()?.get(key)
                    ?.steps?.firstOrNull { it.id == stepId }
            }
            // Steps for the optional picker: projects-list plan details, overlaid with
            // any fresher plans already loaded by the plan screen.
            val planDetailsByProject = remember(uiState.projects, uiState.projectPlans) {
                val byProject = uiState.projects.valueOrNull()?.projects
                    .orEmpty()
                    .associate { it.id to it.details.toPlanDetails() }
                    .toMutableMap()
                uiState.projectPlans.forEach { (id, state) ->
                    state.valueOrNull()?.let { plan -> byProject[id] = plan.project.details.toPlanDetails() }
                }
                byProject.toMap()
            }
            TaskCreateScreen(
                initialProject = project,
                projectsState = uiState.projects,
                workersState = uiState.workers,
                tasksState = uiState.tasks,
                mutation = uiState.mutation,
                planDetailsByProject = planDetailsByProject,
                onRefresh = {
                    actions.refreshProjects()
                    actions.refreshWorkers()
                    actions.refreshTasks()
                },
                onSubmit = { request ->
                    if (phaseKey != null && stepId != null) {
                        actions.createTaskFromPlan(projectId, phaseKey, stepId, request)
                    } else {
                        actions.createTask(request)
                    }
                },
                onSubmitFromStep = { stepProjectId, stepPhaseKey, planStepId, request ->
                    actions.createTaskFromPlan(stepProjectId, stepPhaseKey, planStepId, request)
                },
                onTaskCreated = { taskId ->
                    actions.clearMutationMessage()
                    if (phaseKey != null && stepId != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate("workspace/task/${Uri.encode(taskId)}")
                    }
                },
                initialTitle = planStep?.name.orEmpty(),
                initialDescription = planStep?.notes.orEmpty(),
                fromPlanStepLabel = planStep?.name,
            )
        }
        composable(APPROVAL_ROUTE) {
            ApprovalInboxScreen(
                tasksState = uiState.tasks,
                onRefresh = actions.refreshTasks,
                onOpenTask = { taskId ->
                    navController.navigate("workspace/task/${Uri.encode(taskId)}")
                },
                endpointOrigin = uiState.endpointOrigin,
            )
        }
        composable(TASK_ROUTE) { entry ->
            val taskId = entry.arguments?.getString("taskId").orEmpty()
            LaunchedEffect(taskId) { actions.loadTask(taskId) }
            val fallback = uiState.tasks.valueOrNull()?.firstOrNull { it.id == taskId }
            val currentTask = uiState.taskDetails[taskId]?.valueOrNull() ?: fallback
            TaskDetailScreen(
                taskId = taskId,
                taskState = uiState.taskDetails[taskId] ?: ReadState.NotRequested,
                fallbackTask = fallback,
                allTasks = uiState.tasks.valueOrNull().orEmpty(),
                activityState = uiState.activity,
                endpointOrigin = uiState.endpointOrigin,
                mutation = uiState.mutation,
                onRefresh = { actions.refreshTask(taskId) },
                onPause = { paused, key -> currentTask?.let { actions.pauseTask(it, paused, key) } },
                onDependencies = { dependencies, key ->
                    currentTask?.let { actions.updateDependencies(it, dependencies, key) }
                },
                onRetry = { note, key -> currentTask?.let { actions.retryTask(it, note, key) } },
                onDecision = { action, note, key ->
                    currentTask?.let { actions.decideTask(it, action, note, key) }
                },
                onDelete = { key ->
                    currentTask?.let { task ->
                        actions.deleteTask(task, key) { navController.popBackStack() }
                    }
                },
                onAnswerClarification = { answer, key ->
                    currentTask?.let { actions.answerClarification(it, answer, key) }
                },
            )
        }
        composable(CRON_ROUTE) {
            CronScreen(
                state = cronState,
                onRefresh = actions.refreshCron,
                onActiveChanged = actions.setCronActive,
                actionState = cronActionState,
                onPause = actions.pauseCron,
                onResume = actions.resumeCron,
                onTrigger = actions.triggerCron,
                onRemove = actions.removeCron,
            )
        }
        composable(SYNCTHING_ROUTE) {
            SyncthingScreen(
                state = syncthingState,
                onRefresh = actions.refreshSyncthing,
                onActiveChanged = actions.setSyncthingActive,
            )
        }
    }
}

@Composable
fun WorkspaceScreen(
    uiState: WorkspaceUiState,
    onRefresh: () -> Unit,
    onRetryProjects: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenApprovals: () -> Unit,
) {
    if (uiState.endpointReadiness == EndpointReadiness.MISSING) {
        StateMessage(
            title = "Endpoint required",
            detail = "Save the coordinator’s Tailnet origin before opening Workspace.",
        )
        return
    }
    ProjectListScreen(
        projectsState = uiState.projects,
        approvalCount = uiState.approvalTasks.size,
        hasPartialData = uiState.hasPartialData,
        workerUnavailable = uiState.workerUnavailable,
        onRefresh = onRefresh,
        onRetry = onRetryProjects,
        onOpenProject = onOpenProject,
        onOpenApprovals = onOpenApprovals,
    )
}

@Composable
internal fun StateMessage(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = detail,
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                onRetry?.let { retry ->
                    Button(onClick = retry, modifier = Modifier.padding(top = 16.dp)) {
                        Text("Retry")
                    }
                }
            }
        }
    }
}

@Composable
internal fun LoadingMessage(label: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(
                text = "Loading $label…",
                modifier = Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun IssueBanner(issue: ReadIssue, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = if (issue.kind == ReadIssueKind.OFFLINE) "Offline" else "Partial data",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(issue.message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SnapshotFreshness(
    label: String,
    state: ReadState<*>,
    modifier: Modifier = Modifier,
) {
    val data = state as? ReadState.Data<*> ?: return
    val nowMillis = System.currentTimeMillis()
    val stale = data.isStale(nowMillis)
    Text(
        text = snapshotAgeLabel(
            label = label,
            source = data.source,
            capturedAtMillis = data.fetchedAtMillis,
            nowMillis = nowMillis,
            refreshing = data.refreshing,
            stale = stale,
        ),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun StatusPill(status: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = humanize(status),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

internal fun <T> ReadState<T>.valueOrNull(): T? = (this as? ReadState.Data)?.value

internal fun humanize(value: String): String = value
    .replace('_', ' ')
    .trim()
    .replaceFirstChar { it.uppercase() }

internal fun formatTimestamp(value: String?): String {
    if (value.isNullOrBlank()) return "Not reported"
    return runCatching {
        val formatter = DateTimeFormatter.ofPattern("MMM d, HH:mm")
        formatter.format(Instant.parse(value).atZone(ZoneId.systemDefault()))
    }.getOrDefault(value)
}


