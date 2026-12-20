package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ClipFastDarkColorScheme = darkColorScheme(
    primary = ElectricLime,
    onPrimary = OnElectric,
    primaryContainer = ElectricLimeContainer,
    onPrimaryContainer = ElectricLime,
    secondary = ElectricCyan,
    onSecondary = OnElectric,
    secondaryContainer = ElectricCyanContainer,
    onSecondaryContainer = ElectricCyan,
    tertiary = CoralPeak,
    onTertiary = TextPrimary,
    tertiaryContainer = CoralContainer,
    onTertiaryContainer = CoralPeak,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CarbonSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianDeep,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = SlateElevated,
    surfaceContainerHigh = SlateHigh,
    surfaceContainerHighest = BorderSubtle,
    outline = BorderSubtle,
    outlineVariant = BorderBright,
    error = CoralPeak,
    onError = TextPrimary,
    errorContainer = CoralContainer,
    onErrorContainer = CoralPeak
)

val ClipFastShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ClipFastTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ClipFastDarkColorScheme,
        typography = ClipFastTypography,
        shapes = ClipFastShapes,
        content = content
    )
}
