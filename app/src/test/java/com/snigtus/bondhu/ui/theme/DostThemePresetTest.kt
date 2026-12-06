package com.snigtus.dost.ui.theme

import androidx.compose.ui.graphics.Color
import com.snigtus.dost.postsThemeTokens
import com.snigtus.dost.ui.messaging.messageBubbleShape
import com.snigtus.dost.ui.messaging.messagingThemeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DostThemePresetTest {
    @Test
    fun storedThemeKeysRoundTrip() {
        DostThemePreset.entries.forEach { preset ->
            assertEquals(preset, DostThemePreset.fromStorage(preset.storageKey))
        }
    }

    @Test
    fun missingOrUnknownThemeDefaultsToMessenger() {
        assertEquals(DostThemePreset.MESSENGER, DostThemePreset.fromStorage(null))
        assertEquals(DostThemePreset.MESSENGER, DostThemePreset.fromStorage("unknown"))
    }

    @Test
    fun eachPresetHasItsOwnConversationStyle() {
        val presets = DostThemePreset.entries

        assertEquals(
            presets.size,
            presets.map { messagingThemeTokens(it).conversationBackground }.toSet().size
        )
        assertEquals(
            presets.size,
            presets.map { messageBubbleShape(it, outgoing = true) }.toSet().size
        )
    }

    @Test
    fun postsPresetsHaveDistinctSurfacesAndAccessibleTextColors() {
        val tokens = DostThemePreset.entries.map(::postsThemeTokens)

        assertEquals(tokens.size, tokens.map { it.pageBackground }.toSet().size)
        assertEquals(tokens.size, tokens.map { it.cardCornerDp }.toSet().size)
        tokens.forEachIndexed { index, theme ->
            val preset = DostThemePreset.entries[index]
            assertTrueContrast("$preset action text", theme.onAccent, theme.accent)
            assertTrueContrast("$preset link", theme.link, theme.cardBackground)
            assertTrueContrast("$preset metadata", theme.secondaryText, theme.pageBackground)
            assertTrueContrast("$preset action chip", theme.actionContent, theme.actionBackground)
        }
    }

    private fun assertTrueContrast(label: String, foreground: Color, background: Color) {
        val foregroundLuminance = foreground.luminanceForTest()
        val backgroundLuminance = background.luminanceForTest()
        val lighter = maxOf(foregroundLuminance, backgroundLuminance)
        val darker = minOf(foregroundLuminance, backgroundLuminance)
        assertTrue(
            "$label contrast is below 4.5:1",
            (lighter + 0.05) / (darker + 0.05) >= 4.5
        )
    }

    private fun Color.luminanceForTest(): Double {
        fun linear(value: Float): Double {
            val channel = value.toDouble()
            return if (channel <= 0.04045) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
    }
}
