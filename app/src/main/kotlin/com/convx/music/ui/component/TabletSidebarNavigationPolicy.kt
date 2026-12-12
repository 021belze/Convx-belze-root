/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.convx.music.constants.LibraryFilter

internal enum class LibraryShortcutAction {
    NONE,
    POP_TO_LIBRARY,
    NAVIGATE_FRESH_LIBRARY,
}

internal enum class RailTabNavigationAction {
    NONE,
    SCROLL_TO_TOP,
    RESET_LIBRARY_FILTER,
    POP_TO_DESTINATION_OR_NAVIGATE_FRESH,
    NAVIGATE_WITH_RESTORE,
}

internal object TabletSidebarNavigationPolicy {
    val TabletBottomPillInset: Dp = 88.dp
    private const val RouteLibrary = "library"
    private const val RouteSongs = "songs"
    private const val RouteSettings = "settings"
    private val GlobalSecondaryRoutes = setOf(
        "stats",
        "history",
        "listen_together_from_topbar",
        RouteSettings,
    )
    private val LibrarySubpagePrefixes = listOf(
        "local_playlist/",
        "auto_playlist/",
        "cache_playlist/",
        "top_playlist/",
        "local_music",
        "local_folder/",
    )

    fun isGlobalSecondaryRoute(route: String?): Boolean {
        if (route.isNullOrBlank()) return false
        return route in GlobalSecondaryRoutes || route.startsWith("settings/")
    }

    fun decideRailTabNavigation(
        liveRoute: String?,
        targetRoute: String,
        isTargetSelected: Boolean,
        currentLibraryFilter: LibraryFilter,
        wasSearchOverlayOpen: Boolean = false,
    ): RailTabNavigationAction {
        if (liveRoute == targetRoute) {
            if (wasSearchOverlayOpen) return RailTabNavigationAction.NONE
            return if (targetRoute == RouteLibrary && currentLibraryFilter != LibraryFilter.LIBRARY) {
                RailTabNavigationAction.RESET_LIBRARY_FILTER
            } else {
                RailTabNavigationAction.SCROLL_TO_TOP
            }
        }
        val onLibrarySubpage = liveRoute != null && LibrarySubpagePrefixes.any { liveRoute.startsWith(it) }
        if (isTargetSelected || isGlobalSecondaryRoute(liveRoute) || (targetRoute == RouteLibrary && onLibrarySubpage)) {
            return RailTabNavigationAction.POP_TO_DESTINATION_OR_NAVIGATE_FRESH
        }
        return RailTabNavigationAction.NAVIGATE_WITH_RESTORE
    }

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
