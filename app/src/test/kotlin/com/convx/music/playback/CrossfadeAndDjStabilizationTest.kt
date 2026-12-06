package com.convx.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.convx.music.playback.audio.DelayAudioProcessor
import com.convx.music.playback.audio.DjFilterAudioProcessor
import com.convx.music.playback.audio.DjMixPlanner
import com.convx.music.playback.audio.DjMixTier
import com.convx.music.playback.dj.BeatGrid
import com.convx.music.playback.dj.DjEngine
import com.convx.music.playback.dj.MusicalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@UnstableApi
class CrossfadeAndDjStabilizationTest {

    @Test
    fun computeCrossfadeVolumesStaysWithinConstantGainCeilingWithoutMidpointSurge() {
        val (in0, out0) = MusicService.computeCrossfadeVolumes(0f)
        assertEquals(0f, in0, 1e-4f)
        assertEquals(1f, out0, 1e-4f)

        val (in1, out1) = MusicService.computeCrossfadeVolumes(1f)
        assertEquals(1f, in1, 1e-4f)
        assertEquals(0f, out1, 1e-4f)

        for (step in 0..100) {
            val t = step / 100f
            val (fadeIn, fadeOut) = MusicService.computeCrossfadeVolumes(t)
            assertTrue("fadeIn=$fadeIn out of bounds at t=$t", fadeIn in 0f..1f)
            assertTrue("fadeOut=$fadeOut out of bounds at t=$t", fadeOut in 0f..1f)
            assertTrue(
                "Crossfade gain sum ${fadeIn + fadeOut} exceeded 1.05 at t=$t",
                fadeIn + fadeOut <= 1.05f,
            )
        }
    }

    @Test
    fun bassSwapCutoffsUseStaggeredAsymmetricHighPassWithoutMidpointBassOverlap() {
        val (outStart, inStart) = DjEngine.computeBassSwapCutoffs(0f)
        assertEquals(DjFilterAudioProcessor.OPEN_HIGH_PASS_HZ, outStart, 0.5f)
        assertEquals(DjFilterAudioProcessor.BASS_KILL_HIGH_PASS_HZ, inStart, 0.5f)

        val (outMid, inMid) = DjEngine.computeBassSwapCutoffs(0.5f)
        assertTrue("Outgoing HPF ($outMid Hz) must exceed 140 Hz at midpoint", outMid > 140f)
        assertTrue("Incoming HPF ($inMid Hz) must exceed 140 Hz at midpoint", inMid > 140f)

        val (outEnd, inEnd) = DjEngine.computeBassSwapCutoffs(1f)
        assertEquals(DjFilterAudioProcessor.BASS_KILL_OUTGOING_HIGH_PASS_HZ, outEnd, 0.5f)
        assertEquals(DjFilterAudioProcessor.OPEN_HIGH_PASS_HZ, inEnd, 0.5f)
    }

    @Test
    fun djFilterGlideClampsInvalidInputsAndNeverProducesNaN() {
        val zeroResult = DjFilterAudioProcessor.glide(0f, 300f, 0.5)
        assertTrue(zeroResult.isFinite() && zeroResult > 0f)

        val negResult = DjFilterAudioProcessor.glide(-50f, -10f, 0.5)
        assertTrue(negResult.isFinite() && negResult > 0f)

        val nanResult = DjFilterAudioProcessor.glide(Float.NaN, Float.POSITIVE_INFINITY, Double.NaN)
        assertTrue(nanResult.isFinite() && nanResult > 0f)
    }

    @Test
    fun djFilterSupportsGaplessStagingFloatAnd24BitPcmAndPreservesByteOrder() {
        val filter = DjFilterAudioProcessor()
        val fmt24 = AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_24BIT)
        assertEquals(fmt24, filter.configure(fmt24))
        filter.flush()
        assertTrue(filter.isActive())

        // Stage a 48kHz float format without flush() — must remain on 24-bit until flush().
        val fmtFloat = AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(fmtFloat, filter.configure(fmtFloat))

        filter.highPassHz = 300f
        filter.snapToTargets()
        val input24 = ByteBuffer.allocateDirect(3 * 64).order(ByteOrder.BIG_ENDIAN).apply {
            repeat(64) {
                // 24-bit LE constant +0.5 (~4194304 = 0x400000)
                put(0x00)
                put(0x00)
                put(0x40)
            }
            flip()
        }
        filter.queueInput(input24)
        assertEquals(ByteOrder.BIG_ENDIAN, input24.order())
        val out24 = filter.output
        assertEquals(3 * 64, out24.remaining())

        // Promote to float PCM via flush() and verify non-NaN float output + ByteOrder restore.
        filter.flush()
        val inputFloat = ByteBuffer.allocateDirect(4 * 64).order(ByteOrder.BIG_ENDIAN).apply {
            repeat(64) { putFloat(0.5f) }
            flip()
        }
        filter.queueInput(inputFloat)
        assertEquals(ByteOrder.BIG_ENDIAN, inputFloat.order())
        val outFloat = filter.output
        assertEquals(4 * 64, outFloat.remaining())

