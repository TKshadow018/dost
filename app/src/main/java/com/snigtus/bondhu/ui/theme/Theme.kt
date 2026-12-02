package com.snigtus.dost.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalDostThemePreset = staticCompositionLocalOf { DostThemePreset.MESSENGER }

@Composable
fun DostTheme(
    preset: DostThemePreset = DostThemePreset.MESSENGER,
    content: @Composable () -> Unit
) {
    val palette = preset.palette
    val colorScheme = if (preset == DostThemePreset.PURE_BLACK) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            onSecondary = palette.onSecondary,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.onSecondaryContainer,
            tertiary = palette.tertiary,
            onTertiary = palette.onTertiary,
            tertiaryContainer = palette.tertiaryContainer,
            onTertiaryContainer = palette.onTertiaryContainer,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.surface,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = palette.outline,
            outlineVariant = palette.outlineVariant,
            error = palette.error
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            onSecondary = palette.onSecondary,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.onSecondaryContainer,
            tertiary = palette.tertiary,
            onTertiary = palette.onTertiary,
            tertiaryContainer = palette.tertiaryContainer,
            onTertiaryContainer = palette.onTertiaryContainer,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.surface,
            onSurface = palette.onSurface,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.onSurfaceVariant,
            outline = palette.outline,
            outlineVariant = palette.outlineVariant,
            error = palette.error
        )
    }
    CompositionLocalProvider(LocalDostThemePreset provides preset) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = themeShapes(preset.cornerRadiusDp),
            typography = Typography,
            content = content
        )
    }
}

private fun themeShapes(cornerRadiusDp: Int): Shapes = Shapes(
    extraSmall = RoundedCornerShape((cornerRadiusDp / 3).dp),
    small = RoundedCornerShape((cornerRadiusDp * 2 / 3).dp),
    medium = RoundedCornerShape(cornerRadiusDp.dp),
    large = RoundedCornerShape((cornerRadiusDp + 4).dp),
    extraLarge = RoundedCornerShape((cornerRadiusDp + 8).dp)
)