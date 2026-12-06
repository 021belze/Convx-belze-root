package com.convx.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityChangeCachePolicyTest {

    @Test
    fun downloadedTrackDoesNotReloadOnQualityChangeWhenOffline() {
        assertFalse(QualityChangeCachePolicy.shouldReloadOnQualityChange(isDownloaded = true, isOnline = false))
    }

    @Test
    fun downloadedTrackReloadsOnQualityChangeWhenOnline() {
        assertTrue(QualityChangeCachePolicy.shouldReloadOnQualityChange(isDownloaded = true, isOnline = true))
    }

    @Test
    fun streamingTrackReloadsOnQualityChangeOnlyWhenOnline() {
        assertTrue(QualityChangeCachePolicy.shouldReloadOnQualityChange(isDownloaded = false, isOnline = true))
        assertFalse(QualityChangeCachePolicy.shouldReloadOnQualityChange(isDownloaded = false, isOnline = false))
    }

    @Test
    fun downloadedTrackServesDownloadCacheOfflineEvenWhenBypassSet() {
        assertTrue(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = true,
                isOnline = false,
            )
        )
        assertTrue(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = false,
                isOnline = false,
            )
        )
    }

    @Test
    fun downloadedTrackUsesDownloadFirstOnlineUntilExplicitQualityOverride() {
        assertTrue(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = false,
                isOnline = true,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = true,
                bypassCacheForQualityChange = true,
                isOnline = true,
            )
        )
    }

    @Test
    fun nonDownloadedTrackDoesNotServeFromDownloadCache() {
        assertFalse(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = false,
                bypassCacheForQualityChange = true,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.shouldServeFromDownloadCache(
                isDownloaded = false,
                bypassCacheForQualityChange = false,
            )
        )
    }

    @Test
    fun requiredCacheLengthClampsTailReadToRemainingBytes() {
        val chunk = 10_000_000L
        assertEquals(
            2_500_000L,
            QualityChangeCachePolicy.requiredCacheLength(
                position = 10_000_000L,
                requestedLength = -1L,
                contentLength = 12_500_000L,
                chunkLength = chunk,
            )
        )
    }

    @Test
    fun requiredCacheLengthRespectsExplicitRequestedLengthAndUnknownLengthFallback() {
        val chunk = 10_000_000L
        assertEquals(
            4_096L,
            QualityChangeCachePolicy.requiredCacheLength(
                position = 0L,
                requestedLength = 4_096L,
                contentLength = 25_000_000L,
                chunkLength = chunk,
            )
        )
        assertEquals(
            1L,
            QualityChangeCachePolicy.requiredCacheLength(
                position = 0L,
                requestedLength = -1L,
                contentLength = -1L,
                chunkLength = chunk,
            )
        )
    }

    @Test
    fun resolveStreamCacheKeyPreservesOnlineOverrideSuffixPastDownloadedLength() {
        val requiredPastEof = QualityChangeCachePolicy.requiredCacheLength(
            position = 2_000_000L,
            requestedLength = -1L,
            contentLength = 1_200_000L,
            chunkLength = 10_000_000L,
        )
        assertEquals(0L, requiredPastEof)
        assertEquals(
            "abc123#stream_HIGH",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = true,
                isOnlineOverride = true,
                losslessOn = false,
                forceStandard = false,
                audioQualityName = "HIGH",
            )
        )
    }

    @Test
    fun resolveStreamCacheKeyHandlesLosslessAndFallbacks() {
        assertEquals(
            "abc123#flac",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = true,
                isOnlineOverride = true,
                losslessOn = true,
                forceStandard = false,
                audioQualityName = "HIGH",
            )
        )
        assertEquals(
            "abc123#stream_LOW",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = true,
                isOnlineOverride = true,
                losslessOn = true,
                forceStandard = true,
                audioQualityName = "LOW",
            )
        )
        assertEquals(
            "abc123",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = true,
                isOnlineOverride = false,
                losslessOn = false,
                forceStandard = false,
                audioQualityName = "HIGH",
            )
        )
    }

    @Test
    fun resolveStreamCacheKeyIsolatesNonDownloadedStandardQualities() {
        assertEquals(
            "abc123#stream_LOW",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = false,
                isOnlineOverride = false,
                losslessOn = false,
                forceStandard = false,
                audioQualityName = "LOW",
            )
        )
        assertEquals(
            "abc123#stream_HIGH",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = false,
                isOnlineOverride = false,
                losslessOn = false,
                forceStandard = false,
                audioQualityName = "HIGH",
            )
        )
        assertEquals(
            "abc123#flac",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "abc123",
                isDownloadCompleted = false,
                isOnlineOverride = false,
                losslessOn = true,
                forceStandard = false,
                audioQualityName = "HIGH",
            )
        )
    }

    @Test
    fun canServeFromPlayerCacheRejectsUnknownLengthOnlineButAllowsOffline() {
        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 0L,
                requestedLength = -1L,
                contentLength = -1L,
                chunkLength = 10_000_000L,
                isCachedAt = { _, _ -> true },
            )
        )
        assertTrue(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = false,
                position = 0L,
                requestedLength = -1L,
                contentLength = -1L,
                chunkLength = 10_000_000L,
                isCachedAt = { _, _ -> true },
            )
        )
    }

    @Test
    fun downloadEofProbeRequiresCompletedHeaderAtOrPastContentLength() {
        assertTrue(
            QualityChangeCachePolicy.isDownloadCacheEofProbe(
                isDownloadCompleted = true,
                hasHeaderFromByteZero = true,
                position = 4_000_000L,
                downloadContentLength = 4_000_000L,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.isDownloadCacheEofProbe(
                isDownloadCompleted = true,
                hasHeaderFromByteZero = true,
                position = 3_999_999L,
                downloadContentLength = 4_000_000L,
            )
        )
        assertFalse(
            QualityChangeCachePolicy.isDownloadCacheEofProbe(
                isDownloadCompleted = false,
                hasHeaderFromByteZero = true,
                position = 4_000_000L,
                downloadContentLength = 4_000_000L,
            )
        )
    }

    @Test
    fun autoFormatDiscriminationAndBypassDownloadCacheNeverCollide() {
        val discWebm = QualityChangeCachePolicy.buildFormatDiscriminator("audio/webm; codecs=\"opus\"", 251)
        val discM4a = QualityChangeCachePolicy.buildFormatDiscriminator("audio/mp4; codecs=\"mp4a.40.2\"", 140)
        assertEquals("itag_251", discWebm)
        assertEquals("itag_140", discM4a)

        val autoWebmKey = QualityChangeCachePolicy.resolveActualStreamCacheKey(
            mediaId = "vid1",
            isDownloadCompleted = false,
            isOnlineOverride = false,
            isTidalStream = false,
            audioQualityName = "AUTO",
            formatDiscriminator = discWebm,
            bypassDownloadCache = true,
        )
        val autoM4aKey = QualityChangeCachePolicy.resolveActualStreamCacheKey(
            mediaId = "vid1",
            isDownloadCompleted = true,
            isOnlineOverride = false,
            isTidalStream = false,
            audioQualityName = "AUTO",
            formatDiscriminator = discM4a,
            bypassDownloadCache = true,
        )
        assertEquals("vid1#stream_AUTO_itag_251", autoWebmKey)
        assertEquals("vid1#stream_AUTO_itag_140", autoM4aKey)

        // bypassDownloadCache = true must never emit plain mediaId
        assertEquals(
            "vid1#stream_HIGH",
            QualityChangeCachePolicy.resolveStreamCacheKey(
                mediaId = "vid1",
                isDownloadCompleted = true,
                isOnlineOverride = false,
                losslessOn = false,
                forceStandard = false,
                audioQualityName = "HIGH",
                bypassDownloadCache = true,
            )
        )

        // findPlayableCacheKey discovers discriminated AUTO key via extraExistingKeys
        val matched = QualityChangeCachePolicy.findPlayableCacheKey(
            mediaId = "vid1",
            preferredKey = "vid1#stream_AUTO",
            position = 0L,
            requestedLength = -1L,
            chunkLength = 10_000_000L,
            isOnline = true,
            allowLegacyPlainKey = false,
            extraExistingKeys = listOf("vid1#stream_AUTO_itag_251"),
            contentLengthForKey = { k -> if (k == "vid1#stream_AUTO_itag_251") 3_500_000L else -1L },
            isCachedAt = { k, _, len -> k == "vid1#stream_AUTO_itag_251" && len <= 3_500_000L },
        )
        assertEquals("vid1#stream_AUTO_itag_251", matched)

        // Unknown-length auto key online returns null cleanly
        val notMatched = QualityChangeCachePolicy.findPlayableCacheKey(
            mediaId = "vid1",
            preferredKey = "vid1#stream_AUTO",
            position = 0L,
            requestedLength = -1L,
            chunkLength = 10_000_000L,
            isOnline = true,
            allowLegacyPlainKey = false,
            extraExistingKeys = listOf("vid1#stream_AUTO_itag_251"),
            contentLengthForKey = { -1L },
            isCachedAt = { _, _, _ -> true },
        )
        assertNull(notMatched)
    }

    @Test
    fun clampsExplicitRequestedLengthToRemainingContentAndAllowsExactEofProbe() {
        // Explicit DataSpec requestedLength larger than remaining tail bytes is clamped cleanly.
        assertEquals(
            2_000L,
            QualityChangeCachePolicy.requiredCacheLength(
                position = 8_000L,
                requestedLength = 5_000L,
                contentLength = 10_000L,
                chunkLength = 10_000_000L,
            )
        )

        // Exact-EOF probe online when full stream (head + tail) is cached succeeds instead of 416/offline error.
        assertTrue(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 4_000_000L,
                requestedLength = -1L,
                contentLength = 4_000_000L,
                chunkLength = 10_000_000L,
                isCachedAt = { pos, len -> pos >= 0L && (pos + len) <= 4_000_000L },
            )
        )

        // Exact-EOF probe fails if only partial bytes are cached (tail byte missing).
        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 4_000_000L,
                requestedLength = -1L,
                contentLength = 4_000_000L,
                chunkLength = 10_000_000L,
                isCachedAt = { pos, len -> pos >= 0L && (pos + len) <= 2_000_000L },
            )
        )
    }

    @Test
    fun dataSaverSkipsDownloadedReloadNonAutoUsesDiscriminatorAndOnlinePartialLargeTrackRequiresFullRemaining() {
        // Enabling Data Saver while playing a downloaded song online must NOT re-stream over cellular.
        assertFalse(
            QualityChangeCachePolicy.shouldReloadOnQualityChange(
                isDownloaded = true,
                isOnline = true,
                isDataSaverEnabled = true,
            )
        )
        assertTrue(
            QualityChangeCachePolicy.shouldReloadOnQualityChange(
                isDownloaded = false,
                isOnline = true,
                isDataSaverEnabled = true,
            )
        )

        // HIGH/LOW qualities isolate containers via formatDiscriminator to prevent WebM/M4A collisions.
        val highWebm = QualityChangeCachePolicy.resolveActualStreamCacheKey(
            mediaId = "vid2",
            isDownloadCompleted = false,
            isOnlineOverride = false,
            isTidalStream = false,
            audioQualityName = "HIGH",
            formatDiscriminator = "itag_251",
            bypassDownloadCache = true,
        )
        val highM4a = QualityChangeCachePolicy.resolveActualStreamCacheKey(
            mediaId = "vid2",
            isDownloadCompleted = false,
            isOnlineOverride = false,
            isTidalStream = false,
            audioQualityName = "HIGH",
            formatDiscriminator = "itag_140",
            bypassDownloadCache = true,
        )
        assertEquals("vid2#stream_HIGH_itag_251", highWebm)
        assertEquals("vid2#stream_HIGH_itag_140", highM4a)

        // Online open-ended read of a 30MB FLAC with only 12MB cached must return false so HTTP URL
        // is resolved upfront (avoiding a mid-song stop+prepare dropout at 12MB).
        assertFalse(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 0L,
                requestedLength = -1L,
                contentLength = 30_000_000L,
                chunkLength = 10_000_000L,
                isCachedAt = { pos, len -> pos >= 0L && (pos + len) <= 12_000_000L },
            )
        )
        // Once all 30MB are cached, online open-ended read succeeds directly from cache.
        assertTrue(
            QualityChangeCachePolicy.canServeFromPlayerCache(
                isOnline = true,
                position = 0L,
                requestedLength = -1L,
                contentLength = 30_000_000L,
                chunkLength = 10_000_000L,
                isCachedAt = { pos, len -> pos >= 0L && (pos + len) <= 30_000_000L },
            )
        )
    }
}
