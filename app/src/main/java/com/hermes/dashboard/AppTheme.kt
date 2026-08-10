package com.hermes.dashboard

/* Hallmark · genre: modern-minimal · macrostructure: Workbench
 * theme: Coral · tone: soft-utilitarian · designed-as-app
 * source: sibling hermes-dashboard/design.md · contrast: verified in AppThemeContractTest
 */

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Canonical warm-light Coral tokens translated from the web design contract.
// Semantic soft containers are deliberate Material 3 adaptations of the web status hues:
// they preserve the same meaning while meeting native text/container contrast requirements.
private val CoralPaper = Color(0xFFF6F2F0)
private val CoralPaper2 = Color(0xFFEFEAE8)
private val CoralPaper3 = Color(0xFFE6E0DD)
private val CoralInk = Color(0xFF1A1413)
private val CoralInk2 = Color(0xFF2E2724)
private val CoralMuted = Color(0xFF58514D)
private val CoralRule = Color(0xFFD6D0CC)
private val CoralControlOutline = Color(0xFF8B8581)
private val CoralAccent = Color(0xFFB5352D)
private val CoralAccentSoft = Color(0xFFEED8D6)
private val CoralAccentInk = Color(0xFFFDF9F7)
private val CoralSuccess = Color(0xFF286F2F)
private val CoralSuccessSoft = Color(0xFFD2E9D1)
private val CoralWarning = Color(0xFF8C5F00)
private val CoralWarningSoft = Color(0xFFF3E2C7)
private val CoralError = Color(0xFFB02A2D)
private val CoralErrorSoft = Color(0xFFFBD8D4)

// Dark mode keeps the same warm hue family; elevated surfaces become lighter, not blacker.
private val DarkPaper = Color(0xFF0D0807)
private val DarkPaper2 = Color(0xFF16100E)
private val DarkPaper3 = Color(0xFF211816)
private val DarkInk = Color(0xFFEFEAE8)
private val DarkInk2 = Color(0xFFC3BCB8)
private val DarkMuted = Color(0xFFA59C98)
private val DarkRule = Color(0xFF332C29)
private val DarkControlOutline = Color(0xFF6B615D)
private val DarkAccent = Color(0xFFEB8376)
private val DarkAccentContainer = Color(0xFF521612)
private val DarkAccentContainerInk = Color(0xFFF1D7D3)
private val DarkSuccess = Color(0xFF82BC83)
private val DarkSuccessContainer = Color(0xFF0B2F0E)
private val DarkSuccessContainerInk = Color(0xFFCEE6CE)
private val DarkWarning = Color(0xFFD9B06B)
private val DarkWarningContainer = Color(0xFF402900)
private val DarkWarningContainerInk = Color(0xFFF3E2C7)
private val DarkError = Color(0xFFF47B74)
private val DarkErrorContainer = Color(0xFF590A0E)
private val DarkErrorContainerInk = Color(0xFFF8D4D1)

private val CoralLightColors = lightColorScheme(
    primary = CoralAccent,
    onPrimary = CoralAccentInk,
    primaryContainer = CoralAccentSoft,
    onPrimaryContainer = CoralInk,
    inversePrimary = DarkAccent,
    secondary = CoralInk2,
    onSecondary = CoralAccentInk,
    secondaryContainer = CoralPaper3,
    onSecondaryContainer = CoralInk2,
    tertiary = CoralWarning,
    onTertiary = CoralAccentInk,
    tertiaryContainer = CoralWarningSoft,
    onTertiaryContainer = CoralInk,
    background = CoralPaper2,
    onBackground = CoralInk,
    surface = CoralPaper,
    onSurface = CoralInk,
    surfaceVariant = CoralPaper3,
    onSurfaceVariant = CoralMuted,
    surfaceTint = CoralAccent,
    inverseSurface = CoralInk2,
    inverseOnSurface = CoralPaper,
    error = CoralError,
    onError = CoralAccentInk,
    errorContainer = CoralErrorSoft,
    onErrorContainer = CoralInk,
    outline = CoralControlOutline,
    outlineVariant = CoralRule,
    scrim = DarkPaper,
    surfaceBright = CoralAccentInk,
    surfaceDim = CoralPaper3,
    surfaceContainerLowest = CoralAccentInk,
    surfaceContainerLow = CoralPaper,
    surfaceContainer = CoralPaper2,
    surfaceContainerHigh = CoralPaper,
    surfaceContainerHighest = CoralPaper,
)

