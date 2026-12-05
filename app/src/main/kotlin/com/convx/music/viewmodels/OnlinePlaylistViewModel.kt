package com.convx.music.viewmodels

import android.content.Context
import android.util.LruCache
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterVideoSongs
import com.convx.music.constants.HideVideoSongsKey
import com.convx.music.constants.DataSaverEnabledKey
import com.convx.music.db.MusicDatabase
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class CachedPlaylistData(
    val playlist: PlaylistItem,
    val songs: List<SongItem>,
    val related: List<YTItem> = emptyList(),
    val continuation: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

object PlaylistMemoryCache {
    private const val MAX_ENTRIES = 30
    private const val TTL_MILLIS = 30 * 60 * 1000L // 30 minutes in RAM

    private val cache = LruCache<String, CachedPlaylistData>(MAX_ENTRIES)

    @Synchronized
    fun get(playlistId: String): CachedPlaylistData? {
        val entry = cache.get(playlistId) ?: return null
        if (System.currentTimeMillis() - entry.timestamp > TTL_MILLIS) {
            cache.remove(playlistId)
            return null
        }
        return entry
    }

    @Synchronized
    fun put(
        playlistId: String,
        playlist: PlaylistItem,
        songs: List<SongItem>,
        related: List<YTItem> = emptyList(),
        continuation: String? = null,
    ) {
        cache.put(
            playlistId,
            CachedPlaylistData(
                playlist = playlist,
                songs = songs,
                related = related,
                continuation = continuation,
                timestamp = System.currentTimeMillis(),
            )
        )
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
    }
}

@HiltViewModel
class OnlinePlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    database: MusicDatabase
) : ViewModel() {
    private val playlistId = savedStateHandle.get<String>("playlistId").orEmpty()

    val playlist = MutableStateFlow<PlaylistItem?>(null)
    val playlistSongs = MutableStateFlow<List<SongItem>>(emptyList())
    val relatedItems = MutableStateFlow<List<YTItem>>(emptyList())
    private val rawSongs = MutableStateFlow<List<SongItem>>(emptyList())
    private val loadMutex = Mutex()

    companion object {
        private const val MAX_PROACTIVE_PAGES = 10
        private const val MAX_PROACTIVE_SONGS = 1000
    }

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore = _isLoadingMore.asStateFlow()

    val dbPlaylist = database.playlistByBrowseId(playlistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    @Volatile
    var continuation: String? = null
        private set

    private var proactiveLoadJob: Job? = null

    init {
        // Fast sync restore from memory cache
        val cached = PlaylistMemoryCache.get(playlistId)
        if (cached != null) {
            playlist.value = cached.playlist
            rawSongs.value = cached.songs
            playlistSongs.value = applySongFilters(cached.songs)
            relatedItems.value = cached.related
            continuation = cached.continuation
            _isLoading.value = false
        }
        fetchInitialPlaylistData()
    }

    private fun fetchInitialPlaylistData() {
        if (playlistId.isBlank()) {
            _isLoading.value = false
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (playlistSongs.value.isEmpty() && playlist.value == null) {
                _isLoading.value = true
            }
            _error.value = null
            proactiveLoadJob?.cancel() // Cancel any ongoing proactive load

            YouTube.playlist(playlistId)
                .onSuccess { playlistPage ->
                    loadMutex.withLock {
                        playlist.value = playlistPage.playlist
                        rawSongs.value = playlistPage.songs
                        playlistSongs.value = applySongFilters(playlistPage.songs)
                        val related = playlistPage.related ?: emptyList()
                        relatedItems.value = related
                        continuation = playlistPage.songsContinuation
                        _isLoading.value = false

                        PlaylistMemoryCache.put(
                            playlistId = playlistId,
                            playlist = playlistPage.playlist,
                            songs = playlistPage.songs,
                            related = related,
                            continuation = playlistPage.songsContinuation,
                        )
                    }

                    if (continuation != null) {
                        startProactiveBackgroundLoading()
                    }
                }.onFailure { throwable ->
                    if (playlistSongs.value.isEmpty()) {
                        _error.value = throwable.message ?: "Failed to load playlist"
                    }
                    _isLoading.value = false
                    reportException(throwable)
                }
        }
    }

    private fun startProactiveBackgroundLoading() {
        proactiveLoadJob?.cancel() // Cancel previous job if any
        proactiveLoadJob = viewModelScope.launch(Dispatchers.IO) {
            var pagesLoaded = 0
            while (isActive && pagesLoaded < MAX_PROACTIVE_PAGES) {
                // If a manual loadMore is happening, pause proactive loading
                if (_isLoadingMore.value) {
                    break
                }
                val token = loadMutex.withLock {
                    if (rawSongs.value.size >= MAX_PROACTIVE_SONGS) null else continuation
                } ?: break

                YouTube.playlistContinuation(token)
                    .onSuccess { playlistContinuationPage ->
                        pagesLoaded++
                        loadMutex.withLock {
                            if (continuation != token) return@withLock
                            val mergedRaw = (rawSongs.value + playlistContinuationPage.songs).distinctBy { it.id }
                            rawSongs.value = mergedRaw
                            playlistSongs.value = applySongFilters(mergedRaw)
                            continuation = playlistContinuationPage.continuation

                            playlist.value?.let { currentPlaylist ->
                                PlaylistMemoryCache.put(
                                    playlistId = playlistId,
                                    playlist = currentPlaylist,
                                    songs = mergedRaw,
                                    related = relatedItems.value,
                                    continuation = continuation,
                                )
                            }
                        }
                    }.onFailure { throwable ->
                        reportException(throwable)
                        return@launch // Stop proactive loading on error
                    }
            }
        }
    }

    fun loadMoreSongs() {
        if (_isLoadingMore.value) return // Already loading more (manually)

        proactiveLoadJob?.cancel() // Cancel proactive loading to prioritize manual scroll
        _isLoadingMore.value = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val tokenForManualLoad = loadMutex.withLock { continuation } ?: return@launch
                YouTube.playlistContinuation(tokenForManualLoad)
                    .onSuccess { playlistContinuationPage ->
                        loadMutex.withLock {
                            if (continuation != tokenForManualLoad) return@withLock
                            val mergedRaw = (rawSongs.value + playlistContinuationPage.songs).distinctBy { it.id }
                            rawSongs.value = mergedRaw
                            playlistSongs.value = applySongFilters(mergedRaw)
                            continuation = playlistContinuationPage.continuation

                            playlist.value?.let { currentPlaylist ->
                                PlaylistMemoryCache.put(
                                    playlistId = playlistId,
                                    playlist = currentPlaylist,
                                    songs = mergedRaw,
                                    related = relatedItems.value,
                                    continuation = continuation,
                                )
                            }
                        }
                    }.onFailure { throwable ->
                        reportException(throwable)
                    }
            } finally {
                _isLoadingMore.value = false
                // Resume proactive loading if there's still a continuation
                if (continuation != null && isActive) {
                    startProactiveBackgroundLoading()
                }
            }
        }
    }

    fun retry() {
        proactiveLoadJob?.cancel()
        fetchInitialPlaylistData() // This will also restart proactive loading if applicable
    }

    private fun applySongFilters(songs: List<SongItem>): List<SongItem> {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        return songs
            .distinctBy { it.id }
            .filterVideoSongs(hideVideoSongs)
    }

    override fun onCleared() {
        super.onCleared()
        proactiveLoadJob?.cancel()
    }
}
