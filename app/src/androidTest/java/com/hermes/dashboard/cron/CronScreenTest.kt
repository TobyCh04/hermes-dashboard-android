package com.hermes.dashboard.cron

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
}
