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
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    private var currentLyricsJob: Job? = null

    suspend fun getLyrics(mediaMetadata: MediaMetadata): LyricsWithProvider {
        val artistsString = mediaMetadata.artists.joinToString { it.name }
        val providers = resolveLyricsProviders()
        val providerOrderSig = providers.joinToString(",") { it.name }
        val autoIdKey = buildAutoIdCacheKey(mediaMetadata.id, mediaMetadata.duration, providerOrderSig)
        val artistTitleKey = buildCacheKey(artistsString, mediaMetadata.title, mediaMetadata.duration, providerOrderSig)
        val cached = cache.get(autoIdKey)?.firstOrNull()
            ?: artistTitleKey.takeIf { it.isNotEmpty() && mediaMetadata.duration > 0 }?.let { cache.get(it)?.firstOrNull() }
        if (cached != null && cached.lyrics != LYRICS_NOT_FOUND && cached.lyrics.isNotBlank()) {
            return LyricsWithProvider(cached.lyrics, cached.providerName)
        }

        // Single-flight deduplication: if this song is already being fetched, await the existing request
        val existingDeferred = inFlightRequests[autoIdKey]
        if (existingDeferred != null && existingDeferred.isActive) {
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
        lateinit var deferred: Deferred<LyricsWithProvider>
        deferred = helperScope.async(start = CoroutineStart.LAZY) {
            try {
                for (provider in providers) {
                    if (!provider.isEnabled(context)) continue
                    if (isLocal && (provider === YouTubeLyricsProvider || provider === YouTubeSubtitleLyricsProvider)) continue
                    try {
                        val primaryResult = withTimeoutOrNull(8000L) {
                            provider.getLyrics(
                                mediaMetadata.id,
                                mediaMetadata.title,
                                artistsString,
                                mediaMetadata.duration,
                                mediaMetadata.album?.title,
                            )
                        } ?: continue

                        primaryResult.onSuccess { lyrics ->
                            if (lyrics.isNotBlank() && lyrics != LYRICS_NOT_FOUND) {
                                val isSynced = lyrics.startsWith("[")
                                if (isSynced && mediaMetadata.duration > 0 && !LyricsUtils.isValidLrcForDuration(lyrics, mediaMetadata.duration)) {
                                    Timber.w("Lyrics from ${provider.name} failed strict duration validation for ${mediaMetadata.title} (dur: ${mediaMetadata.duration}s), skipping...")
                                } else {
                                    val found = LyricsWithProvider(lyrics, provider.name)
                                    val resultList = listOf(LyricsResult(provider.name, lyrics))
                                    cache.put(autoIdKey, resultList)
                                    if (artistTitleKey.isNotEmpty() && mediaMetadata.duration > 0) {
                                        cache.put(artistTitleKey, resultList)
                                    }
                                    return@async found
                                }
                            }
                        }.onFailure {
                            if (it is CancellationException) throw it
                            reportException(it)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reportException(e)
                    }
                }

                LyricsWithProvider(
                    lyrics = LYRICS_NOT_FOUND,
                    provider = "Unknown",
                    shouldPersistNotFound = mediaMetadata.duration > 0,
                )
            } finally {
                inFlightRequests.remove(autoIdKey, deferred)
            }
        }

        val winner = inFlightRequests.compute(autoIdKey) { _, existing ->
            if (existing != null && existing.isActive) existing else deferred
        }!!
        if (winner !== deferred) {
            deferred.cancel()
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

        val providers = resolveLyricsProviders()
        val providerOrderSig = providers.joinToString(",") { it.name }
        val manualCacheKey = "manual:${buildCacheKey(songArtists, songTitle, duration, providerOrderSig)}"
        val cached = cache.get(manualCacheKey)
        if (cached != null && cached.size > 1) {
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
        currentLyricsJob = helperScope.launch {
            providers.forEach { provider ->
                if (provider.isEnabled(context)) {
                    if (isLocal && (provider === YouTubeLyricsProvider || provider === YouTubeSubtitleLyricsProvider)) {
                        return@forEach
                    }
                    try {
                        provider.getAllLyricsResults(mediaId, songTitle, songArtists, duration, album) { result ->
                            allResult += result
                            callback(result)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        reportException(e)
                    }
                }
            }
            if (allResult.isNotEmpty()) {
                cache.put(manualCacheKey, allResult)
            }
        }

        currentLyricsJob?.join()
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
        val normalized = artistTitleKey?.lowercase()?.filter { it.isLetterOrDigit() }?.takeIf { it.isNotEmpty() }
        val keysToRemove = cache.snapshot().keys.filter { key ->
            (mediaId != null && (key == mediaId || key.startsWith("auto:$mediaId:"))) ||
                (artistTitleKey != null && key.contains(artistTitleKey)) ||
                (normalized != null && key.contains(normalized))
        }
        keysToRemove.forEach { cache.remove(it) }
    }

    companion object {
        private const val MAX_CACHE_SIZE = 20

        internal fun isLocalMediaId(mediaId: String): Boolean =
            mediaId.startsWith("local_") || mediaId.startsWith("content://") || mediaId.startsWith("file://")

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
    val isSynced: Boolean = lyrics.startsWith("["),
    val firstVocalSeconds: Double? = null,
    val variantTag: String? = null,
    val isAutoTempo: Boolean = false,
)

data class LyricsWithProvider(
    val lyrics: String,
    val provider: String,
    val shouldPersistNotFound: Boolean = true,
)