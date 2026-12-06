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
 * The move a DJ pulls on the *outgoing* track's tail: a turntable brake.
 *
 * Idle it is a straight buffer copy. It emits exactly as many bytes as it
 * consumes, so the audio sink's rate is untouched and there is no way for
 * buffering to run away — the brake reads the ring more slowly than it fills,
 * letting the surplus fall off the back, which is fine because this only ever
 * runs on a player that is seconds from being released.
 */
@UnstableApi
class DjTailAudioProcessor : BaseAudioProcessor() {

    private enum class Mode { OFF, TAPE_STOP }

    private val stateLock = Any()

    @Volatile
    private var mode = Mode.OFF

    @Volatile
    private var pendingTapeStopDurationMs = 0L

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var channels = 0
    private var sampleRate = 0
    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 0
    private var isBigEndian = false

    private var ring = FloatArray(0)
    private var ringFrames = 0
    private var writeFrame = 0

    // Tape-stop state (mutated only on the audio thread)
    private var readPosition = 0.0
    private var tapeRate = 1.0
    private var tapeDecayPerFrame = 0.0

    /** Slow the track to a standstill over [durationMs], pitch falling with it. */
    fun startTapeStop(durationMs: Long) {
        if (durationMs <= 0L) return
        synchronized(stateLock) {
            pendingTapeStopDurationMs = durationMs
            mode = Mode.TAPE_STOP
        }
    }

    fun stop() {
        synchronized(stateLock) {
            pendingTapeStopDurationMs = 0L
            mode = Mode.OFF
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val bps = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
        if (bps == 0 ||
            inputAudioFormat.channelCount !in 1..2 ||
            inputAudioFormat.sampleRate <= 0
        ) {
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
            bytesPerSample = 0
            isBigEndian = false
            ring = FloatArray(0)
            ringFrames = 0
            writeFrame = 0
            return
        }
        val bps = when (format.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
        activeFormat = format
        channels = format.channelCount
        sampleRate = format.sampleRate
        encoding = format.encoding
        bytesPerSample = bps
        isBigEndian = encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
        ringFrames = sampleRate * RING_SECONDS
        // Lazily allocate the 4-second ring buffer only if tape-stop actually triggers.
        ring = FloatArray(0)
        writeFrame = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val output = replaceOutputBuffer(remaining)
        val frameSize = bytesPerSample * channels
        if (frameSize <= 0) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        val frameCount = remaining / frameSize

        val (currentMode, triggerMs) = synchronized(stateLock) {
            val activeMode = mode
            val pendingMs = if (activeMode == Mode.TAPE_STOP && pendingTapeStopDurationMs > 0L) {
                val ms = pendingTapeStopDurationMs
                pendingTapeStopDurationMs = 0L
                ms
            } else {
                0L
            }
            activeMode to pendingMs
        }

        when (currentMode) {
            Mode.OFF -> {
                output.put(inputBuffer)
                output.flip()
                return
            }
            Mode.TAPE_STOP -> {
                if (triggerMs > 0L) {
                    val frames = ((triggerMs * sampleRate) / 1000L).coerceAtLeast(1L)
                    tapeRate = 1.0
                    // Linear rate decay: the pitch drop a listener expects from a turntable
                    // losing power, and it reaches zero at the end of the window.
                    tapeDecayPerFrame = 1.0 / frames
                    readPosition = writeFrame.toDouble()
                }
                if (ring.isEmpty() && ringFrames > 0 && channels > 0) {
                    ring = FloatArray(ringFrames * channels)
                    writeFrame = 0
                    readPosition = 0.0
                }
                val previousInputOrder = inputBuffer.order()
                val previousOutputOrder = output.order()
                val targetOrder = if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
                inputBuffer.order(targetOrder)
                output.order(targetOrder)
                try {
                    brake(inputBuffer, output, frameCount)
                    while (inputBuffer.hasRemaining() && output.hasRemaining()) {
                        output.put(inputBuffer.get())
                    }
                } finally {
                    inputBuffer.order(previousInputOrder)
                    output.order(previousOutputOrder)
                }
            }
        }
        output.flip()
    }

    /** Reading the ring at a falling rate: tempo and pitch drop together, which
     *  is what makes it sound like a turntable rather than a fade. */
    private fun brake(input: ByteBuffer, output: ByteBuffer, frameCount: Int) {
        repeat(frameCount) {
            for (channel in 0 until channels) {
                ring[writeFrame * channels + channel] = readNormalizedSample(input)
            }
            writeFrame = (writeFrame + 1) % ringFrames

            if (tapeRate <= 0.0) {
                repeat(channels) { writeNormalizedSample(output, 0.0) }
                return@repeat
            }

            val base = Math.floor(readPosition).toInt()
            val fraction = readPosition - base
            val frameA = Math.floorMod(base, ringFrames)
            val frameB = (frameA + 1) % ringFrames
            val gain = (tapeRate / FADE_OUT_RATE_THRESHOLD).coerceIn(0.0, 1.0)
            for (channel in 0 until channels) {
                val a = ring[frameA * channels + channel].toDouble()
                val b = ring[frameB * channels + channel].toDouble()
                val interpolated = (a + (b - a) * fraction) * gain
                writeNormalizedSample(output, interpolated)
            }
            readPosition += tapeRate
            tapeRate = (tapeRate - tapeDecayPerFrame).coerceAtLeast(0.0)
        }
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

    private fun writeNormalizedSample(output: ByteBuffer, sample: Double) {
        val clamped = sample.coerceIn(-1.0, 1.0)
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> output.putFloat(clamped.toFloat())
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> {
                output.putShort((clamped * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val v = (clamped * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put((v and 0xFF).toByte())
                output.put(((v shr 8) and 0xFF).toByte())
                output.put(((v shr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                val v = (clamped * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put(((v shr 16) and 0xFF).toByte())
                output.put(((v shr 8) and 0xFF).toByte())
                output.put((v and 0xFF).toByte())
            }
            else -> {
                output.putInt((clamped * 2147483647.0).roundToInt())
            }
        }
    }

    override fun onFlush() {
        val target = if (hasPendingFormat) {
            hasPendingFormat = false
            pendingFormat
        } else {
            activeFormat
        }
        val resetTapeState = synchronized(stateLock) {
            if (pendingTapeStopDurationMs <= 0L) {
                mode = Mode.OFF
                true
            } else {
                false
            }
        }
        if (resetTapeState) {
            tapeRate = 1.0
            tapeDecayPerFrame = 0.0
            readPosition = 0.0
        }
        promoteFormat(target)
    }

    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        synchronized(stateLock) {
            mode = Mode.OFF
            pendingTapeStopDurationMs = 0L
        }
        tapeRate = 1.0
        tapeDecayPerFrame = 0.0
        readPosition = 0.0
        channels = 0
        sampleRate = 0
        encoding = C.ENCODING_INVALID
        bytesPerSample = 0
        isBigEndian = false
        ring = FloatArray(0)
        ringFrames = 0
        writeFrame = 0
    }

    companion object {
        private const val RING_SECONDS = 4
        private const val FADE_OUT_RATE_THRESHOLD = 0.15
    }
}
