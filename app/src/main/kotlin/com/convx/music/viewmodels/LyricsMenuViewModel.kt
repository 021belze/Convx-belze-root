/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.LyricsEntity
import com.convx.music.db.entities.Song
import com.convx.music.lyrics.LyricsHelper
import com.convx.music.lyrics.LyricsResult
import com.convx.music.models.MediaMetadata
import com.convx.music.utils.NetworkConnectivityObserver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LyricsMenuViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val lyricsHelper: LyricsHelper,
    val database: MusicDatabase,
    private val networkConnectivity: NetworkConnectivityObserver,
) : ViewModel() {
    private var job: Job? = null
    val results = MutableStateFlow(emptyList<LyricsResult>())
    val isLoading = MutableStateFlow(false)

    private val _isNetworkAvailable = MutableStateFlow(false)
    val isNetworkAvailable: StateFlow<Boolean> = _isNetworkAvailable.asStateFlow()

    private val _currentSong = mutableStateOf<Song?>(null)
    val currentSong: State<Song?> = _currentSong

    init {
        viewModelScope.launch {
            networkConnectivity.networkStatus.collect { isConnected ->
                _isNetworkAvailable.value = isConnected
            }
        }

        _isNetworkAvailable.value = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true // Assume connected as fallback
        }
    }

    fun setCurrentSong(song: Song) {
        _currentSong.value = song
    }

    fun search(
        mediaId: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ) {
        isLoading.value = true
        results.value = emptyList()
        job?.cancel()
        job =
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    lyricsHelper.getAllLyrics(mediaId, title, artist, duration, album) { result ->
                        results.update {
                            it + result
                        }
                    }
                } finally {
                    isLoading.value = false
                }
            }
    }

    fun cancelSearch() {
        job?.cancel()
        job = null
    }

    fun refetchLyrics(
        mediaMetadata: MediaMetadata,
        lyricsEntity: LyricsEntity?,
    ) {
        val artistTitleKey = LyricsHelper.buildCacheKey(
            mediaMetadata.artists.joinToString { it.name },
            mediaMetadata.title
        )
        lyricsHelper.evictCache(mediaMetadata.id, artistTitleKey)
        viewModelScope.launch(Dispatchers.IO) {
            val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
            if (lyricsWithProvider.lyrics.isNotBlank() && lyricsWithProvider.lyrics != LyricsEntity.LYRICS_NOT_FOUND) {
                database.query {
                    upsert(LyricsEntity(mediaMetadata.id, lyricsWithProvider.lyrics, lyricsWithProvider.provider))
                    updateLyricsOffset(mediaMetadata.id, 0)
                }
            }
        }
    }

    fun refetchWithLrcLibPriority(
        mediaMetadata: MediaMetadata,
        lyricsEntity: LyricsEntity?,
    ) {
        val artistsString = mediaMetadata.artists.joinToString { it.name }
        val artistTitleKey = LyricsHelper.buildCacheKey(artistsString, mediaMetadata.title)
        lyricsHelper.evictCache(mediaMetadata.id, artistTitleKey)
        viewModelScope.launch(Dispatchers.IO) {
            val wordSyncRegex = Regex("""<\d{1,2}:\d{2}\.\d{2,3}>|<[^:>]+:\d+(?:\.\d+)?:\d+(?:\.\d+)?>""")
            // Try LrcLib first only if enabled in user settings
            val lrcLibResult = if (com.convx.music.lyrics.LrcLibLyricsProvider.isEnabled(context)) {
                try {
                    com.convx.music.lyrics.LrcLibLyricsProvider.getLyrics(
                        id = mediaMetadata.id,
                        title = mediaMetadata.title,
                        artist = artistsString,
                        duration = mediaMetadata.duration,
                        album = mediaMetadata.album?.title
                    ).getOrNull()
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            val finalPair: Pair<String, String>? = if (!lrcLibResult.isNullOrBlank() &&
                lrcLibResult != LyricsEntity.LYRICS_NOT_FOUND &&
                wordSyncRegex.containsMatchIn(lrcLibResult)
            ) {
                lrcLibResult to "LrcLib"
            } else {
                null
            }

            val (finalLyrics, finalProvider) = finalPair ?: if (!lrcLibResult.isNullOrBlank() &&
                lrcLibResult != LyricsEntity.LYRICS_NOT_FOUND
            ) {
                lrcLibResult to "LrcLib"
            } else {
                val fallback = lyricsHelper.getLyrics(mediaMetadata)
                fallback.lyrics to fallback.provider
            }

            if (finalLyrics.isNotBlank() && finalLyrics != LyricsEntity.LYRICS_NOT_FOUND) {
                database.query {
                    upsert(LyricsEntity(mediaMetadata.id, finalLyrics, finalProvider))
                    updateLyricsOffset(mediaMetadata.id, 0)
                }
            }
        }
    }
}
