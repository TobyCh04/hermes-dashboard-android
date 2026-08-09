package com.hermes.dashboard.cron

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import com.hermes.dashboard.AppTheme
import com.hermes.dashboard.monitoring.MonitorUiState
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun cronActionRequiresConfirmationBeforeItMutatesTheJob() {
        var triggerCalls = 0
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
                    onTrigger = { triggerCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("Run now").performClick()
        composeRule.onNodeWithText("Run cron job?").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, triggerCalls) }
        composeRule.onNodeWithTag("cron_confirmation_confirm").performClick()
        composeRule.runOnIdle { assertEquals(1, triggerCalls) }
    }

    @Test
    fun confirmationRejectsAJobThatChangedWhileTheDialogWasOpen() {
        var state by mutableStateOf(
            MonitorUiState(
                endpointConfigured = true,
                snapshot = CronSnapshot(
                    jobs = listOf(CronJob(id = "job-1", name = "Briefing", enabled = true)),
                ),
                lastUpdatedMillis = System.currentTimeMillis(),
            ),
        )
        var pauseCalls = 0
        var resumeCalls = 0
        var refreshCalls = 0
        composeRule.setContent {
            AppTheme {
                CronScreen(
                    state = state,
                    onRefresh = { refreshCalls += 1 },
                    onPause = { pauseCalls += 1 },
                    onResume = { resumeCalls += 1 },
                )
            }
        }

        composeRule.onNodeWithTag("cron_actions_menu_job-1").performClick()
        composeRule.onNodeWithTag("cron_menu_pause_job-1").performClick()
        composeRule.onNodeWithText("Pause cron job?").assertIsDisplayed()

        composeRule.runOnIdle {
            state = state.copy(
                snapshot = CronSnapshot(
                    jobs = listOf(CronJob(id = "job-1", name = "Briefing", enabled = false)),
                ),
            )
        }
        composeRule.onNodeWithTag("cron_confirmation_confirm").performClick()

        composeRule.onNodeWithText("Cron job changed while confirmation was open. Refreshing its state.")
            .assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, pauseCalls)
            assertEquals(0, resumeCalls)
            assertEquals(1, refreshCalls)
        }
    }

    @Test
    fun cronCardTracksExactDragDistanceAndDragBackClosesTheActionRail() {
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

        val jobCard = composeRule.onNodeWithTag("cron_job_content_job-1")
        val startLeft = jobCard.getUnclippedBoundsInRoot().left
        val dragDistance = 72f
        val dragDistanceDp = with(composeRule.density) { dragDistance.toDp() }

        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput {
            val start = center
            swipe(
                start = start,
                end = Offset(start.x - dragDistance, start.y),
                durationMillis = 160,
            )
        }

        composeRule.waitForIdle()
        val revealedBounds = jobCard.getUnclippedBoundsInRoot()
        assertEquals((startLeft - dragDistanceDp).value, revealedBounds.left.value, 2f)
        composeRule.onNodeWithTag("cron_action_trigger_job-1").assertIsDisplayed()
        composeRule.onNodeWithTag("cron_action_pause_job-1").assertIsDisplayed()
        composeRule.onNodeWithTag("cron_action_remove_job-1").assertIsDisplayed()

        val revealedHeight = revealedBounds.bottom - revealedBounds.top
        val expectedCenterY = revealedBounds.top + revealedHeight / 2
        listOf(
            "cron_action_trigger_job-1",
            "cron_action_pause_job-1",
            "cron_action_remove_job-1",
        ).forEach { tag ->
            val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            val height = bounds.bottom - bounds.top
            val centerY = bounds.top + height / 2
            assertEquals(expectedCenterY.value, centerY.value, 2f)
            assertTrue("$tag should remain compact", height < revealedHeight)
        }

        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput {
            val start = center
            swipe(
                start = start,
                end = Offset(start.x + dragDistance, start.y),
                durationMillis = 160,
            )
        }

        composeRule.waitForIdle()
        assertEquals(startLeft.value, jobCard.getUnclippedBoundsInRoot().left.value, 2f)
        composeRule.onAllNodesWithText("Pause").assertCountEquals(0)
        composeRule.onAllNodesWithText("Remove").assertCountEquals(0)
        composeRule.onAllNodesWithText("Run now").assertCountEquals(0)
    }

    @Test
    fun cronActionControlsAreDisabledWhileAnotherJobActionIsRunning() {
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
                    actionState = CronActionUiState(
                        inFlightJobId = "different-job",
                        action = "trigger",
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput { swipeLeft() }

        composeRule.onNodeWithTag("cron_action_trigger_job-1").assertIsNotEnabled()
        composeRule.onNodeWithTag("cron_action_pause_job-1").assertIsNotEnabled()
        composeRule.onNodeWithTag("cron_action_remove_job-1").assertIsNotEnabled()
        composeRule.onNodeWithTag("cron_actions_menu_job-1").assertIsNotEnabled()
    }

    @Test
    fun cronConfirmationClosesWhenAnotherJobActionBecomesInFlight() {
        var actionState by mutableStateOf(CronActionUiState())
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
                    actionState = actionState,
                )
            }
        }

        composeRule.onNodeWithTag("cron_job_job-1").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("cron_action_trigger_job-1").performClick()
        composeRule.onNodeWithText("Run cron job?").assertIsDisplayed()

        composeRule.runOnIdle {
            actionState = CronActionUiState(inFlightJobId = "different-job", action = "trigger")
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Run cron job?").assertCountEquals(0)
    }

    @Test
    fun anAlreadyOpenCronActionsMenuDisablesItsItemsWhenAnotherJobStarts() {
        var actionState by mutableStateOf(CronActionUiState())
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
                    actionState = actionState,
                )
            }
        }

        composeRule.onNodeWithTag("cron_actions_menu_job-1").performClick()
        composeRule.onNodeWithTag("cron_menu_trigger_job-1").assertIsDisplayed()

        composeRule.runOnIdle {
            actionState = CronActionUiState(inFlightJobId = "different-job", action = "trigger")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("cron_menu_trigger_job-1").assertIsNotEnabled()
        composeRule.onNodeWithTag("cron_menu_pause_job-1").assertIsNotEnabled()
        composeRule.onNodeWithTag("cron_menu_remove_job-1").assertIsNotEnabled()
    }
}
