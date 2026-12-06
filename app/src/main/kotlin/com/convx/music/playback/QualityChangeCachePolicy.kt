/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import java.io.IOException

/**
 * Thrown when `CacheDataSource` reaches the end of cached bytes for an unresolved DataSpec
 * (e.g. a partial or unknown-length cache hit) and attempts to open a non-HTTP upstream URI.
 */
class UnresolvedCachedStreamException(message: String) : IOException(message)

fun isUnresolvedCachedStreamException(throwable: Throwable?): Boolean =
    generateSequence(throwable) { it.cause }.any { it is UnresolvedCachedStreamException }

/**
 * Pure cache-routing policy for audio quality changes so offline downloaded tracks
 * never lose cached media or stall waiting on network resolution.
 */
object QualityChangeCachePolicy {
    fun shouldReloadOnQualityChange(
        isDownloaded: Boolean,
        isOnline: Boolean = false,
        isDataSaverEnabled: Boolean = false,
    ): Boolean = isOnline && !(isDownloaded && isDataSaverEnabled)

    fun shouldServeFromDownloadCache(
        isDownloaded: Boolean,
        bypassCacheForQualityChange: Boolean,
        isOnline: Boolean = false,
    ): Boolean = isDownloaded && !(bypassCacheForQualityChange && isOnline)

    fun offlineNavigationRepeatMode(
        repeatMode: Int,
        repeatModeOne: Int,
        repeatModeOff: Int,
    ): Int = if (repeatMode == repeatModeOne) repeatModeOff else repeatMode

    fun resolveStreamCacheKey(
        mediaId: String,
        isDownloadCompleted: Boolean,
        isOnlineOverride: Boolean,
        losslessOn: Boolean,
        forceStandard: Boolean,
        audioQualityName: String,
        bypassDownloadCache: Boolean = false,
    ): String = when {
        !forceStandard && losslessOn -> "$mediaId#flac"
        (isDownloadCompleted && (isOnlineOverride || bypassDownloadCache)) || !isDownloadCompleted ->
            "$mediaId#stream_$audioQualityName"
        else -> mediaId
    }

    fun buildFormatDiscriminator(
        mimeType: String?,
        itag: Int?,
    ): String? {
        if (itag != null && itag > 0) {
            return "itag_$itag"
        }
        val lower = mimeType?.lowercase().orEmpty()
        return when {
            lower.contains("flac") -> "flac"
            lower.contains("webm") || lower.contains("opus") -> "webm"
            lower.contains("mp4") || lower.contains("m4a") || lower.contains("aac") -> "m4a"
            lower.contains("mpeg") || lower.contains("mp3") -> "mp3"
            lower.contains("ogg") || lower.contains("vorbis") -> "ogg"
            else -> null
        }
    }

    /**
     * Resolves the actual cache key after stream resolution completes so a Tidal-to-YouTube
     * fallback never stores standard YouTube audio under `#flac`, and `AUTO` quality switches
     * between different containers (e.g. WebM vs M4A) never collide in the same key.
     */
    fun resolveActualStreamCacheKey(
        mediaId: String,
        isDownloadCompleted: Boolean,
        isOnlineOverride: Boolean,
        isTidalStream: Boolean,
        audioQualityName: String,
        formatDiscriminator: String? = null,
        bypassDownloadCache: Boolean = false,
    ): String = when {
        isTidalStream -> "$mediaId#flac"
        (isDownloadCompleted && (isOnlineOverride || bypassDownloadCache)) || !isDownloadCompleted -> {
            if (!formatDiscriminator.isNullOrBlank()) {
                "$mediaId#stream_${audioQualityName}_$formatDiscriminator"
            } else {
                "$mediaId#stream_$audioQualityName"
            }
        }
        else -> mediaId
    }

    fun isDownloadCacheEofProbe(
        isDownloadCompleted: Boolean,
        hasHeaderFromByteZero: Boolean,
        position: Long,
        downloadContentLength: Long,
    ): Boolean = isDownloadCompleted &&
        hasHeaderFromByteZero &&
        downloadContentLength > 0L &&
        position >= downloadContentLength

    /**
     * Ordered list of candidate `playerCache` keys for [mediaId], starting with [preferredKey]
     * and falling back across quality/lossless namespaces (and optionally the legacy plain key).
     */
    fun resolveCandidateCacheKeys(
        mediaId: String,
        preferredKey: String,
        allowLegacyPlainKey: Boolean = true,
        extraExistingKeys: Collection<String> = emptyList(),
    ): List<String> = buildList {
        fun addUnique(key: String) {
            if (key.isNotBlank() && !contains(key)) add(key)
        }
        addUnique(preferredKey)
        addUnique("$mediaId#stream_HIGH")
        extraExistingKeys
            .asSequence()
            .filter { it.startsWith("${mediaId}#stream_HIGH_") }
            .sorted()
            .forEach(::addUnique)
        addUnique("$mediaId#stream_AUTO")
        extraExistingKeys
            .asSequence()
            .filter { it.startsWith("${mediaId}#stream_AUTO_") }
            .sorted()
            .forEach(::addUnique)
        addUnique("$mediaId#stream_LOW")
        extraExistingKeys
            .asSequence()
            .filter { it.startsWith("${mediaId}#stream_LOW_") }
            .sorted()
            .forEach(::addUnique)
        addUnique("$mediaId#flac")
        if (allowLegacyPlainKey) {
            addUnique(mediaId)
        }
    }

