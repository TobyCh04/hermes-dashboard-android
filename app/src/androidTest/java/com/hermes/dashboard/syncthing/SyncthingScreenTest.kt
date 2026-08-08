package com.hermes.dashboard.syncthing

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import com.hermes.dashboard.AppTheme
import com.hermes.dashboard.monitoring.MonitorUiState
import org.junit.Rule
import org.junit.Test

class SyncthingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun devicesFoldersProgressLastSyncAndErrorsAreVisible() {
        composeRule.setContent {
            AppTheme {
                SyncthingScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = SyncthingSnapshot(
                            available = true,
                            lastSyncAt = "2026-08-07T10:00:00Z",
                            devices = listOf(
                                SyncthingDevice(
                                    id = "PHONE-1",
                                    name = "Phone",
                                    connected = false,
                                ),
                            ),
                            folders = listOf(
                                SyncthingFolder(
                                    id = "workspace",
                                    label = "Workspace",
                                    state = "syncing",
                                    globalFiles = 100,
                                    needFiles = 25,
                                    needBytes = 4096,
                                    error = "access denied",
                                ),
                            ),
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("Daemon available").assertIsDisplayed()
        composeRule.onNodeWithText("Phone").assertIsDisplayed()
        composeRule.onNodeWithText("Disconnected").assertIsDisplayed()
        composeRule.onNodeWithText("Workspace").assertIsDisplayed()
        composeRule.onNodeWithText("75% synced").assertIsDisplayed()
        composeRule.onNodeWithText("Last sync", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("access denied").assertIsDisplayed()
    }

    @Test
    fun unavailableDaemonShowsTheCoordinatorMessage() {
        composeRule.setContent {
            AppTheme {
                SyncthingScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = SyncthingSnapshot(
                            available = false,
                            message = "daemon stopped",
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("Daemon unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("daemon stopped").assertIsDisplayed()
    }

    @Test
    fun partialResponseShowsAServiceWarningWithoutHidingDevices() {
        composeRule.setContent {
            AppTheme {
                SyncthingScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = SyncthingSnapshot(
                            available = true,
                            error = "folder summary timed out",
                            devices = listOf(
                                SyncthingDevice(
                                    id = "phone",
                                    name = "Phone",
                                    connected = true,
                                ),
                            ),
                        ),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("Service warning").assertIsDisplayed()
        composeRule.onNodeWithText("folder summary timed out").assertIsDisplayed()
        composeRule.onNodeWithText("Phone").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun missingAvailabilityStillShowsReportedFolderData() {
        composeRule.setContent {
            AppTheme {
                SyncthingScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = SyncthingSnapshot(
                            folders = listOf(
                                SyncthingFolder(
                                    id = "partial",
                                    label = "Partial folder",
                                ),
                            ),
                        ),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText("Availability unknown").assertIsDisplayed()
        composeRule.onNodeWithText("Partial folder").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sync progress not reported").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun longDeviceListCollapsesAndCanBeExpanded() {
        composeRule.setContent {
            AppTheme {
                SyncthingScreen(
                    state = MonitorUiState(
                        endpointConfigured = true,
                        snapshot = SyncthingSnapshot(
                            available = true,
                            devices = (1..12).map { index ->
                                SyncthingDevice(id = "device-$index", name = "Device $index")
                            },
                        ),
                        lastUpdatedMillis = System.currentTimeMillis(),
                    ),
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithTag("syncthing_monitor_screen")
            .performScrollToNode(hasText("Show all (12)"))
        composeRule.onNodeWithText("Show all (12)").assertIsDisplayed()
        composeRule.onAllNodesWithText("Device 12").assertCountEquals(0)
        composeRule.onNodeWithText("Show all (12)").performClick()
        composeRule.onNodeWithTag("syncthing_monitor_screen")
            .performScrollToNode(hasText("Device 12"))
        composeRule.onNodeWithText("Device 12").assertIsDisplayed()
    }
}
