package com.convx.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheResiliencePolicyTest {

    @Test
    fun resolveCandidateCacheKeysOrdersPreferredThenNamespacesAndDeduplicates() {
        assertEquals(
            listOf(
                "vid1#flac",
                "vid1#stream_HIGH",
                "vid1#stream_AUTO",
                "vid1#stream_LOW",
                "vid1",
            ),
            QualityChangeCachePolicy.resolveCandidateCacheKeys(
                mediaId = "vid1",
                preferredKey = "vid1#flac",
                allowLegacyPlainKey = true,
            )
        )
        assertEquals(
            listOf(
                "vid1#stream_HIGH",
                "vid1#stream_AUTO",
                "vid1#stream_LOW",
                "vid1#flac",
            ),
            QualityChangeCachePolicy.resolveCandidateCacheKeys(
                mediaId = "vid1",
                preferredKey = "vid1#stream_HIGH",
                allowLegacyPlainKey = false,
            )
        )
    }

    @Test
    fun canServeFromPlayerCacheRequiresFullChunkOnlineButAcceptsPartialOffline() {
        // Track has 4 MB total, but only first 2 MB is cached
        val totalLen = 4_000_000L
        val cachedBytes = 2_000_000L
        val isCachedAt: (Long, Long) -> Boolean = { pos, len ->
            pos >= 0L && (pos + len) <= cachedBytes
        }

        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 0L,
                requestedLength = -1L,
                contentLength = totalLen,
                chunkLength = 10_000_000L,
                isCachedAt = isCachedAt,
            )
        )
        assertTrue(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = false,
                position = 0L,
                requestedLength = -1L,
                contentLength = totalLen,
                chunkLength = 10_000_000L,
                isCachedAt = isCachedAt,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = false,
                position = 2_500_000L,
                requestedLength = -1L,
                contentLength = totalLen,
                chunkLength = 10_000_000L,
                isCachedAt = isCachedAt,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = false,
                position = totalLen,
                requestedLength = -1L,
                contentLength = totalLen,
                chunkLength = 10_000_000L,
                isCachedAt = isCachedAt,
            )
        )
    }

    @Test
    fun findPlayableCacheKeyFallsBackAcrossNamespacesOfflineOnly() {
        val cacheMap = mapOf("vid1#stream_LOW" to 1_500_000L)

        // Online: must NOT fall back to LOW when preferred is #flac
        assertNull(
            QualityChangeCachePolicy.findPlayableCacheKey(
                mediaId = "vid1",
                preferredKey = "vid1#flac",
                position = 0L,
                requestedLength = -1L,
                chunkLength = 10_000_000L,
                isOnline = true,
                contentLengthForKey = { 3_000_000L },
                isCachedAt = { key, pos, len -> (cacheMap[key] ?: 0L) >= pos + len },
            )
        )

        // Offline: falls back to #stream_LOW
        assertEquals(
            "vid1#stream_LOW",
            QualityChangeCachePolicy.findPlayableCacheKey(
                mediaId = "vid1",
                preferredKey = "vid1#flac",
                position = 0L,
                requestedLength = -1L,
                chunkLength = 10_000_000L,
                isOnline = false,
                contentLengthForKey = { 3_000_000L },
                isCachedAt = { key, pos, len -> (cacheMap[key] ?: 0L) >= pos + len },
            )
        )
    }

    @Test
    fun findPlayableCacheKeySkipsLegacyPlainKeyWhenDisallowed() {
        val cacheMap = mapOf("vid1" to 1_000_000L)
        assertNull(
            QualityChangeCachePolicy.findPlayableCacheKey(
                mediaId = "vid1",
                preferredKey = "vid1#stream_HIGH",
                position = 0L,
                requestedLength = -1L,
                chunkLength = 10_000_000L,
                isOnline = false,
                allowLegacyPlainKey = false,
                contentLengthForKey = { 3_000_000L },
                isCachedAt = { key, pos, len -> (cacheMap[key] ?: 0L) >= pos + len },
            )
        )
        assertEquals(
            "vid1",
            QualityChangeCachePolicy.findPlayableCacheKey(
                mediaId = "vid1",
                preferredKey = "vid1#stream_HIGH",
                position = 0L,
                requestedLength = -1L,
                chunkLength = 10_000_000L,
                isOnline = false,
                allowLegacyPlainKey = true,
                contentLengthForKey = { 3_000_000L },
                isCachedAt = { key, pos, len -> (cacheMap[key] ?: 0L) >= pos + len },
            )
        )
    }

    @Test
    fun rejectsShortBufferStubEvenOver300Kb() {
        // 350 KB buffered of a 4 MB track must NOT be listed in Cached Playlist
        assertFalse(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 350_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = 4_000_000L,
                formatContentLength = 4_000_000L,
            )
        )
    }

    @Test
    fun rejectsMidTrackSeekFragmentMissingByteZero() {
        assertFalse(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 3_800_000L,
                hasHeaderFromByteZero = false,
                cacheContentLength = 4_000_000L,
                formatContentLength = 4_000_000L,
            )
        )
    }

    @Test
    fun acceptsTrackAtOrAboveFiftyPercentOfCacheContentLength() {
        assertTrue(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 2_000_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = 4_000_000L,
                formatContentLength = 4_000_000L,
            )
        )
    }

    @Test
    fun fallsBackToFormatContentLengthWhenCacheLengthUnknown() {
        assertFalse(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 1_500_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = -1L,
                formatContentLength = 4_000_000L,
            )
        )
        assertTrue(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 2_100_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = -1L,
                formatContentLength = 4_000_000L,
            )
        )
    }

    @Test
    fun requiresOneMegabyteFloorWhenAllContentLengthsUnknown() {
        assertFalse(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 500_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = -1L,
                formatContentLength = null,
            )
        )
        assertTrue(
            CacheCompletenessPolicy.isPlayableCachedTrack(
                cachedBytes = 1_200_000L,
                hasHeaderFromByteZero = true,
                cacheContentLength = -1L,
                formatContentLength = 0L,
            )
        )
    }

    @Test
    fun resolveActualStreamCacheKeyUsesFlacOnlyForTidalStream() {
        assertEquals(
            "vid1#flac",
            QualityChangeCachePolicy.resolveActualStreamCacheKey(
                mediaId = "vid1",
                isDownloadCompleted = false,
                isOnlineOverride = false,
                isTidalStream = true,
                audioQualityName = "HIGH",
            )
        )
        // Tidal fallback to YouTube standard audio must NOT pollute #flac
        assertEquals(
            "vid1#stream_HIGH",
            QualityChangeCachePolicy.resolveActualStreamCacheKey(
                mediaId = "vid1",
                isDownloadCompleted = false,
                isOnlineOverride = false,
                isTidalStream = false,
                audioQualityName = "HIGH",
            )
        )
        assertEquals(
            "vid1#stream_AUTO",
            QualityChangeCachePolicy.resolveActualStreamCacheKey(
                mediaId = "vid1",
                isDownloadCompleted = true,
                isOnlineOverride = true,
                isTidalStream = false,
                audioQualityName = "AUTO",
            )
        )
    }

    @Test
    fun unresolvedCachedStreamExceptionTraversalDetectsNestedCause() {
        val root = UnresolvedCachedStreamException("eof")
        val wrapped = RuntimeException("loader", java.io.IOException("outer", root))
        assertTrue(isUnresolvedCachedStreamException(root))
        assertTrue(isUnresolvedCachedStreamException(wrapped))
        assertFalse(isUnresolvedCachedStreamException(java.io.IOException("network timeout")))
        assertFalse(isUnresolvedCachedStreamException(null))
    }

    @Test
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun dynamicLruCacheEvictorResizesLiveProtectsActiveTrackAndSupportsUnlimited() {
        val evictor = DynamicLruCacheEvictor(initialMaxBytes = 2_000L)
        val removedKeys = mutableListOf<String>()
        lateinit var cache: androidx.media3.datasource.cache.Cache
        cache = java.lang.reflect.Proxy.newProxyInstance(
            androidx.media3.datasource.cache.Cache::class.java.classLoader,
            arrayOf(androidx.media3.datasource.cache.Cache::class.java),
        ) { _, method, args ->
            if (method.name == "removeSpan") {
                val span = args[0] as androidx.media3.datasource.cache.CacheSpan
                removedKeys.add(span.key)
                evictor.onSpanRemoved(cache, span)
            }
            null
        } as androidx.media3.datasource.cache.Cache

        val spanA = androidx.media3.datasource.cache.CacheSpan("a#stream_HIGH", 0L, 600L, 100L, null)
        val spanB = androidx.media3.datasource.cache.CacheSpan("b#stream_HIGH", 0L, 600L, 200L, null)
        val spanC = androidx.media3.datasource.cache.CacheSpan("c#stream_HIGH", 0L, 600L, 300L, null)
        evictor.onSpanAdded(cache, spanA)
        evictor.onSpanAdded(cache, spanB)
        evictor.onSpanAdded(cache, spanC)
        assertTrue(removedKeys.isEmpty())

        // Resize down to 0 while protecting "a" -> "b" and "c" are evicted, "a" stays
        evictor.updateMaxBytes(cache, 0L, protectedMediaId = "a")
        assertEquals(0L, evictor.maxBytes)
        assertEquals(listOf("b#stream_HIGH", "c#stream_HIGH"), removedKeys)

        // Unlimited (-1L) never evicts
        removedKeys.clear()
        evictor.updateMaxBytes(cache, -1L)
        val spanD = androidx.media3.datasource.cache.CacheSpan("d#stream_HIGH", 0L, 5_000L, 400L, null)
        evictor.onSpanAdded(cache, spanD)
        assertEquals(-1L, evictor.maxBytes)
        assertTrue(removedKeys.isEmpty())
    }

    @Test
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun dynamicLruCacheEvictorTerminatesWhenRemoveSpanIsNoOp() {
        val evictor = DynamicLruCacheEvictor(initialMaxBytes = 2_000L)
        var removeCalls = 0
        val cache = java.lang.reflect.Proxy.newProxyInstance(
            androidx.media3.datasource.cache.Cache::class.java.classLoader,
            arrayOf(androidx.media3.datasource.cache.Cache::class.java),
        ) { _, method, _ ->
            if (method.name == "removeSpan") {
                removeCalls++
                // Intentionally do NOT call evictor.onSpanRemoved(...) to simulate SimpleCache no-op race
            }
            null
        } as androidx.media3.datasource.cache.Cache

        val spanA = androidx.media3.datasource.cache.CacheSpan("a#stream_HIGH", 0L, 600L, 100L, null)
        val spanB = androidx.media3.datasource.cache.CacheSpan("b#stream_HIGH", 0L, 600L, 200L, null)
        evictor.onSpanAdded(cache, spanA)
        evictor.onSpanAdded(cache, spanB)

        evictor.updateMaxBytes(cache, 0L)
        assertEquals(2, removeCalls)

        evictor.updateMaxBytes(cache, 0L)
        assertEquals(2, removeCalls)
    }

    @Test
    fun offlineNavigationRepeatModeMapsRepeatOneToOff() {
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_OFF,
            QualityChangeCachePolicy.offlineNavigationRepeatMode(
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE,
                repeatModeOne = androidx.media3.common.Player.REPEAT_MODE_ONE,
                repeatModeOff = androidx.media3.common.Player.REPEAT_MODE_OFF,
            )
        )
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_ALL,
            QualityChangeCachePolicy.offlineNavigationRepeatMode(
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL,
                repeatModeOne = androidx.media3.common.Player.REPEAT_MODE_ONE,
                repeatModeOff = androidx.media3.common.Player.REPEAT_MODE_OFF,
            )
        )
        assertEquals(
            androidx.media3.common.Player.REPEAT_MODE_OFF,
            QualityChangeCachePolicy.offlineNavigationRepeatMode(
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF,
                repeatModeOne = androidx.media3.common.Player.REPEAT_MODE_ONE,
                repeatModeOff = androidx.media3.common.Player.REPEAT_MODE_OFF,
            )
        )
    }

    @Test
    fun shouldServeFromDownloadCacheRespectsForcedNetworkResolveBypass() {
        assertFalse(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = true,
                isOnline = true,
            )
        )
        assertTrue(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = true,
                isOnline = false,
            )
        )
    }
}
