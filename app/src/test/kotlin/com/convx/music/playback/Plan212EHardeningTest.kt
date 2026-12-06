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

    @Test
    fun queueStatusFilterExplicitAndFilterVideoSongsAdjustMediaItemIndex() {
        fun meta(id: String, explicit: Boolean = false, isVideo: Boolean = false) =
            com.convx.music.models.MediaMetadata(
                id = id,
                title = id,
                artists = emptyList(),
                duration = 180,
                explicit = explicit,
                musicVideoType = if (isVideo) "MUSIC_VIDEO_TYPE_OMV" else null,
            )

        val items = listOf(
            meta("s0", explicit = true),
            meta("s1", isVideo = true),
            meta("s2"),
            meta("s3", explicit = true),
            meta("s4"),
        )
        val (afterExplicit, idxAfterExplicit) =
            com.convx.music.playback.queues.filterPreservingIndex(items, currentIndex = 4) { it.explicit }
        val (afterVideos, finalIdx) =
            com.convx.music.playback.queues.filterPreservingIndex(afterExplicit, currentIndex = idxAfterExplicit) {
                it.isVideoSong
            }
        assertEquals(listOf("s2", "s4"), afterVideos.map { it.id })
        assertEquals(1, finalIdx)
        assertEquals("s4", afterVideos[finalIdx].id)
    }

    @Test
    fun ytPremiumAudioFormatDetectionAndAuthenticatedClientPreference() {
        fun fmt(
            itag: Int,
            mimeType: String,
            bitrate: Int,
            audioQuality: String?,
            url: String? = "https://rr1.googlevideo.com/videoplayback",
        ) = com.music.innertube.models.response.PlayerResponse.StreamingData.Format(
            itag = itag,
            url = url,
            mimeType = mimeType,
            bitrate = bitrate,
            width = null,
            height = null,
            contentLength = 5_000_000L,
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = bitrate,
            audioQuality = audioQuality,
            approxDurationMs = "200000",
            audioSampleRate = 48_000,
            audioChannels = 2,
            loudnessDb = null,
            lastModified = null,
            signatureCipher = null,
            cipher = null,
            audioTrack = null,
        )

        fun response(
            status: String = "OK",
            formats: List<com.music.innertube.models.response.PlayerResponse.StreamingData.Format>,
        ) = com.music.innertube.models.response.PlayerResponse(
            responseContext = com.music.innertube.models.ResponseContext(
                visitorData = null,
                serviceTrackingParams = null,
            ),
            playabilityStatus = com.music.innertube.models.response.PlayerResponse.PlayabilityStatus(
                status = status,
                reason = null,
            ),
            playerConfig = null,
            streamingData = com.music.innertube.models.response.PlayerResponse.StreamingData(
                formats = null,
                adaptiveFormats = formats,
                expiresInSeconds = 21_600,
            ),
            videoDetails = null,
            playbackTracking = null,
        )

        val opus774 = fmt(774, "audio/webm; codecs=\"opus\"", 285_000, "AUDIO_QUALITY_HIGH")
        val opus774MetaOnly = fmt(774, "audio/webm; codecs=\"opus\"", 285_000, "AUDIO_QUALITY_HIGH", url = null)
        val aac141 = fmt(141, "audio/mp4; codecs=\"mp4a.40.2\"", 256_000, "AUDIO_QUALITY_HIGH")
        val freeOpus251 = fmt(251, "audio/webm; codecs=\"opus\"", 140_000, "AUDIO_QUALITY_MEDIUM")
        val freeAac140 = fmt(140, "audio/mp4; codecs=\"mp4a.40.2\"", 129_000, "AUDIO_QUALITY_MEDIUM")
        val unsupportedEc3 = fmt(328, "audio/mp4; codecs=\"ec-3\"", 384_000, "AUDIO_QUALITY_HIGH")

        assertTrue(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(opus774))
        assertTrue(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(opus774MetaOnly))
        assertTrue(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(aac141))
        assertFalse(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(freeOpus251))
        assertFalse(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(freeAac140))
        assertFalse(com.convx.music.utils.YTPlayerUtils.isPremiumAudioFormatMetadata(unsupportedEc3))

        val mainFreeResp = response(formats = listOf(freeOpus251, freeAac140))
        val metaPremiumResp = response(formats = listOf(opus774MetaOnly, freeOpus251))
        val metaFreeOnlyResp = response(formats = listOf(freeOpus251, freeAac140))
        val mainAlreadyPremiumResp = response(formats = listOf(opus774, freeOpus251))

        // Logged-in YT Premium: HIGH and unmetered AUTO prefer authenticated WEB_REMIX.
        assertTrue(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = true,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = false,
            )
        )
        assertTrue(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.AUTO,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = false,
            )
        )
        // Metered AUTO and LOW stay on fast MAIN_CLIENT.
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.AUTO,
                isMetered = true,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = true,
            )
        )
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.LOW,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = true,
            )
        )
        // Free account or guest never pays WEB_REMIX overhead.
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaFreeOnlyResp,
                sessionHasPremiumAudio = false,
            )
        )
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = false,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = true,
            )
        )
        // Session Premium falls back to session flag if metadata timed out (null),
        // but respects track-level proof when metadata OK has only free formats.
        assertTrue(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = null,
                sessionHasPremiumAudio = true,
            )
        )
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = false,
                mainPlayerResponse = mainFreeResp,
                metadataResponse = metaFreeOnlyResp,
                sessionHasPremiumAudio = true,
            )
        )
        // If MAIN_CLIENT already has a Premium format, no need to detour to WEB_REMIX.
        assertFalse(
            com.convx.music.utils.YTPlayerUtils.shouldPreferAuthenticatedForPremium(
                isLoggedIn = true,
                audioQuality = com.convx.music.constants.AudioQuality.HIGH,
                isMetered = false,
                mainPlayerResponse = mainAlreadyPremiumResp,
                metadataResponse = metaPremiumResp,
                sessionHasPremiumAudio = true,
            )
        )
    }

    @Test
    fun resolveEffectiveBitratePrefersLiveResolvedBitrateOverStaleDbDownloadForOpus() {
        val opusNoBitrate = androidx.media3.common.Format.Builder()
            .setSampleMimeType("audio/opus")
            .setCodecs("opus")
            .setAverageBitrate(androidx.media3.common.Format.NO_VALUE)
            .build()
        val staleDbFreeOpus = com.convx.music.db.entities.FormatEntity(
            id = "track1",
            itag = 251,
            mimeType = "audio/webm",
            codecs = "opus",
            bitrate = 135_000,
            sampleRate = 48_000,
            contentLength = 4_000_000L,
            loudnessDb = null,
            playbackUrl = null,
        )
        assertEquals(
            285_000,
            com.convx.music.ui.player.resolveEffectiveBitrate(
                playerFormat = opusNoBitrate,
                currentFormat = staleDbFreeOpus,
                liveResolvedBitrate = 285_000,
            )
        )
        // Codec mismatch guard: live FLAC ignores a low-bitrate Opus liveResolvedBitrate.
        val liveFlac = androidx.media3.common.Format.Builder()
            .setSampleMimeType("audio/flac")
            .setCodecs("flac")
            .setAverageBitrate(androidx.media3.common.Format.NO_VALUE)
            .build()
        val dbFlac = com.convx.music.db.entities.FormatEntity(
            id = "track1",
            itag = 9999,
            mimeType = "audio/flac",
            codecs = "flac",
            bitrate = 1_411_000,
            sampleRate = 44_100,
            contentLength = 25_000_000L,
            loudnessDb = null,
            playbackUrl = null,
        )
        assertEquals(
            1_411_000,
            com.convx.music.ui.player.resolveEffectiveBitrate(
                playerFormat = liveFlac,
                currentFormat = dbFlac,
                liveResolvedBitrate = 135_000,
            )
        )
    }
}
