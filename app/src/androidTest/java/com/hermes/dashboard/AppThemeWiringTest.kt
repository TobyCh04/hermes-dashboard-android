package com.hermes.dashboard

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

class AppThemeWiringTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lightThemeProvidesCoralMaterialAndSemanticRoles() {
        val colors = captureTheme(darkTheme = false)

        assertEquals(0xFFB5352D.toInt(), colors.primary)
        assertEquals(0xFFEFEAE8.toInt(), colors.background)
        assertEquals(0xFFF6F2F0.toInt(), colors.surface)
        assertEquals(0xFF8C5F00.toInt(), colors.tertiary)
        assertEquals(0xFFB02A2D.toInt(), colors.error)
        assertEquals(0xFF286F2F.toInt(), colors.success)
        assertEquals(0xFFD2E9D1.toInt(), colors.successContainer)
    }

    @Test
    fun darkThemeProvidesWarmCoralMaterialAndSemanticRoles() {
        val colors = captureTheme(darkTheme = true)

        assertEquals(0xFFEB8376.toInt(), colors.primary)
        assertEquals(0xFF0D0807.toInt(), colors.background)
        assertEquals(0xFF16100E.toInt(), colors.surface)
        assertEquals(0xFFD9B06B.toInt(), colors.tertiary)
        assertEquals(0xFFF47B74.toInt(), colors.error)
        assertEquals(0xFF82BC83.toInt(), colors.success)
        assertEquals(0xFF0B2F0E.toInt(), colors.successContainer)
    }

    private fun captureTheme(darkTheme: Boolean): CapturedTheme {
        var captured: CapturedTheme? = null
        composeRule.setContent {
            AppTheme(darkTheme = darkTheme) {
                val material = MaterialTheme.colorScheme
                val semantic = MaterialTheme.hermesColors
                SideEffect {
                    captured = CapturedTheme(
                        primary = material.primary.toArgb(),
                        background = material.background.toArgb(),
                        surface = material.surface.toArgb(),
                        tertiary = material.tertiary.toArgb(),
                        error = material.error.toArgb(),
                        success = semantic.success.toArgb(),
                        successContainer = semantic.successContainer.toArgb(),
                    )
                }
            }
        }
        composeRule.runOnIdle { assertNotNull(captured) }
        return requireNotNull(captured)
    }

    private data class CapturedTheme(
        val primary: Int,
        val background: Int,
        val surface: Int,
        val tertiary: Int,
        val error: Int,
        val success: Int,
        val successContainer: Int,
    )
}
