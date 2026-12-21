package com.chrisclark.plexbook.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object SpectrumDataBus {
    const val BAND_COUNT = 32
    private val _bands = MutableStateFlow(FloatArray(BAND_COUNT))
    val bands: StateFlow<FloatArray> = _bands.asStateFlow()

    fun publish(newBands: FloatArray) {
        _bands.value = newBands
    }

    fun clear() {
        _bands.value = FloatArray(BAND_COUNT)
    }
}

/**
 * Hardware-pipeline PCM audio processor intercepting 16-bit PCM directly inside ExoPlayer
 * without requiring RECORD_AUDIO permission. Computes a 32-band FFT spectrum with
 * power-curve scaling (`pow(amp * 1.8, 0.7)`) and exponential peak decay (`0.82`).
 */
@OptIn(UnstableApi::class)
class SpectrumAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val FFT_SIZE = 512
        private const val BAND_COUNT = SpectrumDataBus.BAND_COUNT
        private const val PEAK_DECAY = 0.82f
        private const val AMPLITUDE_GAIN = 1.8
        private const val POWER_EXPONENT = 0.7
    }

    private val sampleBuffer = FloatArray(FFT_SIZE)
    private var sampleWritePos = 0

    private val real = DoubleArray(FFT_SIZE)
    private val imag = DoubleArray(FFT_SIZE)
    private val hannWindow = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
    }
    private val smoothedBands = FloatArray(BAND_COUNT)
    private var lastPublishNs = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        val channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channelCount * 2

        // Pass-through copy to output buffer
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()

        // Tap PCM samples for spectrum analysis without mutating audio stream
        val duplicate = inputBuffer.duplicate()
        duplicate.position(startPos)
        duplicate.order(inputBuffer.order())

        val frameCount = remaining / frameBytes
        for (f in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until channelCount) {
                sum += duplicate.short / 32768f
            }
            sampleBuffer[sampleWritePos++] = sum / channelCount
            if (sampleWritePos >= FFT_SIZE) {
                sampleWritePos = 0
                val nowNs = System.nanoTime()
                // Cap updates to ~60 Hz
                if (nowNs - lastPublishNs >= 16_000_000L) {
                    lastPublishNs = nowNs
                    computeAndPublishSpectrum()
                }
            }
        }
    }

    override fun onFlush() {
        sampleWritePos = 0
        smoothedBands.fill(0f)
        SpectrumDataBus.clear()
    }

    override fun onReset() {
        sampleWritePos = 0
        smoothedBands.fill(0f)
        SpectrumDataBus.clear()
    }

    private fun computeAndPublishSpectrum() {
        for (i in 0 until FFT_SIZE) {
            real[i] = sampleBuffer[i].toDouble() * hannWindow[i]
            imag[i] = 0.0
        }
        fftInPlace(real, imag)

        val halfN = FFT_SIZE / 2
        val minBin = 1.0
        val maxBin = (halfN - 1).toDouble()
        val logRatio = ln(maxBin / minBin)

        val nextBands = FloatArray(BAND_COUNT)
        for (band in 0 until BAND_COUNT) {
            val lowFrac = band.toDouble() / BAND_COUNT
            val highFrac = (band + 1).toDouble() / BAND_COUNT
            val binStart = (minBin * kotlin.math.exp(logRatio * lowFrac)).toInt().coerceIn(1, halfN - 1)
            val binEnd = (minBin * kotlin.math.exp(logRatio * highFrac)).toInt().coerceIn(binStart, halfN - 1)

            var peakMag = 0.0
            for (bin in binStart..binEnd) {
                val mag = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / (FFT_SIZE / 2.0)
                if (mag > peakMag) peakMag = mag
            }

            val scaled = (peakMag * AMPLITUDE_GAIN).coerceAtLeast(0.0).pow(POWER_EXPONENT).toFloat()
                .coerceIn(0f, 1f)
            val decayed = smoothedBands[band] * PEAK_DECAY
            val value = if (scaled > decayed) scaled else decayed
            smoothedBands[band] = value
            nextBands[band] = value
        }

        SpectrumDataBus.publish(nextBands)
    }

    private fun fftInPlace(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angleStep = -2.0 * PI / len
            val wLenRe = cos(angleStep)
            val wLenIm = sin(angleStep)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until halfLen) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + halfLen] * wRe - im[i + k + halfLen] * wIm
                    val vIm = re[i + k + halfLen] * wIm + im[i + k + halfLen] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + halfLen] = uRe - vRe
                    im[i + k + halfLen] = uIm - vIm

                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    val nextWIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                    wIm = nextWIm
                }
                i += len
            }
            len = len shl 1
        }
    }
}
