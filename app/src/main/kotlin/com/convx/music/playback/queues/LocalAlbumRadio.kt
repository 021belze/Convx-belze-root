/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import com.convx.music.db.entities.AlbumWithSongs
import com.convx.music.extensions.toMediaItem
import com.convx.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class LocalAlbumRadio(
    private val albumWithSongs: AlbumWithSongs,
    private val startIndex: Int = 0,
) : Queue {
    override val preloadItem: MediaMetadata? = null

    private lateinit var playlistId: String
    private val endpoint: WatchEndpoint
        get() = WatchEndpoint(
            playlistId = playlistId
        )

    private var continuation: String? = null
    private var firstTimeLoaded: Boolean = false

    private val isLocalOnly: Boolean
        get() = albumWithSongs.album.isLocal || albumWithSongs.songs.any { it.song.isLocal }

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        val safeStartIndex = if (albumWithSongs.songs.isEmpty()) 0 else startIndex.coerceIn(0, albumWithSongs.songs.lastIndex)
        Queue.Status(
            title = albumWithSongs.album.title,
            items = albumWithSongs.songs.map { it.toMediaItem() },
            mediaItemIndex = safeStartIndex
        )
    }

    override fun hasNextPage(): Boolean = !isLocalOnly && (!firstTimeLoaded || continuation != null)

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        if (isLocalOnly) return@withContext emptyList()
        if (!firstTimeLoaded) {
            playlistId = YouTube.album(albumWithSongs.album.id).getOrThrow().album.playlistId
            val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
            continuation = nextResult.continuation
            firstTimeLoaded = true
            return@withContext sliceTailAfterAlbum(nextResult.items, albumWithSongs.songs.size)
                .map { it.toMediaItem() }
        }
        val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
        continuation = nextResult.continuation
        nextResult.items.map { it.toMediaItem() }
    }

    companion object {
        internal fun <T> sliceTailAfterAlbum(items: List<T>, albumSongCount: Int): List<T> {
            val fromIndex = albumSongCount.coerceAtLeast(0)
            return if (fromIndex < items.size) items.subList(fromIndex, items.size) else emptyList()
        }
    }
}
