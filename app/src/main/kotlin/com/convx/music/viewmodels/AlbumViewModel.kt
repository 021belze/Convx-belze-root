/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.convx.music.db.MusicDatabase
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.convx.music.utils.Wikipedia
import com.convx.music.utils.AppleMusicAboutAlbum
import javax.inject.Inject

@HiltViewModel
class AlbumViewModel
@Inject
constructor(
    // A property, not a plain constructor param: refresh() is a member function,
    // and a bare param is only in scope for initializers and init blocks.
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val albumId = savedStateHandle.get<String>("albumId")!!
    val playlistId = MutableStateFlow("")
    val albumWithSongs =
        database
            .albumWithSongs(albumId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    var otherVersions = MutableStateFlow<List<AlbumItem>>(emptyList())
    var releasesForYou = MutableStateFlow<List<AlbumItem>>(emptyList())
    var description = MutableStateFlow<String?>(null)
    var descriptionRuns = MutableStateFlow<List<com.music.innertube.models.Run>?>(null)
    val isLoading = MutableStateFlow(true)
    val loadErrorRes = MutableStateFlow<Int?>(null)
    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        refresh()
    }

    /** Re-fetches the album page. Bound to the pull-to-refresh gesture. */
    fun refresh() {
        refreshJob?.cancel()
        var currentJob: kotlinx.coroutines.Job? = null
        currentJob = viewModelScope.launch {
            isLoading.value = true
            loadErrorRes.value = null
            try {
                val album = database.album(albumId).first()
                if (album?.description != null) {
                    description.value = album.description
                }
                if (album?.album?.isLocal == true) {
                    return@launch
                }
                val result = kotlinx.coroutines.withTimeoutOrNull(25_000L) {
                    YouTube.album(albumId)
                }
                if (result == null) {
                    loadErrorRes.value = com.convx.music.R.string.error_timeout
                    return@launch
                }
                result.onSuccess {
                    playlistId.value = it.album.playlistId
                    otherVersions.value = it.otherVersions
                    releasesForYou.value = it.releasesForYou
                    if (it.description != null) {
                        description.value = it.description
                    }
                    descriptionRuns.value = it.descriptionRuns
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        database.withTransaction {
                            if (album == null) {
                                insert(it)
                            } else {
                                update(album.album, it, album.artists)
                            }
                        }
                    }

                    val albumArtists = it.album.artists
                    if (albumArtists?.size == 1) {
                        albumArtists.firstOrNull()?.id?.let { artistId ->
                            viewModelScope.launch(Dispatchers.IO) {
                                val artistEntity = database.getArtistById(artistId)
                                if (artistEntity?.thumbnailUrl == null) {
                                    YouTube.artist(artistId).onSuccess { artistPage ->
                                        database.query {
                                            getArtistById(artistId)?.let { currentArtist ->
                                                update(currentArtist, artistPage)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (description.value == null && descriptionRuns.value == null) {
                        viewModelScope.launch(Dispatchers.IO) {
                            val artistName = album?.artists?.firstOrNull()?.name
                                ?: database.albumWithSongs(albumId).first()?.artists?.firstOrNull()?.name
                            val wikiDescription = Wikipedia.fetchAlbumInfo(it.album.title, artistName)
                            if (wikiDescription != null) {
                                description.value = wikiDescription
                                val currentAlbum = database.album(albumId).first()
                                if (currentAlbum != null) {
                                    database.query {
                                        update(currentAlbum.album.copy(description = wikiDescription))
                                    }
                                }
                            } else {
                                val appleDescription = AppleMusicAboutAlbum.fetchAlbumDescription(it.album.title, artistName)
                                if (appleDescription != null) {
                                    description.value = appleDescription
                                    val currentAlbum = database.album(albumId).first()
                                    if (currentAlbum != null) {
                                        database.query {
                                            update(currentAlbum.album.copy(description = appleDescription))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }.onFailure {
                    loadErrorRes.value = com.convx.music.R.string.error_unknown
                    reportException(it)
                    if (it.message?.contains("NOT_FOUND") == true) {
                        val albumToDelete = album?.album
                        if (albumToDelete != null && !albumToDelete.isLocal) {
                            database.query {
                                delete(albumToDelete)
                            }
                        }
                    }
                }
            } finally {
                if (refreshJob === currentJob) {
                    isLoading.value = false
                }
            }
        }
        refreshJob = currentJob
    }
}
