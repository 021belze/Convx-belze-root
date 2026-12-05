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
)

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
                        CachePlaylistUiState(
                            songs = filtered,
                            timestamps = timestamps,
                            isLoading = false,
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
    ) {
        val blocked = buildSet {
            addAll(protectedMediaIds)
            activeMediaId?.let(::add)
        }
        if (songId in blocked) return
        viewModelScope.launch(Dispatchers.IO) {
            val keys = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
                .filter { it == songId || it.startsWith("$songId#") }
            keys.forEach { key ->
                if (!playerCacheEvictor.isKeyProtected(key)) {
                    runCatching { playerCache.removeResource(key) }
                }
            }
            refreshNonce.update { it + 1 }
        }
    }
}
