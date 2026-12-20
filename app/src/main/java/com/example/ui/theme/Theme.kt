package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VibeDarkColorScheme = darkColorScheme(
    primary = VermilionCoral,
    onPrimary = Color.White,
    primaryContainer = VermilionDeep,
    onPrimaryContainer = VermilionSoft,
    secondary = AmberGold,
    onSecondary = Color(0xFF1A1000),
    secondaryContainer = AmberDeep,
    onSecondaryContainer = AmberSoft,
    tertiary = TealSignal,
    onTertiary = Color(0xFF002116),
    tertiaryContainer = TealDeep,
    onTertiaryContainer = TealSignal,
    background = ObsidianVoid,
    onBackground = IvoryInk,
    surface = ObsidianSurface,
    onSurface = IvoryInk,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = MistInk,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHigh,
    surfaceContainerHighest = Color(0xFF2D3244),
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF232736),
    error = ErrorCrimson,
    onError = Color.White,
)

val VibeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VibeTVTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VibeDarkColorScheme,
        typography = VibeTypography,
        shapes = VibeShapes,
        content = content,
    )
}
