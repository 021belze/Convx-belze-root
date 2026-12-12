package com.music.innertube.pages

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ALBUM
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ARTIST
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_PLAYLIST
import com.music.innertube.models.Icon
import com.music.innertube.models.Menu
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.MusicTwoRowItemRenderer
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.Run
import com.music.innertube.models.Runs
import com.music.innertube.models.Thumbnail
import com.music.innertube.models.ThumbnailRenderer
import com.music.innertube.models.Thumbnails
import com.music.innertube.models.WatchEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewReleaseAlbumParserTest {

    private fun sampleThumbnail(): ThumbnailRenderer = ThumbnailRenderer(
        musicThumbnailRenderer = ThumbnailRenderer.MusicThumbnailRenderer(
            thumbnail = Thumbnails(listOf(Thumbnail("https://example.com/album.jpg", 544, 544))),
            thumbnailCrop = null,
            thumbnailScale = null,
        ),
        musicAnimatedThumbnailRenderer = null,
        croppedSquareThumbnailRenderer = null,
    )

    private fun browseEndpoint(browseId: String, pageType: String): NavigationEndpoint =
        NavigationEndpoint(
            browseEndpoint = BrowseEndpoint(
                browseId = browseId,
                browseEndpointContextSupportedConfigs = BrowseEndpointContextSupportedConfigs(
                    browseEndpointContextMusicConfig = BrowseEndpointContextMusicConfig(pageType = pageType)
                ),
            )
        )

    @Test
    fun `parses two-row album when overlay playlistId is missing by falling back to menu or browseId`() {
        val menuWithPlaylist = Menu(
            menuRenderer = Menu.MenuRenderer(
                items = listOf(
                    Menu.MenuRenderer.Item(
                        menuNavigationItemRenderer = Menu.MenuRenderer.Item.MenuNavigationItemRenderer(
                            text = Runs(listOf(Run("Shuffle play", null))),
                            icon = Icon("MUSIC_SHUFFLE"),
                            navigationEndpoint = NavigationEndpoint(
                                watchPlaylistEndpoint = WatchEndpoint(playlistId = "OLAK5uy_from_menu")
                            ),
                        ),
                        menuServiceItemRenderer = null,
                        toggleMenuServiceItemRenderer = null,
                    )
                ),
                topLevelButtons = null,
            )
        )

        val rendererFromMenu = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("Midnight Echoes", null))),
            subtitle = Runs(listOf(Run("Artist One", browseEndpoint("UC_artist1", MUSIC_PAGE_TYPE_ARTIST)))),
            subtitleBadges = null,
            menu = menuWithPlaylist,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = browseEndpoint("MPREb_menu123", MUSIC_PAGE_TYPE_ALBUM),
            thumbnailOverlay = null,
        )

        val parsedMenu = NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(rendererFromMenu)
        assertNotNull(parsedMenu)
        assertEquals("MPREb_menu123", parsedMenu!!.browseId)
        assertEquals("OLAK5uy_from_menu", parsedMenu.playlistId)
        assertEquals(listOf("Artist One"), parsedMenu.artists?.map { it.name })
        assertEquals("https://music.youtube.com/playlist?list=OLAK5uy_from_menu", parsedMenu.shareLink)

        val rendererNoOverlayNoMenu = rendererFromMenu.copy(menu = null, subtitle = null)
        val parsedFallback = NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(rendererNoOverlayNoMenu)
        assertNotNull(parsedFallback)
        assertEquals("MPREb_menu123", parsedFallback!!.playlistId)
        assertEquals("https://music.youtube.com/browse/MPREb_menu123", parsedFallback.shareLink)
    }

    @Test
    fun `rejects non-album two-row items like playlists and artists`() {
        val playlistRenderer = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("Top Hits Playlist", null))),
            subtitle = Runs(listOf(Run("YouTube Music", null))),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = browseEndpoint("VLPL12345", MUSIC_PAGE_TYPE_PLAYLIST),
            thumbnailOverlay = null,
        )
        assertNull(NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(playlistRenderer))

        val artistRenderer = playlistRenderer.copy(
            navigationEndpoint = browseEndpoint("UCartist999", MUSIC_PAGE_TYPE_ARTIST)
        )
        assertNull(NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(artistRenderer))
    }

    @Test
    fun `avoids duplicating year as artist on two-segment year-ending subtitles`() {
        val singleYearOnly = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("Summer EP", null))),
            subtitle = Runs(
                listOf(
                    Run("Single", null),
                    Run(" • ", null),
                    Run("2026", null),
                )
            ),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = browseEndpoint("MPREb_ep2026", MUSIC_PAGE_TYPE_ALBUM),
            thumbnailOverlay = null,
        )
        val parsedSingle = NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(singleYearOnly)
        assertNotNull(parsedSingle)
        assertTrue(parsedSingle!!.artists.orEmpty().isEmpty())
        assertEquals(2026, parsedSingle.year)

        val artistAndYear = singleYearOnly.copy(
            subtitle = Runs(
                listOf(
                    Run("The Midnight", browseEndpoint("UC_midnight", MUSIC_PAGE_TYPE_ARTIST)),
                    Run(" • ", null),
                    Run("2026", null),
                )
            )
        )
        val parsedArtistYear = NewReleaseAlbumPage.fromMusicTwoRowItemRenderer(artistAndYear)
        assertNotNull(parsedArtistYear)
        assertEquals(listOf("The Midnight"), parsedArtistYear!!.artists?.map { it.name })
        assertEquals(2026, parsedArtistYear.year)
    }

    @Test
    fun `SearchPage parses album item with single-segment subtitle and missing overlay playlistId`() {
        val renderer = MusicResponsiveListItemRenderer(
            badges = null,
            fixedColumns = null,
            flexColumns = listOf(
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        text = Runs(listOf(Run("Search Album", null)))
                    )
                ),
                MusicResponsiveListItemRenderer.FlexColumn(
                    MusicResponsiveListItemRenderer.FlexColumn.MusicResponsiveListItemFlexColumnRenderer(
                        text = Runs(listOf(Run("Solo Artist", browseEndpoint("UC_solo", MUSIC_PAGE_TYPE_ARTIST))))
                    )
                ),
            ),
            thumbnail = sampleThumbnail(),
            menu = null,
            playlistItemData = null,
            overlay = null,
            navigationEndpoint = browseEndpoint("MPREb_search1", MUSIC_PAGE_TYPE_ALBUM),
        )

        val item = SearchPage.toYTItem(renderer)
        assertTrue(item is AlbumItem)
        val album = item as AlbumItem
        assertEquals("MPREb_search1", album.browseId)
        assertEquals("MPREb_search1", album.playlistId)
        assertEquals("Search Album", album.title)
        assertEquals(listOf("Solo Artist"), album.artists?.map { it.name })
    }
}
