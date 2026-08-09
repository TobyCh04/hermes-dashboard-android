package com.hermes.dashboard.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.hermes.dashboard.AppTheme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ApprovalInboxScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun taskSummaryArtifactIsVisibleAndReadableFromTheApprovalInbox() {
        val task = WorkspaceTask(
            id = "task-summary",
            title = "Review the final audit",
            description = "Confirm the worker's final changes before the task closes.",
            status = "waiting_for_approval",
            approvalAction = "approve the final audit report",
            latestActivity = ActivityEvent(
                id = "activity-summary",
                taskId = "task-summary",
                message = "Worker completed the final audit and attached the review notes.",
            ),
            artifacts = listOf(
                Artifact(
                    id = "artifact-summary",
                    kind = "markdown",
                    downloadUrl = "/api/control-plane/artifacts/artifact-summary/download",
                    metadata = JsonObject(mapOf("role" to JsonPrimitive("task_summary"))),
                ),
            ),
        )

        var requestedOrigin: String? = null
        var requestedArtifact: Artifact? = null

        composeRule.setContent {
            AppTheme {
                Box(Modifier.width(400.dp).height(900.dp)) {
                    ApprovalInboxScreen(
                        tasksState = ReadState.Data(listOf(task), System.currentTimeMillis()),
                        onRefresh = {},
                        onOpenTask = {},
                        endpointOrigin = "https://dashboard.example",
                        taskSummaryLoader = TaskSummaryContentLoader { origin, artifact ->
                            requestedOrigin = origin
                            requestedArtifact = artifact
                            "# What is done\nThe audit is ready for a human decision."
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Worker is asking approval to").assertIsDisplayed()
        composeRule.onNodeWithText("approve the final audit report").assertIsDisplayed()
        composeRule.onNodeWithText("Current progress").assertIsDisplayed()
        composeRule.onNodeWithText("Worker completed the final audit and attached the review notes.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("approval_inbox_screen")
            .performScrollToNode(hasText("View task summary"))
        composeRule.onNodeWithText("View task summary").performClick()
        composeRule.onNodeWithTag("task_summary_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Task summary").assertIsDisplayed()
        composeRule.onNodeWithText("# What is done\nThe audit is ready for a human decision.")
            .assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals("https://dashboard.example", requestedOrigin)
            assertEquals(task.artifacts.single(), requestedArtifact)
        }
    }

    @Test
    fun unavailableSummaryBytesAreReportedWithoutStartingANetworkRequest() {
        var loadCalls = 0
        val artifact = Artifact(
            id = "artifact-without-bytes",
            kind = "markdown",
            downloadUrl = null,
        )

        composeRule.setContent {
            AppTheme {
                TaskSummaryDialog(
                    artifact = artifact,
                    taskTitle = "Missing summary",
                    endpointOrigin = "https://dashboard.example",
                    loader = TaskSummaryContentLoader { _, _ ->
                        loadCalls += 1
                        "This should not be requested."
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("Could not load task summary").assertIsDisplayed()
        composeRule.onNodeWithText("Task summary bytes are not available.").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, loadCalls) }
    }
}
