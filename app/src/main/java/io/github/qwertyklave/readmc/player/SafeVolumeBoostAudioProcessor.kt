package io.github.qwertyklave.readmc.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Headphone-safe PCM volume booster with a C1-continuous soft-knee limiter.
 *
 * Boost steps: 0%, +10%, +20%, +30%, +40%, +50%.
 * - At 0%: exact bit-perfect passthrough (zero DSP alteration).
 * - At +10%..+50%: applies gentle, calibrated speech gain (+1.0 dB to +5.0 dB)
 *   while soft-limiting any peaks above 0.80 (-1.9 dBFS) asymptotically below 0.97 (-0.26 dBFS).
 *   This guarantees zero digital square-wave clipping, zero crackling, and zero speaker/driver stress.
 */
@OptIn(UnstableApi::class)
class SafeVolumeBoostAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var boostPercent: Int = 0

    @Volatile
    private var linearGain: Float = 1.0f

    fun setBoostPercent(percent: Int) {
        val snapped = snapBoostPercent(percent)
        boostPercent = snapped
        linearGain = gainForPercent(snapped)
    }

    fun getBoostPercent(): Int = boostPercent

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val gain = linearGain
        val encoding = inputAudioFormat.encoding

        // Bit-exact passthrough when booster is off (0%)
        if (boostPercent == 0 || abs(gain - 1.0f) < 0.001f) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 2) {
                    val sampleShort = inputBuffer.short
                    val normalized = sampleShort / 32768.0f
                    val boosted = applySafeBoostAndSoftLimit(normalized, gain)
                    val clampedInt = (boosted * 32767.0f).roundToInt().coerceIn(-32767, 32767)
                    out.putShort(clampedInt.toShort())
                }
                while (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer.get())
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 4) {
                    val sampleFloat = inputBuffer.float
                    val boosted = if (sampleFloat.isFinite()) {
                        applySafeBoostAndSoftLimit(sampleFloat, gain)
                    } else {
                        0f
                    }
                    out.putFloat(boosted)
                }
                while (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer.get())
                }
            }
            else -> {
                out.put(inputBuffer)
            }
        }

        out.flip()
    }

    companion object {
        val ALLOWED_STEPS = listOf(0, 10, 20, 30, 40, 50)
        private const val SOFT_KNEE_THRESHOLD = 0.80f
        private const val CEILING_HEADROOM = 0.17f // Max output = 0.80 + 0.17 = 0.97 (-0.26 dBFS)

        fun snapBoostPercent(rawPercent: Int): Int {
            val clamped = rawPercent.coerceIn(0, 50)
            return ((clamped + 5) / 10) * 10
        }

        /**
         * Maps 0..50% user steps to smooth, ear-safe acoustic gain (+1.0 dB per 10% step, max +5.0 dB = 1.78x).
         */
        fun gainForPercent(percent: Int): Float = when (snapBoostPercent(percent)) {
            0 -> 1.00f
            10 -> 1.122f // +1.0 dB
            20 -> 1.259f // +2.0 dB
            30 -> 1.413f // +3.0 dB
            40 -> 1.585f // +4.0 dB
            50 -> 1.778f // +5.0 dB (max safe boost)
            else -> 1.00f
        }

        /**
         * Applies linear gain for quiet speech and C1-smooth hyperbolic tangent limiting
         * above [SOFT_KNEE_THRESHOLD] so peaks never flat-top or exceed 0.97.
         */
        fun applySafeBoostAndSoftLimit(normalizedSample: Float, gain: Float): Float {
            val amplified = normalizedSample * gain
            val magnitude = abs(amplified)
            if (magnitude <= SOFT_KNEE_THRESHOLD) {
                return amplified
            }
            val excess = (magnitude - SOFT_KNEE_THRESHOLD) / CEILING_HEADROOM
            val compressedMagnitude = SOFT_KNEE_THRESHOLD + CEILING_HEADROOM * tanh(excess.toDouble()).toFloat()
            return if (amplified >= 0f) compressedMagnitude else -compressedMagnitude
        }
    }
}
