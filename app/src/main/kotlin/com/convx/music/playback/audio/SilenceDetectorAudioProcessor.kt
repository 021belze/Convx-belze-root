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
 * Lightweight PCM pass-through processor that detects long stretches of near-silence.
 * Extends [BaseAudioProcessor] so gapless format changes are staged until [onFlush].
 */
@UnstableApi
class SilenceDetectorAudioProcessor(
    private val minSilenceDurationUs: Long = 2_000_000L,
    private val silenceThreshold: Int = 256,
    private val onLongSilence: () -> Unit,
) : BaseAudioProcessor() {

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var sampleRate = 0
    private var channelCount = 0
    private var isBigEndian = false

    @Volatile
    var instantModeEnabled: Boolean = false

    @Volatile
    private var consecutiveSilentFrames: Long = 0

    @Volatile
    private var inSilence: Boolean = false

    @Volatile
    private var notifiedThisSilence: Boolean = false

    private val requestedResetGen = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var handledResetGen: Long = 0L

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
        val targetGen = requestedResetGen.get()
        clearSilenceState()
        handledResetGen = targetGen
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        sampleRate = 0
        channelCount = 0
        isBigEndian = false
        val targetGen = requestedResetGen.get()
        clearSilenceState()
        handledResetGen = targetGen
    }

    private fun promoteFormat(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            sampleRate = 0
            channelCount = 0
            isBigEndian = false
            return
        }
        activeFormat = format
        sampleRate = format.sampleRate
        channelCount = format.channelCount
        isBigEndian = format.encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val targetGen = requestedResetGen.get()
        if (handledResetGen != targetGen) {
            clearSilenceState()
            handledResetGen = targetGen
        }
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (instantModeEnabled && sampleRate > 0 && channelCount > 0) {
            detectSilence(inputBuffer)
        } else {
            clearSilenceState()
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun detectSilence(inputBuffer: ByteBuffer) {
        val previousOrder = inputBuffer.order()
        inputBuffer.order(if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
        try {
            val frameCount = inputBuffer.remaining() / 2 / channelCount
            val basePosition = inputBuffer.position()

            repeat(frameCount) { frameIndex ->
                var framePeak = 0
                repeat(channelCount) { channelIndex ->
                    val sampleIndex = basePosition + (frameIndex * channelCount + channelIndex) * 2
                    val sampleValue = abs(inputBuffer.getShort(sampleIndex).toInt())
                    if (sampleValue > framePeak) {
                        framePeak = sampleValue
                    }
                }

                if (framePeak < silenceThreshold) {
                    consecutiveSilentFrames++
                    val silentDurationUs = (consecutiveSilentFrames * 1_000_000L) / sampleRate
                    if (silentDurationUs >= minSilenceDurationUs) {
                        inSilence = true
                        if (!notifiedThisSilence) {
                            notifiedThisSilence = true
                            onLongSilence()
                        }
                    }
                } else {
                    clearSilenceState()
                }
            }
        } finally {
            inputBuffer.order(previousOrder)
        }
    }

    private fun clearSilenceState() {
        consecutiveSilentFrames = 0
        inSilence = false
        notifiedThisSilence = false
    }

    fun resetTracking() {
        requestedResetGen.incrementAndGet()
    }

    fun isCurrentlySilent(): Boolean = handledResetGen == requestedResetGen.get() && inSilence
}
