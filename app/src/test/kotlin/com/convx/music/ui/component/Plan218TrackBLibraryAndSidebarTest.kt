/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import com.convx.music.constants.AlbumViewTypeKey
import com.convx.music.constants.ArtistViewTypeKey
import com.convx.music.constants.LibraryViewType
import com.convx.music.constants.MixViewTypeKey
import com.convx.music.constants.PlaylistViewTypeKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan218TrackBLibraryAndSidebarTest {

    @Test
    fun `toggleLibraryViewType flips cleanly between LIST and GRID`() {
        assertEquals(LibraryViewType.GRID, toggleLibraryViewType(LibraryViewType.LIST))
        assertEquals(LibraryViewType.LIST, toggleLibraryViewType(LibraryViewType.GRID))
        assertEquals(
            LibraryViewType.LIST,
            toggleLibraryViewType(toggleLibraryViewType(LibraryViewType.LIST)),
        )
    }

    @Test
    fun `MixViewTypeKey is isolated from album, artist, and playlist view preference keys`() {
        val keys = setOf(
            MixViewTypeKey.name,
            AlbumViewTypeKey.name,
            ArtistViewTypeKey.name,
            PlaylistViewTypeKey.name,
        )
        assertEquals("All 4 Library view type keys must be distinct", 4, keys.size)
        assertNotEquals(MixViewTypeKey.name, AlbumViewTypeKey.name)
    }

    @Test
    fun `effectiveSideBarCollapsed forces collapsed rail below 600dp and respects user preference on wide screens`() {
        assertTrue(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 520f))
        assertTrue(effectiveSideBarCollapsed(userCollapsed = true, containerWidthDp = 960f))
        assertFalse(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 840f))
    }

    @Test
    fun `TabletSidebarNavigationPolicy reserves bottom inset only when sidebar plus pill or search is active`() {
        assertEquals(
            TabletSidebarNavigationPolicy.TabletBottomPillInset,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = true,
                hasTabletMiniPlayerPill = true,
                inSearchScreen = false,
            ),
        )
        assertEquals(
            TabletSidebarNavigationPolicy.TabletBottomPillInset,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = true,
                hasTabletMiniPlayerPill = false,
                inSearchScreen = true,
            ),
        )
        assertEquals(
            0f,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = false,
                hasTabletMiniPlayerPill = true,
                inSearchScreen = true,
            ).value,
            0.001f,
        )
    }
}
