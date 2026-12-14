package com.convx.music.ui.screens

import androidx.compose.ui.graphics.Color
import com.convx.music.ui.component.backdrop.catalog.utils.DampedTapPhysics
import com.convx.music.viewmodels.SPEED_DIAL_MAX_ITEMS
import com.convx.music.viewmodels.assembleSpeedDialPool
import com.music.innertube.models.SongItem
import com.music.innertube.pages.HomePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan226SpeedDialAmbientAndLoadingTest {

    private fun songItem(id: String, thumb: String = "https://img.example/$id.jpg"): SongItem =
        SongItem(
            id = id,
            title = "Song $id",
            artists = emptyList(),
            thumbnail = thumb,
            explicit = false,
        )

    @Test
    fun assembleSpeedDialPoolExpandsBeyondSixItemsAndDeduplicates() {
        val pinned = (1..3).map { songItem("s$it") }
        val fallback = (1..15).map { songItem("s$it") } // s1..s3 overlap with pinned
        val homeSection = HomePage.Section(
            title = "Quick Picks",
            label = null,
            thumbnail = null,
            endpoint = null,
            items = (10..35).map { songItem("s$it") }, // s10..s15 overlap with fallback
        )

        val pool = assembleSpeedDialPool(
            pinned = pinned,
            keepListening = null,
            quickPicks = null,
            forgottenFavorites = null,
            fallbackPool = fallback,
            homePageSections = listOf(homeSection),
        )

        assertEquals(SPEED_DIAL_MAX_ITEMS, pool.size)
        assertEquals(SPEED_DIAL_MAX_ITEMS, pool.map { it.id }.distinct().size)
        assertEquals(listOf("s1", "s2", "s3"), pool.take(3).map { it.id })
    }

    @Test
    fun buildSpeedDialPagesInsertsRandomizeWithoutDroppingNinthItem() {
        val items = (1..12).map { songItem("id_$it") }
        val pages = buildSpeedDialPages(items, itemsPerPage = 9)

        // 12 items + 1 Randomize = 13 slots -> page 0 has 9 slots, page 1 has 4 slots
        assertEquals(2, pages.size)
        assertEquals(9, pages[0].size)
        assertEquals(4, pages[1].size)
        assertEquals(SpeedDialSlot.Randomize, pages[0][8])

        // Verify zero items were dropped and order is preserved
        val recoveredIds = pages.flatten().filterIsInstance<SpeedDialSlot.Item>().map { it.item.id }
        assertEquals(items.map { it.id }, recoveredIds)
        // Original 9th item ("id_9") flows to page 1 slot 0 instead of being overwritten
        assertEquals("id_9", (pages[1][0] as SpeedDialSlot.Item).item.id)
    }

    @Test
    fun buildSpeedDialPagesPlacesRandomizeAfterSmallList() {
        val items = (1..4).map { songItem("small_$it") }
        val pages = buildSpeedDialPages(items, itemsPerPage = 9)

        assertEquals(1, pages.size)
        assertEquals(5, pages[0].size)
        assertEquals(SpeedDialSlot.Randomize, pages[0].last())
        assertEquals(emptyList<List<SpeedDialSlot>>(), buildSpeedDialPages(emptyList(), 9))
    }

    @Test
    fun homeAmbientBackdropPolicySelectsHeroThenChipThenLocalCorrectly() {
        // Default unfiltered Home prefers top Hero Card artwork
        assertEquals(
            "https://hero.jpg",
            HomeAmbientBackdropPolicy.resolveHomeAmbientBackdropUrl(
                localOnly = false,
                selectedChipActive = false,
                heroThumbnailUrl = "https://hero.jpg",
                firstChipFeedThumbnailUrl = "https://chip.jpg",
                localFirstThumbnailUrl = "https://local.jpg",
            ),
        )

        // Active Mood Chip prefers the first item's thumbnail from the chip feed
        assertEquals(
            "https://chip.jpg",
            HomeAmbientBackdropPolicy.resolveHomeAmbientBackdropUrl(
                localOnly = false,
                selectedChipActive = true,
                heroThumbnailUrl = "https://hero.jpg",
                firstChipFeedThumbnailUrl = "https://chip.jpg",
                localFirstThumbnailUrl = "https://local.jpg",
            ),
        )

        // Local-only mode uses first local artwork
        assertEquals(
            "https://local.jpg",
            HomeAmbientBackdropPolicy.resolveHomeAmbientBackdropUrl(
                localOnly = true,
                selectedChipActive = false,
                heroThumbnailUrl = "https://hero.jpg",
                firstChipFeedThumbnailUrl = "https://chip.jpg",
                localFirstThumbnailUrl = "https://local.jpg",
            ),
        )

        // Blank URLs normalize to null
        assertNull(
            HomeAmbientBackdropPolicy.resolveHomeAmbientBackdropUrl(
                localOnly = false,
                selectedChipActive = false,
                heroThumbnailUrl = "   ",
                firstChipFeedThumbnailUrl = "",
                localFirstThumbnailUrl = null,
            ),
        )
    }

    @Test
    fun homeAmbientBackdropPolicyRespectsCustomBgAndPureBlackHero() {
        assertFalse(
            HomeAmbientBackdropPolicy.shouldShowHomeAmbientBackdrop(
                hasCustomHomeBackground = true,
                isDarkTheme = true,
                pureBlackHeroBackground = false,
                backdropUrl = "https://hero.jpg",
            ),
        )
        assertFalse(
            HomeAmbientBackdropPolicy.shouldShowHomeAmbientBackdrop(
                hasCustomHomeBackground = false,
                isDarkTheme = true,
                pureBlackHeroBackground = true,
                backdropUrl = "https://hero.jpg",
            ),
        )
        // PureBlackHero only suppresses dark mode; light mode still shows soft ambient wash
        assertTrue(
            HomeAmbientBackdropPolicy.shouldShowHomeAmbientBackdrop(
                hasCustomHomeBackground = false,
                isDarkTheme = false,
                pureBlackHeroBackground = true,
                backdropUrl = "https://hero.jpg",
            ),
        )
        assertTrue(
            HomeAmbientBackdropPolicy.shouldShowHomeAmbientBackdrop(
                hasCustomHomeBackground = false,
                isDarkTheme = true,
                pureBlackHeroBackground = false,
                backdropUrl = "https://hero.jpg",
            ),
        )
    }

    @Test
    fun homeAmbientBackdropTonePreservesVibrantDarkAndBlendsLight() {
        val vibrant = Color(0xFFE040FB)
        val darkBg = Color(0xFF101012)
        val lightBg = Color(0xFFFDFDFD)

        // Dark mode keeps raw extracted artwork tone (Convx 2.0.4 vibrant look)
        assertEquals(
            vibrant,
            HomeAmbientBackdropPolicy.resolveBackdropTone(
                extractedTone = vibrant,
                bgColor = darkBg,
                isDarkTheme = true,
            ),
        )

        // Light mode blends 50% toward bgColor for crisp header legibility
        val lightTone = HomeAmbientBackdropPolicy.resolveBackdropTone(
            extractedTone = vibrant,
            bgColor = lightBg,
            isDarkTheme = false,
        )
        assertTrue(lightTone.red > vibrant.red && lightTone.red < lightBg.red)

        // Null extracted tone falls back cleanly to bgColor
        assertEquals(
            darkBg,
            HomeAmbientBackdropPolicy.resolveBackdropTone(
                extractedTone = null,
                bgColor = darkBg,
                isDarkTheme = true,
            ),
        )
    }

    @Test
    fun dampedTapPhysicsComputesDirectionalBoundedVelocityImpulse() {
        assertEquals(0f, DampedTapPhysics.computeTapVelocityImpulse(1f, 1f), 0.0001f)
        assertEquals(0f, DampedTapPhysics.computeTapVelocityImpulse(1f, Float.NaN), 0.0001f)

        val rightOne = DampedTapPhysics.computeTapVelocityImpulse(0f, 1f)
        val leftOne = DampedTapPhysics.computeTapVelocityImpulse(2f, 1f)
        val rightTwo = DampedTapPhysics.computeTapVelocityImpulse(0f, 2f)

        assertEquals(DampedTapPhysics.TapVelocityImpulse, rightOne, 0.0001f)
        assertEquals(-DampedTapPhysics.TapVelocityImpulse, leftOne, 0.0001f)
        assertEquals(DampedTapPhysics.TapVelocityImpulse * 1.5f, rightTwo, 0.0001f)
    }
}
