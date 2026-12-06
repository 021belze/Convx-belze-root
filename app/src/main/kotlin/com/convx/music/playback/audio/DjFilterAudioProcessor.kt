/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.convx.music.playback.dj.Biquad
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * The DJ filter: one low-pass and one high-pass per channel, with cutoffs that
 * glide toward a target instead of jumping.
 *
 * Extends [BaseAudioProcessor] with gapless format staging (new formats staged in
 * [onConfigure] and promoted in [onFlush]) and supports 16/24/32-bit + Float PCM
 * (LE/BE) so Auto-DJ bass swaps work across both YouTube streams and 24-bit FLAC.
 *
 * Deliberately does NOT override [isActive]: cutoffs are armed mid-stream on the
 * outgoing player without a flush, so the processor stays in the active chain and
 * uses a fast passthrough copy when fully open.
 */
@UnstableApi
class DjFilterAudioProcessor : BaseAudioProcessor() {

    /** Low-pass cutoff in Hz. [OPEN_LOW_PASS_HZ] disables it. */
    @Volatile
    var lowPassHz: Float = OPEN_LOW_PASS_HZ

    /** High-pass cutoff in Hz. [OPEN_HIGH_PASS_HZ] disables it. */
    @Volatile
    var highPassHz: Float = OPEN_HIGH_PASS_HZ

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var channels = 0
    private var sampleRate = 0
    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 2
    private var isBigEndian = false

    @Volatile
    private var snapRequested = false

    private var currentLowPass = OPEN_LOW_PASS_HZ
    private var currentHighPass = OPEN_HIGH_PASS_HZ

    // Cutoffs the biquad coefficients were last built for. Recomputing them is
    // two sin/cos per filter per channel, and at a 128-frame chunk that is
    // thousands of trig calls a second on the audio thread for cutoffs that are
    // usually parked.
    private var appliedLowPass = Float.NaN
    private var appliedHighPass = Float.NaN
    private var filtersResetForOpen = true

    private var lowPass: Array<Biquad> = emptyArray()
    private var highPass: Array<Biquad> = emptyArray()

    /** Snaps cutoffs to their targets without gliding. Call when arming or
     *  disarming outside a transition so the first buffer isn't a sweep from
     *  wherever the last transition left off. */
    fun snapToTargets() {
        snapRequested = true
    }

    fun open() {
        lowPassHz = OPEN_LOW_PASS_HZ
        highPassHz = OPEN_HIGH_PASS_HZ
        snapToTargets()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.channelCount in 1..2 &&
            inputAudioFormat.sampleRate > 0 &&
            bytesPerSampleFor(inputAudioFormat.encoding) > 0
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

    private fun promoteFormat(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            channels = 0
            sampleRate = 0
            encoding = C.ENCODING_INVALID
            bytesPerSample = 2
            isBigEndian = false
            lowPass = emptyArray()
            highPass = emptyArray()
            appliedLowPass = Float.NaN
            appliedHighPass = Float.NaN
            filtersResetForOpen = true
            return
        }
        activeFormat = format
        channels = format.channelCount
        sampleRate = format.sampleRate
        encoding = format.encoding
        bytesPerSample = bytesPerSampleFor(encoding)
        isBigEndian = encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
        lowPass = Array(channels) { Biquad() }
        highPass = Array(channels) { Biquad() }
        appliedLowPass = Float.NaN
        appliedHighPass = Float.NaN
        filtersResetForOpen = true
        // Snap to whatever the targets already are — deliberately NOT open().
        // configure()/flush() runs on the playback thread some time after prepare(), so
        // resetting the targets here would silently undo an arm that was set up
        // before the player started.
        currentLowPass = sanitizeCutoff(lowPassHz, OPEN_LOW_PASS_HZ)
        currentHighPass = sanitizeCutoff(highPassHz, OPEN_HIGH_PASS_HZ)
        snapRequested = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val output = replaceOutputBuffer(remaining)

        val targetLow = sanitizeCutoff(lowPassHz, OPEN_LOW_PASS_HZ)
        val targetHigh = sanitizeCutoff(highPassHz, OPEN_HIGH_PASS_HZ)
        if (snapRequested) {
            snapRequested = false
            currentLowPass = targetLow
            currentHighPass = targetHigh
        }

        if (channels <= 0 || sampleRate <= 0 || lowPass.size != channels || isOpen(targetLow, targetHigh)) {
            if (!filtersResetForOpen) {
                lowPass.forEach { it.reset() }
                highPass.forEach { it.reset() }
                appliedLowPass = Float.NaN
                appliedHighPass = Float.NaN
                filtersResetForOpen = true
            }
            // Fully open on both ends and not mid-glide: nothing to compute.
            output.put(inputBuffer)
            output.flip()
            return
        }

        filtersResetForOpen = false
        val frameSize = bytesPerSample * channels
        val frameCount = remaining / frameSize
        val previousInputOrder = inputBuffer.order()
        val previousOutputOrder = output.order()
        val targetOrder = if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        inputBuffer.order(targetOrder)
        output.order(targetOrder)
        try {
            var framesDone = 0
            while (framesDone < frameCount) {
                val chunk = minOf(COEFFICIENT_CHUNK_FRAMES, frameCount - framesDone)
                // Cutoffs glide per chunk rather than per buffer: a whole buffer is
                // ~20 ms, and stepping the coefficients that coarsely during a fast
                // sweep is audible as zipper noise.
                advanceCutoffs(chunk, targetLow, targetHigh)
                if (!nearlyEqual(currentLowPass, appliedLowPass)) {
                    for (channel in 0 until channels) lowPass[channel].setLowPass(sampleRate, currentLowPass)
                    appliedLowPass = currentLowPass
                }
                if (!nearlyEqual(currentHighPass, appliedHighPass)) {
                    for (channel in 0 until channels) highPass[channel].setHighPass(sampleRate, currentHighPass)
                    appliedHighPass = currentHighPass
                }
                repeat(chunk) {
                    for (channel in 0 until channels) {
                        var sample = readNormalizedSample(inputBuffer)
                        if (currentLowPass < OPEN_LOW_PASS_HZ) sample = lowPass[channel].process(sample)
                        if (currentHighPass > OPEN_HIGH_PASS_HZ) sample = highPass[channel].process(sample)
                        writeNormalizedSample(output, sample)
                    }
                }
                framesDone += chunk
            }
            while (inputBuffer.hasRemaining() && output.hasRemaining()) {
                output.put(inputBuffer.get())
            }
        } finally {
            inputBuffer.order(previousInputOrder)
            output.order(previousOutputOrder)
        }
        output.flip()
    }

