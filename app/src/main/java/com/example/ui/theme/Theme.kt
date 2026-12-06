package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val JackRipperColorScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = CrimsonDark,
    onPrimaryContainer = TextPrimary,
    secondary = MoltenGold,
    onSecondary = ObsidianBg,
    secondaryContainer = PanelElevated,
    onSecondaryContainer = MoltenGold,
    tertiary = ElectricCyan,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = PanelDark,
    onSurface = TextPrimary,
    surfaceVariant = PanelElevated,
    onSurfaceVariant = TextSecondary,
    outline = PanelBorder,
    outlineVariant = TextMuted,
    error = StatusInvalid,
    onError = Color.White
)

private val JackRipperShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun JackRipperTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JackRipperColorScheme,
        typography = JackRipperTypography,
        shapes = JackRipperShapes,
        content = content
    )
}
