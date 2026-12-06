package com.snigtus.dost

import androidx.compose.ui.graphics.Color
import com.snigtus.dost.ui.theme.DostThemePreset

internal data class PostsThemeTokens(
    val pageBackground: Color,
    val headerBackground: Color,
    val headerContent: Color,
    val cardBackground: Color,
    val cardBorder: Color?,
    val cardElevationDp: Int,
    val cardCornerDp: Int,
    val accent: Color,
    val onAccent: Color,
    val actionBackground: Color,
    val actionContent: Color,
    val link: Color,
    val secondaryText: Color,
    val selectedFilterBackground: Color,
    val selectedFilterContent: Color,
    val mutedSurface: Color
)

internal fun postsThemeTokens(preset: DostThemePreset): PostsThemeTokens = when (preset) {
    DostThemePreset.MESSENGER -> PostsThemeTokens(
        pageBackground = Color(0xFFF0F2F5),
        headerBackground = Color.White,
        headerContent = Color(0xFF050505),
        cardBackground = Color.White,
        cardBorder = null,
        cardElevationDp = 2,
        cardCornerDp = 20,
        accent = Color(0xFF0063C7),
        onAccent = Color.White,
        actionBackground = Color(0xFFE7F3FF),
        actionContent = Color(0xFF092A4A),
        link = Color(0xFF0063C7),
        secondaryText = Color(0xFF65676B),
        selectedFilterBackground = Color(0xFFE7F3FF),
        selectedFilterContent = Color(0xFF092A4A),
        mutedSurface = Color(0xFFF0F2F5)
    )
    DostThemePreset.VIBER -> PostsThemeTokens(
        pageBackground = Color(0xFFF8F7FA),
        headerBackground = Color(0xFFF8F7FA),
        headerContent = Color(0xFF202124),
        cardBackground = Color.White,
        cardBorder = Color(0xFFE1DFE7),
        cardElevationDp = 0,
        cardCornerDp = 18,
        accent = Color(0xFF5C4EBA),
        onAccent = Color.White,
        actionBackground = Color(0xFFE7E3FF),
        actionContent = Color(0xFF281A71),
        link = Color(0xFF5C4EBA),
        secondaryText = Color(0xFF5F5B69),
        selectedFilterBackground = Color(0xFFE7E3FF),
        selectedFilterContent = Color(0xFF281A71),
        mutedSurface = Color(0xFFF1F0F5)
    )
    DostThemePreset.WHATSAPP -> PostsThemeTokens(
        pageBackground = Color(0xFFEFEAE2),
        headerBackground = Color(0xFF075E54),
        headerContent = Color.White,
        cardBackground = Color.White,
        cardBorder = Color(0xFFD8D4CC),
        cardElevationDp = 0,
        cardCornerDp = 10,
        accent = Color(0xFF075E54),
        onAccent = Color.White,
        actionBackground = Color(0xFFD9FDD3),
        actionContent = Color(0xFF064B3A),
        link = Color(0xFF075E54),
        secondaryText = Color(0xFF56666F),
        selectedFilterBackground = Color(0xFFD9FDD3),
        selectedFilterContent = Color(0xFF064B3A),
        mutedSurface = Color(0xFFF7F8F9)
    )
    DostThemePreset.PURE_BLACK -> PostsThemeTokens(
        pageBackground = Color.Black,
        headerBackground = Color(0xFF050505),
        headerContent = Color.White,
        cardBackground = Color(0xFF101010),
        cardBorder = Color(0xFF404040),
        cardElevationDp = 0,
        cardCornerDp = 8,
        accent = Color.White,
        onAccent = Color.Black,
        actionBackground = Color(0xFF282828),
        actionContent = Color.White,
        link = Color(0xFFB8D7FF),
        secondaryText = Color(0xFFD0D0D0),
        selectedFilterBackground = Color(0xFF282828),
        selectedFilterContent = Color.White,
        mutedSurface = Color(0xFF1B1B1B)
    )
    DostThemePreset.APPLE_MESSAGES -> PostsThemeTokens(
        pageBackground = Color(0xFFF2F2F7),
        headerBackground = Color(0xFFF2F2F7),
        headerContent = Color(0xFF000000),
        cardBackground = Color.White,
        cardBorder = Color(0xFFD1D1D6),
        cardElevationDp = 1,
        cardCornerDp = 22,
        accent = Color(0xFF0063CE),
        onAccent = Color.White,
        actionBackground = Color(0xFFE5E5EA),
        actionContent = Color(0xFF1C1C1E),
        link = Color(0xFF0063CE),
        secondaryText = Color(0xFF636366),
        selectedFilterBackground = Color(0xFFE5E5EA),
        selectedFilterContent = Color(0xFF1C1C1E),
        mutedSurface = Color(0xFFF2F2F7)
    )
}