private val CoralDarkColors = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkPaper,
    primaryContainer = DarkAccentContainer,
    onPrimaryContainer = DarkAccentContainerInk,
    inversePrimary = CoralAccent,
    secondary = DarkInk2,
    onSecondary = DarkPaper3,
    secondaryContainer = DarkRule,
    onSecondaryContainer = DarkInk,
    tertiary = DarkWarning,
    onTertiary = DarkPaper,
    tertiaryContainer = DarkWarningContainer,
    onTertiaryContainer = DarkWarningContainerInk,
    background = DarkPaper,
    onBackground = DarkInk,
    surface = DarkPaper2,
    onSurface = DarkInk,
    surfaceVariant = DarkPaper3,
    onSurfaceVariant = DarkMuted,
    surfaceTint = DarkAccent,
    inverseSurface = CoralPaper,
    inverseOnSurface = CoralInk,
    error = DarkError,
    onError = DarkPaper,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkErrorContainerInk,
    outline = DarkControlOutline,
    outlineVariant = DarkRule,
    scrim = DarkPaper,
    surfaceBright = DarkPaper3,
    surfaceDim = DarkPaper,
    surfaceContainerLowest = DarkPaper,
    surfaceContainerLow = DarkPaper2,
    surfaceContainer = DarkPaper3,
    surfaceContainerHigh = DarkPaper3,
    surfaceContainerHighest = DarkPaper3,
)

internal fun coralLightColorScheme(): ColorScheme = CoralLightColors
internal fun coralDarkColorScheme(): ColorScheme = CoralDarkColors

@Immutable
data class HermesSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
)

internal val CoralLightSemanticColors = HermesSemanticColors(
    success = CoralSuccess,
    onSuccess = CoralAccentInk,
    successContainer = CoralSuccessSoft,
    onSuccessContainer = CoralInk,
)

internal val CoralDarkSemanticColors = HermesSemanticColors(
    success = DarkSuccess,
    onSuccess = DarkPaper,
    successContainer = DarkSuccessContainer,
    onSuccessContainer = DarkSuccessContainerInk,
)

private val LocalHermesSemanticColors = staticCompositionLocalOf { CoralLightSemanticColors }

val MaterialTheme.hermesColors: HermesSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalHermesSemanticColors.current

internal val CoralShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

private val CoralFont = FontFamily.SansSerif

internal val CoralTypography = Typography(
    displayLarge = coralTextStyle(57, 64, FontWeight.Bold, -1.5f),
    displayMedium = coralTextStyle(45, 52, FontWeight.Bold, -1.0f),
    displaySmall = coralTextStyle(36, 44, FontWeight.Bold, -0.75f),
    headlineLarge = coralTextStyle(32, 40, FontWeight.Bold, -0.75f),
    headlineMedium = coralTextStyle(28, 36, FontWeight.Bold, -0.5f),
    headlineSmall = coralTextStyle(24, 32, FontWeight.Bold, -0.25f),
    titleLarge = coralTextStyle(22, 28, FontWeight.Bold, -0.25f),
    titleMedium = coralTextStyle(16, 24, FontWeight.SemiBold, -0.1f),
    titleSmall = coralTextStyle(14, 20, FontWeight.SemiBold, 0f),
    bodyLarge = coralTextStyle(16, 24, FontWeight.Normal, 0f),
    bodyMedium = coralTextStyle(14, 20, FontWeight.Normal, 0.1f),
    bodySmall = coralTextStyle(12, 16, FontWeight.Normal, 0.2f),
    labelLarge = coralTextStyle(14, 20, FontWeight.SemiBold, 0.1f, tabular = true),
    labelMedium = coralTextStyle(12, 16, FontWeight.SemiBold, 0.3f, tabular = true),
    labelSmall = coralTextStyle(11, 16, FontWeight.Medium, 0.4f, tabular = true),
)

private fun coralTextStyle(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    tracking: Float,
    tabular: Boolean = false,
): TextStyle = TextStyle(
    fontFamily = CoralFont,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (tabular) "tnum" else null,
)

@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalHermesSemanticColors provides if (darkTheme) {
            CoralDarkSemanticColors
        } else {
            CoralLightSemanticColors
        },
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) CoralDarkColors else CoralLightColors,
            typography = CoralTypography,
            shapes = CoralShapes,
            content = content,
        )
    }
}
