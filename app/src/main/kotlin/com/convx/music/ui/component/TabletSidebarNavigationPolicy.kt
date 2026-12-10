/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class LibraryShortcutAction {
    NONE,
    POP_TO_LIBRARY,
    NAVIGATE_FRESH_LIBRARY,
}

internal object TabletSidebarNavigationPolicy {
    val TabletBottomPillInset: Dp = 88.dp
    private const val RouteLibrary = "library"
    private const val RouteSongs = "songs"
    private const val RouteSettings = "settings"

    fun resolveActiveLocalPlaylistId(
        effectiveRoute: String?,
        argumentPlaylistId: String?,
    ): String? =
        if (effectiveRoute == "local_playlist/{playlistId}" && !argumentPlaylistId.isNullOrBlank()) {
            argumentPlaylistId
        } else {
            null
        }

    fun decideLibraryShortcutAction(
        currentRoute: String?,
        isInsideLibraryHierarchy: Boolean,
    ): LibraryShortcutAction = when {
        currentRoute == RouteLibrary -> LibraryShortcutAction.NONE
        isInsideLibraryHierarchy -> LibraryShortcutAction.POP_TO_LIBRARY
        else -> LibraryShortcutAction.NAVIGATE_FRESH_LIBRARY
    }

    fun computeTabletBottomInset(
        showTabletSidebar: Boolean,
        hasTabletMiniPlayerPill: Boolean,
        inSearchScreen: Boolean,
    ): Dp = if (showTabletSidebar && (hasTabletMiniPlayerPill || inSearchScreen)) {
        TabletBottomPillInset
    } else {
        0.dp
    }

    fun shouldReserveTopAppBarInset(
        showRail: Boolean,
        effectiveRoute: String?,
        topLevelScreens: List<String>,
    ): Boolean = !(
        showRail &&
            (effectiveRoute in topLevelScreens || effectiveRoute == RouteSongs) &&
            effectiveRoute != RouteSettings
        )
}
