package com.music.innertube

import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.MusicCarouselShelfRenderer
import com.music.innertube.models.MusicTwoRowItemRenderer
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.Run
import com.music.innertube.models.Runs
import com.music.innertube.models.SongItem
import com.music.innertube.models.Thumbnail
import com.music.innertube.models.ThumbnailRenderer
import com.music.innertube.models.Thumbnails
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.pages.HomePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePageMixParserTest {

    private fun sampleThumbnail(url: String = "https://example.com/art.jpg"): ThumbnailRenderer =
        ThumbnailRenderer(
            musicThumbnailRenderer = ThumbnailRenderer.MusicThumbnailRenderer(
                thumbnail = Thumbnails(listOf(Thumbnail(url = url, width = 544, height = 544))),
                thumbnailCrop = null,
                thumbnailScale = null,
            ),
            musicAnimatedThumbnailRenderer = null,
            croppedSquareThumbnailRenderer = null,
        )

    private fun wrapInShelf(title: String, item: MusicTwoRowItemRenderer): MusicCarouselShelfRenderer =
        MusicCarouselShelfRenderer(
            header = MusicCarouselShelfRenderer.Header(
                musicCarouselShelfBasicHeaderRenderer = MusicCarouselShelfRenderer.Header.MusicCarouselShelfBasicHeaderRenderer(
                    strapline = null,
                    title = Runs(listOf(Run(title, null))),
                    thumbnail = null,
                    moreContentButton = null,
                )
            ),
            contents = listOf(
                MusicCarouselShelfRenderer.Content(
                    musicTwoRowItemRenderer = item,
                    musicResponsiveListItemRenderer = null,
                    musicNavigationButtonRenderer = null,
                )
            ),
            itemSize = "MTRIR_ITEM_SIZE_LARGE",
            numItemsPerColumn = null,
        )

    @Test
    fun parsesWatchPlaylistMixCardWithoutMenuOrSubtitleAsPlaylistItem() {
        val mixRenderer = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("My Supermix", null))),
            subtitle = null,
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = NavigationEndpoint(
                watchPlaylistEndpoint = WatchEndpoint(playlistId = "RDAMPL_SUPERMIX_01"),
            ),
            thumbnailOverlay = null,
        )

        assertFalse(mixRenderer.isSong)
        assertTrue(mixRenderer.isPlaylist)

        val section = HomePage.Section.fromMusicCarouselShelfRenderer(wrapInShelf("Mixed for you", mixRenderer))
        assertNotNull(section)
        assertEquals(1, section!!.items.size)
        val playlist = section.items.first() as PlaylistItem
        assertEquals("RDAMPL_SUPERMIX_01", playlist.id)
        assertEquals("My Supermix", playlist.title)
        assertNull(playlist.author)
        assertEquals("RDAMPL_SUPERMIX_01", playlist.playEndpoint?.playlistId)
        assertEquals("RDAMPL_SUPERMIX_01", playlist.shuffleEndpoint?.playlistId)
    }

    @Test
    fun parsesBrowsePlaylistMixWithoutMusicShuffleMenu() {
        val browseMix = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("Discover Mix", null))),
            subtitle = Runs(listOf(Run("Updated Wednesdays", null))),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = NavigationEndpoint(
                browseEndpoint = BrowseEndpoint(
                    browseId = "VLRDTMAK5uy_discover",
                    browseEndpointContextSupportedConfigs = BrowseEndpoint.BrowseEndpointContextSupportedConfigs(
                        browseEndpointContextMusicConfig = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig(
                            pageType = BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.MUSIC_PAGE_TYPE_PLAYLIST,
                        )
                    ),
                )
            ),
            thumbnailOverlay = null,
        )

        assertFalse(browseMix.isSong)
        assertTrue(browseMix.isPlaylist)

        val section = HomePage.Section.fromMusicCarouselShelfRenderer(wrapInShelf("Mixed for you", browseMix))
        assertNotNull(section)
        val playlist = section!!.items.first() as PlaylistItem
        assertEquals("RDTMAK5uy_discover", playlist.id)
        assertEquals("Discover Mix", playlist.title)
        assertEquals("Updated Wednesdays", playlist.author?.name)
    }

    @Test
    fun keepsRegularWatchEndpointTrackAsSongItem() {
        val songRenderer = MusicTwoRowItemRenderer(
            title = Runs(listOf(Run("Night Drive", null))),
            subtitle = Runs(listOf(Run("Artist A", null))),
            subtitleBadges = null,
            menu = null,
            thumbnailRenderer = sampleThumbnail(),
            navigationEndpoint = NavigationEndpoint(
                watchEndpoint = WatchEndpoint(videoId = "vid_12345"),
            ),
            thumbnailOverlay = null,
        )

        assertTrue(songRenderer.isSong)
        assertFalse(songRenderer.isPlaylist)

        val section = HomePage.Section.fromMusicCarouselShelfRenderer(wrapInShelf("Quick picks", songRenderer))
        assertNotNull(section)
        val song = section!!.items.first() as SongItem
        assertEquals("vid_12345", song.id)
        assertEquals("Night Drive", song.title)
    }
}
