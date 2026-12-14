/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.convx.music.LocalPlayerAwareWindowInsets
import com.convx.music.R
import com.convx.music.ui.component.ChipsRow
import com.convx.music.ui.component.ChromeScrim
import com.convx.music.ui.component.EmptyPlaceholder
import com.convx.music.ui.component.GlassCircleButton
import com.convx.music.ui.component.LargeScreenTitle
import com.convx.music.ui.component.LocalAppBackdrop
import com.convx.music.ui.component.LocalMenuState
import com.convx.music.ui.component.YouTubeGridItem
import com.convx.music.ui.component.backdrop.backdrops.layerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberBackdropFreeze
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.component.rememberAppBackgroundColor
import com.convx.music.ui.component.rememberChromeScrimProgressState
import com.convx.music.ui.utils.appTopBarWindowInsets
import com.convx.music.ui.component.shimmer.GridItemPlaceHolder
import com.convx.music.ui.component.shimmer.ShimmerHost
import com.convx.music.ui.menu.YouTubeAlbumMenu
import com.convx.music.ui.menu.YouTubeArtistMenu
import com.convx.music.ui.menu.YouTubePlaylistMenu
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.utils.backToMain
import com.convx.music.ui.utils.combinedBounceClick
import com.convx.music.ui.utils.rememberGridColumns
import com.convx.music.ui.utils.rememberSmoothFlingBehavior
import com.convx.music.viewmodels.AccountContentType
import com.convx.music.viewmodels.AccountViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AccountScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val playlists by viewModel.playlists.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlistsError by viewModel.playlistsError.collectAsState()
    val albumsError by viewModel.albumsError.collectAsState()
    val artistsError by viewModel.artistsError.collectAsState()
    val selectedContentType by viewModel.selectedContentType.collectAsState()

    val gridState = rememberLazyGridState()
    val bgColor = rememberAppBackgroundColor(MaterialTheme.colorScheme.background)
    val listBackdrop = rememberLayerBackdrop(
        onDraw = remember(bgColor) {
            val bg = bgColor
            { drawRect(bg); drawContent() }
        }
    )
    val backdropFreeze = rememberBackdropFreeze()
    val scrimProgressState = rememberChromeScrimProgressState(gridState)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(backdropFreeze.connection)
                .graphicsLayer()
                .layerBackdrop(listBackdrop, frozen = backdropFreeze.frozen)
                .graphicsLayer()
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = rememberGridColumns(),
                flingBehavior = rememberSmoothFlingBehavior(),
                contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            ) {
                item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        LargeScreenTitle(
                            title = stringResource(R.string.account),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                    ChipsRow(
                        chips = listOf(
                            AccountContentType.PLAYLISTS to stringResource(R.string.filter_playlists),
                            AccountContentType.ALBUMS to stringResource(R.string.filter_albums),
                            AccountContentType.ARTISTS to stringResource(R.string.filter_artists),
                        ),
                        currentValue = selectedContentType,
                        onValueUpdate = { viewModel.setSelectedContentType(it) },
                    )
                }

                when (selectedContentType) {
                    AccountContentType.PLAYLISTS -> {
                        val list = playlists
                        if (list == null) {
                            items(8) {
                                ShimmerHost {
                                    GridItemPlaceHolder(fillMaxWidth = true)
                                }
                            }
                        } else if (list.isEmpty()) {
                            item(key = "empty_playlists", span = { GridItemSpan(maxLineSpan) }) {
                                AccountTabEmptyOrRetry(
                                    isError = playlistsError,
                                    iconRes = R.drawable.queue_music,
                                    onRetry = { viewModel.reload(AccountContentType.PLAYLISTS) },
                                )
                            }
                        } else {
                            items(
                                items = list.distinctBy { it.id },
                                key = { it.id },
                            ) { item ->
                                YouTubeGridItem(
                                    item = item,
                                    fillMaxWidth = true,
                                    modifier = Modifier
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("online_playlist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    YouTubePlaylistMenu(
                                                        playlist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }
                        }
                    }

                    AccountContentType.ALBUMS -> {
                        val list = albums
                        if (list == null) {
                            items(8) {
                                ShimmerHost {
                                    GridItemPlaceHolder(fillMaxWidth = true)
                                }
                            }
                        } else if (list.isEmpty()) {
                            item(key = "empty_albums", span = { GridItemSpan(maxLineSpan) }) {
                                AccountTabEmptyOrRetry(
                                    isError = albumsError,
                                    iconRes = R.drawable.album,
                                    onRetry = { viewModel.reload(AccountContentType.ALBUMS) },
                                )
                            }
                        } else {
                            items(
                                items = list.distinctBy { it.id },
                                key = { it.id },
                            ) { item ->
                                YouTubeGridItem(
                                    item = item,
                                    fillMaxWidth = true,
                                    modifier = Modifier
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("album/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    YouTubeAlbumMenu(
                                                        albumItem = item,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }
                        }
                    }

                    AccountContentType.ARTISTS -> {
                        val list = artists
                        if (list == null) {
                            items(8) {
                                ShimmerHost {
                                    GridItemPlaceHolder(fillMaxWidth = true)
                                }
                            }
                        } else if (list.isEmpty()) {
                            item(key = "empty_artists", span = { GridItemSpan(maxLineSpan) }) {
                                AccountTabEmptyOrRetry(
                                    isError = artistsError,
                                    iconRes = R.drawable.artist,
                                    onRetry = { viewModel.reload(AccountContentType.ARTISTS) },
                                )
                            }
                        } else {
                            items(
                                items = list.distinctBy { it.id },
                                key = { it.id },
                            ) { item ->
                                YouTubeGridItem(
                                    item = item,
                                    fillMaxWidth = true,
                                    modifier = Modifier
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("artist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    YouTubeArtistMenu(
                                                        artist = item,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        ChromeScrim(
            progressState = scrimProgressState,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        val topBarModifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .windowInsetsPadding(appTopBarWindowInsets())
            .padding(horizontal = AppleTokens.Gutter, vertical = 8.dp)

        CompositionLocalProvider(LocalAppBackdrop provides listBackdrop) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = topBarModifier,
            ) {
                GlassCircleButton(
                    onClick = navController::navigateUp,
                    onLongClick = navController::backToMain,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountTabEmptyOrRetry(
    isError: Boolean,
    iconRes: Int,
    onRetry: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 72.dp, horizontal = AppleTokens.Gutter),
    ) {
        EmptyPlaceholder(
            icon = iconRes,
            text = stringResource(if (isError) R.string.error_unknown else R.string.no_results_found),
        )
        if (isError) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}
