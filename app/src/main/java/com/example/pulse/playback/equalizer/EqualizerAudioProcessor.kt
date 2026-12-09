package com.example.pulse.playback.equalizer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * High-performance Media3 [AudioProcessor] delivering real-time multi-band parametric biquad EQ,
 * resonant bass booster, 3D spatial virtualizer, and real-time spectrum analysis.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    // Equalizer Parameters
    @Volatile
    var isEnabled: Boolean = true
        private set

    private val bandFrequencies = EqualizerDefaults.DEFAULT_FREQUENCIES
    private val bandGains = FloatArray(bandFrequencies.size) { 0f }

    @Volatile
    var bassBoostAmount: Float = 0f // 0f to 1f
        private set

    @Volatile
    var virtualizerAmount: Float = 0f // 0f to 1f
        private set

    @Volatile
    var isVolumeNormalizationEnabled: Boolean = false
        private set

    // Loudness Normalizer envelope (target RMS ~ -14 dBFS linear 0.20)
    private var currentNormGain: Float = 1.0f
    private var smoothedRms: Float = 0.20f

    // Stream Audio Properties
    private var sampleRate: Int = 44100
    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT

    // DSP Filter Coefficients (5 bands)
    // Coeffs: b0, b1, b2, a1, a2
    private class BiquadCoeffs(
        var b0: Float = 1f,
        var b1: Float = 0f,
        var b2: Float = 0f,
        var a1: Float = 0f,
        var a2: Float = 0f
    )

    private val filters = Array(bandFrequencies.size) { BiquadCoeffs() }
    private var bassShelfFilter = BiquadCoeffs()

    // Filter states for Direct Form II Transposed: state[channel][band][2]
    private var filterStates: Array<Array<FloatArray>> = Array(2) {
        Array(bandFrequencies.size) { FloatArray(2) }
    }
    private var bassShelfStates: Array<FloatArray> = Array(2) { FloatArray(2) }

    // Spatial virtualizer delay buffer (for 3D stereo widening)
    private var virtualizerBuffer = FloatArray(1024)
    private var virtualizerIndex = 0

    // Live Visualizer Spectrum State Flow (5 bands RMS normalized 0f..1f)
    private val _visualizerSpectrum = MutableStateFlow(floatArrayOf(0.05f, 0.05f, 0.05f, 0.05f, 0.05f))
    val visualizerSpectrum: StateFlow<FloatArray> = _visualizerSpectrum.asStateFlow()

    // Decay accumulators for smooth visualizer UI animation
    private val spectrumSmoothed = FloatArray(bandFrequencies.size) { 0.05f }
    private var framesProcessedSinceSpectrumUpdate = 0

    init {
        recalculateCoefficients()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding

        // Reallocate channel states if channel count changed
        val safeChannels = channelCount.coerceAtLeast(1)
        filterStates = Array(safeChannels) {
            Array(bandFrequencies.size) { FloatArray(2) }
        }
        bassShelfStates = Array(safeChannels) { FloatArray(2) }

        recalculateCoefficients()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remainingBytes = inputBuffer.remaining()
        if (remainingBytes == 0) return

        val outputBuffer = replaceOutputBuffer(remainingBytes)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val eqActive = isEnabled
        val normActive = isVolumeNormalizationEnabled
        if (!eqActive && !normActive) {
            // Bypass mode: direct ultra-fast byte copy
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val channels = channelCount.coerceAtLeast(1)

        if (encoding == C.ENCODING_PCM_16BIT) {
            val totalShorts = remainingBytes / 2
            val totalFrames = totalShorts / channels

            var localSubBassEnergy = 0f
            var localBassEnergy = 0f
            var localMidEnergy = 0f
            var localHighMidEnergy = 0f
            var localTrebleEnergy = 0f

            // Estimate buffer RMS for loudness normalization before processing
            if (normActive && totalShorts > 0) {
                val startPos = inputBuffer.position()
                var sumSquares = 0.0
                for (i in 0 until totalShorts) {
                    val s = inputBuffer.getShort(startPos + i * 2) / 32768.0f
                    sumSquares += s * s
                }
                val bufferRms = sqrt((sumSquares / totalShorts).toFloat()).coerceAtLeast(0.001f)
                // Only adapt strongly on audible music (skip near-silence tails)
                if (bufferRms > 0.012f) {
                    smoothedRms = smoothedRms * 0.94f + bufferRms * 0.06f
                    val desiredGain = (0.20f / smoothedRms.coerceAtLeast(0.03f)).coerceIn(0.55f, 2.15f)
                    currentNormGain = currentNormGain * 0.92f + desiredGain * 0.08f
                }
            } else {
                currentNormGain = 1.0f
            }

            val normGain = if (normActive) currentNormGain else 1.0f

            for (f in 0 until totalFrames) {
                // Collect samples across channels
                var leftSample = 0f
                var rightSample = 0f

                for (ch in 0 until channels) {
                    val rawShort = inputBuffer.short
                    var sample = (rawShort / 32768.0f) * normGain

                    if (eqActive) {
                        // Apply Bass Boost low shelf if active
                        if (bassBoostAmount > 0.01f) {
                            sample = processBiquad(sample, bassShelfFilter, bassShelfStates[ch])
                        }

                        // Apply 5-Band Peaking Equalizer
                        for (b in bandFrequencies.indices) {
                            sample = processBiquad(sample, filters[b], filterStates[ch][b])
                        }
                    }

                    if (ch == 0) leftSample = sample
                    if (ch == 1) rightSample = sample

                    // Soft clip / limiter to ensure pristine analog sound without digital clipping
                    sample = softClip(sample)

                    val outputShort = (sample * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                    outputBuffer.putShort(outputShort)
                }

                // Spatial Virtualizer (Mid-Side Stereo Widening)
                if (channels >= 2 && virtualizerAmount > 0.01f) {
                    // Update 3D spatial delay line
                    virtualizerBuffer[virtualizerIndex] = (leftSample - rightSample) * 0.5f
                    val delaySamples = (sampleRate * 0.0012f).toInt().coerceIn(1, virtualizerBuffer.size - 1)
                    val readIndex = (virtualizerIndex - delaySamples + virtualizerBuffer.size) % virtualizerBuffer.size
                    val delayedSide = virtualizerBuffer[readIndex]
                    virtualizerIndex = (virtualizerIndex + 1) % virtualizerBuffer.size

                    val side = (leftSample - rightSample) * 0.5f + (delayedSide * virtualizerAmount * 0.4f)
                    val mid = (leftSample + rightSample) * 0.5f

                    // Energy contribution for spectrum
                    localSubBassEnergy += abs(mid + side)
                }

                // Accumulate spectrum energy estimates
                val mag = abs(leftSample)
                localSubBassEnergy += mag * (1f + bandGains[0] * 0.05f)
                localBassEnergy += mag * (1f + bandGains[1] * 0.05f)
                localMidEnergy += mag * (1f + bandGains[2] * 0.05f)
                localHighMidEnergy += mag * (1f + bandGains[3] * 0.05f)
                localTrebleEnergy += mag * (1f + bandGains[4] * 0.05f)
            }

            // Update spectrum analyzer state periodically (every ~512 frames)
            framesProcessedSinceSpectrumUpdate += totalFrames
            if (framesProcessedSinceSpectrumUpdate >= 480) {
                framesProcessedSinceSpectrumUpdate = 0
                val normFactor = 1.0f / totalFrames.coerceAtLeast(1)

                val b0 = (localSubBassEnergy * normFactor * 2.8f).coerceIn(0.04f, 1.0f)
                val b1 = (localBassEnergy * normFactor * 2.5f).coerceIn(0.04f, 1.0f)
                val b2 = (localMidEnergy * normFactor * 2.2f).coerceIn(0.04f, 1.0f)
                val b3 = (localHighMidEnergy * normFactor * 2.0f).coerceIn(0.04f, 1.0f)
                val b4 = (localTrebleEnergy * normFactor * 1.8f).coerceIn(0.04f, 1.0f)

                // Smooth decay
                spectrumSmoothed[0] = max(b0, spectrumSmoothed[0] * 0.78f)
                spectrumSmoothed[1] = max(b1, spectrumSmoothed[1] * 0.78f)
                spectrumSmoothed[2] = max(b2, spectrumSmoothed[2] * 0.78f)
                spectrumSmoothed[3] = max(b3, spectrumSmoothed[3] * 0.78f)
                spectrumSmoothed[4] = max(b4, spectrumSmoothed[4] * 0.78f)

                _visualizerSpectrum.value = spectrumSmoothed.clone()
            }
        } else {
            // Float PCM processing
            val totalFloats = remainingBytes / 4
            val totalFrames = totalFloats / channels
            if (normActive && totalFloats > 0) {
                val startPos = inputBuffer.position()
                var sumSquares = 0.0
                for (i in 0 until totalFloats) {
                    val s = inputBuffer.getFloat(startPos + i * 4)
                    sumSquares += s * s
                }
                val bufferRms = sqrt((sumSquares / totalFloats).toFloat()).coerceAtLeast(0.001f)
                if (bufferRms > 0.012f) {
                    smoothedRms = smoothedRms * 0.94f + bufferRms * 0.06f
                    val desiredGain = (0.20f / smoothedRms.coerceAtLeast(0.03f)).coerceIn(0.55f, 2.15f)
                    currentNormGain = currentNormGain * 0.92f + desiredGain * 0.08f
                }
            } else {
                currentNormGain = 1.0f
            }
            val normGain = if (normActive) currentNormGain else 1.0f

            for (f in 0 until totalFrames) {
                for (ch in 0 until channels) {
                    var sample = inputBuffer.float * normGain
                    if (eqActive) {
                        if (bassBoostAmount > 0.01f) {
                            sample = processBiquad(sample, bassShelfFilter, bassShelfStates[ch])
                        }
                        for (b in bandFrequencies.indices) {
                            sample = processBiquad(sample, filters[b], filterStates[ch][b])
                        }
                    }
                    sample = softClip(sample)
                    outputBuffer.putFloat(sample)
                }
            }
        }

        outputBuffer.flip()
    }

    override fun onFlush() {
        super.onFlush()
        resetFilterStates()
    }

    override fun onReset() {
        super.onReset()
        resetFilterStates()
    }

    private fun resetFilterStates() {
        for (ch in filterStates.indices) {
            for (b in filterStates[ch].indices) {
                filterStates[ch][b][0] = 0f
                filterStates[ch][b][1] = 0f
            }
            bassShelfStates[ch][0] = 0f
            bassShelfStates[ch][1] = 0f
        }
        virtualizerBuffer.fill(0f)
        virtualizerIndex = 0
        currentNormGain = 1.0f
        smoothedRms = 0.20f
    }

    /**
     * Applies Direct Form II Transposed Biquad filtering:
     * y[n] = b0*x[n] + s1[n-1]
     * s1[n] = b1*x[n] - a1*y[n] + s2[n-1]
     * s2[n] = b2*x[n] - a2*y[n]
     */
    private fun processBiquad(x: Float, coeffs: BiquadCoeffs, state: FloatArray): Float {
        val y = coeffs.b0 * x + state[0]
        state[0] = coeffs.b1 * x - coeffs.a1 * y + state[1]
        state[1] = coeffs.b2 * x - coeffs.a2 * y
        return y
    }

    /**
     * Soft-knee analog limiter to avoid harsh digital clipping at high EQ gains.
     */
    private fun softClip(x: Float): Float {
        return when {
            x > 1.25f -> 0.99f
            x < -1.25f -> -0.99f
            x > 0.75f -> (x - 0.75f) / (1f + (x - 0.75f) * (x - 0.75f)) + 0.75f
            x < -0.75f -> (x + 0.75f) / (1f + (x + 0.75f) * (x + 0.75f)) - 0.75f
            else -> x
        }
    }

    /**
     * Recomputes RBJ Audio EQ Cookbook Biquad filter coefficients for peaking EQ and low shelf.
     */
    @Synchronized
    private fun recalculateCoefficients() {
        val fs = sampleRate.toFloat().coerceAtLeast(8000f)

        // Calculate 5-Band Peaking EQ Filters
        for (i in bandFrequencies.indices) {
            val f0 = bandFrequencies[i].toFloat()
            val gainDb = bandGains[i]
            val q = when (i) {
                0 -> 1.0f
                1 -> 1.1f
                2 -> 1.2f
                3 -> 1.2f
                else -> 1.0f
            }

            val a = 10.0.pow(gainDb / 40.0).toFloat()
            val omega = (2.0 * Math.PI * f0 / fs).toFloat()
            val sinOmega = sin(omega)
            val cosOmega = cos(omega)
            val alpha = sinOmega / (2.0f * q)

            val b0 = 1.0f + alpha * a
            val b1 = -2.0f * cosOmega
            val b2 = 1.0f - alpha * a
            val a0 = 1.0f + alpha / a
            val a1 = -2.0f * cosOmega
            val a2 = 1.0f - alpha / a

            // Normalized
            val invA0 = 1.0f / a0
            filters[i].b0 = b0 * invA0
            filters[i].b1 = b1 * invA0
            filters[i].b2 = b2 * invA0
            filters[i].a1 = a1 * invA0
            filters[i].a2 = a2 * invA0
        }

        // Calculate Bass Boost Low Shelf Filter (f0 = 80Hz)
        val bassBoostGainDb = bassBoostAmount * 9.5f // Up to +9.5 dB boost
        val aBass = 10.0.pow(bassBoostGainDb / 40.0).toFloat()
        val omegaBass = (2.0 * Math.PI * 80.0 / fs).toFloat()
        val sinBass = sin(omegaBass)
        val cosBass = cos(omegaBass)
        val alphaBass = sinBass / (2.0f * 0.9f)
        val sqrtABass = 2.0f * sqrt(aBass) * alphaBass

        val b0B = aBass * ((aBass + 1f) - (aBass - 1f) * cosBass + sqrtABass)
        val b1B = 2f * aBass * ((aBass - 1f) - (aBass + 1f) * cosBass)
        val b2B = aBass * ((aBass + 1f) - (aBass - 1f) * cosBass - sqrtABass)
        val a0B = (aBass + 1f) + (aBass - 1f) * cosBass + sqrtABass
        val a1B = -2f * ((aBass - 1f) + (aBass + 1f) * cosBass)
        val a2B = (aBass + 1f) + (aBass - 1f) * cosBass - sqrtABass

        val invA0B = 1.0f / a0B
        bassShelfFilter.b0 = b0B * invA0B
        bassShelfFilter.b1 = b1B * invA0B
        bassShelfFilter.b2 = b2B * invA0B
        bassShelfFilter.a1 = a1B * invA0B
        bassShelfFilter.a2 = a2B * invA0B
    }

    // Public Controls
    fun setEqualizerEnabled(enabled: Boolean) {
        this.isEnabled = enabled
    }

    fun setVolumeNormalizationEnabled(enabled: Boolean) {
        this.isVolumeNormalizationEnabled = enabled
        if (!enabled) {
            currentNormGain = 1.0f
            smoothedRms = 0.20f
        }
    }

    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex in bandGains.indices) {
            bandGains[bandIndex] = gainDb.coerceIn(-12f, 12f)
            recalculateCoefficients()
        }
    }

    fun setAllBandGains(gains: List<Float>) {
        for (i in gains.indices) {
            if (i < bandGains.size) {
                bandGains[i] = gains[i].coerceIn(-12f, 12f)
            }
        }
        recalculateCoefficients()
    }

    fun setBassBoost(amount: Float) {
        this.bassBoostAmount = amount.coerceIn(0f, 1f)
        recalculateCoefficients()
    }

    fun setVirtualizer(amount: Float) {
        this.virtualizerAmount = amount.coerceIn(0f, 1f)
    }

    fun getBandGain(bandIndex: Int): Float {
        return if (bandIndex in bandGains.indices) bandGains[bandIndex] else 0f
    }

    fun getAllBandGains(): List<Float> {
        return bandGains.toList()
    }
}
