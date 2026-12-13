/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.convx.music.R
import com.convx.music.constants.ChipSortTypeKey
import com.convx.music.constants.LibraryFilter
import com.convx.music.ui.component.GlassCircleButton
import com.convx.music.ui.component.HomeImageBackground
import com.convx.music.ui.component.LocalAppBackdrop
import com.convx.music.ui.component.LocalTabletSidebarExpanded
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.utils.rememberEnumPreference

@Composable
fun LibraryScreen(navController: NavController) {
    var filterType by rememberEnumPreference(ChipSortTypeKey, LibraryFilter.LIBRARY)
    val hideSubHeaderForExpandedSidebar = LocalTabletSidebarExpanded.current

    BackHandler(enabled = filterType != LibraryFilter.LIBRARY && !hideSubHeaderForExpandedSidebar) {
        filterType = LibraryFilter.LIBRARY
    }

    // Plan 2.18-U1: Duplicate top ChipsRow ("subpage inside subpage") removed from main
    // Library. When a user opens All Songs (or another filtered view on phone), show a
    // clean compact Liquid Glass back header so returning to Library is effortless;
    // Tablet expanded sidebar drives filter switching directly from the rail.
    val filterContent: @Composable () -> Unit = if (filterType == LibraryFilter.LIBRARY || hideSubHeaderForExpandedSidebar) {
        {}
    } else {
        {
            val safeBackdrop = rememberLayerBackdrop()
            CompositionLocalProvider(LocalAppBackdrop provides safeBackdrop) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppleTokens.Gutter, vertical = 4.dp),
                ) {
                    GlassCircleButton(
                        onClick = { filterType = LibraryFilter.LIBRARY },
                        size = 40.dp,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.filter_library),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.filter_library),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        // Hoisted here (not per-tab) so switching Songs/Albums/Artists/Playlists
        // doesn't lose the custom background — previously only LibraryMixScreen drew it.
        HomeImageBackground(withGradient = true)

        AnimatedContent(
            targetState = filterType,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                (fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(animationSpec = tween(280, easing = FastOutSlowInEasing)) { width ->
                            if (forward) width / 8 else -width / 8
                        }) togetherWith
                        (fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(animationSpec = tween(240, easing = FastOutSlowInEasing)) { width ->
                                    if (forward) -width / 8 else width / 8
                                })
            },
            label = "library_tab_transition",
            modifier = Modifier.fillMaxSize(),
        ) { targetFilter ->
            when (targetFilter) {
                LibraryFilter.LIBRARY -> LibraryMixScreen(
                    navController = navController,
                    filterContent = filterContent,
                    onOpenAllSongs = { filterType = LibraryFilter.SONGS },
                )
                LibraryFilter.PLAYLISTS -> LibraryPlaylistsScreen(navController, filterContent)
                LibraryFilter.SONGS -> LibrarySongsScreen(navController, filterContent)
                LibraryFilter.ALBUMS -> LibraryAlbumsScreen(navController, filterContent)
                LibraryFilter.ARTISTS -> LibraryArtistsScreen(navController, filterContent)
            }
        }
    }
}
