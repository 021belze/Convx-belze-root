/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.convx.music.playback.audio.DelayAudioProcessor
import com.convx.music.playback.audio.DjTailAudioProcessor
import com.convx.music.playback.audio.LosslessStallWatchdogAudioProcessor
import com.convx.music.playback.audio.SilenceDetectorAudioProcessor
import com.convx.music.playback.audio.TrackAnalyzerAudioProcessor
import com.convx.music.utils.YTPlayerUtils
import com.music.innertube.models.response.PlayerResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioPipelineStabilityTest {

    private fun makeFormat(
        itag: Int,
        mimeType: String,
        url: String? = "https://example.com/audio",
        signatureCipher: String? = null,
        width: Int? = null,
    ) = PlayerResponse.StreamingData.Format(
        itag = itag,
        url = url,
        mimeType = mimeType,
        bitrate = 128_000,
        width = width,
        height = null,
        contentLength = 1_000_000L,
        quality = "tiny",
        fps = null,
        qualityLabel = null,
        averageBitrate = 128_000,
        audioQuality = "AUDIO_QUALITY_MEDIUM",
        approxDurationMs = "180000",
        audioSampleRate = 48_000,
        audioChannels = 2,
        loudnessDb = -5.0,
        lastModified = null,
        signatureCipher = signatureCipher,
        cipher = null,
        audioTrack = null,
    )

    @Test
    fun effectiveOffloadEnabledTurnsOffWheneverAnyDspOrControlFeatureIsActive() {
        assertTrue(
            effectiveOffloadEnabled(
                offloadPref = true,
                crossfadeEnabled = false,
                eqActive = false,
                skipSilenceEnabled = false,
                autoDjEnabled = false,
                isLosslessStream = false,
                playbackSpeed = 1f,
                playbackPitch = 1f,
            )
        )
        assertFalse(effectiveOffloadEnabled(false, false, false, false, false, false, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, true, false, false, false, false, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, true, false, false, false, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, false, true, false, false, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, false, false, true, false, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, false, false, false, true, 1f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, false, false, false, false, 1.15f, 1f))
        assertFalse(effectiveOffloadEnabled(true, false, false, false, false, false, 1f, 0.9f))
    }

    @Test
    fun isSupportedAudioFormatRejectsSurroundAndMissingUrls() {
        assertTrue(YTPlayerUtils.isSupportedAudioFormat(makeFormat(251, "audio/webm; codecs=\"opus\"")))
        assertTrue(YTPlayerUtils.isSupportedAudioFormat(makeFormat(140, "audio/mp4; codecs=\"mp4a.40.2\"", url = null, signatureCipher = "s=abc")))

        assertFalse(YTPlayerUtils.isSupportedAudioFormat(makeFormat(328, "audio/mp4; codecs=\"ec-3\"")))
        assertFalse(YTPlayerUtils.isSupportedAudioFormat(makeFormat(380, "audio/mp4; codecs=\"ac-3\"")))
        assertFalse(YTPlayerUtils.isSupportedAudioFormat(makeFormat(774, "audio/mp4; codecs=\"iamf\"")))
        assertFalse(YTPlayerUtils.isSupportedAudioFormat(makeFormat(243, "video/webm; codecs=\"vp9\"", width = 640)))
        assertFalse(YTPlayerUtils.isSupportedAudioFormat(makeFormat(251, "audio/webm; codecs=\"opus\"", url = null, signatureCipher = null)))
    }

    @Test
    fun silenceWatchdogAnalyzerAndDelayStageGaplessFormatsAndPreserveBufferOrder() {
        var silenceTriggered = 0
        val silence = SilenceDetectorAudioProcessor(minSilenceDurationUs = 1_000_000L) {
            silenceTriggered++
        }.apply { instantModeEnabled = true }

        val watchdog = LosslessStallWatchdogAudioProcessor(minStallDurationUs = 1_000_000L) {}
            .apply { armed = true }

        val analyzer = TrackAnalyzerAudioProcessor(onAnalysisReady = {}, analysisEnabled = { true })

        val delay = DelayAudioProcessor(delayMs = 50L).apply { wetMix = 0.4f }

        // Configure Track A: 16-bit LE stereo
        val fmt16 = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        listOf(silence, watchdog, analyzer, delay).forEach { it.configure(fmt16) }

        // Gapless pre-configure next track without flush: 16-bit for all, 24-bit for watchdog/analyzer
        val fmt16Hi = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        val fmt24 = AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT)
        silence.configure(fmt16Hi)
        delay.configure(fmt16Hi)
        watchdog.configure(fmt24)
        analyzer.configure(fmt24)

        // Caller buffer intentionally set to BIG_ENDIAN; processors must restore ByteOrder after queueInput.
        val tailBuffer = ByteBuffer.allocateDirect(64).order(ByteOrder.BIG_ENDIAN).apply {
            repeat(32) { putShort(1000) }
            flip()
        }
        listOf(silence, watchdog, analyzer, delay).forEach { proc ->
            tailBuffer.position(0)
            tailBuffer.order(ByteOrder.BIG_ENDIAN)
            proc.queueInput(tailBuffer)
            assertEquals(ByteOrder.BIG_ENDIAN, tailBuffer.order())
            assertEquals(64, proc.getOutput().remaining())
        }

        // Flush transitions cleanly to Track B, including unsupported AC3 -> NOT_SET transition
        val unsupported = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_AC3)
        listOf(silence, watchdog, analyzer, delay).forEach { proc ->
            proc.flush()
            val next = proc.configure(unsupported)
            assertEquals(AudioProcessor.AudioFormat.NOT_SET, next)
            proc.flush()
            assertFalse(proc.isActive())
        }
        assertEquals(0, silenceTriggered)
    }

    @Test
    fun plan212EAudioProcessorFlushAndResetContractsHold() {
        // 1. TrackAnalyzerAudioProcessor: flush() without pending format must preserve BeatTracker progress.
        var readyCount = 0
        val analyzer = TrackAnalyzerAudioProcessor(
            onAnalysisReady = { readyCount++ },
            analysisEnabled = { true },
        )
        analyzer.configure(AudioProcessor.AudioFormat(1_000, 1, C.ENCODING_PCM_16BIT))
        analyzer.resetForTrack(mediaId = "track-1", startPositionMs = 0L)

        fun feedMonoFrames(frames: Int) {
            val buf = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until frames) {
                buf.putShort(if (i % 500 < 20) 12_000 else 200)
            }
            buf.flip()
            analyzer.queueInput(buf)
        }

        // At 1_000 Hz, hopFrames = 10 -> MAX_ENVELOPE_FRAMES (2500) needs 25_000 frames total.
        feedMonoFrames(15_000)
        assertEquals(0, readyCount)
        analyzer.flush() // Simulates seek / Skip Silence toggle with no pending format change
        feedMonoFrames(11_000) // Only reaches 26_000 if pre-flush frames were kept
        assertEquals(1, readyCount)

        // 2. DelayAudioProcessor: onFlush() preserves wetMix/frozen; reset() clears them.
        val delay = DelayAudioProcessor(delayMs = 50L).apply {
            wetMix = 0.75f
            frozen = true
        }
        delay.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        delay.flush()
        assertEquals(0.75f, delay.wetMix, 1e-6f)
        assertTrue(delay.frozen)
        delay.reset()
        assertEquals(0f, delay.wetMix, 1e-6f)
        assertFalse(delay.frozen)

        // 3. DjTailAudioProcessor: preserves armed tape-stop across flush(), copies trailing bytes verbatim,
        //    and resets to passthrough on flush() once a brake has already run/completed.
        val djTail = DjTailAudioProcessor()
        djTail.configure(AudioProcessor.AudioFormat(1_000, 2, C.ENCODING_PCM_16BIT))
        djTail.startTapeStop(50L) // 50 frames @ 1 kHz
        djTail.flush() // Armed tape-stop (pendingTapeStopDurationMs > 0) must survive flush()
        // 60 stereo 16-bit frames (240 bytes) + 2 distinct trailing leftover bytes = 242 bytes total
        val oddTailInput = ByteBuffer.allocateDirect(242).order(ByteOrder.LITTLE_ENDIAN).apply {
            for (i in 0 until 60) {
                val sample = ((i + 1) * 400).coerceAtMost(24_000).toShort()
                putShort(sample)
                putShort((-sample).toShort())
            }
            put(0x5A.toByte())
            put(0x3C.toByte())
            flip()
        }
        djTail.queueInput(oddTailInput)
        val brakedOut = djTail.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(242, brakedOut.remaining())
        // Last stereo frame (index 59, past the 50-frame brake) must have decayed to silence (0, 0).
        assertEquals(0.toShort(), brakedOut.getShort(59 * 4))
        assertEquals(0.toShort(), brakedOut.getShort(59 * 4 + 2))
        // Trailing non-frame bytes must be preserved verbatim.
        assertEquals(0x5A.toByte(), brakedOut.get(240))
        assertEquals(0x3C.toByte(), brakedOut.get(241))

        // After brake completed (pendingTapeStopDurationMs == 0), flush() must reset back to Mode.OFF passthrough
        // instead of emitting permanent silence.
        djTail.flush()
        val afterFlushInput = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(10_000)
            putShort(-10_000)
            putShort(5_000)
            putShort(-5_000)
            flip()
        }
        djTail.queueInput(afterFlushInput)
        val passthroughOut = djTail.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(8, passthroughOut.remaining())
        assertEquals(10_000.toShort(), passthroughOut.getShort(0))
        assertEquals((-10_000).toShort(), passthroughOut.getShort(2))

        // Gapless pre-configure keeps active 2ch 16-bit framing (4 bytes/frame) until flush() promotes 1ch mono (2 bytes/frame).
        djTail.configure(AudioProcessor.AudioFormat(1_000, 1, C.ENCODING_PCM_16BIT))
        djTail.startTapeStop(1L) // 1 frame @ 1 kHz; active format must still be 2ch before flush()
        val preFlushBuf = ByteBuffer.allocateDirect(6).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(1_000)
            putShort(-1_000)
            // Bytes 4..5 are non-frame trailing bytes under 2ch (4 bytes/frame), so copied verbatim.
            put(0x5A.toByte())
            put(0x3C.toByte())
            flip()
        }
        djTail.queueInput(preFlushBuf)
        val preFlushOut = djTail.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(6, preFlushOut.remaining())
        assertEquals(0x5A.toByte(), preFlushOut.get(4))
        assertEquals(0x3C.toByte(), preFlushOut.get(5))

        // Arm a fresh 1ms (1-frame) brake across flush(), which promotes pending 1ch mono (2 bytes/frame).
        djTail.startTapeStop(1L)
        djTail.flush()
        val monoBuf = ByteBuffer.allocateDirect(6).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(2_000)
            putShort(3_000)
            putShort(4_000) // Frame index 2 (past 1-frame mono brake) must decay to silence (0).
            flip()
        }
        djTail.queueInput(monoBuf)
        val monoOut = djTail.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(6, monoOut.remaining())
        assertEquals(0.toShort(), monoOut.getShort(4))

        // 4. SilenceDetector & LosslessStallWatchdog honor cross-thread reset cleanly.
        var silenceHits = 0
        val silence = SilenceDetectorAudioProcessor(minSilenceDurationUs = 100_000L) {
            silenceHits++
        }.apply { instantModeEnabled = true }
        silence.configure(AudioProcessor.AudioFormat(1_000, 1, C.ENCODING_PCM_16BIT))
        val zeroBuf150ms = ByteBuffer.allocateDirect(300).order(ByteOrder.LITTLE_ENDIAN) // 150 frames @ 1kHz
        silence.queueInput(zeroBuf150ms)
        assertEquals(1, silenceHits)
        assertTrue(silence.isCurrentlySilent())
        silence.resetTracking()
        // Must immediately read false right after resetTracking(), before next queueInput().
        assertFalse(silence.isCurrentlySilent())
        zeroBuf150ms.position(0)
        silence.queueInput(zeroBuf150ms)
        assertEquals(2, silenceHits)
        assertTrue(silence.isCurrentlySilent())

        var stallHits = 0
        val watchdog = LosslessStallWatchdogAudioProcessor(minStallDurationUs = 100_000L) {
            stallHits++
        }.apply { armed = true }
        watchdog.configure(AudioProcessor.AudioFormat(1_000, 1, C.ENCODING_PCM_16BIT))
        zeroBuf150ms.position(0)
        watchdog.queueInput(zeroBuf150ms)
        assertEquals(1, stallHits)
        watchdog.resetForNewTrack()
        zeroBuf150ms.position(0)
        watchdog.queueInput(zeroBuf150ms)
        assertEquals(2, stallHits)
    }

    @Test
    fun trackAnalyzerClearsPartialTrackerWhenDisabledAndRespectsUpdatedStartPosition() {
        var enabled = true
        val analyzer = TrackAnalyzerAudioProcessor(
            onAnalysisReady = {},
            analysisEnabled = { enabled },
        )
        analyzer.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        analyzer.resetForTrack(mediaId = "trackA", startPositionMs = 0L)
        // Feed 1.2s of PCM while enabled -> energyProfile starts populating at 0ms.
        val pcmChunk = ByteBuffer.allocateDirect(44_100 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(44_100) { putShort(5_000) }
            flip()
        }
        analyzer.queueInput(pcmChunk)
        assertTrue(analyzer.energyProfile.isNotEmpty())

        // Toggle Auto-DJ OFF mid-song -> next queueInput must clear partial tracker state.
        enabled = false
        pcmChunk.position(0)
        analyzer.queueInput(pcmChunk)
        assertEquals(0, analyzer.energyProfile.size)

        // Toggle Auto-DJ back ON at 90s -> BeatTracker must honor startPositionMs=90_000L
        // (so energyProfile remains empty instead of writing a corrupt 0ms profile to DB).
        analyzer.resetForTrack(mediaId = "trackA", startPositionMs = 90_000L)
        enabled = true
        pcmChunk.position(0)
        analyzer.queueInput(pcmChunk)
        assertEquals(0, analyzer.energyProfile.size)
    }
}
