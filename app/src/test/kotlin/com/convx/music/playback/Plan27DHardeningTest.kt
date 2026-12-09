/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import com.convx.music.constants.AudioQuality
import com.convx.music.utils.CrashHandler
import com.convx.music.viewmodels.resolveNextHomeContinuation
import com.music.innertube.models.IpVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan27DHardeningTest {

    @Test
    fun `UpcomingPrefetchPolicy guards all skip conditions and allows eligible online tracks`() {
        assertTrue(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1",
                nextMediaId = "song_2",
                repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true,
                isMetered = false,
                dataSaverOn = false,
                isNextLocal = false,
                isNextDownloadCompleted = false,
                hasValidCachedUrl = false,
                isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false,
                isCasting = false,
                isProbedOrPreloadedByDj = false,
            )
        )

        // Same song / repeat one / metered / data saver / offline / local / downloaded / cached / guest / cast / DJ / sleep
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_1", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_ONE,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = true, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = true, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = false, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = true,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = true, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = true, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = true,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = true, isCasting = false, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = true, isProbedOrPreloadedByDj = false,
            )
        )
        assertFalse(
            UpcomingPrefetchPolicy.shouldPrefetch(
                currentMediaId = "song_1", nextMediaId = "song_2", repeatMode = Player.REPEAT_MODE_OFF,
                isOnline = true, isMetered = false, dataSaverOn = false, isNextLocal = false,
                isNextDownloadCompleted = false, hasValidCachedUrl = false, isSleepTimerStoppingBeforeEnd = false,
                isListenTogetherGuest = false, isCasting = false, isProbedOrPreloadedByDj = true,
            )
        )
    }

    @Test
    fun `UpcomingPrefetchPolicy sleepTimer and snapshot invalidation behave accurately`() {
        assertFalse(UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(false, true, 0L, 180_000L, 10_000L))
        assertTrue(UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(true, true, 0L, 180_000L, 10_000L))
        assertTrue(UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(true, false, 60_000L, 180_000L, 10_000L))
        assertFalse(UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(true, false, 300_000L, 180_000L, 10_000L))
        assertTrue(UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(true, false, 30_000L, C.TIME_UNSET, 0L))

        val snap = UpcomingPrefetchPolicy.PrefetchSnapshot(
            networkGeneration = 1L,
            ipVersion = IpVersion.AUTO,
            audioQuality = AudioQuality.HIGH,
            dataSaverOn = false,
            losslessOn = true,
            tidalQuality = "LOSSLESS",
            tidalInstanceUrl = "https://tidal.example",
        )
        assertTrue(UpcomingPrefetchPolicy.isSnapshotStillValid(snap, snap.copy()))
        assertFalse(UpcomingPrefetchPolicy.isSnapshotStillValid(snap, snap.copy(networkGeneration = 2L)))
        assertFalse(UpcomingPrefetchPolicy.isSnapshotStillValid(snap, snap.copy(dataSaverOn = true)))
        assertFalse(UpcomingPrefetchPolicy.isSnapshotStillValid(snap, snap.copy(losslessOn = false)))
        assertFalse(UpcomingPrefetchPolicy.isSnapshotStillValid(snap, snap.copy(tidalQuality = "HI_RES_LOSSLESS")))
    }

    @Test
    fun `resolveNextHomeContinuation clears dead duplicate or repeated empty continuation tokens`() {
        assertNull(resolveNextHomeContinuation("tok_1", null, 3, 0))
        assertNull(resolveNextHomeContinuation("tok_1", "", 3, 0))
        assertNull(resolveNextHomeContinuation("tok_1", "tok_1", 3, 0))
        // Single filtered-out page still continues to the next token; 2 consecutive empty pages stop.
        assertEquals("tok_2", resolveNextHomeContinuation("tok_1", "tok_2", 0, 1))
        assertNull(resolveNextHomeContinuation("tok_1", "tok_2", 0, 2))
        assertEquals("tok_2", resolveNextHomeContinuation("tok_1", "tok_2", 2, 0))
    }

    @Test
    fun `CrashHandler suppresses crash activity only on background threads while restoring database`() {
        assertTrue(CrashHandler.shouldSuppressCrashActivity(isRestoring = true, isMainThread = false))
        assertFalse(CrashHandler.shouldSuppressCrashActivity(isRestoring = true, isMainThread = true))
        assertFalse(CrashHandler.shouldSuppressCrashActivity(isRestoring = false, isMainThread = false))
        assertFalse(CrashHandler.shouldSuppressCrashActivity(isRestoring = false, isMainThread = true))
    }
}
