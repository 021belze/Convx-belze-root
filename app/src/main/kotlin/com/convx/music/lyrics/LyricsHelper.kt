/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.lyrics

import android.content.Context
import android.util.LruCache
import com.convx.music.constants.LyricsProviderOrderKey
import com.convx.music.constants.PreferredLyricsProvider
import com.convx.music.constants.PreferredLyricsProviderKey
import com.convx.music.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.convx.music.extensions.toEnum
import com.convx.music.models.MediaMetadata
import com.convx.music.utils.NetworkConnectivityObserver
import com.convx.music.utils.dataStore
import com.convx.music.utils.reportException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import timber.log.Timber

@Singleton
class LyricsHelper
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val networkConnectivity: NetworkConnectivityObserver,
) {
    /**
     * Resolves the ordered list of lyrics providers from the user's saved priority order.
     * Falls back to migrating the legacy [PreferredLyricsProvider] enum if the new order
     * preference has not been written yet, ensuring a smooth upgrade for existing users.
     */
    private suspend fun resolveLyricsProviders(): List<LyricsProvider> {
        val preferences = context.dataStore.data.first()
        val orderString = preferences[LyricsProviderOrderKey].orEmpty()

        if (orderString.isNotBlank()) {
            return LyricsProviderRegistry.getOrderedProviders(orderString)
        }

        // Migration path: place the old preferred provider first in the default order
        val preferredEnum = preferences[PreferredLyricsProviderKey]
            .toEnum(PreferredLyricsProvider.LRCLIB)
        val preferredName = LyricsProviderRegistry.getProviderNameForEnum(preferredEnum)
        val defaultOrder = LyricsProviderRegistry.getDefaultProviderOrder()
        val migratedOrder = listOf(preferredName) + defaultOrder.filter { it != preferredName }
        return migratedOrder.mapNotNull { LyricsProviderRegistry.getProviderByName(it) }
    }



    private val cache = LruCache<String, List<LyricsResult>>(MAX_CACHE_SIZE)
    private val inFlightRequests = ConcurrentHashMap<String, Deferred<LyricsWithProvider>>()
    private val helperScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var currentLyricsJob: Job? = null

    suspend fun getLyrics(
        mediaMetadata: MediaMetadata,
        excludeProviders: Set<LyricsProvider> = emptySet(),
    ): LyricsWithProvider {
        val artistsString = mediaMetadata.artists.joinToString { it.name }
        val providers = resolveLyricsProviders().filter { it.isEnabled(context) && it !in excludeProviders }
        val providerOrderSig = providers.joinToString(",") { it.name }
        val autoIdKey = buildAutoIdCacheKey(mediaMetadata.id, mediaMetadata.duration, providerOrderSig)
        val cached = cache.get(autoIdKey)?.firstOrNull()
        if (cached != null && cached.lyrics != LYRICS_NOT_FOUND && cached.lyrics.isNotBlank()) {
            return LyricsWithProvider(cached.lyrics, cached.providerName)
        }

        // Single-flight deduplication keyed by (mediaId, enabledProviderOrderSig) without duration
        val inFlightKey = "${mediaMetadata.id}:$providerOrderSig"
        val existingDeferred = inFlightRequests[inFlightKey]
        if (existingDeferred != null && !existingDeferred.isCompleted && !existingDeferred.isCancelled) {
            existingDeferred.start()
            return existingDeferred.await()
        }

        // Check network connectivity before making network requests
        val isNetworkAvailable = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true
        }

        if (!isNetworkAvailable) {
            return LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown", shouldPersistNotFound = false)
        }

        val isLocal = isLocalMediaId(mediaMetadata.id)
        val eligibleProviders = providers.filterNot {
            isLocal && (it === YouTubeLyricsProvider || it === YouTubeSubtitleLyricsProvider)
        }
        lateinit var deferred: Deferred<LyricsWithProvider>
        deferred = helperScope.async(start = CoroutineStart.LAZY) {
            var hadTransientError = false
            val attemptedAnyProvider = eligibleProviders.isNotEmpty()
            try {
                suspend fun attemptProvider(provider: LyricsProvider): Pair<LyricsWithProvider?, Boolean> {
                    val timeoutMs = if (provider === LrcLibLyricsProvider) 10_000L else 6_000L
                    var transient = false
                    try {
                        val primaryResult = withTimeoutOrNull(timeoutMs) {
                            provider.getLyrics(
                                mediaMetadata.id,
                                mediaMetadata.title,
                                artistsString,
                                mediaMetadata.duration,
                                mediaMetadata.album?.title,
                            )
                        }
                        if (primaryResult == null) {
                            return null to true
                        }
                        var matched: LyricsWithProvider? = null
                        primaryResult.onSuccess { lyrics ->
                            if (lyrics.isNotBlank() && lyrics != LYRICS_NOT_FOUND) {
                                val isSynced = LyricsUtils.TIME_REGEX.containsMatchIn(lyrics)
                                if (isSynced && mediaMetadata.duration > 0 && !LyricsUtils.isValidLrcForDuration(lyrics, mediaMetadata.duration)) {
                                    Timber.w("Lyrics from ${provider.name} failed strict duration validation for ${mediaMetadata.title} (dur: ${mediaMetadata.duration}s), skipping...")
                                } else {
                                    matched = LyricsWithProvider(lyrics, provider.name)
                                }
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            if (isTransientLyricsError(it)) {
                                transient = true
                            }
                            reportException(it)
                        }
                        return matched to transient
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (isTransientLyricsError(e)) {
                            transient = true
                        }
                        reportException(e)
                        return null to transient
                    }
                }

                val primaryProvider = eligibleProviders.firstOrNull()
                if (primaryProvider != null) {
                    val (matched, transient) = attemptProvider(primaryProvider)
                    if (transient) hadTransientError = true
                    if (matched != null) {
                        cache.put(autoIdKey, listOf(LyricsResult(matched.provider, matched.lyrics)))
                        return@async matched
                    }
                }

                val fallbackProviders = eligibleProviders.drop(1)
                if (fallbackProviders.isNotEmpty()) {
                    val fallbackMatch = coroutineScope {
                        val tasks = fallbackProviders.map { provider ->
                            async { attemptProvider(provider) }
                        }
                        var winner: LyricsWithProvider? = null
                        for (i in tasks.indices) {
                            val (matched, transient) = tasks[i].await()
                            if (transient) hadTransientError = true
                            if (matched != null) {
                                winner = matched
                                for (j in (i + 1) until tasks.size) {
                                    tasks[j].cancel()
                                }
                                break
                            }
                        }
                        winner
                    }
                    if (fallbackMatch != null) {
                        cache.put(autoIdKey, listOf(LyricsResult(fallbackMatch.provider, fallbackMatch.lyrics)))
                        return@async fallbackMatch
                    }
                }

                LyricsWithProvider(
                    lyrics = LYRICS_NOT_FOUND,
                    provider = "Unknown",
                    shouldPersistNotFound = mediaMetadata.duration > 0 && !hadTransientError && attemptedAnyProvider,
                )
            } finally {
                inFlightRequests.remove(inFlightKey, deferred)
            }
        }

        val winner = inFlightRequests.compute(inFlightKey) { _, existing ->
            if (existing != null && !existing.isCompleted && !existing.isCancelled) existing else deferred
        }!!
        if (winner !== deferred) {
            deferred.cancel()
            winner.start()
            return winner.await()
        }
        deferred.start()
        return deferred.await()
    }

    suspend fun getAllLyrics(
        mediaId: String,
        songTitle: String,
        songArtists: String,
        duration: Int,
        album: String? = null,
        callback: (LyricsResult) -> Unit,
    ) {
        currentLyricsJob?.cancel()

        val providers = resolveLyricsProviders().filter { it.isEnabled(context) }
        val providerOrderSig = providers.joinToString(",") { it.name }
        val manualCacheKey = "manual:$mediaId|${buildCacheKey(songArtists, songTitle, duration, providerOrderSig)}"
        val cached = cache.get(manualCacheKey)
        if (cached != null && cached.isNotEmpty()) {
            cached.forEach { callback(it) }
            return
        }

        // Check network connectivity before making network requests
        val isNetworkAvailable = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true
        }

        if (!isNetworkAvailable) {
            return
        }

        val isLocal = isLocalMediaId(mediaId)
        val allResult = mutableListOf<LyricsResult>()
        val job = helperScope.launch {
            var hadProviderFailure = false
            providers.forEach { provider ->
                if (isLocal && (provider === YouTubeLyricsProvider || provider === YouTubeSubtitleLyricsProvider)) {
                    return@forEach
                }
                val timeoutMs = if (provider === LrcLibLyricsProvider) 12_000L else 8_000L
                try {
                    val completed = withTimeoutOrNull(timeoutMs) {
                        provider.getAllLyricsResults(mediaId, songTitle, songArtists, duration, album) { result ->
                            allResult += result
                            callback(result)
                        }
                        true
                    }
                    if (completed == null) {
                        hadProviderFailure = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    hadProviderFailure = true
                    reportException(e)
                }
            }
            if (allResult.isNotEmpty() && !hadProviderFailure) {
                cache.put(manualCacheKey, allResult)
            }
        }
        currentLyricsJob = job

        try {
            job.join()
        } finally {
            job.cancel()
            if (currentLyricsJob === job) {
                currentLyricsJob = null
            }
        }
    }

    fun cancelInFlight(mediaId: String) {
        if (mediaId.isBlank()) return
        val prefix = "$mediaId:"
        val iterator = inFlightRequests.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.startsWith(prefix)) {
                entry.value.cancel()
                iterator.remove()
            }
        }
    }

    fun cancelCurrentLyricsJob() {
        currentLyricsJob?.cancel()
        currentLyricsJob = null
    }

    fun cancelSearch() {
        cancelCurrentLyricsJob()
        inFlightRequests.values.forEach { it.cancel() }
        inFlightRequests.clear()
    }

    fun evictCache(mediaId: String? = null, artistTitleKey: String? = null) {
        if (mediaId == null && artistTitleKey == null) {
            cache.evictAll()
            return
        }
        val keysToRemove = cache.snapshot().keys.filter { key ->
            shouldEvictCacheKey(key, mediaId, artistTitleKey)
        }
        keysToRemove.forEach { cache.remove(it) }
    }

    companion object {
        private const val MAX_CACHE_SIZE = 64

        internal fun shouldEvictCacheKey(
            key: String,
            mediaId: String?,
            artistTitleKey: String?,
        ): Boolean {
            val safeMediaId = mediaId?.takeIf { it.isNotBlank() }
            val safeArtistTitle = artistTitleKey?.takeIf { it.isNotBlank() }
            val normalized = safeArtistTitle?.lowercase()?.filter { it.isLetterOrDigit() }?.takeIf { it.isNotEmpty() }
            if (safeMediaId == null && safeArtistTitle == null && normalized == null) return false
            val matchesMedia = safeMediaId != null && (
                key == safeMediaId ||
                    key.startsWith("auto:$safeMediaId:") ||
                    key.startsWith("manual:$safeMediaId|")
                )
            val matchesArtistTitle = (safeArtistTitle != null || normalized != null) &&
                key.startsWith("manual:") &&
                run {
                    val afterManual = key.removePrefix("manual:")
                    val keyBody = afterManual.substringAfter('|', "")
                    val keyBase = keyBody.substringBefore(':')
                    (safeArtistTitle != null && (keyBody == safeArtistTitle || keyBase == safeArtistTitle)) ||
                        (normalized != null && keyBase == normalized)
                }
            return matchesMedia || matchesArtistTitle
        }

        internal fun isLocalMediaId(mediaId: String): Boolean =
            mediaId.startsWith("local_") ||
                mediaId.startsWith("content://") ||
                mediaId.startsWith("file://") ||
                mediaId.startsWith("/")

        internal fun isTransientLyricsError(error: Throwable): Boolean {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 8) {
                if (current is IOException || current is TimeoutCancellationException) {
                    return true
                }
                val className = current::class.java.name
                if (className.contains("TimeoutException", ignoreCase = true) ||
                    className.contains("ConnectTimeout", ignoreCase = true) ||
                    className.contains("SocketTimeout", ignoreCase = true)
                ) {
                    return true
                }
                val msg = current.message.orEmpty()
                if (msg.contains("429") ||
                    msg.contains("timeout", ignoreCase = true) ||
                    msg.contains("timed out", ignoreCase = true) ||
                    msg.contains("502") ||
                    msg.contains("503") ||
                    msg.contains("504") ||
                    msg.contains("rate limit", ignoreCase = true)
                ) {
                    return true
                }
                current = current.cause
                depth++
            }
            return false
        }

        internal fun buildAutoIdCacheKey(mediaId: String, duration: Int, providerOrder: String = ""): String =
            "auto:$mediaId:$duration:$providerOrder"

        fun buildCacheKey(
            artists: String,
            title: String,
            duration: Int = -1,
            providerOrder: String = "",
        ): String {
            val base = "$artists $title".lowercase().filter { it.isLetterOrDigit() }
            if (base.isEmpty()) return ""
            return if (duration > 0 || providerOrder.isNotEmpty()) {
                "$base:$duration:$providerOrder"
            } else {
                base
            }
        }
    }
}

data class LyricsResult(
    val providerName: String,
    val lyrics: String,
    val trackName: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val durationSeconds: Int? = null,
    val isWordSynced: Boolean = false,
    val isSynced: Boolean = LyricsUtils.TIME_REGEX.containsMatchIn(lyrics),
    val firstVocalSeconds: Double? = null,
    val variantTag: String? = null,
    val isAutoTempo: Boolean = false,
)

data class LyricsWithProvider(
    val lyrics: String,
    val provider: String,
    val shouldPersistNotFound: Boolean = true,
)