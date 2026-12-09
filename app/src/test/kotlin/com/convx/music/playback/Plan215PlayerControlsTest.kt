/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.Format
import androidx.media3.common.Player
import com.convx.music.db.entities.FormatEntity
import com.convx.music.ui.player.isValidQueueIndex
import com.convx.music.ui.player.resolveEffectiveBitrate
import com.convx.music.ui.player.shouldPrepareBeforePlay
import com.convx.music.ui.screens.equalizer.axion.shouldAutoApplyAxionEq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan215PlayerControlsTest {

    @Test
    fun `sanitizePlaybackSpeed clamps out-of-range and non-finite inputs`() {
        assertEquals(0.25f, sanitizePlaybackSpeed(0.05f), 0.0001f)
        assertEquals(2.0f, sanitizePlaybackSpeed(3.5f), 0.0001f)
        assertEquals(1.25f, sanitizePlaybackSpeed(1.25f), 0.0001f)
        assertEquals(1.0f, sanitizePlaybackSpeed(Float.NaN), 0.0001f)
        assertEquals(1.0f, sanitizePlaybackSpeed(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1.0f, sanitizePlaybackSpeed(Float.NEGATIVE_INFINITY), 0.0001f)
    }

    @Test
    fun `sanitizePlaybackPitch and pitchToSemitones guard zero negative and non-finite pitch`() {
        assertEquals(1.0f, sanitizePlaybackPitch(0f), 0.0001f)
        assertEquals(1.0f, sanitizePlaybackPitch(-1.5f), 0.0001f)
        assertEquals(1.0f, sanitizePlaybackPitch(Float.NaN), 0.0001f)
        assertEquals(0.5f, sanitizePlaybackPitch(0.1f), 0.0001f)
        assertEquals(2.0f, sanitizePlaybackPitch(4.0f), 0.0001f)

        assertEquals(0, pitchToSemitones(0f))
        assertEquals(0, pitchToSemitones(-2f))
        assertEquals(0, pitchToSemitones(Float.NaN))
        assertEquals(-12, pitchToSemitones(0.5f))
        assertEquals(12, pitchToSemitones(2.0f))

        for (semitone in -12..12) {
            assertEquals(semitone, pitchToSemitones(semitonesToPitch(semitone)))
        }
        assertEquals(1.0f, semitonesToPitch(0), 0.0001f)
    }

    @Test
    fun `non-default speed or pitch disables audio offload before playbackParameters are written`() {
        assertTrue(shouldDisableOffloadBeforePlaybackParams(1.25f, 1.0f, currentlyOffloadEnabled = true))
        assertTrue(shouldDisableOffloadBeforePlaybackParams(1.0f, semitonesToPitch(2), currentlyOffloadEnabled = true))
        assertFalse(shouldDisableOffloadBeforePlaybackParams(1.0f, 1.0f, currentlyOffloadEnabled = true))
        assertFalse(shouldDisableOffloadBeforePlaybackParams(1.25f, 1.0f, currentlyOffloadEnabled = false))

        assertFalse(
            effectiveOffloadEnabled(
                offloadPref = true,
                crossfadeEnabled = false,
                eqActive = false,
                skipSilenceEnabled = false,
                autoDjEnabled = false,
                isLosslessStream = false,
                playbackSpeed = 1.25f,
                playbackPitch = 1.0f,
            )
        )
        assertFalse(
            effectiveOffloadEnabled(
                offloadPref = true,
                crossfadeEnabled = false,
                eqActive = false,
                skipSilenceEnabled = false,
                autoDjEnabled = false,
                isLosslessStream = false,
                playbackSpeed = 1.0f,
                playbackPitch = semitonesToPitch(-1),
            )
        )
        assertTrue(
            effectiveOffloadEnabled(
                offloadPref = true,
                crossfadeEnabled = false,
                eqActive = false,
                skipSilenceEnabled = false,
                autoDjEnabled = false,
                isLosslessStream = false,
                playbackSpeed = 1.0f,
                playbackPitch = 1.0f,
            )
        )
    }

    @Test
    fun `queue index bounds and prepare policy reject invalid indices and prepare idle or ended`() {
        assertFalse(isValidQueueIndex(-1, 5))
        assertFalse(isValidQueueIndex(5, 5))
        assertFalse(isValidQueueIndex(0, 0))
        assertTrue(isValidQueueIndex(0, 5))
        assertTrue(isValidQueueIndex(4, 5))

        assertTrue(shouldPrepareBeforePlay(Player.STATE_IDLE))
        assertTrue(shouldPrepareBeforePlay(Player.STATE_ENDED))
        assertFalse(shouldPrepareBeforePlay(Player.STATE_BUFFERING))
        assertFalse(shouldPrepareBeforePlay(Player.STATE_READY))
    }

    @Test
    fun `resolveEffectiveBitrate prefers liveResolvedBitrate for Opus and blocks mismatched FLAC db fallback`() {
        val opusFormat = Format.Builder()
            .setSampleMimeType("audio/opus")
            .setCodecs("opus")
            .setAverageBitrate(Format.NO_VALUE)
            .setSampleRate(48000)
            .build()
        val flacDbFormat = FormatEntity(
            id = "song_1",
            itag = 0,
            mimeType = "audio/flac",
            codecs = "flac",
            bitrate = 950_000,
            sampleRate = 44100,
            contentLength = 30_000_000L,
            loudnessDb = null,
            playbackUrl = null,
        )
        val opusDbFormat = flacDbFormat.copy(
            mimeType = "audio/webm",
            codecs = "opus",
            bitrate = 136_000,
        )

        assertEquals(160_000, resolveEffectiveBitrate(opusFormat, flacDbFormat, liveResolvedBitrate = 160_000))
        assertNull(resolveEffectiveBitrate(opusFormat, flacDbFormat, liveResolvedBitrate = null))
        assertEquals(136_000, resolveEffectiveBitrate(opusFormat, opusDbFormat, liveResolvedBitrate = null))
    }

    @Test
    fun `shouldAutoApplyAxionEq stays off when EQ disabled via EQViewModel`() {
        assertFalse(shouldAutoApplyAxionEq(enabledPref = false, activeProfileId = null))
        assertFalse(shouldAutoApplyAxionEq(enabledPref = false, activeProfileId = "vivi_tuning"))
        assertTrue(shouldAutoApplyAxionEq(enabledPref = true, activeProfileId = null))
        assertTrue(shouldAutoApplyAxionEq(enabledPref = true, activeProfileId = "vivi_tuning"))
        assertFalse(shouldAutoApplyAxionEq(enabledPref = true, activeProfileId = "custom_autoeq"))
    }
}
