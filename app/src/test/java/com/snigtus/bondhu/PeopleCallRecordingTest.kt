package com.snigtus.dost

import android.media.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleCallRecordingTest {
    @Test
    fun recordingRequiresPremiumAndBothContactAndCallConsent() {
        assertTrue(canRequestCallRecording(isPremium = true, contactConsent = true, callConsent = true))
        assertFalse(canRequestCallRecording(isPremium = false, contactConsent = true, callConsent = true))
        assertFalse(canRequestCallRecording(isPremium = true, contactConsent = false, callConsent = true))
        assertFalse(canRequestCallRecording(isPremium = true, contactConsent = true, callConsent = false))
    }

    @Test
    fun downsamplingConvertsMonoPcmToEightKilohertz() {
        val samples = pcm16(100, 200, 300, 400)

        val output = downsampleAudioToMono8k(
            data = samples,
            audioFormat = AudioFormat.ENCODING_PCM_16BIT,
            channelCount = 1,
            sampleRate = 16_000
        )

        assertArrayEquals(pcm16(100, 300), output)
    }

    @Test
    fun downsamplingMixesStereoChannelsToMono() {
        val samples = pcm16(1_000, -1_000, 500, 1_500)

        val output = downsampleAudioToMono8k(
            data = samples,
            audioFormat = AudioFormat.ENCODING_PCM_16BIT,
            channelCount = 2,
            sampleRate = CALL_RECORDING_SAMPLE_RATE
        )

        assertArrayEquals(pcm16(0, 1_000), output)
        assertEquals(2, output.size / 2)
    }

    private fun pcm16(vararg values: Int): ByteArray =
        ByteBuffer.allocate(values.size * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply { values.forEach { putShort(it.toShort()) } }
            .array()
}
