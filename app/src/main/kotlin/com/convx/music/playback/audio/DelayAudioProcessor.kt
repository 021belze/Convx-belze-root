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
 * Simple feedback delay line (16-bit PCM only) for the DJ-mix transition effect chain.
 * Extends [BaseAudioProcessor] so gapless format changes are staged until [onFlush].
 */
@UnstableApi
class DelayAudioProcessor(
    private val delayMs: Long = 220L,
    private val feedback: Float = 0.35f,
) : BaseAudioProcessor() {

    /** 0 = dry (no effect, default), up to ~0.6 for an audible slap-back echo. */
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
    private var isBigEndian = false
    private var delayFrames = 0

    private var delayBuffer: ShortArray = ShortArray(0)
    private var writeIndex = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN) &&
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
        delayBuffer = ShortArray(0)
        writeIndex = 0
        frozen = false
        wetMix = 0f
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        sampleRate = 0
        channelCount = 0
        isBigEndian = false
        delayFrames = 0
        delayBuffer = ShortArray(0)
        writeIndex = 0
        frozen = false
        wetMix = 0f
    }

    private fun promoteFormat(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            sampleRate = 0
            channelCount = 0
            isBigEndian = false
            delayFrames = 0
            return
        }
        activeFormat = format
        sampleRate = format.sampleRate
        channelCount = format.channelCount
        isBigEndian = format.encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN
        delayFrames = ((sampleRate * delayMs) / 1000L).toInt().coerceAtLeast(1)
        delayBuffer = ShortArray(0)
        writeIndex = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val out = replaceOutputBuffer(remaining)
        val mix = wetMix
        val freeze = frozen

        if (sampleRate <= 0 || channelCount <= 0 || (mix <= 0f && !freeze)) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (delayBuffer.isEmpty() && delayFrames > 0 && channelCount > 0) {
            delayBuffer = ShortArray(delayFrames * channelCount)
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
            val frameCount = remaining / 2 / channelCount
            val basePosition = inputBuffer.position()
            val bufferLen = delayBuffer.size

            repeat(frameCount) { frameIndex ->
                repeat(channelCount) { channelIndex ->
                    val sampleIndex = basePosition + (frameIndex * channelCount + channelIndex) * 2
                    val dry = inputBuffer.getShort(sampleIndex)
                    val bufIdx = (writeIndex + channelIndex) % bufferLen
                    val delayed = delayBuffer[bufIdx]

                    val wet = if (freeze) {
                        (delayed * freezeFeedback).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    } else {
                        (dry + delayed * feedback).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    }
                    delayBuffer[bufIdx] = wet.toShort()

                    val mixed = if (freeze) {
                        wet
                    } else {
                        (dry * (1f - mix) + wet * mix).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    }
                    out.putShort(mixed.toShort())
                }
                writeIndex = (writeIndex + channelCount) % bufferLen
            }
            inputBuffer.position(basePosition + frameCount * 2 * channelCount)
        } finally {
            inputBuffer.order(previousInputOrder)
            out.order(previousOutputOrder)
        }
        while (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }
}
