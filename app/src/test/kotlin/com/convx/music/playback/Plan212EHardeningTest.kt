/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.common.Player
import com.convx.music.extensions.togglePlayPause
import com.convx.music.utils.BotDetectionMitigator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException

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

        val endedPlayer = PlayerRecorder(Player.STATE_ENDED, playWhenReadyVal = true, mediaItemIndexVal = 3)
        endedPlayer.proxy.togglePlayPause()
        assertEquals(listOf(3 to 0L), endedPlayer.seekCalls)
        assertTrue(endedPlayer.playWhenReadyVal)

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
}