    /**
     * Checks whether `playerCache` can satisfy a read starting at [position].
     * Online playback requires a known [contentLength] and a full contiguous chunk (never trusting
     * unknown-length stubs like 4x DJ probes or previously-skipped tracks), while offline playback
     * accepts any contiguous cached bytes starting at [position] so partial caches play.
     */
    fun canServeFromPlayerCache(
        isOnline: Boolean,
        position: Long,
        requestedLength: Long,
        contentLength: Long,
        chunkLength: Long,
        isCachedAt: (position: Long, length: Long) -> Boolean,
    ): Boolean {
        if (position < 0L) return false
        if (contentLength > 0L) {
            if (position == contentLength) {
                return isCachedAt(0L, 1L) && isCachedAt((contentLength - 1L).coerceAtLeast(0L), 1L)
            }
            if (position > contentLength) return false
        }
        return if (isOnline) {
            if (contentLength <= 0L) return false
            val remaining = (contentLength - position).coerceAtLeast(0L)
            val required = if (requestedLength > 0L) {
                minOf(requestedLength, remaining)
            } else {
                // Online open-ended playback requires the full remaining track to skip HTTP
                // URL resolution; otherwise resolve the URL upfront so CacheDataSource serves
                // cached bytes first and seamlessly streams the uncached tail without stalling.
                remaining
            }
            required > 0L && isCachedAt(position, required)
        } else {
            isCachedAt(position, 1L)
        }
    }

    /**
     * Resolves the best playable `playerCache` key for [mediaId] at [position].
     * Online playback stays strictly on [preferredKey] (or matching format-discriminated `AUTO` keys);
     * offline playback falls back across all candidate namespaces so cached tracks remain playable
     * even after quality/Tidal toggles.
     */
    fun findPlayableCacheKey(
        mediaId: String,
        preferredKey: String,
        position: Long,
        requestedLength: Long,
        chunkLength: Long,
        isOnline: Boolean,
        allowLegacyPlainKey: Boolean = true,
        extraExistingKeys: Collection<String> = emptyList(),
        contentLengthForKey: (String) -> Long,
        isCachedAt: (key: String, position: Long, length: Long) -> Boolean,
    ): String? {
        if (isOnline) {
            val onlineKeys = buildList {
                add(preferredKey)
                if (preferredKey.startsWith("$mediaId#stream_")) {
                    extraExistingKeys
                        .asSequence()
                        .filter { it.startsWith("${preferredKey}_") }
                        .sorted()
                        .forEach { if (it != preferredKey) add(it) }
                }
            }
            for (candidate in onlineKeys) {
                val contentLength = contentLengthForKey(candidate)
                if (canServeFromPlayerCache(
                        isOnline = true,
                        position = position,
                        requestedLength = requestedLength,
                        contentLength = contentLength,
                        chunkLength = chunkLength,
                        isCachedAt = { pos, len -> isCachedAt(candidate, pos, len) },
                    )
                ) {
                    return candidate
                }
            }
            return null
        }

        for (candidate in resolveCandidateCacheKeys(mediaId, preferredKey, allowLegacyPlainKey, extraExistingKeys)) {
            val contentLength = contentLengthForKey(candidate)
            if (canServeFromPlayerCache(
                    isOnline = false,
                    position = position,
                    requestedLength = requestedLength,
                    contentLength = contentLength,
                    chunkLength = chunkLength,
                    isCachedAt = { pos, len -> isCachedAt(candidate, pos, len) },
                )
            ) {
                return candidate
            }
        }
        return null
    }

    /**
     * Computes the cache length needed for a DataSpec read without failing tail reads
     * where the remaining bytes before EOF are shorter than [chunkLength], or failing
     * cached streams whose total [contentLength] is unknown (-1L).
     */
    fun requiredCacheLength(
        position: Long,
        requestedLength: Long,
        contentLength: Long,
        chunkLength: Long,
    ): Long {
        if (contentLength > 0L) {
            val remaining = (contentLength - position).coerceAtLeast(0L)
            return if (requestedLength > 0L) {
                minOf(requestedLength, remaining, chunkLength)
            } else {
                minOf(remaining, chunkLength)
            }
        }
        if (requestedLength > 0L) {
            return minOf(requestedLength, chunkLength)
        }
        return 1L
    }
}

object CacheCompletenessPolicy {
    const val MIN_COMPLETION_RATIO = 0.50f
    const val UNKNOWN_LENGTH_MIN_BYTES = 1_000_000L

    /**
     * Determines whether a cached stream entry is genuinely playable offline (not a 2-second
     * 300 KB buffer stub and not a mid-track seek fragment missing byte 0).
     */
    fun isPlayableCachedTrack(
        cachedBytes: Long,
        hasHeaderFromByteZero: Boolean,
        cacheContentLength: Long,
        formatContentLength: Long?,
    ): Boolean {
        if (!hasHeaderFromByteZero || cachedBytes <= 0L) return false
        val knownLength = when {
            cacheContentLength > 0L -> cacheContentLength
            formatContentLength != null && formatContentLength > 0L -> formatContentLength
            else -> -1L
        }
        return if (knownLength > 0L) {
            cachedBytes >= (knownLength * MIN_COMPLETION_RATIO).toLong()
        } else {
            cachedBytes >= UNKNOWN_LENGTH_MIN_BYTES
        }
    }
}