    /**
     * Glides in log-frequency, because a filter sweep is heard in octaves — a
     * linear glide from 20 kHz spends most of its time in a range the ear
     * barely notices and then rushes through the part that matters.
     */
    private fun advanceCutoffs(frames: Int, targetLow: Float, targetHigh: Float) {
        val alpha = 1.0 - exp(-frames.toDouble() / (sampleRate * GLIDE_TIME_CONSTANT_S))
        currentLowPass = glide(currentLowPass, targetLow, alpha)
        currentHighPass = glide(currentHighPass, targetHigh, alpha)
    }

    private fun nearlyEqual(a: Float, b: Float): Boolean =
        a.isFinite() && b.isFinite() && abs(a - b) < b * 0.001f

    private fun isOpen(targetLow: Float, targetHigh: Float): Boolean =
        currentLowPass >= OPEN_LOW_PASS_HZ && currentHighPass <= OPEN_HIGH_PASS_HZ &&
            targetLow >= OPEN_LOW_PASS_HZ && targetHigh <= OPEN_HIGH_PASS_HZ

    override fun onFlush() {
        val target = if (hasPendingFormat) {
            hasPendingFormat = false
            pendingFormat
        } else {
            activeFormat
        }
        if (target != activeFormat) {
            promoteFormat(target)
        } else {
            lowPass.forEach { it.reset() }
            highPass.forEach { it.reset() }
            appliedLowPass = Float.NaN
            appliedHighPass = Float.NaN
            filtersResetForOpen = true
        }
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        channels = 0
        sampleRate = 0
        encoding = C.ENCODING_INVALID
        bytesPerSample = 2
        isBigEndian = false
        lowPass = emptyArray()
        highPass = emptyArray()
        appliedLowPass = Float.NaN
        appliedHighPass = Float.NaN
        filtersResetForOpen = true
        lowPassHz = OPEN_LOW_PASS_HZ
        highPassHz = OPEN_HIGH_PASS_HZ
        snapToTargets()
    }

    private fun readNormalizedSample(input: ByteBuffer): Double = when (encoding) {
        C.ENCODING_PCM_FLOAT -> input.float.toDouble()
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> input.short / 32768.0
        C.ENCODING_PCM_24BIT -> {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt()
            ((b2 shl 16) or (b1 shl 8) or b0) / 8388608.0
        }
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
            val b0 = input.get().toInt()
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt() and 0xFF
            ((b0 shl 16) or (b1 shl 8) or b2) / 8388608.0
        }
        else -> input.int / 2147483648.0
    }

    private fun writeNormalizedSample(output: ByteBuffer, sample: Double) {
        val clamped = if (sample.isFinite()) sample.coerceIn(-1.0, 1.0) else 0.0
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
        const val OPEN_LOW_PASS_HZ = 20_000f
        const val OPEN_HIGH_PASS_HZ = 20f

        /** Where a bass swap parks the outgoing / incoming high-pass cutoffs. */
        const val BASS_KILL_LOW_PASS_HZ = 220f
        const val BASS_KILL_OUTGOING_HIGH_PASS_HZ = 280f
        const val BASS_KILL_HIGH_PASS_HZ = 300f

        private const val MIN_CUTOFF_HZ = 10f
        private const val COEFFICIENT_CHUNK_FRAMES = 128
        private const val GLIDE_TIME_CONSTANT_S = 0.35

        internal fun sanitizeCutoff(hz: Float, fallback: Float): Float =
            if (hz.isFinite()) hz.coerceIn(MIN_CUTOFF_HZ, OPEN_LOW_PASS_HZ) else fallback

        internal fun glide(current: Float, target: Float, alpha: Double): Float {
            val safeTarget = sanitizeCutoff(target, OPEN_HIGH_PASS_HZ)
            val safeCurrent = sanitizeCutoff(current, safeTarget)
            if (safeCurrent == safeTarget) return safeTarget
            val clampedAlpha = if (alpha.isFinite()) alpha.coerceIn(0.0, 1.0) else 1.0
            val next = exp(ln(safeCurrent.toDouble()) + (ln(safeTarget.toDouble()) - ln(safeCurrent.toDouble())) * clampedAlpha)
            if (!next.isFinite()) return safeTarget
            return if (abs(next - safeTarget) < safeTarget * 0.001) safeTarget else next.toFloat()
        }

        private fun bytesPerSampleFor(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
    }
}