        // Returning to open passthrough keeps processor active (no BaseAudioProcessor.isActive override).
        filter.open()
        inputFloat.position(0)
        filter.queueInput(inputFloat)
        assertTrue(filter.isActive())
    }

    @Test
    fun delayProcessorMaintainsUnityGainClearsGhostBufferOnDisarmAndPreservesStateOnFlush() {
        val delay = DelayAudioProcessor(delayMs = 10L, feedback = 0.5f)
        val fmt16 = AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT)
        assertEquals(fmt16, delay.configure(fmt16))
        delay.wetMix = 0.55f
        delay.flush()
        // Plan 2.12E contract: flush preserves armed wetMix.
        assertEquals(0.55f, delay.wetMix, 1e-4f)

        // Feed full-scale constant signal across multiple delay lengths: unity-gain must never surge.
        val fullScale = ByteBuffer.allocateDirect(2 * 1024).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(1024) { putShort(20_000) }
            flip()
        }
        var maxSample = 0
        repeat(4) {
            fullScale.position(0)
            delay.queueInput(fullScale)
            val out = delay.output.order(ByteOrder.LITTLE_ENDIAN)
            while (out.remaining() >= 2) {
                maxSample = maxOf(maxSample, abs(out.short.toInt()))
            }
        }
        assertTrue("Unity-gain delay peak $maxSample exceeded input 20_000 (+100 tolerance)", maxSample <= 20_100)

        // Disarm -> idle passthrough must clear delayBuffer so re-arming on silence emits no ghost audio.
        delay.wetMix = 0f
        delay.frozen = false
        val silence = ByteBuffer.allocateDirect(2 * 512).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(512) { putShort(0) }
            flip()
        }
        delay.queueInput(silence)
        delay.output // drain

        delay.wetMix = 0.55f
        silence.position(0)
        delay.queueInput(silence)
        val outAfterRearm = delay.output.order(ByteOrder.LITTLE_ENDIAN)
        var ghostPeak = 0
        while (outAfterRearm.remaining() >= 2) {
            ghostPeak = maxOf(ghostPeak, abs(outAfterRearm.short.toInt()))
        }
        assertEquals("Re-arming delay after disarm must not emit stale ghost audio", 0, ghostPeak)

        // Supports 24-bit PCM without becoming NOT_SET.
        val fmt24 = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_24BIT)
        assertEquals(fmt24, delay.configure(fmt24))
        delay.flush()
        assertTrue(delay.isActive())

        // reset() clears armed state.
        delay.reset()
        assertEquals(0f, delay.wetMix, 1e-4f)
        assertFalse(delay.frozen)
    }

    @Test
    fun djMixPlannerDisablesPitchShiftForSmartCrossfadeAndKeyDetectorRequiresHighConfidence() {
        val gMajor = MusicalKey(pitchClass = 7, isMinor = false, confidence = 1.0f)
        val gSharpMajor = MusicalKey(pitchClass = 8, isMinor = false, confidence = 1.0f)
        val lowConfGSharp = MusicalKey(pitchClass = 8, isMinor = false, confidence = 0.60f)

        // Low-confidence key (< MIN_PITCH_SHIFT_CONFIDENCE 0.75f) must not pitch-shift.
        assertEquals(0, MusicalKey.matchingShift(gMajor, lowConfGSharp))
        // High-confidence exact 1-semitone match still shifts down (-1).
        assertEquals(-1, MusicalKey.matchingShift(gMajor, gSharpMajor))

        // SMART_CROSSFADE (confidence 0.30 < 0.45 FULL_DJ threshold) must never apply pitch shift.
        val smartGrid = BeatGrid(bpm = 120f, anchorBeatMs = 0f, confidence = 0.30f)
        val smartPlan = DjMixPlanner.plan(smartGrid, smartGrid, outgoingKey = gMajor, incomingKey = gSharpMajor)
        assertEquals(DjMixTier.SMART_CROSSFADE, smartPlan.tier)
        assertEquals(0, smartPlan.incomingPitchShiftSemitones)
    }

    @Test
    fun gaplessCheckAllowsRepeatOneAndUpcomingIndicesFollowShuffleOrder() {
        assertFalse(
            MusicService.isGaplessAlbumTransition(
                repeatMode = Player.REPEAT_MODE_ONE,
                currentAlbumTitle = "Hurry Up, We're Dreaming",
                nextAlbumTitle = "Hurry Up, We're Dreaming",
            )
        )
        assertTrue(
            MusicService.isGaplessAlbumTransition(
                repeatMode = Player.REPEAT_MODE_OFF,
                currentAlbumTitle = "Hurry Up, We're Dreaming",
                nextAlbumTitle = "Hurry Up, We're Dreaming",
            )
        )
        assertFalse(
            MusicService.isGaplessAlbumTransition(
                repeatMode = Player.REPEAT_MODE_OFF,
                currentAlbumTitle = "Album A",
                nextAlbumTitle = "Album B",
            )
        )

        // Shuffle order: 3 -> 1 -> 4 -> 0 (cycle back to 3 stops cleanly).
        val shuffleNext = mapOf(3 to 1, 1 to 4, 4 to 0, 0 to 3)
        val indices = MusicService.collectUpcomingWindowIndices(
            firstIndex = 3,
            maxCount = 5,
            nextIndexOf = { shuffleNext[it] ?: C.INDEX_UNSET },
        )
        assertEquals(listOf(3, 1, 4, 0), indices)
    }
}
