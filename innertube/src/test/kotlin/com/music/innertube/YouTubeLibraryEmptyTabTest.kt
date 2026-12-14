package com.music.innertube

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.GridRenderer
import com.music.innertube.models.MusicTwoRowItemRenderer
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.Run
import com.music.innertube.models.Runs
import com.music.innertube.models.SectionListRenderer
import com.music.innertube.models.Thumbnail
import com.music.innertube.models.ThumbnailRenderer
import com.music.innertube.models.Thumbnails
import com.music.innertube.pages.LibraryPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLibraryEmptyTabTest {

    private fun sampleThumbnail(url: String = "https://example.com/cover.jpg"): ThumbnailRenderer =
        ThumbnailRenderer(
            musicThumbnailRenderer = ThumbnailRenderer.MusicThumbnailRenderer(
                thumbnail = Thumbnails(listOf(Thumbnail(url = url, width = 544, height = 544))),
                thumbnailCrop = null,
                thumbnailScale = null,
            ),
            musicAnimatedThumbnailRenderer = null,
            croppedSquareThumbnailRenderer = null,
        )

    private fun emptySectionContent(): SectionListRenderer.Content =
        SectionListRenderer.Content(
            musicCarouselShelfRenderer = null,
            musicShelfRenderer = null,
            musicCardShelfRenderer = null,
            musicPlaylistShelfRenderer = null,
            musicDescriptionShelfRenderer = null,
            musicResponsiveHeaderRenderer = null,
            musicEditablePlaylistDetailHeaderRenderer = null,
            gridRenderer = null,
            itemSectionRenderer = null,
        )

    private fun albumTwoRowRenderer(browseId: String, title: String): MusicTwoRowItemRenderer =
        MusicTwoRowItemRenderer(
            title = Runs(listOf(Run(title, null))),
            subtitle = Runs(listOf(Run("Album", null), Run(" • ", null), Run("Artist Name", null))),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = NavigationEndpoint(
                browseEndpoint = BrowseEndpoint(
                    browseId = browseId,
                    browseEndpointContextSupportedConfigs = BrowseEndpoint.BrowseEndpointContextSupportedConfigs(
                        browseEndpointContextMusicConfig = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig(
                            pageType = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.MUSIC_PAGE_TYPE_ALBUM,
                        ),
                    ),
                ),
            ),
            thumbnailOverlay = null,
        )

    private fun artistTwoRowRenderer(browseId: String, name: String): MusicTwoRowItemRenderer =
        MusicTwoRowItemRenderer(
            title = Runs(listOf(Run(name, null))),
            subtitle = Runs(listOf(Run("Artist", null))),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = NavigationEndpoint(
                browseEndpoint = BrowseEndpoint(
                    browseId = browseId,
                    browseEndpointContextSupportedConfigs = BrowseEndpoint.BrowseEndpointContextSupportedConfigs(
                        browseEndpointContextMusicConfig = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig(
                            pageType = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.MUSIC_PAGE_TYPE_ARTIST,
                        ),
                    ),
                ),
            ),
            thumbnailOverlay = null,
        )

    @Test
    fun parseLibrarySectionContentsReturnsEmptyPageWhenEmptyOrMessageOnly() {
        val fromNull = YouTube.parseLibrarySectionContents(null)
        assertTrue(fromNull.items.isEmpty())
        assertNull(fromNull.continuation)

        val fromEmpty = YouTube.parseLibrarySectionContents(emptyList())
        assertTrue(fromEmpty.items.isEmpty())
        assertNull(fromEmpty.continuation)

        val fromMessageOnly = YouTube.parseLibrarySectionContents(listOf(emptySectionContent()))
        assertTrue(fromMessageOnly.items.isEmpty())
        assertNull(fromMessageOnly.continuation)
    }

    @Test
    fun parseLibrarySectionContentsScansPastLeadingNonGridSections() {
        val albumRenderer = albumTwoRowRenderer(browseId = "MPREb_test123", title = "Saved Album")
        val gridSection = emptySectionContent().copy(
            gridRenderer = GridRenderer(
                header = null,
                items = listOf(
                    GridRenderer.Item(
                        musicNavigationButtonRenderer = null,
                        musicTwoRowItemRenderer = albumRenderer,
                    ),
                ),
                continuations = null,
            ),
        )

        // Leading filter/banner section at index 0 with no gridRenderer/musicShelfRenderer
        val page = YouTube.parseLibrarySectionContents(listOf(emptySectionContent(), gridSection))
        assertEquals(1, page.items.size)
        val parsed = page.items.single() as? AlbumItem
        assertNotNull(parsed)
        assertEquals("MPREb_test123", parsed!!.browseId)
        assertEquals("MPREb_test123", parsed.playlistId)
        assertEquals("Saved Album", parsed.title)
    }

    @Test
    fun libraryPageParsesArtistWithoutOverlayOrMenuEndpoints() {
        val artistRenderer = artistTwoRowRenderer(browseId = "UC_artist_1", name = "Indie Band")
        val parsed = LibraryPage.fromMusicTwoRowItemRenderer(artistRenderer) as? ArtistItem
        assertNotNull(parsed)
        assertEquals("UC_artist_1", parsed!!.id)
        assertEquals("Indie Band", parsed.title)
        assertNull(parsed.shuffleEndpoint)
        assertNull(parsed.radioEndpoint)
    }
}
