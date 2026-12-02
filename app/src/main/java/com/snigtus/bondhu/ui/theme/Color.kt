package com.snigtus.dost.ui.theme

import androidx.compose.ui.graphics.Color

data class DostThemePalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val error: Color = Color(0xFFB3261E),
    val tertiary: Color = secondary,
    val onTertiary: Color = onSecondary,
    val tertiaryContainer: Color = secondaryContainer,
    val onTertiaryContainer: Color = onSecondaryContainer
)

enum class DostThemePreset(
    val storageKey: String,
    val cornerRadiusDp: Int,
    val palette: DostThemePalette
) {
    MESSENGER(
        "messenger",
        20,
        DostThemePalette(
            primary = Color(0xFF0084FF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE7F3FF),
            onPrimaryContainer = Color(0xFF092A4A),
            secondary = Color(0xFF1877F2),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE4E6EB),
            onSecondaryContainer = Color(0xFF1C1E21),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF050505),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF050505),
            surfaceVariant = Color(0xFFF0F2F5),
            onSurfaceVariant = Color(0xFF65676B),
            outline = Color(0xFFBCC0C4),
            outlineVariant = Color(0xFFDADDE1)
        )
    ),
    VIBER(
        "viber",
        18,
        DostThemePalette(
            primary = Color(0xFF7360F2),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE7E3FF),
            onPrimaryContainer = Color(0xFF281A71),
            secondary = Color(0xFF665CAC),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFECEAF8),
            onSecondaryContainer = Color(0xFF29243F),
            background = Color(0xFFF8F7FA),
            onBackground = Color(0xFF202124),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF202124),
            surfaceVariant = Color(0xFFF1F0F5),
            onSurfaceVariant = Color(0xFF66636F),
            outline = Color(0xFFAAA7B3),
            outlineVariant = Color(0xFFE1DFE7)
        )
    ),
    WHATSAPP(
        "whatsapp",
        10,
        DostThemePalette(
            primary = Color(0xFF008069),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD9FDD3),
            onPrimaryContainer = Color(0xFF111B21),
            secondary = Color(0xFF25D366),
            onSecondary = Color(0xFF003B24),
            secondaryContainer = Color(0xFFE7F8E8),
            onSecondaryContainer = Color(0xFF111B21),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF111B21),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF111B21),
            surfaceVariant = Color(0xFFF0F2F5),
            onSurfaceVariant = Color(0xFF667781),
            outline = Color(0xFF8696A0),
            outlineVariant = Color(0xFFD1D7DB)
        )
    ),
    PURE_BLACK(
        "pure_black",
        8,
        DostThemePalette(
            primary = Color(0xFFF5F5F5),
            onPrimary = Color(0xFF000000),
            primaryContainer = Color(0xFF282828),
            onPrimaryContainer = Color(0xFFF5F5F5),
            secondary = Color(0xFFBDBDBD),
            onSecondary = Color(0xFF111111),
            secondaryContainer = Color(0xFF1B1B1B),
            onSecondaryContainer = Color(0xFFE0E0E0),
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF050505),
            onSurface = Color(0xFFF5F5F5),
            surfaceVariant = Color(0xFF111111),
            onSurfaceVariant = Color(0xFFD0D0D0),
            outline = Color(0xFF858585),
            outlineVariant = Color(0xFF303030),
            error = Color(0xFFFFB4AB)
        )
    ),
    APPLE_MESSAGES(
        "apple_messages",
        22,
        DostThemePalette(
            primary = Color(0xFF007AFF),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE5E5EA),
            onPrimaryContainer = Color(0xFF1C1C1E),
            secondary = Color(0xFF34C759),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE5E5EA),
            onSecondaryContainer = Color(0xFF1C1C1E),
            background = Color(0xFFF2F2F7),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF000000),
            surfaceVariant = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0xFF636366),
            outline = Color(0xFF8E8E93),
            outlineVariant = Color(0xFFD1D1D6)
        )
    );

    companion object {
        fun fromStorage(value: String?): DostThemePreset =
            entries.firstOrNull { it.storageKey == value } ?: MESSENGER
    }
}
