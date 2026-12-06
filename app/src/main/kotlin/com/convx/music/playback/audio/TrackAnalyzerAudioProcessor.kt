/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.convx.music.playback.dj.BeatTracker
import com.convx.music.playback.dj.KeyDetector
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Passive tap that feeds decoded PCM to [BeatTracker] and [KeyDetector].
 * Extends [BaseAudioProcessor] so gapless format changes are staged until [onFlush].
 */
@UnstableApi
class TrackAnalyzerAudioProcessor(
    private val onAnalysisReady: (AnalysisSnapshot) -> Unit,
    private val analysisEnabled: () -> Boolean = { true },
) : BaseAudioProcessor() {

    class AnalysisSnapshot(
        val mediaId: String?,
        val generation: Long,
        val beatSnapshot: BeatTracker.StateSnapshot,
        val keySnapshot: KeyDetector.StateSnapshot?,
    )

    private val lock = Any()

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    private var configuredSampleRate = 0
    private var channelCount = 0
    private var bytesPerSample = 0
    private var isFloatEncoding = false
    private var isBigEndian = false
    private var tracker: BeatTracker? = null
    private var keyDetector: KeyDetector? = null

    private var reported = false
    private var pendingStartPositionMs = 0L
    private var boundMediaId: String? = null
    private var generation = 0L

    val currentGeneration: Long
        get() = synchronized(lock) { generation }

    private fun bytesPerSampleFor(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val bps = bytesPerSampleFor(inputAudioFormat.encoding)
        val unsupported = bps == 0 || inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0
        if (unsupported) {
            Timber.tag(TAG).w(
                "No DJ analysis for this stream: encoding=${inputAudioFormat.encoding} " +
                    "channels=${inputAudioFormat.channelCount} rate=${inputAudioFormat.sampleRate}"
            )
            synchronized(lock) {
                pendingFormat = AudioProcessor.AudioFormat.NOT_SET
                hasPendingFormat = true
            }
            return AudioProcessor.AudioFormat.NOT_SET
        }
        synchronized(lock) {
            pendingFormat = inputAudioFormat
            hasPendingFormat = true
            if (activeFormat == AudioProcessor.AudioFormat.NOT_SET) {
                promoteFormatLocked(pendingFormat)
                hasPendingFormat = false
            }
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        synchronized(lock) {
            if (!hasPendingFormat) return
            hasPendingFormat = false
            promoteFormatLocked(pendingFormat)
        }
    }

    override fun onReset() {
        synchronized(lock) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            hasPendingFormat = false
            configuredSampleRate = 0
            channelCount = 0
            bytesPerSample = 0
            isFloatEncoding = false
            isBigEndian = false
            tracker = null
            keyDetector = null
            generation++
            boundMediaId = null
            pendingStartPositionMs = 0L
            reported = false
        }
    }

    private fun promoteFormatLocked(format: AudioProcessor.AudioFormat) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            configuredSampleRate = 0
            channelCount = 0
            bytesPerSample = 0
            isFloatEncoding = false
            isBigEndian = false
            tracker = null
            keyDetector = null
            return
        }
        val previousSampleRate = configuredSampleRate
        activeFormat = format
        channelCount = format.channelCount
        isFloatEncoding = format.encoding == C.ENCODING_PCM_FLOAT
        isBigEndian = format.encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            format.encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            format.encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
        bytesPerSample = bytesPerSampleFor(format.encoding)
        configuredSampleRate = format.sampleRate

        val shouldAllocate = analysisEnabled()
        if (!shouldAllocate) {
            tracker = null
            keyDetector = null
            reported = false
            return
        }
        if (previousSampleRate != configuredSampleRate || tracker == null || keyDetector == null) {
            tracker = BeatTracker(configuredSampleRate).also { it.beginAt(pendingStartPositionMs) }
            keyDetector = KeyDetector(configuredSampleRate)
            reported = false
        }
    }

    val energyProfile: ByteArray
        get() = synchronized(lock) { tracker?.energyProfile() ?: ByteArray(0) }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        analyze(inputBuffer)

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun analyze(buffer: ByteBuffer) {
        if (!analysisEnabled()) {
            synchronized(lock) {
                if (tracker != null || keyDetector != null) {
                    tracker = null
                    keyDetector = null
                    reported = false
                }
            }
            return
        }
        var readySnapshot: AnalysisSnapshot? = null
        synchronized(lock) {
            if (tracker == null && configuredSampleRate > 0) {
                tracker = BeatTracker(configuredSampleRate).also { it.beginAt(pendingStartPositionMs) }
                keyDetector = KeyDetector(configuredSampleRate)
            }
            val beatTracker = tracker ?: return
            val detector = keyDetector
            val frameSize = bytesPerSample * channelCount
            if (frameSize <= 0) return

            val previousOrder = buffer.order()
            buffer.order(if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
            try {
                val frameCount = buffer.remaining() / frameSize
                val basePosition = buffer.position()

                repeat(frameCount) { frameIndex ->
                    var sum = 0f
                    repeat(channelCount) { channelIndex ->
                        val sampleIndex = basePosition + (frameIndex * channelCount + channelIndex) * bytesPerSample
                        sum += readSample(buffer, sampleIndex)
                    }
                    val mono = sum / channelCount
                    beatTracker.accept(mono)
                    if (!reported) detector?.accept(mono)
                }

                if (!reported && beatTracker.isAnalysisComplete) {
                    reported = true
                    readySnapshot = AnalysisSnapshot(
                        mediaId = boundMediaId,
                        generation = generation,
                        beatSnapshot = beatTracker.snapshot(),
                        keySnapshot = detector?.snapshot(),
                    )
                }
            } finally {
                buffer.order(previousOrder)
            }
        }
        readySnapshot?.let { onAnalysisReady(it) }
    }

    private fun readSample(buffer: ByteBuffer, index: Int): Float = when {
        isFloatEncoding -> buffer.getFloat(index)
        bytesPerSample == 2 -> buffer.getShort(index) / 32768f
        bytesPerSample == 3 -> {
            if (isBigEndian) {
                val b0 = buffer.get(index).toInt()
                val b1 = buffer.get(index + 1).toInt() and 0xFF
                val b2 = buffer.get(index + 2).toInt() and 0xFF
                ((b0 shl 16) or (b1 shl 8) or b2) / 8388608f
            } else {
                val b0 = buffer.get(index).toInt() and 0xFF
                val b1 = buffer.get(index + 1).toInt() and 0xFF
                val b2 = buffer.get(index + 2).toInt()
                ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
            }
        }
        else -> buffer.getInt(index) / 2147483648f
    }

    fun resetForTrack(mediaId: String? = null, startPositionMs: Long = 0L) {
        synchronized(lock) {
            generation++
            boundMediaId = mediaId
            pendingStartPositionMs = startPositionMs
            reported = false
            tracker?.beginAt(startPositionMs)
            keyDetector?.reset()
        }
    }

    companion object {
        private const val TAG = "TrackAnalyzerAudioProc"
    }
}
