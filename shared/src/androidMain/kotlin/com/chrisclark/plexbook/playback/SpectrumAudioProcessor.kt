package com.chrisclark.plexbook.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.chrisclark.plexbook.domain.model.SpectrumSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Buffers audio-time FFT frames from [SpectrumAudioProcessor] and drains them at a steady
 * ~30 Hz cadence with per-band disappearing peak-hold markers so UI bars remain fluid
 * even though ExoPlayer feeds AudioSink in bursts.
 */
object SpectrumDataBus {
    const val BAND_COUNT = 32
    internal const val TARGET_FPS = 30
    private const val TICK_INTERVAL_MS = 33L // ~30 Hz
    private const val BAR_DECAY = 0.78f
    private const val PEAK_HOLD_TICKS = 9 // ~300 ms hold at apex before falling
    private const val PEAK_FALL_INITIAL = 0.006f
    private const val PEAK_FALL_ACCEL = 0.0025f
    private const val PEAK_FALL_MAX_SPEED = 0.05f
    private const val PEAK_ALPHA_DECAY = 0.88f
    private const val MAX_QUEUED_FRAMES = 45 // ~1.5 s cap
    private const val CATCHUP_THRESHOLD = 18 // > ~600 ms backlog -> trim 1 extra frame

    private val lock = Any()
    private val pendingFrames = ArrayDeque<FloatArray>(MAX_QUEUED_FRAMES)
    private val smoothedBands = FloatArray(BAND_COUNT)
    private val peakLevels = FloatArray(BAND_COUNT)
    private val peakHoldTicks = IntArray(BAND_COUNT)
    private val peakFallSpeed = FloatArray(BAND_COUNT)
    private val peakAlphas = FloatArray(BAND_COUNT)
    private var hasNonZeroOutput = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickerJob: Job? = null

    @Volatile
    var playbackSpeed: Float = 1.0f
        private set

    @Volatile
    private var isPlaying: Boolean = false

    private val _bands = MutableStateFlow(SpectrumSnapshot.empty(BAND_COUNT))
    val bands: StateFlow<SpectrumSnapshot> = _bands.asStateFlow()

    fun setPlaybackSpeed(speed: Float) {
        playbackSpeed = speed.coerceIn(0.25f, 4.0f)
    }

    fun setPlaying(playing: Boolean) {
        synchronized(lock) {
            isPlaying = playing
            if (playing) {
                ensureTickerLocked()
            } else {
                tickerJob?.cancel()
                tickerJob = null
                pendingFrames.clear()
                resetLevelsLocked()
                hasNonZeroOutput = false
                _bands.value = SpectrumSnapshot.empty(BAND_COUNT)
            }
        }
    }

    internal fun enqueueFrame(rawBands: FloatArray) {
        synchronized(lock) {
            while (pendingFrames.size >= MAX_QUEUED_FRAMES) {
                pendingFrames.removeFirst()
            }
            pendingFrames.addLast(rawBands)
            if (isPlaying) {
                ensureTickerLocked()
            }
        }
    }

    fun clearQueue() {
        synchronized(lock) {
            pendingFrames.clear()
            resetLevelsLocked()
            if (hasNonZeroOutput) {
                hasNonZeroOutput = false
                _bands.value = SpectrumSnapshot.empty(BAND_COUNT)
            }
        }
    }

    fun clear() {
        setPlaying(false)
    }

    private fun resetLevelsLocked() {
        smoothedBands.fill(0f)
        peakLevels.fill(0f)
        peakHoldTicks.fill(0)
        peakFallSpeed.fill(0f)
        peakAlphas.fill(0f)
    }

    private fun ensureTickerLocked() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive && isPlaying) {
                stepFrame()
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    internal fun stepFrame() {
        val nextPublish: SpectrumSnapshot? = synchronized(lock) {
            if (pendingFrames.size > CATCHUP_THRESHOLD) {
                pendingFrames.removeFirst()
            }
            val rawFrame = if (pendingFrames.isNotEmpty()) pendingFrames.removeFirst() else null

            var anyNonZero = false
            for (b in 0 until BAND_COUNT) {
                val decayed = smoothedBands[b] * BAR_DECAY
                val barValue = if (rawFrame != null) {
                    val target = rawFrame[b]
                    if (target > decayed) target else decayed
                } else {
                    decayed
                }
                val cleanBar = if (barValue < 0.004f) 0f else barValue
                smoothedBands[b] = cleanBar
                if (cleanBar > 0f) anyNonZero = true

                // Update per-band disappearing peak-hold marker
                if (cleanBar >= peakLevels[b] && cleanBar > 0.03f) {
                    peakLevels[b] = cleanBar
                    peakHoldTicks[b] = PEAK_HOLD_TICKS
                    peakFallSpeed[b] = PEAK_FALL_INITIAL
                    peakAlphas[b] = 1f
                } else if (peakAlphas[b] > 0f) {
                    if (peakHoldTicks[b] > 0) {
                        peakHoldTicks[b]--
                    } else {
                        val nextPeak = (peakLevels[b] - peakFallSpeed[b]).coerceAtLeast(0f)
                        peakFallSpeed[b] = (peakFallSpeed[b] + PEAK_FALL_ACCEL).coerceAtMost(PEAK_FALL_MAX_SPEED)
                        val nextAlpha = peakAlphas[b] * PEAK_ALPHA_DECAY
                        if (nextPeak <= cleanBar || nextPeak < 0.02f || nextAlpha < 0.03f) {
                            peakLevels[b] = cleanBar
                            peakAlphas[b] = 0f
                        } else {
                            peakLevels[b] = nextPeak
                            peakAlphas[b] = nextAlpha
                        }
                    }
                }
                if (peakAlphas[b] > 0f) anyNonZero = true
            }

            if (anyNonZero || hasNonZeroOutput) {
                hasNonZeroOutput = anyNonZero
                SpectrumSnapshot(
                    bars = smoothedBands.copyOf(),
                    peaks = peakLevels.copyOf(),
                    peakAlphas = peakAlphas.copyOf()
                )
            } else {
                null
            }
        }

        if (nextPublish != null) {
            _bands.value = nextPublish
        }
    }
}

