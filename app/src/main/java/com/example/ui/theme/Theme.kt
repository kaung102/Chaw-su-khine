package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RecapDarkColorScheme = darkColorScheme(
    primary = EmberRed,
    onPrimary = TextPrimary,
    primaryContainer = EmberSoft,
    onPrimaryContainer = EmberRed,
    secondary = EmberDeep,
    onSecondary = TextPrimary,
    secondaryContainer = CardSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = SuccessGreen,
    onTertiary = ObsidianBg,
    tertiaryContainer = SuccessGreenBg,
    onTertiaryContainer = SuccessGreen,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = CardSurface,
    onSurface = TextPrimary,
    surfaceVariant = CardSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = SubtleBorder,
    outlineVariant = SubtleBorderStrong,
    error = ErrorCrimson,
    onError = TextPrimary,
    errorContainer = ErrorCrimsonBg,
    onErrorContainer = ErrorCrimson,
)

private val RecapShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RecapStudioTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = RecapDarkColorScheme,
        typography = RecapTypography,
        shapes = RecapShapes,
        content = content,
    )
}
