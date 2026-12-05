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
import kotlin.math.abs

/**
 * Dedicated watchdog covering 16/24/32-bit PCM and float PCM — independent of SkipSilence.
 * Extends [BaseAudioProcessor] so gapless format changes are staged until [onFlush].
 */
@UnstableApi
class LosslessStallWatchdogAudioProcessor(
    private val minStallDurationUs: Long = 8_000_000L,
    private val silenceThreshold: Int = 2,
    private val onStallDetected: () -> Unit,
) : BaseAudioProcessor() {

    @Volatile
    var armed: Boolean = false

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var sampleRate = 0
    private var channelCount = 0
    private var bytesPerSample = 0
    private var isFloat = false
    private var isBigEndian = false

    @Volatile
    private var consecutiveSilentFrames: Long = 0

    @Volatile
    private var notifiedThisStall = false

    @Volatile
    private var resetRequested = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val (bytes, _) = bytesPerSampleFor(inputAudioFormat.encoding)
        if (bytes == 0 || inputAudioFormat.sampleRate <= 0 || inputAudioFormat.channelCount <= 0) {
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
        resetRequested = false
        resetTracking()
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        sampleRate = 0
        channelCount = 0
        bytesPerSample = 0
        isFloat = false
        isBigEndian = false
        resetRequested = false
        resetTracking()
    }

    private fun promoteFormat(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            sampleRate = 0
            channelCount = 0
            bytesPerSample = 0
            isFloat = false
            isBigEndian = false
            return
        }
        val (bytes, float) = bytesPerSampleFor(format.encoding)
        activeFormat = format
        sampleRate = format.sampleRate
        channelCount = format.channelCount
        bytesPerSample = bytes
        isFloat = float
        isBigEndian = format.encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            format.encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            format.encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (resetRequested) {
            resetRequested = false
            resetTracking()
        }
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (armed && sampleRate > 0 && channelCount > 0 && bytesPerSample > 0) {
            detectStall(inputBuffer)
        } else {
            resetTracking()
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun detectStall(inputBuffer: ByteBuffer) {
        val previousOrder = inputBuffer.order()
        inputBuffer.order(if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
        try {
            val frameSize = bytesPerSample * channelCount
            if (frameSize <= 0) return
            val frameCount = inputBuffer.remaining() / frameSize
            val basePosition = inputBuffer.position()

            repeat(frameCount) { frameIndex ->
                var framePeak = 0
                repeat(channelCount) { channelIndex ->
                    val sampleIndex = basePosition + (frameIndex * channelCount + channelIndex) * bytesPerSample
                    val magnitude = sampleMagnitude(inputBuffer, sampleIndex)
                    if (magnitude > framePeak) framePeak = magnitude
                }

                if (framePeak < silenceThreshold) {
                    consecutiveSilentFrames++
                    val stallDurationUs = (consecutiveSilentFrames * 1_000_000L) / sampleRate
                    if (stallDurationUs >= minStallDurationUs && !notifiedThisStall) {
                        notifiedThisStall = true
                        onStallDetected()
                    }
                } else {
                    resetTracking()
                }
            }
        } finally {
            inputBuffer.order(previousOrder)
        }
    }

    private fun sampleMagnitude(buffer: ByteBuffer, index: Int): Int {
        return if (isFloat) {
            (abs(buffer.getFloat(index)) * 32767f).toInt()
        } else {
            when (bytesPerSample) {
                2 -> abs(buffer.getShort(index).toInt())
                3 -> {
                    val value = if (isBigEndian) {
                        val b0 = buffer.get(index).toInt()
                        val b1 = buffer.get(index + 1).toInt() and 0xFF
                        val b2 = buffer.get(index + 2).toInt() and 0xFF
                        (b0 shl 16) or (b1 shl 8) or b2
                    } else {
                        val b0 = buffer.get(index).toInt() and 0xFF
                        val b1 = buffer.get(index + 1).toInt() and 0xFF
                        val b2 = buffer.get(index + 2).toInt()
                        (b2 shl 16) or (b1 shl 8) or b0
                    }
                    abs(value) shr 8
                }
                4 -> {
                    val raw = buffer.getInt(index)
                    if (raw == Int.MIN_VALUE) 32768 else abs(raw) shr 16
                }
                else -> 0
            }
        }
    }

    private fun bytesPerSampleFor(encoding: Int): Pair<Int, Boolean> = when (encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2 to false
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3 to false
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 4 to false
        C.ENCODING_PCM_FLOAT -> 4 to true
        else -> 0 to false
    }

    private fun resetTracking() {
        consecutiveSilentFrames = 0
        notifiedThisStall = false
    }

    fun resetForNewTrack() {
        resetRequested = true
    }
}
