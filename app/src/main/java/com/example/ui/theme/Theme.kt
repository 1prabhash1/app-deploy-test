package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StardiveDarkColorScheme = darkColorScheme(
    primary = HorizonCyan,
    onPrimary = Obsidian,
    primaryContainer = HorizonCyanDim,
    onPrimaryContainer = StarlightWhite,
    secondary = AuroraIndigo,
    onSecondary = Obsidian,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = StarlightWhite,
    tertiary = SignalEmerald,
    onTertiary = Obsidian,
    background = Obsidian,
    onBackground = StarlightWhite,
    surface = DeepSpace,
    onSurface = StarlightWhite,
    surfaceVariant = SurfaceSlate,
    onSurfaceVariant = StarlightMuted,
    surfaceContainerLowest = Obsidian,
    surfaceContainerLow = DeepSpace,
    surfaceContainer = SurfaceSlate,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceHighest,
    outline = BorderSubtle,
    outlineVariant = BorderSubtle.copy(alpha = 0.55f),
    error = SignalCrimson,
    onError = StarlightWhite,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimson,
)

private val StardiveShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StardiveTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = StardiveDarkColorScheme,
        typography = StardiveTypography,
        shapes = StardiveShapes,
        content = content,
    )
}
