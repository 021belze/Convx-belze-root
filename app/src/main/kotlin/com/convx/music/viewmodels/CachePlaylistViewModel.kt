/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import com.convx.music.constants.HideExplicitKey
import com.convx.music.constants.HideVideoSongsKey
import com.convx.music.constants.DataSaverEnabledKey
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.Song
import com.convx.music.di.PlayerCache
import com.convx.music.extensions.filterExplicit
import com.convx.music.extensions.filterVideoSongs
import com.convx.music.playback.CacheCompletenessPolicy
import com.convx.music.playback.DownloadUtil
import com.convx.music.playback.QualityChangeCachePolicy
import com.convx.music.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CachePlaylistUiState(
    val songs: List<Song> = emptyList(),
    val timestamps: Map<String, Long> = emptyMap(),
    val isLoading: Boolean = true,
    val totalCacheBytes: Long = 0L,
)

internal fun filterRemovableCacheIds(
    candidateIds: Collection<String>,
    protectedMediaIds: Set<String>,
    activeMediaId: String?,
): Pair<List<String>, Int> {
    val blocked = buildSet {
        addAll(protectedMediaIds)
        activeMediaId?.let(::add)
    }
    val removable = ArrayList<String>(candidateIds.size)
    var skipped = 0
    for (id in candidateIds) {
        if (id in blocked) {
            skipped++
        } else {
            removable.add(id)
        }
    }
    return removable to skipped
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CachePlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    @PlayerCache private val playerCache: SimpleCache,
    private val playerCacheEvictor: com.convx.music.playback.DynamicLruCacheEvictor,
    private val downloadUtil: DownloadUtil,
) : ViewModel() {

    private val refreshNonce = MutableStateFlow(0)

    val uiState: StateFlow<CachePlaylistUiState> = refreshNonce
        .flatMapLatest {
            flow {
                while (true) {
                    val result = try {
                        val prefs = context.dataStore.data.first()
                        val hideExplicit = prefs[HideExplicitKey] ?: false
                        val hideVideoSongs = (prefs[HideVideoSongsKey] ?: false) || (prefs[DataSaverEnabledKey] ?: false)
                        val keySnapshot = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
                        val keysByMediaId = keySnapshot
                            .filter { it.substringBefore('#').isNotBlank() }
                            .groupBy { it.substringBefore('#') }
                        val cachedIds = keysByMediaId.keys
                        kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                            downloadUtil.downloadsLoaded.await()
                        }
                        val completedDownloadIds = downloadUtil.downloads.value.values
                            .asSequence()
                            .filter { it.state == Download.STATE_COMPLETED }
                            .map { it.request.id }
                            .toSet()
                        val pureCacheIds = cachedIds.subtract(completedDownloadIds)

                        val songs = if (pureCacheIds.isNotEmpty()) {
                            database.getSongsByIds(pureCacheIds.toList())
                        } else {
                            emptyList()
                        }

                        val timestamps = HashMap<String, Long>(songs.size)
                        val completeSongs = songs.filter { song ->
                            val id = song.song.id
                            val candidateKeys = keysByMediaId[id].orEmpty()
                            var bestKey: String? = null
                            var bestBytes = 0L
                            for (key in candidateKeys) {
                                val contiguousBytes = playerCache.getCachedLength(key, 0L, Long.MAX_VALUE)
                                if (contiguousBytes <= bestBytes) continue
                                val matchingFormatLength = song.format?.takeIf { fmt ->
                                    val isKeyFlac = key.endsWith("#flac")
                                    val isFormatFlac = fmt.mimeType.contains("flac", ignoreCase = true)
                                    isKeyFlac == isFormatFlac
                                }?.contentLength
                                val playable = CacheCompletenessPolicy.isPlayableCachedTrack(
                                    cachedBytes = contiguousBytes,
                                    hasHeaderFromByteZero = contiguousBytes > 0L && playerCache.isCached(key, 0L, 1L),
                                    cacheContentLength = ContentMetadata.getContentLength(playerCache.getContentMetadata(key)),
                                    formatContentLength = matchingFormatLength,
                                )
                                if (playable) {
                                    bestBytes = contiguousBytes
                                    bestKey = key
                                }
                            }
                            if (bestKey != null) {
                                val lastTouchMs = runCatching {
                                    playerCache.getCachedSpans(bestKey).maxOfOrNull { it.lastTouchTimestamp } ?: 0L
                                }.getOrDefault(0L)
                                timestamps[id] = lastTouchMs
                                true
                            } else {
                                false
                            }
                        }

                        val filtered = completeSongs
                            .sortedByDescending { timestamps[it.song.id] ?: 0L }
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                        val totalBytes = runCatching { playerCache.cacheSpace }.getOrDefault(0L)
                        CachePlaylistUiState(
                            songs = filtered,
                            timestamps = timestamps,
                            isLoading = false,
                            totalCacheBytes = totalBytes,
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        com.convx.music.utils.reportException(e)
                        null
                    }

                    if (result != null) {
                        emit(result)
                    }
                    delay(5000)
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CachePlaylistUiState())

    fun removeSongFromCache(
        songId: String,
        protectedMediaIds: Set<String> = emptySet(),
        activeMediaId: String? = null,
        onSkipped: (() -> Unit)? = null,
    ) {
        val (removable, skipped) = filterRemovableCacheIds(
            candidateIds = listOf(songId),
            protectedMediaIds = protectedMediaIds,
            activeMediaId = activeMediaId,
        )
        if (removable.isEmpty()) {
            if (skipped > 0) onSkipped?.invoke()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val keys = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
                .filter { it == songId || it.startsWith("$songId#") }
            var evictorSkipped = false
            keys.forEach { key ->
                if (!playerCacheEvictor.isKeyProtected(key)) {
                    runCatching { playerCache.removeResource(key) }
                } else {
                    evictorSkipped = true
                }
            }
            if (evictorSkipped && onSkipped != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onSkipped.invoke()
                }
            }
            refreshNonce.update { it + 1 }
        }
    }

    fun removeSongsFromCache(
        songIds: Collection<String>,
        protectedMediaIds: Set<String> = emptySet(),
        activeMediaId: String? = null,
        onCompleted: ((removedCount: Int, skippedCount: Int) -> Unit)? = null,
    ) {
        val distinctIds = songIds.distinct()
        if (distinctIds.isEmpty()) return
        val (removable, initialSkipped) = filterRemovableCacheIds(
            candidateIds = distinctIds,
            protectedMediaIds = protectedMediaIds,
            activeMediaId = activeMediaId,
        )
        viewModelScope.launch(Dispatchers.IO) {
            val keySnapshot = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
            var removedCount = 0
            var skippedCount = initialSkipped
            for (songId in removable) {
                val matchingKeys = keySnapshot.filter { it == songId || it.startsWith("$songId#") }
                var anyProtected = false
                var anyRemoved = false
                for (key in matchingKeys) {
                    if (playerCacheEvictor.isKeyProtected(key)) {
                        anyProtected = true
                    } else {
                        runCatching { playerCache.removeResource(key) }
                        anyRemoved = true
                    }
                }
                if (anyProtected) {
                    skippedCount++
                }
                if (anyRemoved) {
                    removedCount++
                }
            }
            refreshNonce.update { it + 1 }
            if (onCompleted != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onCompleted(removedCount, skippedCount)
                }
            }
        }
    }

    fun clearAllCache(
        protectedMediaIds: Set<String> = emptySet(),
        activeMediaId: String? = null,
        onCompleted: ((skippedCount: Int) -> Unit)? = null,
    ) {
        val blocked = buildSet {
            addAll(protectedMediaIds)
            activeMediaId?.let(::add)
        }
        viewModelScope.launch(Dispatchers.IO) {
            val keySnapshot = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
            val skippedMediaIds = HashSet<String>()
            for (key in keySnapshot) {
                val baseId = key.substringBefore('#')
                if (baseId in blocked || key in blocked || playerCacheEvictor.isKeyProtected(key)) {
                    if (baseId.isNotBlank()) skippedMediaIds.add(baseId)
                } else {
                    runCatching { playerCache.removeResource(key) }
                }
            }
            refreshNonce.update { it + 1 }
            if (onCompleted != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onCompleted(skippedMediaIds.size)
                }
            }
        }
    }
}
