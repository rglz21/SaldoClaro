package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SemanticFinanceColors(
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val transfer: Color,
    val transferContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val goldAccent: Color,
    val interactiveBorder: Color,
    val activeBorder: Color,
    val subtleBorder: Color,
    val elevatedSurface: Color,
    val raisedSurface: Color,
) {
    val neutral: Color get() = transfer

    fun amountColor(value: Double): Color = when {
        value > 0.004 -> income
        value < -0.004 -> expense
        else -> transfer
    }
}

private val MonochromeDarkSemanticColors = SemanticFinanceColors(
    income = AmountPositiveGreen,
    incomeContainer = DarkAmountPillSurface,
    expense = AmountNegativeRed,
    expenseContainer = DarkAmountPillSurface,
    transfer = AmountNeutralBlue,
    transferContainer = DarkAmountPillSurface,
    warning = AmountNeutralBlue,
    warningContainer = DarkAmountPillSurface,
    heroStart = Color(0xFF23232C),
    heroEnd = Color(0xFF101015),
    goldAccent = AmountPositiveGreen,
    interactiveBorder = InteractiveSurfaceBorder,
    activeBorder = SelectedHighlightBorder,
    subtleBorder = SubtleCardBorder,
    elevatedSurface = GraphiteElevatedSurface,
    raisedSurface = SlateRaisedSurface,
)

val LocalFinanceColors = staticCompositionLocalOf { MonochromeDarkSemanticColors }

private val MonochromeDarkColorScheme = darkColorScheme(
    primary = CrispWhite,
    onPrimary = PureBlack,
    primaryContainer = SlateRaisedSurface,
    onPrimaryContainer = CrispWhite,
    secondary = SoftWhite,
    onSecondary = PureBlack,
    secondaryContainer = GraphiteElevatedSurface,
    onSecondaryContainer = CrispWhite,
    tertiary = MutedSilver,
    onTertiary = PureBlack,
    tertiaryContainer = GraphiteElevatedSurface,
    onTertiaryContainer = SoftWhite,
    error = AmountNegativeRed,
    onError = CrispWhite,
    errorContainer = DarkDestructiveContainer,
    onErrorContainer = LightDestructiveText,
    background = PureBlack,
    onBackground = CrispWhite,
    surface = CharcoalCardSurface,
    onSurface = CrispWhite,
    surfaceVariant = GraphiteElevatedSurface,
    onSurfaceVariant = MutedSilver,
    surfaceContainerLowest = PureBlack,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = CharcoalCardSurface,
    surfaceContainerHigh = GraphiteElevatedSurface,
    surfaceContainerHighest = SlateRaisedSurface,
    outline = StrongButtonBorder,
    outlineVariant = SubtleCardBorder,
)

val SaldoClaroShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SaldoClaroTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalFinanceColors provides MonochromeDarkSemanticColors) {
        MaterialTheme(
            colorScheme = MonochromeDarkColorScheme,
            typography = SaldoClaroTypography,
            shapes = SaldoClaroShapes,
            content = content,
        )
    }
}
