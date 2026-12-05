package com.convx.music.viewmodels

import com.convx.music.db.entities.ArtistEntity
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SongEntity
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.music.innertube.pages.HomePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHeroCandidatesTest {

    private fun localSong(id: String, title: String = "Local $id") = Song(
        song = SongEntity(id = id, title = title, duration = 200),
        artists = listOf(ArtistEntity(id = "art_$id", name = "Artist $id")),
    )

    private fun ytSong(id: String, title: String = "YT $id") = SongItem(
        id = id,
        title = title,
        artists = listOf(Artist(name = "YT Artist $id", id = "yt_art_$id")),
        thumbnail = "https://example.com/$id.jpg",
    )

    @Test
    fun `prefers quickPicks when non-empty and deduplicates`() {
        val result = resolveHomeHeroCandidates(
            quickPicks = listOf(localSong("q1"), localSong("q1"), localSong("q2")),
            speedDialItems = listOf(ytSong("s1")),
            keepListening = listOf(localSong("k1")),
            dailyDiscover = null,
            forgottenFavorites = listOf(localSong("f1")),
            homePage = null,
        )

        assertEquals(listOf("q1", "q2"), result.map { it.id })
    }

    @Test
    fun `falls back cleanly through speedDial keepListening dailyDiscover forgottenFavorites and homePage`() {
        val fromSpeedDial = resolveHomeHeroCandidates(
            quickPicks = emptyList(),
            speedDialItems = listOf(ytSong("sd1")),
            keepListening = listOf(localSong("k1")),
            dailyDiscover = null,
            forgottenFavorites = listOf(localSong("f1")),
            homePage = null,
        )
        assertEquals(listOf("sd1"), fromSpeedDial.map { it.id })

        val fromKeepListening = resolveHomeHeroCandidates(
            quickPicks = emptyList(),
            speedDialItems = emptyList(),
            keepListening = listOf(localSong("k1")),
            dailyDiscover = listOf(DailyDiscoverItem(seed = localSong("seed"), recommendation = ytSong("dd1"), relatedEndpoint = null)),
            forgottenFavorites = listOf(localSong("f1")),
            homePage = null,
        )
        assertEquals(listOf("k1"), fromKeepListening.map { it.id })

        val fromDailyDiscover = resolveHomeHeroCandidates(
            quickPicks = null,
            speedDialItems = emptyList(),
            keepListening = emptyList(),
            dailyDiscover = listOf(DailyDiscoverItem(seed = localSong("seed"), recommendation = ytSong("dd1"), relatedEndpoint = null)),
            forgottenFavorites = listOf(localSong("f1")),
            homePage = null,
        )
        assertEquals(listOf("dd1"), fromDailyDiscover.map { it.id })

        val fromForgotten = resolveHomeHeroCandidates(
            quickPicks = null,
            speedDialItems = emptyList(),
            keepListening = emptyList(),
            dailyDiscover = emptyList(),
            forgottenFavorites = listOf(localSong("f1")),
            homePage = null,
        )
        assertEquals(listOf("f1"), fromForgotten.map { it.id })

        val fromHomePage = resolveHomeHeroCandidates(
            quickPicks = null,
            speedDialItems = emptyList(),
            keepListening = emptyList(),
            dailyDiscover = emptyList(),
            forgottenFavorites = emptyList(),
            homePage = HomePage(
                chips = null,
                sections = listOf(
                    HomePage.Section(
                        title = "Section",
                        label = null,
                        thumbnail = null,
                        endpoint = null,
                        items = listOf(ytSong("hp1")),
                    )
                ),
            ),
        )
        assertEquals(listOf("hp1"), fromHomePage.map { it.id })

        val noneAvailable = resolveHomeHeroCandidates(
            quickPicks = null,
            speedDialItems = emptyList(),
            keepListening = emptyList(),
            dailyDiscover = emptyList(),
            forgottenFavorites = emptyList(),
            homePage = null,
        )
        assertTrue(noneAvailable.isEmpty())
    }
}
