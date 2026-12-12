/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.filterExplicit
import com.music.innertube.pages.ExplorePage
import com.convx.music.constants.HideExplicitKey
import com.convx.music.db.MusicDatabase
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExploreViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
) : ViewModel() {
    val explorePage = MutableStateFlow<ExplorePage?>(null)

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private var loadJob: Job? = null

    private suspend fun load() {
        val thisJob = currentCoroutineContext()[Job]
        _isLoading.value = true
        _error.value = null
        try {
            val exploreResult = YouTube.explore()
            exploreResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val basePage = exploreResult.getOrNull()
            val rawAlbums = when {
                basePage != null && basePage.newReleaseAlbums.isNotEmpty() -> basePage.newReleaseAlbums
                else -> {
                    val fallbackResult = YouTube.newReleaseAlbums()
                    fallbackResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                    fallbackResult.getOrNull().orEmpty()
                }
            }

            if (basePage != null || rawAlbums.isNotEmpty()) {
                val artists: MutableMap<Int, String> = mutableMapOf()
                val favouriteArtists: MutableMap<Int, String> = mutableMapOf()
                database.allArtistsByPlayTime().first().let { list ->
                    var favIndex = 0
                    for ((artistsIndex, artist) in list.withIndex()) {
                        artists[artistsIndex] = artist.id
                        if (artist.artist.bookmarkedAt != null) {
                            favouriteArtists[favIndex] = artist.id
                            favIndex++
                        }
                    }
                }
                val sortedAlbums = rawAlbums
                    .distinctBy { it.id }
                    .sortedBy { album ->
                        val artistIds = album.artists.orEmpty().mapNotNull { it.id }
                        val firstArtistKey =
                            artistIds.firstNotNullOfOrNull { artistId ->
                                if (artistId in favouriteArtists.values) {
                                    favouriteArtists.entries.firstOrNull { it.value == artistId }?.key
                                } else {
                                    artists.entries.firstOrNull { it.value == artistId }?.key
                                }
                            } ?: Int.MAX_VALUE
                        firstArtistKey
                    }.filterExplicit(context.dataStore.get(HideExplicitKey, false))
                explorePage.value = (basePage ?: ExplorePage(
                    newReleaseAlbums = emptyList(),
                    moodAndGenres = emptyList(),
                )).copy(newReleaseAlbums = sortedAlbums)
            } else {
                val failure = exploreResult.exceptionOrNull()
                _error.value = failure?.message ?: "Failed to load explore"
                if (failure != null) reportException(failure)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            _error.value = t.message ?: "Failed to load explore"
            reportException(t)
        } finally {
            if (loadJob === thisJob) {
                _isLoading.value = false
            }
        }
    }

    init {
        refresh()
    }

    /** Re-fetches the explore page. Bound to the pull-to-refresh gesture. */
    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            load()
        }
    }

    fun retry() = refresh()
}
