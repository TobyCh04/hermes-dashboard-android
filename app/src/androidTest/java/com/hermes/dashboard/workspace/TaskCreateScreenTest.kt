package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.AppTheme
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TaskCreateScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun planStepPickerExcludesCompletedStepsButKeepsAvailableSteps() {
        val project = ProjectSummary(
            id = "project_1",
            name = "Mobile workspace project",
            status = "in_progress",
        )
        val now = System.currentTimeMillis()

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    TaskCreateScreen(
                        initialProject = project,
                        projectsState = ReadState.Data(
                            ProjectsResponse(projects = listOf(project)),
                            fetchedAtMillis = now,
                        ),
                        workersState = ReadState.Data(emptyList(), fetchedAtMillis = now),
                        tasksState = ReadState.Data(emptyList(), fetchedAtMillis = now),
                        mutation = MutationUiState(),
                        planDetailsByProject = mapOf(
                            project.id to mapOf(
                                "phase1_delivery" to PlanPhase(
                                    steps = listOf(
                                        PlanStep(id = 1, name = "Ready plan step"),
                                        PlanStep(
                                            id = 2,
                                            name = "Completed linked step",
                                            status = "completed",
                                            taskId = "task_done",
                                            taskStatus = "done",
                                        ),
                                        PlanStep(id = 3, name = "Done unlinked step", status = "done"),
                                        PlanStep(id = 4, name = "Complete unlinked step", status = "complete"),
                                    ),
                                ),
                            ),
                        ),
                        onRefresh = {},
                        onSubmit = {},
                        onTaskCreated = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("plan_step_picker").performClick()

        composeRule.onNodeWithText("Delivery — Ready plan step").assertIsDisplayed()
        composeRule.onAllNodesWithText("Completed linked step", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Done unlinked step", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Complete unlinked step", substring = true).assertCountEquals(0)
    }

    @Test
    fun modelAndReasoningSelectorsSubmitWorkerCatalogChoices() {
        val project = ProjectSummary(
            id = "project_1",
            name = "Mobile workspace project",
            status = "in_progress",
            repository = "C:/server/repo",
            worktree = "C:/server/worktree",
            missionId = "mission_1",
        )
        val worker = Worker(
            id = "worker_1",
            name = "Mini PC",
            machine = "mini-pc",
            metadata = buildJsonObject {
                putJsonArray("available_models") {
                    add(
                        buildJsonObject {
                            put("id", "openai-codex::gpt-5.6-sol")
                            put("provider", "openai-codex")
                            put("model", "gpt-5.6-sol")
                            put("label", "gpt-5.6-sol · OpenAI Codex")
                        },
                    )
                }
                putJsonArray("reasoning_levels") {
                    add(kotlinx.serialization.json.JsonPrimitive("max"))
                }
            },
        )
        val now = System.currentTimeMillis()
        var submitted: TaskCreateRequest? = null

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    TaskCreateScreen(
                        initialProject = project,
                        projectsState = ReadState.Data(
                            ProjectsResponse(projects = listOf(project)),
                            fetchedAtMillis = now,
                        ),
                        workersState = ReadState.Data(listOf(worker), fetchedAtMillis = now),
                        tasksState = ReadState.Data(emptyList(), fetchedAtMillis = now),
                        mutation = MutationUiState(),
                        initialTitle = "Add Android model selector",
                        initialDescription = "Use the coordinator model catalog.",
                        onRefresh = {},
                        onSubmit = { submitted = it },
                        onTaskCreated = {},
                    )
                }
            }
        }

        val screen = composeRule.onNodeWithTag("task_create_screen")
        screen.performScrollToNode(hasTestTag("worker_picker"))
        composeRule.onNodeWithTag("worker_picker").assertTextEquals("Mini PC • mini-pc")

        screen.performScrollToNode(hasTestTag("model_picker"))
        composeRule.onNodeWithTag("model_picker").performClick()
        composeRule.onNodeWithText("gpt-5.6-sol · OpenAI Codex").performClick()

        screen.performScrollToNode(hasTestTag("reasoning_picker"))
        composeRule.onNodeWithTag("reasoning_picker").performClick()
        composeRule.onNodeWithText("max").performClick()

        screen.performScrollToNode(hasTestTag("create_task_button"))
        composeRule.onNodeWithTag("create_task_button").performClick()

        composeRule.runOnIdle {
            assertEquals("openai-codex::gpt-5.6-sol", submitted?.model)
            assertEquals("max", submitted?.reasoningLevel)
        }
    }

    @Test
    fun verificationSelectorSubmitsMultipleCatalogChoices() {
        val project = ProjectSummary(
            id = "project_1",
            name = "Mobile workspace project",
            status = "in_progress",
            repository = "C:/server/repo",
            worktree = "C:/server/worktree",
            missionId = "mission_1",
        )
        val worker = Worker(
            id = "worker_1",
            name = "Mini PC",
            machine = "mini-pc",
        )
        val now = System.currentTimeMillis()
        var submitted: TaskCreateRequest? = null

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    TaskCreateScreen(
                        initialProject = project,
                        projectsState = ReadState.Data(
                            ProjectsResponse(projects = listOf(project)),
                            fetchedAtMillis = now,
                        ),
                        workersState = ReadState.Data(listOf(worker), fetchedAtMillis = now),
                        tasksState = ReadState.Data(emptyList(), fetchedAtMillis = now),
                        mutation = MutationUiState(),
                        initialTitle = "Add verification selector",
                        initialDescription = "Submit every selected verification gate.",
                        onRefresh = {},
                        onSubmit = { submitted = it },
                        onTaskCreated = {},
                    )
                }
            }
        }

        val screen = composeRule.onNodeWithTag("task_create_screen")
        screen.performScrollToNode(hasTestTag("verification_picker"))
        composeRule.onNodeWithTag("verification_picker").performClick()
        composeRule.onNodeWithTag("verification_option_frontend_build").performClick()
        composeRule.onNodeWithTag("verification_picker_done").performClick()

        screen.performScrollToNode(hasTestTag("create_task_button"))
        composeRule.onNodeWithTag("create_task_button").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf("frontend_build", "py_compile"), submitted?.requiredVerifications)
        }
    }
}
