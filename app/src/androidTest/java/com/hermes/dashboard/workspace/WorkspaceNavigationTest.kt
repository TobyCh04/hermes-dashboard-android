package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import com.hermes.dashboard.AppTheme
import com.hermes.dashboard.monitoring.MonitorError
import com.hermes.dashboard.monitoring.MonitorErrorKind
import com.hermes.dashboard.monitoring.MonitorUiState
import com.hermes.dashboard.navigation.DeepLinks
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspaceNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun phoneNavigatesProjectToMissionToTaskEvidenceAndActivity() {
        val loadedTasks = mutableListOf<String>()
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState(),
                        actions = WorkspaceActions(
                            loadTask = { loadedTasks += it },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("primary_navigation_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Mobile workspace project").performClick()
        composeRule.onNodeWithTag("mission_board_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Edit plan").performClick()
        composeRule.onNodeWithTag("project_plan_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("project_plan_screen")
            .performScrollToNode(hasTestTag("save_project_plan"))
        composeRule.onNodeWithTag("save_project_plan").assertIsDisplayed()
        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNodeWithText("New task").performClick()
        composeRule.onNodeWithTag("task_create_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("task_create_screen")
            .performScrollToNode(hasTestTag("create_task_button"))
        composeRule.onNodeWithTag("create_task_button").assertIsDisplayed()
        composeRule.onNodeWithText("Back").performClick()
        composeRule.onNodeWithTag("mission_board_screen")
            .performScrollToNode(hasTestTag("task_card_task_1"))
        composeRule.onNodeWithTag("task_card_task_1").performClick()
        composeRule.onNodeWithTag("task_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Human actions").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Evidence").performClick()
        composeRule.onNodeWithText("task-summary").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Download artifact").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("task_detail_screen").performScrollToIndex(1)
        composeRule.onNodeWithText("Activity").performClick()
        composeRule.onNodeWithText("Worker completed the read flow")
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals(listOf("task_1"), loadedTasks.distinct())
    }

    @Test
    fun approvalInboxIsAFullScreenCoordinatorBackedRoute() {
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(uiState = populatedState())
                }
            }
        }

        composeRule.onNodeWithText("Approval inbox (1)").performClick()

        composeRule.onNodeWithTag("approval_inbox_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Build workspace reads").assertIsDisplayed()
        composeRule.onNodeWithText("Coordinator-backed").assertIsDisplayed()
    }

    @Test
    fun projectBoardShowsUnfinishedByDefaultAndDropdownRevealsFinished() {
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState().copy(
                            projects = ReadState.Data(
                                ProjectsResponse(
                                    projects = listOf(
                                        ProjectSummary(
                                            id = "project_active",
                                            name = "Active build project",
                                            status = "in_progress",
                                        ),
                                        ProjectSummary(
                                            id = "project_done",
                                            name = "Legacy complete project",
                                            status = "complete",
                                        ),
                                    ),
                                ),
                                System.currentTimeMillis(),
                            ),
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Active build project").assertIsDisplayed()
        composeRule.onAllNodesWithText("Legacy complete project").assertCountEquals(0)
        composeRule.onNodeWithText("Board: Unfinished (1)").assertIsDisplayed()

        composeRule.onNodeWithTag("project_board_filter").performClick()
        composeRule.onNodeWithTag("project_board_filter_finished").performClick()

        composeRule.onNodeWithText("Legacy complete project").assertIsDisplayed()
        composeRule.onAllNodesWithText("Active build project").assertCountEquals(0)
        composeRule.onNodeWithText("Board: Finished (1)").assertIsDisplayed()
    }

    @Test
    fun longMissionBoardTaskListCollapsesBehindShowAllToggle() {
        val manyTasks = (1..12).map { index ->
            WorkspaceTask(
                id = "task_$index",
                missionId = "mis_1",
                title = "Board task $index",
                status = "in_progress",
            )
        }
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState().copy(
                            tasks = ReadState.Data(manyTasks, System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Mobile workspace project").performClick()
        composeRule.onNodeWithTag("mission_board_screen")
            .performScrollToNode(hasText("Show all (12)"))
        composeRule.onAllNodesWithText("Board task 12").assertCountEquals(0)

        composeRule.onNodeWithText("Show all (12)").performClick()
        composeRule.onNodeWithTag("mission_board_screen")
            .performScrollToNode(hasText("Board task 12"))
        composeRule.onNodeWithText("Board task 12").assertIsDisplayed()

        composeRule.onNodeWithTag("mission_board_screen")
            .performScrollToNode(hasText("Show less"))
        composeRule.onNodeWithText("Show less").performClick()
        composeRule.onAllNodesWithText("Board task 12").assertCountEquals(0)
    }

    @Test
    fun successfulTaskDeletionReturnsToThePreviousWorkspaceRoute() {
        var deleteCalled = false
        val deletableTask = WorkspaceTask(
            id = "task_1",
            missionId = "mis_1",
            title = "Delete this blocked task",
            status = "blocked",
            revision = "a".repeat(64),
        )
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState().copy(
                            tasks = ReadState.Data(listOf(deletableTask), System.currentTimeMillis()),
                            taskDetails = emptyMap(),
                        ),
                        actions = WorkspaceActions(
                            deleteTask = { _, _, afterDelete ->
                                deleteCalled = true
                                afterDelete()
                            },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Mobile workspace project").performClick()
        composeRule.onNodeWithTag("mission_board_screen")
            .performScrollToNode(hasText("Delete this blocked task"))
        composeRule.onNodeWithText("Delete this blocked task").performClick()
        composeRule.onNodeWithText("Review deletion").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete task").performClick()

        composeRule.onNodeWithTag("mission_board_screen").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(deleteCalled) }
    }

    @Test
    fun projectDeepLinkOpensTheMatchingProjectRoute() {
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState(),
                        initialRoute = DeepLinks.workspaceRoute(
                            projectId = "project_1",
                            taskId = null,
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("mission_board_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Mobile workspace project").assertIsDisplayed()
    }

    @Test
    fun taskDeepLinkOpensTheMatchingTaskRoute() {
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState(),
                        initialRoute = DeepLinks.workspaceRoute(
                            projectId = null,
                            taskId = "task_1",
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("task_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Build workspace reads").assertIsDisplayed()
    }

    @Test
    fun syncthingErrorDoesNotReplaceWorkspaceWhenReturningToIt() {
        val activeStates = mutableListOf<Boolean>()
        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    WorkspaceDashboard(
                        uiState = populatedState(),
                        syncthingState = MonitorUiState<SyncthingSnapshot>(
                            endpointConfigured = true,
                            error = MonitorError(
                                kind = MonitorErrorKind.OFFLINE,
                                message = "Syncthing is unavailable.",
                            ),
                        ),
                        actions = WorkspaceActions(
                            setSyncthingActive = { activeStates += it },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Syncthing").performClick()
        composeRule.onNodeWithText("Syncthing is unavailable.").assertIsDisplayed()
        composeRule.onNodeWithText("Workspace").performClick()
        composeRule.onNodeWithText("Mobile workspace project").assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(activeStates.contains(true))
            assertTrue(activeStates.contains(false))
        }
    }

    @Test
    fun kPadWidthUsesNavigationRailInsteadOfDesktopTables() {
        composeRule.setContent {
            AppTheme {
                CompositionLocalProvider(LocalDensity provides Density(0.5f)) {
                    WorkspaceDashboard(
                        uiState = populatedState(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        assertEquals(
            1,
            composeRule.onAllNodesWithTag("primary_navigation_rail").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("primary_navigation_bar").fetchSemanticsNodes().size,
        )
    }

    private fun populatedState(): WorkspaceUiState {
        val now = System.currentTimeMillis()
        val mission = Mission(
            id = "mis_1",
            title = "Workspace mission",
            description = "Read-only mobile workspace",
            status = "ready",
        )
        val artifact = Artifact(
            id = "art_1",
            taskId = "task_1",
            kind = "task-summary",
            sizeBytes = 321,
            downloadUrl = "/api/control-plane/artifacts/art_1/download",
        )
        val verification = VerificationResult(
            name = "frontend_build",
            status = "passed",
            summary = "Android build passed",
        )
        val task = WorkspaceTask(
            id = "task_1",
            missionId = mission.id,
            title = "Build workspace reads",
            description = "Show projects, tasks, workers, activity, and evidence.",
            status = "review",
            assignedWorker = AssignedWorker(
                id = "worker_1",
                name = "Coordinator",
                status = "idle",
            ),
            artifacts = listOf(artifact),
            verificationSummary = VerificationSummary(
                passed = true,
                required = listOf("frontend_build"),
                results = listOf(verification),
            ),
            dependencies = listOf("task_0"),
            updatedAt = "2026-08-04T12:00:00Z",
        )
        val event = ActivityEvent(
            id = "event_1",
            taskId = task.id,
            workerId = "worker_1",
            eventType = "task completed",
            message = "Worker completed the read flow",
            createdAt = "2026-08-04T12:00:00Z",
            taskTitle = task.title,
            workerName = "Coordinator",
        )
        val project = ProjectSummary(
            id = "project_1",
            name = "Mobile workspace project",
            status = "in_progress",
            progress = 62,
            phase = "Android read flows",
            nextStep = "Review evidence",
            missionId = mission.id,
            execution = ProjectExecution(taskCount = 2, activeTaskCount = 1),
        )
        val overview = ProjectOverview(
            missionId = mission.id,
            mission = mission,
            health = ProjectHealth(
                executionStatus = "active",
                totalTasks = 2,
                counts = ProjectHealthCounts(active = 1, completed = 1),
            ),
            timeline = listOf(event),
        )
        return WorkspaceUiState(
            endpointReadiness = EndpointReadiness.READY,
            endpointOrigin = "https://coordinator.example.ts.net",
            projects = ReadState.Data(
                value = ProjectsResponse(
                    projects = listOf(project),
                    updatedAt = "2026-08-04T12:00:00Z",
                ),
                fetchedAtMillis = now,
            ),
            missions = ReadState.Data(listOf(mission), now),
            tasks = ReadState.Data(
                listOf(
                    task,
                    WorkspaceTask(
                        id = "task_0",
                        missionId = mission.id,
                        title = "Freeze API contract",
                        status = "done",
                    ),
                ),
                now,
            ),
            workers = ReadState.Data(
                listOf(
                    Worker(
                        id = "worker_1",
                        name = "Coordinator",
                        status = "idle",
                        lastHeartbeatAt = "2026-08-04T12:00:00Z",
                    ),
                ),
                now,
            ),
            activity = ReadState.Data(listOf(event), now),
            projectOverviews = mapOf(mission.id to ReadState.Data(overview, now)),
            taskDetails = mapOf(task.id to ReadState.Data(task, now)),
        )
    }
}
