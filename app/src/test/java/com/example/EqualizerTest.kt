package com.example

import com.example.pulse.playback.equalizer.EqualizerAudioProcessor
import com.example.pulse.playback.equalizer.EqualizerDefaults
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EqualizerTest {

    @Test
    fun equalizerPresets_haveValidBandsAndDescriptions() {
        val presets = EqualizerDefaults.PRESETS
        assertTrue(presets.isNotEmpty())

        val flatPreset = presets.find { it.id == "flat" }
        assertNotNull(flatPreset)
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), flatPreset?.gainsDb)

        val bassBoostPreset = presets.find { it.id == "bass_boost" }
        assertNotNull(bassBoostPreset)
        assertTrue((bassBoostPreset?.bassBoost ?: 0f) > 0.5f)

        val acousticPreset = presets.find { it.id == "acoustic" }
        assertNotNull(acousticPreset)

        val vocalPreset = presets.find { it.id == "vocal" }
        assertNotNull(vocalPreset)

        for (preset in presets) {
            assertEquals(5, preset.gainsDb.size)
            assertTrue(preset.name.isNotBlank())
            assertTrue(preset.description.isNotBlank())
            for (gain in preset.gainsDb) {
                assertTrue(gain in -12f..12f)
            }
        }
    }

    @Test
    fun equalizerAudioProcessor_processesBufferWithoutCrashing() {
        val processor = EqualizerAudioProcessor()
        processor.setEqualizerEnabled(true)
        processor.setBandGain(0, 6f)
        processor.setBassBoost(0.7f)
        processor.setVirtualizer(0.3f)

        val format = androidx.media3.common.audio.AudioProcessor.AudioFormat(
            44100,
            2,
            androidx.media3.common.C.ENCODING_PCM_16BIT
        )
        val outputFormat = processor.configure(format)
        assertEquals(format.sampleRate, outputFormat.sampleRate)
        assertEquals(format.channelCount, outputFormat.channelCount)

        // Create a test input buffer containing 16-bit PCM stereo audio
        val sampleCount = 256
        val byteBuffer = ByteBuffer.allocateDirect(sampleCount * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount * 2) {
            byteBuffer.putShort((Math.sin(i * 0.1) * 15000).toInt().toShort())
        }
        byteBuffer.flip()

        processor.queueInput(byteBuffer)
        val outputBuffer = processor.getOutput()
        assertNotNull(outputBuffer)
        assertTrue(outputBuffer.remaining() > 0)
    }
}
