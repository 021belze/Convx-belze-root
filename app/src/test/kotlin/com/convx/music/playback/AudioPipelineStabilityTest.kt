/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.convx.music.playback.audio.DelayAudioProcessor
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
}
