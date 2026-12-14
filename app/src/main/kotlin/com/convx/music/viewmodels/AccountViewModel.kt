/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.utils.completed
import com.convx.music.constants.HideYoutubeShortsKey
import com.convx.music.ui.utils.resize
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AccountContentType {
    PLAYLISTS, ALBUMS, ARTISTS
}

@HiltViewModel
class AccountViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val playlists = MutableStateFlow<List<PlaylistItem>?>(null)
    val albums = MutableStateFlow<List<AlbumItem>?>(null)
    val artists = MutableStateFlow<List<ArtistItem>?>(null)

    val playlistsError = MutableStateFlow(false)
    val albumsError = MutableStateFlow(false)
    val artistsError = MutableStateFlow(false)

    // Selected content type for chips
    val selectedContentType = MutableStateFlow(AccountContentType.PLAYLISTS)

    private suspend fun loadPlaylists() {
        playlistsError.value = false
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            playlists.value = it.items.filterIsInstance<PlaylistItem>()
                .filterNot { item -> item.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts)
        }.onFailure {
            if (it is CancellationException) throw it
            reportException(it)
            playlistsError.value = true
            if (playlists.value == null) playlists.value = emptyList()
        }
    }

    private suspend fun loadAlbums() {
        albumsError.value = false
        YouTube.library("FEmusic_liked_albums").completed().onSuccess {
            albums.value = it.items.filterIsInstance<AlbumItem>()
        }.onFailure {
            if (it is CancellationException) throw it
            reportException(it)
            albumsError.value = true
            if (albums.value == null) albums.value = emptyList()
        }
    }

    private suspend fun loadArtists() {
        artistsError.value = false
        YouTube.library("FEmusic_library_corpus_artists").completed().onSuccess {
            artists.value = it.items.filterIsInstance<ArtistItem>().map { artist ->
                artist.copy(
                    thumbnail = artist.thumbnail?.resize(1200, 1200)
                )
            }
        }.onFailure {
            if (it is CancellationException) throw it
            reportException(it)
            artistsError.value = true
            if (artists.value == null) artists.value = emptyList()
        }
    }

    private var playlistsJob: Job? = null
    private var albumsJob: Job? = null
    private var artistsJob: Job? = null

    init {
        // Fetch all 3 tabs in parallel so opening Albums/Artists never blocks behind
        // up to 50 playlist continuation requests.
        playlistsJob = viewModelScope.launch(Dispatchers.IO) { loadPlaylists() }
        albumsJob = viewModelScope.launch(Dispatchers.IO) { loadAlbums() }
        artistsJob = viewModelScope.launch(Dispatchers.IO) { loadArtists() }

        // Listen for HideYoutubeShorts preference changes and reload playlists instantly
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: false }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    playlistsJob?.cancel()
                    playlistsJob = viewModelScope.launch(Dispatchers.IO) { loadPlaylists() }
                }
        }
    }

    fun reload(contentType: AccountContentType) {
        when (contentType) {
            AccountContentType.PLAYLISTS -> {
                playlistsJob?.cancel()
                playlists.value = null
                playlistsJob = viewModelScope.launch(Dispatchers.IO) { loadPlaylists() }
            }
            AccountContentType.ALBUMS -> {
                albumsJob?.cancel()
                albums.value = null
                albumsJob = viewModelScope.launch(Dispatchers.IO) { loadAlbums() }
            }
            AccountContentType.ARTISTS -> {
                artistsJob?.cancel()
                artists.value = null
                artistsJob = viewModelScope.launch(Dispatchers.IO) { loadArtists() }
            }
        }
    }

    fun setSelectedContentType(contentType: AccountContentType) {
        selectedContentType.value = contentType
    }
}
