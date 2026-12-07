package com.convx.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LyricsEngineStabilizationTest {

    @Test
    fun timeRegexDistinguishesSectionHeadersFromSyncedTimestamps() {
        assertFalse(LyricsUtils.TIME_REGEX.containsMatchIn("[Intro]\nHello world"))
        assertFalse(LyricsUtils.TIME_REGEX.containsMatchIn("[Verse 1]\nSome lyrics"))
        assertTrue(LyricsUtils.TIME_REGEX.containsMatchIn("[00:12.00] Hello world"))
        assertTrue(LyricsUtils.TIME_REGEX.containsMatchIn("[ar:Artist]\n[00:12.500] Synced after metadata"))
    }

    @Test
    fun lyricsResultIsSyncedDefaultUsesTimeRegex() {
        val plainWithHeader = LyricsResult(
            providerName = "YouTube Music",
            lyrics = "[Intro]\nLa la la",
        )
        val synced = LyricsResult(
            providerName = "LrcLib",
            lyrics = "[ar:Artist]\n[00:12.00] Real synced line",
        )
        assertFalse(plainWithHeader.isSynced)
        assertTrue(synced.isSynced)
    }

    @Test
    fun deserializeProviderOrderNormalizesAliasesDeduplicatesAndAppendsDefaults() {
        assertEquals(
            listOf("LrcLib", "YouTubeMusic", "YouTubeSubtitle"),
            LyricsProviderRegistry.deserializeProviderOrder("KuGou,LrcLib"),
        )
        assertEquals(
            listOf("YouTubeMusic", "LrcLib", "YouTubeSubtitle"),
            LyricsProviderRegistry.deserializeProviderOrder("YouTube Music, YouTubeMusic, LrcLib"),
        )
        assertEquals(
            listOf("LrcLib", "YouTubeMusic", "YouTubeSubtitle"),
            LyricsProviderRegistry.deserializeProviderOrder(""),
        )
    }

    @Test
    fun evictCachePredicateProtectsAutoKeysAndHandlesBlankAndUriKeys() {
        val autoKey = "auto:video123:200:LrcLib"
        val manualKey = "manual:video123|artisttitle:200:LrcLib"
        val manualUriKey = "manual:content://media/external/audio/media/42|artisttitle:200:LrcLib"

        // artistTitleKey = "auto" must NEVER wipe auto:* keys
        assertFalse(LyricsHelper.shouldEvictCacheKey(autoKey, mediaId = null, artistTitleKey = "auto"))
        // Blank inputs must be safe no-ops
        assertFalse(LyricsHelper.shouldEvictCacheKey(autoKey, mediaId = "", artistTitleKey = ""))
        assertFalse(LyricsHelper.shouldEvictCacheKey(manualKey, mediaId = "   ", artistTitleKey = "   "))

        // Exact mediaId matches both auto and manual keys for that song only
        assertTrue(LyricsHelper.shouldEvictCacheKey(autoKey, mediaId = "video123", artistTitleKey = null))
        assertTrue(LyricsHelper.shouldEvictCacheKey(manualKey, mediaId = "video123", artistTitleKey = null))
        assertFalse(LyricsHelper.shouldEvictCacheKey("auto:other999:200:LrcLib", mediaId = "video123", artistTitleKey = null))

        // artistTitleKey matches manual URI key cleanly even when mediaId contains ':'
        assertTrue(LyricsHelper.shouldEvictCacheKey(manualUriKey, mediaId = null, artistTitleKey = "artisttitle"))
    }

    @Test
    fun isTransientLyricsErrorClassifiesNetworkAndRateLimitVsUnavailable() {
        assertTrue(LyricsHelper.isTransientLyricsError(IOException("Connection reset")))
        assertTrue(LyricsHelper.isTransientLyricsError(RuntimeException("HTTP 429 Too Many Requests")))
        assertTrue(LyricsHelper.isTransientLyricsError(RuntimeException("503 Service Unavailable")))
        assertFalse(LyricsHelper.isTransientLyricsError(IllegalStateException("Lyrics unavailable")))
        assertFalse(LyricsHelper.isTransientLyricsError(IllegalStateException("Instrumental track")))
        assertFalse(LyricsHelper.isTransientLyricsError(IllegalStateException("Lyrics endpoint not found")))
    }
}
