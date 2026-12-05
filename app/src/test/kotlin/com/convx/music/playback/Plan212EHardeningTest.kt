/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import com.convx.music.extensions.togglePlayPause
import com.convx.music.utils.BotDetectionMitigator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

class Plan212EHardeningTest {

    private class PlayerRecorder(
        var playbackStateVal: Int,
        var playWhenReadyVal: Boolean,
        var mediaItemIndexVal: Int = 2,
    ) {
        var prepareCalls = 0
        var playCalls = 0
        var pauseCalls = 0
        val seekCalls = mutableListOf<Pair<Int, Long>>()

        val proxy: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getPlaybackState" -> playbackStateVal
                "getPlayWhenReady" -> playWhenReadyVal
                "setPlayWhenReady" -> {
                    playWhenReadyVal = args!![0] as Boolean
                    Unit
                }
                "getCurrentMediaItemIndex" -> mediaItemIndexVal
                "prepare" -> {
                    prepareCalls++
                    Unit
                }
                "play" -> {
                    playCalls++
                    playWhenReadyVal = true
                    Unit
                }
                "pause" -> {
                    pauseCalls++
                    playWhenReadyVal = false
                    Unit
                }
                "seekTo" -> {
                    if (args != null && args.size == 2) {
                        seekCalls += (args[0] as Int) to (args[1] as Long)
                    } else if (args != null && args.size == 1) {
                        seekCalls += mediaItemIndexVal to (args[0] as Long)
                    }
                    Unit
                }
                "toString" -> "FakePlayer"
                "hashCode" -> 0
                "equals" -> false
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    Double::class.javaPrimitiveType -> 0.0
                    Void.TYPE -> Unit
                    else -> null
                }
            }
        } as Player
    }

    @Test
    fun togglePlayPauseRecoversIdleAndEndedStatesWithoutDoubleTap() {
        val idlePlayer = PlayerRecorder(Player.STATE_IDLE, playWhenReadyVal = true)
        idlePlayer.proxy.togglePlayPause()
        assertEquals(1, idlePlayer.prepareCalls)
        assertTrue(idlePlayer.playWhenReadyVal)

        val idlePausedPlayer = PlayerRecorder(Player.STATE_IDLE, playWhenReadyVal = false)
        idlePausedPlayer.proxy.togglePlayPause()
        assertEquals(1, idlePausedPlayer.prepareCalls)
        assertTrue(idlePausedPlayer.playWhenReadyVal)

        val endedPlayer = PlayerRecorder(Player.STATE_ENDED, playWhenReadyVal = true, mediaItemIndexVal = 3)
        endedPlayer.proxy.togglePlayPause()
        assertEquals(listOf(3 to 0L), endedPlayer.seekCalls)
        assertTrue(endedPlayer.playWhenReadyVal)

        val endedUnsetIndex = PlayerRecorder(Player.STATE_ENDED, playWhenReadyVal = false, mediaItemIndexVal = C.INDEX_UNSET)
        endedUnsetIndex.proxy.togglePlayPause()
        assertEquals(listOf(0 to 0L), endedUnsetIndex.seekCalls)
        assertTrue(endedUnsetIndex.playWhenReadyVal)

        val readyPlaying = PlayerRecorder(Player.STATE_READY, playWhenReadyVal = true)
        readyPlaying.proxy.togglePlayPause()
        assertFalse(readyPlaying.playWhenReadyVal)

        val readyPaused = PlayerRecorder(Player.STATE_READY, playWhenReadyVal = false)
        readyPaused.proxy.togglePlayPause()
        assertTrue(readyPaused.playWhenReadyVal)
    }

    @Test
    fun dynamicLruCacheEvictorIsKeyProtectedMatchesExactAndSuffixedKeysOnly() {
        val evictor = DynamicLruCacheEvictor(-1L)
        assertFalse(evictor.isKeyProtected("songA"))

        evictor.setProtectedMediaIds(setOf("songA", "id1"))
        assertTrue(evictor.isKeyProtected("songA"))
        assertTrue(evictor.isKeyProtected("songA#flac"))
        assertTrue(evictor.isKeyProtected("songA#stream_HIGH"))
        assertTrue(evictor.isKeyProtected("id1"))
        assertTrue(evictor.isKeyProtected("id1#stream_LOW"))

        assertFalse(evictor.isKeyProtected("id10"))
        assertFalse(evictor.isKeyProtected("id10#flac"))
        assertFalse(evictor.isKeyProtected("other_songA"))

        evictor.setProtectedMediaIds(emptySet())
        assertFalse(evictor.isKeyProtected("songA#flac"))
    }

    @Test
    fun botDetectionMitigatorIdentifiesPermanentErrorsAndWrappedNetworkCauses() {
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("This video is private"))
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("Video unavailable"))
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("Join this channel to get access to members-only content"))
        assertFalse(BotDetectionMitigator.isPermanentPlayabilityError("Sign in to confirm you're not a bot"))

        val wrappedTimeout = RuntimeException("All clients failed", SocketTimeoutException("connect timed out"))
        assertTrue(BotDetectionMitigator.isNetworkOrTimeoutError(wrappedTimeout))

        val wrappedDns = Exception("Stream failed", UnknownHostException("youtube.com"))
        assertTrue(BotDetectionMitigator.isNetworkOrTimeoutError(wrappedDns))

        assertFalse(BotDetectionMitigator.isNetworkOrTimeoutError(RuntimeException("Sign in to confirm you're not a bot")))
    }

    @Test
    fun sleepTimerDisplayRemainingGuardsTimeUnsetAndInactiveState() {
        assertEquals(
            0L,
            SleepTimer.computeDisplayRemainingMs(
                isActive = true,
                pauseWhenSongEnd = true,
                playerDurationMs = C.TIME_UNSET,
                playerPositionMs = 5_000L,
                timedRemainingMs = 0L,
            ),
        )
        assertEquals(
            0L,
            SleepTimer.computeDisplayRemainingMs(
                isActive = false,
                pauseWhenSongEnd = false,
                playerDurationMs = 180_000L,
                playerPositionMs = 10_000L,
                timedRemainingMs = 60_000L,
            ),
        )
        assertEquals(
            120_000L,
            SleepTimer.computeDisplayRemainingMs(
                isActive = true,
                pauseWhenSongEnd = true,
                playerDurationMs = 180_000L,
                playerPositionMs = 60_000L,
                timedRemainingMs = 0L,
            ),
        )
        assertEquals(
            45_000L,
            SleepTimer.computeDisplayRemainingMs(
                isActive = true,
                pauseWhenSongEnd = false,
                playerDurationMs = 180_000L,
                playerPositionMs = 60_000L,
                timedRemainingMs = 45_000L,
            ),
        )
    }

    @Test
    fun botDetectionMitigatorUsesLocaleRootUnderTurkishLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("VIDEO UNAVAILABLE"))
            assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("THIS VIDEO IS PRIVATE"))
            assertTrue(BotDetectionMitigator.isGeoError("NOT_AVAILABLE_IN_THIS_COUNTRY"))
            assertTrue(BotDetectionMitigator.isBotDetectionError("SIGN IN TO CONFIRM YOU'RE NOT A BOT"))
            assertTrue(BotDetectionMitigator.isNetworkOrTimeoutError(IOException("TIMED OUT")))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
