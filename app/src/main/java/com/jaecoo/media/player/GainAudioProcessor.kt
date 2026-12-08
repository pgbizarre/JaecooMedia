package com.jaecoo.media.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Software PCM Pre-Amp processor attached inside ExoPlayer's DefaultAudioSink.
 * Unlike Android's platform LoudnessEnhancer (which many car head unit Audio HALs
 * cap or ignore), this scales decoded PCM frames directly up to +30 dB with a
 * smooth tanh soft-knee limiter to prevent harsh digital clipping, and attenuates
 * linearly down to -24 dB.
 */
@OptIn(UnstableApi::class)
class GainAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var gainDb: Int = 0

    fun setGainDb(db: Int) {
        gainDb = db
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        // Keep active regardless of initial 0 dB so slider changes take effect immediately.
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val out = replaceOutputBuffer(remaining)
        val db = gainDb
        if (db == 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val linearGain = 10.0.pow(db / 20.0)
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 2) {
                    val sample = inputBuffer.short.toDouble() / 32768.0
                    val processed = processSample(sample * linearGain, linearGain > 1.0)
                    val outShort = (processed * 32767.0).toInt().coerceIn(-32768, 32767).toShort()
                    out.putShort(outShort)
                }
                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 4) {
                    val sample = inputBuffer.float.toDouble()
                    val processed = processSample(sample * linearGain, linearGain > 1.0)
                    out.putFloat(processed.coerceIn(-1.0, 1.0).toFloat())
                }
                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
            }
            else -> out.put(inputBuffer)
        }
        out.flip()
    }

    private fun processSample(scaled: Double, isBoost: Boolean): Double {
        if (!isBoost) {
            return scaled.coerceIn(-1.0, 1.0)
        }
        val threshold = SOFT_LIMIT_THRESHOLD
        val magnitude = abs(scaled)
        if (magnitude <= threshold) {
            return scaled
        }
        val headroom = 1.0 - threshold
        val shaped = threshold + headroom * tanh((magnitude - threshold) / headroom)
        return sign(scaled) * shaped.coerceIn(0.0, 1.0)
    }

    companion object {
        private const val SOFT_LIMIT_THRESHOLD = 0.72
    }
}
