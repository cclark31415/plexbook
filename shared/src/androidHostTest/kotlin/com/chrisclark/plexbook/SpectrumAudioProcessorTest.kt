package com.chrisclark.plexbook

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.chrisclark.plexbook.playback.SpectrumAudioProcessor
import com.chrisclark.plexbook.playback.SpectrumDataBus
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@UnstableApi
class SpectrumAudioProcessorTest {

    @AfterTest
    fun tearDown() {
        SpectrumDataBus.clear()
        SpectrumDataBus.setPlaybackSpeed(1.0f)
    }

    @Test
    fun singleAudioBurstPreservesTimeVaryingFrequencyFrames() {
        val sampleRate = 44_100
        val channels = 2
        val halfFrames = sampleRate / 4 // 250 ms each -> 500 ms total burst
        val totalFrames = halfFrames * 2

        val processor = SpectrumAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        SpectrumDataBus.setPlaybackSpeed(1.0f)
        SpectrumDataBus.setPlaying(false)

        // First 250ms: low-mid 300 Hz tone; next 250ms: high 6000 Hz tone, all in one burst
        val buffer = ByteBuffer.allocateDirect(totalFrames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalFrames) {
            val freq = if (i < halfFrames) 300.0 else 6_000.0
            val sample = (sin(2.0 * PI * freq * i / sampleRate) * 24_000.0).toInt().toShort()
            buffer.putShort(sample)
            buffer.putShort(sample)
        }
        buffer.flip()

        processor.queueInput(buffer)

        // First frame should peak in the lower bands (300 Hz)
        SpectrumDataBus.stepFrame()
        val firstBars = SpectrumDataBus.bands.value.bars
        val firstPeakBand = firstBars.indices.maxByOrNull { firstBars[it] } ?: -1

        // Advance ~12 frames (~400ms into the 500ms burst) -> should now peak in the upper bands (6000 Hz)
        repeat(12) {
            SpectrumDataBus.stepFrame()
        }
        val laterBars = SpectrumDataBus.bands.value.bars
        val laterPeakBand = laterBars.indices.maxByOrNull { laterBars[it] } ?: -1

        assertTrue(
            firstPeakBand in 0..12,
            "Expected initial 300 Hz peak in lower bands, got band $firstPeakBand"
        )
        assertTrue(
            laterPeakBand >= 20,
            "Expected later 6000 Hz peak in higher bands from same burst, got band $laterPeakBand"
        )
    }

    @Test
    fun peakMarkerHoldsThenFadesAndDisappears() {
        SpectrumDataBus.clear()
        val impulse = FloatArray(SpectrumDataBus.BAND_COUNT)
        impulse[10] = 0.85f
        SpectrumDataBus.enqueueFrame(impulse)

        // Frame 1: bar and peak marker hit 0.85 with full alpha
        SpectrumDataBus.stepFrame()
        val initial = SpectrumDataBus.bands.value
        assertEquals(0.85f, initial.peaks[10], 0.001f)
        assertEquals(1.0f, initial.peakAlphas[10], 0.001f)

        // During hold window (~5 frames later): bar has decayed, peak marker still holds at 0.85
        repeat(5) { SpectrumDataBus.stepFrame() }
        val held = SpectrumDataBus.bands.value
        assertTrue(held.bars[10] < 0.4f, "Expected bar to decay below 0.4, got ${held.bars[10]}")
        assertEquals(0.85f, held.peaks[10], 0.001f)
        assertEquals(1.0f, held.peakAlphas[10], 0.001f)

        // After hold expires + fade ticks (~40 frames total): peak marker fades out completely
        repeat(40) { SpectrumDataBus.stepFrame() }
        val faded = SpectrumDataBus.bands.value
        assertEquals(0f, faded.peakAlphas[10], 0.001f)
    }
}
