package com.portfoliosense.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The app is dark-only by design (matching the web dashboard). Dynamic color is
 * intentionally not used so the violet brand accent is consistent on every device.
 */
private val PortfolioDarkColors = darkColorScheme(
    primary = Violet400,
    onPrimary = Violet950,
    primaryContainer = Violet800,
    onPrimaryContainer = Violet100,
    inversePrimary = Violet700,
    secondary = Cyan400,
    onSecondary = Color(0xFF04232C),
    secondaryContainer = Cyan900,
    onSecondaryContainer = Color(0xFFCFF7FD),
    tertiary = Fuchsia300,
    onTertiary = Color(0xFF3B0A40),
    tertiaryContainer = Fuchsia900,
    onTertiaryContainer = Color(0xFFFCE7FF),
    error = Loss,
    onError = Color(0xFF3A0B0E),
    errorContainer = LossContainer,
    onErrorContainer = Color(0xFFFFDAD8),
    background = Ink950,
    onBackground = TextPrimary,
    surface = Ink900,
    onSurface = TextPrimary,
    surfaceVariant = Ink750,
    onSurfaceVariant = TextSecondary,
    surfaceTint = Violet400,
    inverseSurface = TextPrimary,
    inverseOnSurface = Ink900,
    outline = Ink600,
    outlineVariant = Color(0xFF2B2343),
    scrim = Color(0xFF000000),
    surfaceBright = Ink700,
    surfaceDim = Ink950,
    surfaceContainerLowest = Ink950,
    surfaceContainerLow = Ink850,
    surfaceContainer = Ink800,
    surfaceContainerHigh = Ink750,
    surfaceContainerHighest = Ink700,
)

/** Finance-specific tokens Material 3 doesn't model. */
@Immutable
data class FinanceColors(
    val gain: Color = Gain,
    val gainContainer: Color = GainContainer,
    val loss: Color = Loss,
    val lossContainer: Color = LossContainer,
    val hold: Color = Hold,
    val holdContainer: Color = HoldContainer,
    val warn: Color = Warn,
    val warnContainer: Color = WarnContainer,
    val textDim: Color = TextDim,
    val cardBorder: Color = Violet400.copy(alpha = 0.14f),
    val cardBorderStrong: Color = Violet400.copy(alpha = 0.40f),
    val chart: List<Color> = ChartPalette,
    val heroGradient: Brush = Brush.linearGradient(listOf(Violet900, Color(0xFF1E1038), Ink850)),
    val accentGradient: Brush = Brush.horizontalGradient(listOf(Violet500, Cyan400)),
) {
    fun chartColor(index: Int): Color = chart[index.mod(chart.size)]
    fun pnl(value: Double?): Color = when {
        value == null -> Color.Unspecified
        value >= 0 -> gain
        else -> loss
    }
}

val LocalFinanceColors = staticCompositionLocalOf { FinanceColors() }

private val PortfolioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PortfolioSenseTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFinanceColors provides FinanceColors()) {
        MaterialTheme(
            colorScheme = PortfolioDarkColors,
            typography = PortfolioTypography,
            shapes = PortfolioShapes,
            content = content,
        )
    }
}

/** Convenience accessor: `PortfolioTheme.finance.gain`. */
object PortfolioTheme {
    val finance: FinanceColors
        @Composable get() = LocalFinanceColors.current
}
