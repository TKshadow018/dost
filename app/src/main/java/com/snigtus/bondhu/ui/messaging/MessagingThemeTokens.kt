package com.snigtus.dost.ui.messaging

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.snigtus.dost.ui.theme.DostThemePreset

internal data class MessagingThemeTokens(
    val conversationBackground: Color,
    val incomingBubble: Color,
    val incomingContent: Color,
    val outgoingBubble: Color,
    val outgoingContent: Color,
    val composerBackground: Color,
    val composerFieldBackground: Color,
    val rowAvatarSizeDp: Int,
    val rowVerticalPaddingDp: Int,
    val composerFieldRadiusDp: Int
)

internal fun messagingThemeTokens(preset: DostThemePreset): MessagingThemeTokens = when (preset) {
    DostThemePreset.MESSENGER -> MessagingThemeTokens(
        conversationBackground = Color.White,
        incomingBubble = Color(0xFFF0F0F0),
        incomingContent = Color(0xFF050505),
        outgoingBubble = Color(0xFF0084FF),
        outgoingContent = Color.White,
        composerBackground = Color.White,
        composerFieldBackground = Color(0xFFF0F2F5),
        rowAvatarSizeDp = 54,
        rowVerticalPaddingDp = 12,
        composerFieldRadiusDp = 24
    )
    DostThemePreset.VIBER -> MessagingThemeTokens(
        conversationBackground = Color(0xFFF8F7FA),
        incomingBubble = Color(0xFFF1F0F5),
        incomingContent = Color(0xFF202124),
        outgoingBubble = Color(0xFF7360F2),
        outgoingContent = Color.White,
        composerBackground = Color.White,
        composerFieldBackground = Color(0xFFF1F0F5),
        rowAvatarSizeDp = 52,
        rowVerticalPaddingDp = 11,
        composerFieldRadiusDp = 22
    )
    DostThemePreset.WHATSAPP -> MessagingThemeTokens(
        conversationBackground = Color(0xFFEFEAE2),
        incomingBubble = Color.White,
        incomingContent = Color(0xFF111B21),
        outgoingBubble = Color(0xFFD9FDD3),
        outgoingContent = Color(0xFF111B21),
        composerBackground = Color(0xFFF7F8F9),
        composerFieldBackground = Color.White,
        rowAvatarSizeDp = 52,
        rowVerticalPaddingDp = 10,
        composerFieldRadiusDp = 22
    )
    DostThemePreset.PURE_BLACK -> MessagingThemeTokens(
        conversationBackground = Color.Black,
        incomingBubble = Color(0xFF1B1B1B),
        incomingContent = Color(0xFFF5F5F5),
        outgoingBubble = Color(0xFF282828),
        outgoingContent = Color.White,
        composerBackground = Color(0xFF050505),
        composerFieldBackground = Color(0xFF1B1B1B),
        rowAvatarSizeDp = 46,
        rowVerticalPaddingDp = 10,
        composerFieldRadiusDp = 16
    )
    DostThemePreset.APPLE_MESSAGES -> MessagingThemeTokens(
        conversationBackground = Color(0xFFF2F2F7),
        incomingBubble = Color(0xFFE5E5EA),
        incomingContent = Color(0xFF000000),
        outgoingBubble = Color(0xFF007AFF),
        outgoingContent = Color.White,
        composerBackground = Color(0xFFF2F2F7),
        composerFieldBackground = Color.White,
        rowAvatarSizeDp = 52,
        rowVerticalPaddingDp = 11,
        composerFieldRadiusDp = 22
    )
}

internal fun messageBubbleShape(preset: DostThemePreset, outgoing: Boolean): Shape {
    val tailCorner = when (preset) {
        DostThemePreset.MESSENGER -> 5.dp
        DostThemePreset.VIBER -> 5.dp
        DostThemePreset.WHATSAPP -> 5.dp
        DostThemePreset.PURE_BLACK -> 10.dp
        DostThemePreset.APPLE_MESSAGES -> 5.dp
    }
    val corner = when (preset) {
        DostThemePreset.MESSENGER -> 19.dp
        DostThemePreset.VIBER -> 17.dp
        DostThemePreset.WHATSAPP -> 9.dp
        DostThemePreset.PURE_BLACK -> 12.dp
        DostThemePreset.APPLE_MESSAGES -> 21.dp
    }
    return RoundedCornerShape(
        topStart = corner,
        topEnd = corner,
        bottomEnd = if (outgoing) tailCorner else corner,
        bottomStart = if (outgoing) corner else tailCorner
    )
}