/**
 * Hardware-pipeline PCM audio processor intercepting 16-bit and float PCM directly inside ExoPlayer
 * without requiring RECORD_AUDIO permission. Computes 32-band FFT frames spaced evenly in audio time
 * (~30 frames per playback second) with perceptual high-frequency tilt and pushes them to
 * [SpectrumDataBus] for smooth real-time display.
 */
@OptIn(UnstableApi::class)
class SpectrumAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val FFT_SIZE = 512
        private const val BAND_COUNT = SpectrumDataBus.BAND_COUNT
        private const val AMPLITUDE_GAIN = 6.2
        private const val POWER_EXPONENT = 0.62
        private const val HIGH_FREQ_TILT = 1.35
    }

    private val sampleBuffer = FloatArray(FFT_SIZE)
    private var sampleWritePos = 0
    private var framesToSkip = 0

    private val real = DoubleArray(FFT_SIZE)
    private val imag = DoubleArray(FFT_SIZE)
    private val hannWindow = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return if (
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        ) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val startPos = inputBuffer.position()
        val endLimit = inputBuffer.limit()
        val channelCount = inputAudioFormat.channelCount.coerceAtLeast(1)
        val isFloatPcm = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloatPcm) 4 else 2
        val frameBytes = channelCount * bytesPerSample
        val sampleRate = inputAudioFormat.sampleRate.takeIf { it > 0 } ?: 44_100

        // Pass-through copy to output buffer
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()

        // Tap PCM samples for audio-time FFT analysis without mutating audio stream
        val duplicate = inputBuffer.duplicate()
        duplicate.position(startPos)
        duplicate.limit(endLimit)
        duplicate.order(inputBuffer.order())

        val frameCount = remaining / frameBytes
        var frameIdx = 0
        while (frameIdx < frameCount) {
            if (framesToSkip > 0) {
                val skipNow = minOf(framesToSkip, frameCount - frameIdx)
                framesToSkip -= skipNow
                frameIdx += skipNow
                duplicate.position(duplicate.position() + skipNow * frameBytes)
                continue
            }

            val needed = FFT_SIZE - sampleWritePos
            val takeNow = minOf(needed, frameCount - frameIdx)
            if (isFloatPcm) {
                repeat(takeNow) {
                    var sum = 0f
                    for (ch in 0 until channelCount) {
                        sum += duplicate.float
                    }
                    sampleBuffer[sampleWritePos++] = sum / channelCount
                }
            } else {
                repeat(takeNow) {
                    var sum = 0f
                    for (ch in 0 until channelCount) {
                        sum += duplicate.short / 32768f
                    }
                    sampleBuffer[sampleWritePos++] = sum / channelCount
                }
            }
            frameIdx += takeNow

            if (sampleWritePos >= FFT_SIZE) {
                sampleWritePos = 0
                SpectrumDataBus.enqueueFrame(computeSpectrumFrame())
                val hopFrames = ((sampleRate * SpectrumDataBus.playbackSpeed) / SpectrumDataBus.TARGET_FPS)
                    .toInt()
                    .coerceAtLeast(FFT_SIZE)
                framesToSkip = (hopFrames - FFT_SIZE).coerceAtLeast(0)
            }
        }
    }

    override fun onFlush() {
        sampleWritePos = 0
        framesToSkip = 0
        SpectrumDataBus.clearQueue()
    }

    override fun onReset() {
        sampleWritePos = 0
        framesToSkip = 0
        SpectrumDataBus.clear()
    }

    private fun computeSpectrumFrame(): FloatArray {
        for (i in 0 until FFT_SIZE) {
            real[i] = sampleBuffer[i].toDouble() * hannWindow[i]
            imag[i] = 0.0
        }
        fftInPlace(real, imag)

        val halfN = FFT_SIZE / 2
        val minBin = 1.0
        val maxBin = (halfN - 1).toDouble()
        val logRatio = ln(maxBin / minBin)
        val bandSpan = (BAND_COUNT - 1).coerceAtLeast(1).toDouble()

        val rawBands = FloatArray(BAND_COUNT)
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

            val freqTilt = 1.0 + HIGH_FREQ_TILT * (band / bandSpan)
            rawBands[band] = (peakMag * AMPLITUDE_GAIN * freqTilt).coerceAtLeast(0.0)
                .pow(POWER_EXPONENT)
                .toFloat()
                .coerceIn(0f, 1f)
        }
        return rawBands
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
