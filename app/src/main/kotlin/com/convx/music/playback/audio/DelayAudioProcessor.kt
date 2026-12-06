/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Unity-gain feedback delay line for the DJ-mix transition effect chain.
 * Extends [BaseAudioProcessor] so gapless format changes are staged until [onFlush],
 * and supports 16/24/32-bit + Float PCM (LE/BE) including 24-bit lossless streams.
 */
@UnstableApi
class DelayAudioProcessor(
    private val delayMs: Long = 220L,
    private val feedback: Float = 0.35f,
) : BaseAudioProcessor() {

    /** 0 = dry (no effect, default), up to 1.0 for wet echo blend. */
    @Volatile
    var wetMix: Float = 0f

    @Volatile
    var frozen: Boolean = false

    @Volatile
    var freezeFeedback: Float = 0.72f

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 2
    private var isBigEndian = false
    private var delayFrames = 0

    private var delayBuffer: FloatArray = FloatArray(0)
    private var writeIndex = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = bytesPerSampleFor(inputAudioFormat.encoding) > 0 &&
            inputAudioFormat.sampleRate > 0 &&
            inputAudioFormat.channelCount > 0
        if (!supported) {
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            hasPendingFormat = true
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingFormat = inputAudioFormat
        hasPendingFormat = true
        if (activeFormat == AudioProcessor.AudioFormat.NOT_SET) {
            promoteFormat(pendingFormat)
            hasPendingFormat = false
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        val target = if (hasPendingFormat) {
            hasPendingFormat = false
            pendingFormat
        } else {
            activeFormat
        }
        promoteFormat(target)
        delayBuffer = FloatArray(0)
        writeIndex = 0
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
        bytesPerSample = 2
        isBigEndian = false
        delayFrames = 0
        delayBuffer = FloatArray(0)
        writeIndex = 0
        frozen = false
        wetMix = 0f
    }

    private fun promoteFormat(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            sampleRate = 0
            channelCount = 0
            encoding = C.ENCODING_INVALID
            bytesPerSample = 2
            isBigEndian = false
            delayFrames = 0
            return
        }
        activeFormat = format
        sampleRate = format.sampleRate
        channelCount = format.channelCount
        encoding = format.encoding
        bytesPerSample = bytesPerSampleFor(encoding)
        isBigEndian = encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
        delayFrames = ((sampleRate * delayMs) / 1000L).toInt().coerceAtLeast(1)
        delayBuffer = FloatArray(0)
        writeIndex = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val out = replaceOutputBuffer(remaining)
        val mix = wetMix.coerceIn(0f, 1f)
        val freeze = frozen

        if (sampleRate <= 0 || channelCount <= 0 || (mix <= 0f && !freeze)) {
            if (delayBuffer.isNotEmpty()) {
                // Release stale delay samples on disarm so re-arming later never plays ghost audio.
                delayBuffer = FloatArray(0)
                writeIndex = 0
            }
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (delayBuffer.isEmpty() && delayFrames > 0 && channelCount > 0) {
            delayBuffer = FloatArray(delayFrames * channelCount)
            writeIndex = 0
        }
        if (delayBuffer.isEmpty()) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        val previousInputOrder = inputBuffer.order()
        val previousOutputOrder = out.order()
        val targetOrder = if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        inputBuffer.order(targetOrder)
        out.order(targetOrder)
        try {
            val frameSize = bytesPerSample * channelCount
            val frameCount = remaining / frameSize
            val bufferLen = delayBuffer.size
            val fb = feedback.coerceIn(0f, 0.85f)
            val freezeFb = freezeFeedback.coerceIn(0f, 0.95f)

            repeat(frameCount) {
                repeat(channelCount) { channelIndex ->
                    val dry = readNormalizedSample(inputBuffer)
                    val bufIdx = (writeIndex + channelIndex) % bufferLen
                    val delayed = delayBuffer[bufIdx]

                    // Unity-gain feedback line: dry is weighted by (1 - fb) so steady-state
                    // feedback never boosts above 0 dBFS or clips the delay line.
                    val nextDelay = if (freeze) {
                        (delayed * freezeFb).coerceIn(-1f, 1f)
                    } else {
                        (dry * (1f - fb) + delayed * fb).coerceIn(-1f, 1f)
                    }
                    delayBuffer[bufIdx] = nextDelay

                    // Unity-gain dry/wet blend: weights sum to 1.0 so arming wetMix never
                    // causes a +2..+4 dB volume jump.
                    val mixed = if (freeze) {
                        nextDelay
                    } else {
                        (dry * (1f - mix) + delayed * mix).coerceIn(-1f, 1f)
                    }
                    writeNormalizedSample(out, mixed)
                }
                writeIndex = (writeIndex + channelCount) % bufferLen
            }
            while (inputBuffer.hasRemaining() && out.hasRemaining()) {
                out.put(inputBuffer.get())
            }
        } finally {
            inputBuffer.order(previousInputOrder)
            out.order(previousOutputOrder)
        }
        out.flip()
    }

    private fun readNormalizedSample(input: ByteBuffer): Float = when (encoding) {
        C.ENCODING_PCM_FLOAT -> input.float
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> input.short / 32768f
        C.ENCODING_PCM_24BIT -> {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt()
            ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
        }
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
            val b0 = input.get().toInt()
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt() and 0xFF
            ((b0 shl 16) or (b1 shl 8) or b2) / 8388608f
        }
        else -> input.int / 2147483648f
    }

    private fun writeNormalizedSample(output: ByteBuffer, sample: Float) {
        val clamped = if (sample.isFinite()) sample.coerceIn(-1f, 1f).toDouble() else 0.0
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> output.putFloat(clamped.toFloat())
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> {
                val pcm = (clamped * 32767.0).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                output.putShort(pcm.toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val pcm = (clamped * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put((pcm and 0xFF).toByte())
                output.put(((pcm ushr 8) and 0xFF).toByte())
                output.put(((pcm ushr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                val pcm = (clamped * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put(((pcm ushr 16) and 0xFF).toByte())
                output.put(((pcm ushr 8) and 0xFF).toByte())
                output.put((pcm and 0xFF).toByte())
            }
            else -> {
                val pcm = (clamped * 2147483647.0).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                output.putInt(pcm)
            }
        }
    }

    companion object {
        private fun bytesPerSampleFor(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
    }
}
