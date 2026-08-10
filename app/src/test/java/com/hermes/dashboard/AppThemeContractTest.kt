package com.hermes.dashboard

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeContractTest {
    @Test
    fun lightThemeMapsTheCanonicalCoralWorkbenchTokens() {
        val colors = coralLightColorScheme()

        assertColor(0xFFB5352D, colors.primary)
        assertColor(0xFFFDF9F7, colors.onPrimary)
        assertColor(0xFFEED8D6, colors.primaryContainer)
        assertColor(0xFF1A1413, colors.onPrimaryContainer)
        assertColor(0xFFEFEAE8, colors.background)
        assertColor(0xFFF6F2F0, colors.surface)
        assertColor(0xFFE6E0DD, colors.surfaceVariant)
        assertColor(0xFF58514D, colors.onSurfaceVariant)
        assertColor(0xFF8B8581, colors.outline)
        assertColor(0xFFB02A2D, colors.error)
        assertTrue(contrast(colors.onPrimary, colors.primary) >= 4.5)
        assertTrue(contrast(colors.onSurfaceVariant, colors.background) >= 4.5)
        assertTrue(contrast(colors.outline, colors.background) >= 3.0)
    }

    @Test
    fun darkThemeKeepsTheWarmCoralHueAndAccessibleInk() {
        val colors = coralDarkColorScheme()

        assertColor(0xFFEB8376, colors.primary)
        assertColor(0xFF0D0807, colors.onPrimary)
        assertColor(0xFF521612, colors.primaryContainer)
        assertColor(0xFFF1D7D3, colors.onPrimaryContainer)
        assertColor(0xFF0D0807, colors.background)
        assertColor(0xFF16100E, colors.surface)
        assertColor(0xFF211816, colors.surfaceVariant)
        assertColor(0xFFA59C98, colors.onSurfaceVariant)
        assertColor(0xFF6B615D, colors.outline)
        assertColor(0xFFF47B74, colors.error)
        assertTrue(contrast(colors.onPrimary, colors.primary) >= 4.5)
        assertTrue(contrast(colors.onSurfaceVariant, colors.background) >= 4.5)
        assertTrue(contrast(colors.outline, colors.surface) >= 3.0)
    }

    @Test
    fun semanticSuccessColorsStayDistinctFromTheCoralAccent() {
        assertColor(0xFF286F2F, CoralLightSemanticColors.success)
        assertColor(0xFFD2E9D1, CoralLightSemanticColors.successContainer)
        assertColor(0xFF82BC83, CoralDarkSemanticColors.success)
        assertColor(0xFF0B2F0E, CoralDarkSemanticColors.successContainer)
        assertTrue(CoralLightSemanticColors.success != coralLightColorScheme().primary)
        assertTrue(contrast(CoralLightSemanticColors.onSuccess, CoralLightSemanticColors.success) >= 4.5)
        assertTrue(
            contrast(
                CoralDarkSemanticColors.onSuccessContainer,
                CoralDarkSemanticColors.successContainer,
            ) >= 4.5,
        )
    }

    @Test
    fun shapesAndTypeUseTheCoralSoftUtilitarianRegister() {
        assertEquals(RoundedCornerShape(8.dp), CoralShapes.extraSmall)
        assertEquals(RoundedCornerShape(8.dp), CoralShapes.small)
        assertEquals(RoundedCornerShape(12.dp), CoralShapes.medium)
        assertEquals(RoundedCornerShape(12.dp), CoralShapes.large)
        assertEquals(RoundedCornerShape(16.dp), CoralShapes.extraLarge)

        assertEquals(FontFamily.SansSerif, CoralTypography.bodyLarge.fontFamily)
        assertEquals(FontWeight.Bold, CoralTypography.headlineMedium.fontWeight)
        assertEquals((-0.5).sp, CoralTypography.headlineMedium.letterSpacing)
        assertEquals(FontWeight.SemiBold, CoralTypography.labelLarge.fontWeight)
    }

    private fun assertColor(expected: Long, actual: Color) {
        assertEquals(expected, actual.toArgb().toLong() and 0xFFFF_FFFFL)
    }

    private fun contrast(foreground: Color, background: Color): Double {
        fun luminance(color: Color): Double {
            fun linear(channel: Float): Double = if (channel <= 0.04045f) {
                channel.toDouble() / 12.92
            } else {
                Math.pow((channel.toDouble() + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(color.red) +
                0.7152 * linear(color.green) +
                0.0722 * linear(color.blue)
        }
        val first = luminance(foreground)
        val second = luminance(background)
        return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
    }
}
