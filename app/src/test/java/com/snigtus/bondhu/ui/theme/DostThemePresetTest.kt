package com.snigtus.dost.ui.theme

import com.snigtus.dost.ui.messaging.messageBubbleShape
import com.snigtus.dost.ui.messaging.messagingThemeTokens
import org.junit.Assert.assertEquals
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
}
