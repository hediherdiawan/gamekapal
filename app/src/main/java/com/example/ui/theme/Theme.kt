package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SkyshiftColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = SkyDeep,
    primaryContainer = SkyPanelElevated,
    onPrimaryContainer = CyanElectric,
    secondary = GoldSolar,
    onSecondary = SkyDeep,
    secondaryContainer = SkyPanelElevated,
    onSecondaryContainer = GoldSolar,
    tertiary = VioletAnomaly,
    onTertiary = SkyDeep,
    background = SkyDeep,
    onBackground = NeutralText,
    surface = SkyPanel,
    onSurface = NeutralText,
    surfaceVariant = SkyPanelElevated,
    onSurfaceVariant = MutedText,
    outline = SkyBorder,
    error = DangerRed,
    onError = NeutralText
)

private val SkyshiftShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun SkyshiftArenaTheme(
    compactMode: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SkyshiftColorScheme,
        typography = if (compactMode) SkyshiftCompactTypography else SkyshiftTypography,
        shapes = SkyshiftShapes,
        content = content
    )
}
