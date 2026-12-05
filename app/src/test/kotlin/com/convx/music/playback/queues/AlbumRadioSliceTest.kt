/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.playback.queues

import com.convx.music.db.entities.AlbumEntity
import com.convx.music.db.entities.AlbumWithSongs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumRadioSliceTest {

    @Test
    fun `sliceTailAfterAlbum returns tail when albumSongCount is smaller than items`() {
        val items = listOf("a1", "a2", "r1", "r2")
        assertEquals(listOf("r1", "r2"), LocalAlbumRadio.sliceTailAfterAlbum(items, albumSongCount = 2))
    }

    @Test
    fun `sliceTailAfterAlbum returns empty list when albumSongCount equals or exceeds items size`() {
        val items = listOf("a1", "a2", "a3")
        assertEquals(emptyList<String>(), LocalAlbumRadio.sliceTailAfterAlbum(items, albumSongCount = 3))
        assertEquals(emptyList<String>(), LocalAlbumRadio.sliceTailAfterAlbum(items, albumSongCount = 10))
    }

    @Test
    fun `sliceTailAfterAlbum handles empty list and negative count safely`() {
        assertEquals(emptyList<String>(), LocalAlbumRadio.sliceTailAfterAlbum(emptyList<String>(), albumSongCount = 0))
        assertEquals(emptyList<String>(), LocalAlbumRadio.sliceTailAfterAlbum(emptyList<String>(), albumSongCount = 5))
        assertEquals(listOf("a1", "a2"), LocalAlbumRadio.sliceTailAfterAlbum(listOf("a1", "a2"), albumSongCount = -3))
    }

    @Test
    fun `hasNextPage is false for local albums and true for remote albums`() {
        val localAlbum = AlbumWithSongs(
            album = AlbumEntity(
                id = "local_album_1",
                title = "Local Album",
                songCount = 0,
                duration = 0,
                isLocal = true,
            ),
            artists = emptyList(),
            songs = emptyList(),
        )
        val remoteAlbum = AlbumWithSongs(
            album = AlbumEntity(
                id = "MPREb_123",
                title = "Remote Album",
                songCount = 0,
                duration = 0,
                isLocal = false,
            ),
            artists = emptyList(),
            songs = emptyList(),
        )

        assertFalse(LocalAlbumRadio(localAlbum).hasNextPage())
        assertTrue(LocalAlbumRadio(remoteAlbum).hasNextPage())
    }
}
