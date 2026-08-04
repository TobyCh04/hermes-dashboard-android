package com.hermes.dashboard.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.hermes.dashboard.AppTheme
import org.junit.Rule
import org.junit.Test

class EndpointSettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun healthyConnectionIsShownClearly() {
        render(ConnectionState.Healthy)

        composeRule.onNodeWithText("Healthy").assertIsDisplayed()
        composeRule.onNodeWithText("The dashboard API responded successfully.").assertIsDisplayed()
    }

    @Test
    fun unavailableConnectionShowsActionableFailure() {
        render(
            ConnectionState.Unavailable(
                "Couldn't reach the dashboard. Check Tailscale and the origin.",
            ),
        )

        composeRule.onNodeWithText("Unavailable").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Couldn't reach the dashboard. Check Tailscale and the origin.",
        ).assertIsDisplayed()
    }

    private fun render(connectionState: ConnectionState) {
        composeRule.setContent {
            AppTheme {
                EndpointSettingsScreen(
                    uiState = EndpointSettingsUiState(
                        storedEndpointLoaded = true,
                        connectionState = connectionState,
                    ),
                    onEndpointChanged = {},
                    onSaveAndTest = {},
                )
            }
        }
    }
}
