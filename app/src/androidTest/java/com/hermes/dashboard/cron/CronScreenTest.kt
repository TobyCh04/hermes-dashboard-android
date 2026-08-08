package com.hermes.dashboard.cron

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.hermes.dashboard.AppTheme
import com.hermes.dashboard.monitoring.MonitorUiState
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test

class CronScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun jobCardShowsScheduleEnabledStateRunsAndResult() {
        composeRule.setContent {
            AppTheme {
                CronScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = CronSnapshot(
                            jobs = listOf(
                                CronJob(
                                    name = "Backup",
                                    schedule = CronSchedule(display = "Daily at 02:00"),
                                    enabled = false,
                                    status = "inactive",
                                    nextRunAt = "2026-08-08T07:00:00Z",
                                    lastRunAt = "2026-08-07T07:00:00Z",
                                    lastResult = JsonPrimitive("Completed 3 files"),
                                ),
                            ),
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("Backup").assertIsDisplayed()
        composeRule.onNodeWithText("Disabled").assertIsDisplayed()
        composeRule.onNodeWithText("Daily at 02:00").assertIsDisplayed()
        composeRule.onNodeWithText("Next run", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Last run", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Result: Completed 3 files").assertIsDisplayed()
    }

    @Test
    fun emptyScheduleHasAnExplicitState() {
        composeRule.setContent {
            AppTheme {
                CronScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = CronSnapshot(),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("No scheduled jobs").assertIsDisplayed()
    }

    @Test
    fun longJobListCollapsesAndCanBeExpanded() {
        composeRule.setContent {
            AppTheme {
                CronScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = CronSnapshot(
                            jobs = (1..12).map { index -> CronJob(name = "Job $index") },
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithTag("cron_monitor_screen")
            .performScrollToNode(hasText("Show all (12)"))
        composeRule.onNodeWithText("Show all (12)").assertIsDisplayed()
        composeRule.onAllNodesWithText("Job 12").assertCountEquals(0)
        composeRule.onNodeWithText("Show all (12)").performClick()
        composeRule.onNodeWithTag("cron_monitor_screen")
            .performScrollToNode(hasText("Job 12"))
        composeRule.onNodeWithText("Job 12").assertIsDisplayed()
    }

    @Test
    fun cronActionsStayHiddenUntilTheJobCardIsDraggedLeft() {
        composeRule.setContent {
            AppTheme {
                CronScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = CronSnapshot(
                            jobs = listOf(CronJob(id = "job-1", name = "Briefing", enabled = true)),
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onAllNodesWithText("Pause").assertCountEquals(0)
        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
        composeRule.onNodeWithText("Remove").assertIsDisplayed()
        composeRule.onNodeWithText("Run now").assertIsDisplayed()
    }
}
