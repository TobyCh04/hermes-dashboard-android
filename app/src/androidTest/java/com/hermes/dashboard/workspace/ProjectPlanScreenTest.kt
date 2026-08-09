package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProjectPlanScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun externalChangeWarningSurvivesFurtherEditsAndBlocksSave() {
        val state = mutableStateOf<ReadState<ProjectPlanResponse>>(
            planState(sha = "sha-a", projectName = "Initial plan"),
        )

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    ProjectPlanScreen(
                        projectId = "project_1",
                        fallbackProject = null,
                        planState = state.value,
                        mutation = MutationUiState(),
                        onRefresh = {},
                        onSave = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("project_plan_name")
            .performTextReplacement("My unsaved edit")
        composeRule.runOnIdle {
            state.value = planState(sha = "sha-b", projectName = "External edit")
        }
        composeRule.onNodeWithTag("plan_source_changed_warning").assertIsDisplayed()

        composeRule.onNodeWithTag("project_plan_name")
            .performTextReplacement("My continued edit")
        composeRule.onNodeWithTag("plan_source_changed_warning").assertIsDisplayed()

        composeRule.onNodeWithTag("project_plan_screen")
            .performScrollToNode(hasTestTag("save_project_plan"))
        composeRule.onNodeWithTag("save_project_plan").assertIsNotEnabled()
        composeRule.onNodeWithTag("project_plan_screen")
            .performScrollToNode(hasTestTag("plan_source_changed_warning"))
        composeRule.onNodeWithText("Reload plan").performClick()
        composeRule.onNodeWithTag("project_plan_name").assertTextContains("External edit")
    }

    @Test
    fun stalePlanConflictImmediatelyDisablesTheStaleSave() {
        val state = mutableStateOf<ReadState<ProjectPlanResponse>>(
            planState(sha = "sha-a", projectName = "Initial plan"),
        )
        val mutation = mutableStateOf(MutationUiState())
        var refreshCalls = 0
        var clearCalls = 0

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    ProjectPlanScreen(
                        projectId = "project_1",
                        fallbackProject = null,
                        planState = state.value,
                        mutation = mutation.value,
                        onRefresh = { refreshCalls += 1 },
                        onSave = {},
                        onClearMutationMessage = {
                            clearCalls += 1
                            mutation.value = MutationUiState()
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithTag("project_plan_name")
            .performTextReplacement("Stale Android edit")
        composeRule.runOnIdle {
            mutation.value = MutationUiState(
                error = "Plan Markdown changed on disk; reload before saving",
                conflict = MutationConflictException(
                    code = "stale_project_revision",
                    message = "Plan Markdown changed on disk; reload before saving",
                    currentRevision = null,
                    currentTask = null,
                    expectedSha256 = "sha-a",
                    currentSha256 = "sha-b",
                    currentProject = ProjectSummary(
                        id = "project_1",
                        name = "Server plan",
                    ),
                ),
            )
        }

        composeRule.onNodeWithTag("plan_source_changed_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("project_plan_screen")
            .performScrollToNode(hasTestTag("save_project_plan"))
        composeRule.onNodeWithTag("save_project_plan").assertIsNotEnabled()

        composeRule.runOnIdle {
            state.value = planState(sha = "sha-b", projectName = "Server plan")
        }
        composeRule.onNodeWithTag("project_plan_screen")
            .performScrollToNode(hasTestTag("plan_source_changed_warning"))
        composeRule.onNodeWithText("Reload plan").performClick()
        composeRule.onNodeWithTag("project_plan_name").assertTextContains("Server plan")
        composeRule.runOnIdle {
            assertEquals(1, clearCalls)
            assertEquals(1, refreshCalls)
        }
    }

    private fun planState(sha: String, projectName: String): ReadState<ProjectPlanResponse> =
        ReadState.Data(
            value = ProjectPlanResponse(
                project = ProjectSummary(
                    id = "project_1",
                    name = projectName,
                    status = "in_progress",
                ),
                sync = PlanSync(status = "synced", sha256 = sha),
            ),
            fetchedAtMillis = System.currentTimeMillis(),
        )
}
