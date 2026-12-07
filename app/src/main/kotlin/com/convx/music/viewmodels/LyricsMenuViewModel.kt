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
import com.convx.music.lyrics.LrcLibLyricsProvider
import com.convx.music.lyrics.LyricsHelper
import com.convx.music.lyrics.LyricsResult
import com.convx.music.lyrics.LyricsUtils
import com.convx.music.models.MediaMetadata
import com.convx.music.utils.NetworkConnectivityObserver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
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
    private val searchGeneration = AtomicLong(0L)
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
        if (title.isBlank() && artist.isBlank()) return
        val gen = searchGeneration.incrementAndGet()
        isLoading.value = true
        results.value = emptyList()
        job?.cancel()
        lyricsHelper.cancelCurrentLyricsJob()
        job =
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    lyricsHelper.getAllLyrics(mediaId, title, artist, duration, album) { result ->
                        if (searchGeneration.get() == gen) {
                            results.update {
                                it + result
                            }
                        }
                    }
                } finally {
                    if (searchGeneration.get() == gen) {
                        isLoading.value = false
                    }
                }
            }
    }

    fun cancelSearch() {
        searchGeneration.incrementAndGet()
        job?.cancel()
        job = null
        lyricsHelper.cancelCurrentLyricsJob()
        isLoading.value = false
    }

    fun evictCache(mediaId: String, title: String, artists: String) {
        val artistTitleKey = LyricsHelper.buildCacheKey(artists, title)
        lyricsHelper.evictCache(mediaId, artistTitleKey)
    }

    fun refetchLyrics(
        mediaMetadata: MediaMetadata,
        lyricsEntity: LyricsEntity?,
    ) {
        val artistTitleKey = LyricsHelper.buildCacheKey(
            mediaMetadata.artists.joinToString { it.name },
            mediaMetadata.title
        )
        lyricsHelper.cancelInFlight(mediaMetadata.id)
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
        lyricsHelper.cancelInFlight(mediaMetadata.id)
        lyricsHelper.evictCache(mediaMetadata.id, artistTitleKey)
        viewModelScope.launch(Dispatchers.IO) {
            val wordSyncRegex = Regex("""<\d{1,2}:\d{2}\.\d{2,3}>|<[^:>]+:\d+(?:\.\d+)?:\d+(?:\.\d+)?>""")
            // Try LrcLib first only if enabled in user settings, with aligned 10s timeout & LRC validation
            val lrcLibEnabled = LrcLibLyricsProvider.isEnabled(context)
            val lrcLibRaw = if (lrcLibEnabled) {
                try {
                    withTimeoutOrNull(10_000L) {
                        LrcLibLyricsProvider.getLyrics(
                            id = mediaMetadata.id,
                            title = mediaMetadata.title,
                            artist = artistsString,
                            duration = mediaMetadata.duration,
                            album = mediaMetadata.album?.title
                        ).getOrNull()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            val lrcLibResult = lrcLibRaw?.takeIf { candidate ->
                candidate.isNotBlank() &&
                    candidate != LyricsEntity.LYRICS_NOT_FOUND &&
                    (mediaMetadata.duration <= 0 ||
                        !LyricsUtils.TIME_REGEX.containsMatchIn(candidate) ||
                        LyricsUtils.isValidLrcForDuration(candidate, mediaMetadata.duration))
            }

            val finalPair: Pair<String, String>? = if (!lrcLibResult.isNullOrBlank() &&
                wordSyncRegex.containsMatchIn(lrcLibResult)
            ) {
                lrcLibResult to "LrcLib"
            } else {
                null
            }

            val (finalLyrics, finalProvider) = finalPair ?: if (!lrcLibResult.isNullOrBlank()) {
                lrcLibResult to "LrcLib"
            } else {
                val excluded = if (lrcLibEnabled) setOf(LrcLibLyricsProvider) else emptySet()
                val fallback = lyricsHelper.getLyrics(mediaMetadata, excludeProviders = excluded)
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
