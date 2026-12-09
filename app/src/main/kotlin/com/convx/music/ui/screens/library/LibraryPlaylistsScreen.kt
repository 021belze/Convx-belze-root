/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.library

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.convx.music.LocalDatabase
import com.convx.music.ui.utils.rememberGridColumns
import com.convx.music.constants.SongSortType
import com.convx.music.ui.utils.bounceClick
import com.convx.music.ui.utils.combinedBounceClick
import kotlinx.coroutines.flow.first

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.music.innertube.utils.parseCookieString
import com.convx.music.extensions.hasAuthCookie
import com.convx.music.LocalPlayerAwareWindowInsets
import com.convx.music.R
import com.convx.music.constants.CONTENT_TYPE_HEADER
import com.convx.music.constants.CONTENT_TYPE_PLAYLIST
import com.convx.music.ui.component.NavigationTitle
import com.convx.music.constants.GridItemSize
import com.convx.music.constants.GridItemsSizeKey
import com.convx.music.constants.GridThumbnailHeight
import com.convx.music.constants.InnerTubeCookieKey
import com.convx.music.constants.LibraryIconsOnlyKey
import com.convx.music.constants.LibraryViewType
import com.convx.music.constants.PlaylistSortDescendingKey
import com.convx.music.constants.PlaylistSortType
import com.convx.music.constants.PlaylistSortTypeKey
import com.convx.music.constants.PlaylistViewTypeKey
import com.convx.music.constants.ShowCachedPlaylistKey
import com.convx.music.constants.ShowDownloadedPlaylistKey
import com.convx.music.constants.ShowLikedPlaylistKey
import com.convx.music.constants.ShowTopPlaylistKey
import com.convx.music.constants.ShowUploadedPlaylistKey
import com.convx.music.constants.YtmSyncKey
import com.convx.music.db.entities.Playlist
import com.convx.music.db.entities.PlaylistEntity
import com.convx.music.ui.component.buildAlphabetSectionIndex
import com.convx.music.ui.component.ListScrollRail
import com.convx.music.ui.component.LargeScreenTitle
import com.convx.music.ui.component.CreatePlaylistDialog
import com.convx.music.ui.component.HideOnScrollFAB
import com.convx.music.ui.component.LibraryPlaylistGridItem
import com.convx.music.ui.component.LibraryPlaylistListItem
import com.convx.music.ui.component.LocalMenuState
import com.convx.music.ui.component.PlaylistGridItem
import com.convx.music.ui.component.PlaylistListItem
import com.convx.music.ui.component.SortHeader
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.utils.rememberPreference
import com.convx.music.viewmodels.LibraryPlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.utils.heroPullZoom
import com.convx.music.ui.utils.listOverscroll
import com.convx.music.ui.utils.rememberHeroZoom
import com.convx.music.ui.menu.PlaylistMenu
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.convx.music.ui.component.MenuState
import kotlinx.coroutines.CoroutineScope

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryPlaylistsScreen(
    navController: NavController,
    filterContent: @Composable () -> Unit,
    viewModel: LibraryPlaylistsViewModel = hiltViewModel(),
    initialTextFieldValue: String? = null,
    allowSyncing: Boolean = true,
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current

    val coroutineScope = rememberCoroutineScope()

    var viewType by rememberEnumPreference(PlaylistViewTypeKey, LibraryViewType.GRID)
    val (sortType, onSortTypeChange) = rememberEnumPreference(
        PlaylistSortTypeKey,
        PlaylistSortType.CREATE_DATE
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(
        PlaylistSortDescendingKey,
        true
    )
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    
    val (libraryIconsOnly) = rememberPreference(LibraryIconsOnlyKey, defaultValue = false)

    val playlists by viewModel.allPlaylists.collectAsState()

    val topSize by viewModel.topValue.collectAsState(initial = 50)

    val likedName = stringResource(R.string.liked)
    val offlineName = stringResource(R.string.offline)
    val myTopName = stringResource(R.string.my_top)
    val cachedName = stringResource(R.string.cached_playlist)
    val uploadedName = stringResource(R.string.uploaded_playlist)
    val localName = stringResource(R.string.filter_local)

    fun fixedPlaylist(id: String, name: String) =
        Playlist(
            playlist = PlaylistEntity(id = id, name = name),
            songCount = 0,
            songThumbnails = emptyList(),
        )

    val likedPlaylist = remember(likedName) {
        fixedPlaylist(PlaylistEntity.LIKED_PLAYLIST_ID, likedName)
    }

    val downloadPlaylist = remember(offlineName) {
        fixedPlaylist(PlaylistEntity.DOWNLOADED_PLAYLIST_ID, offlineName)
    }

    val topPlaylist = remember(myTopName, topSize) {
        fixedPlaylist(PlaylistEntity.TOP_PLAYLIST_ID, "$myTopName $topSize")
    }

    val cachePlaylist = remember(cachedName) {
        fixedPlaylist(PlaylistEntity.CACHED_PLAYLIST_ID, cachedName)
    }

    val uploadedPlaylist = remember(uploadedName) {
        fixedPlaylist(PlaylistEntity.UPLOADED_PLAYLIST_ID, uploadedName)
    }

    val localPlaylist = remember(localName) {
        fixedPlaylist(PlaylistEntity.LOCAL_PLAYLIST_ID, localName)
    }

    val (localOnly) = rememberPreference(com.convx.music.constants.LocalOnlyModeKey, false)
    val (showLikedPref) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showDownloadedPref) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (showTopPref) = rememberPreference(ShowTopPlaylistKey, true)
    val (showCachedPref) = rememberPreference(ShowCachedPlaylistKey, true)
    val (showUploadedPref) = rememberPreference(ShowUploadedPlaylistKey, true)
    val (showLocal) = rememberPreference(com.convx.music.constants.ShowLocalPlaylistKey, true)
    val showLiked = showLikedPref && !localOnly
    val showDownloaded = showDownloadedPref && !localOnly
    val showTop = showTopPref && !localOnly
    val showCached = showCachedPref && !localOnly
    val showUploaded = showUploadedPref && !localOnly

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    // Pull-to-refresh only: no hero artwork on this screen, so heroZoom.scale
    // goes unread and the modifier contributes just the rubber-band stretch.
    val heroZoom = rememberHeroZoom()


    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        innerTubeCookie.hasAuthCookie()
    }

    val (ytmSync) = rememberPreference(YtmSyncKey, true)

    LaunchedEffect(ytmSync, localOnly) {
        if (ytmSync && !localOnly) {
            withContext(Dispatchers.IO) {
                viewModel.sync()
            }
        }
    }

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            when (viewType) {
                LibraryViewType.LIST -> lazyListState.animateScrollToItem(0)
                LibraryViewType.GRID -> lazyGridState.animateScrollToItem(0)
            }
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing,
            onPlaylistCreated = { playlistId ->
                showCreatePlaylistDialog = false
                navController.navigate("local_playlist/$playlistId")
            }
        )
    }

    val autoPlaylistIds = remember {
        setOf(
            PlaylistEntity.LIKED_PLAYLIST_ID,
            PlaylistEntity.DOWNLOADED_PLAYLIST_ID,
            PlaylistEntity.TOP_PLAYLIST_ID,
            PlaylistEntity.CACHED_PLAYLIST_ID,
            PlaylistEntity.UPLOADED_PLAYLIST_ID,
            PlaylistEntity.LOCAL_PLAYLIST_ID,
        )
    }
    // Filter out auto-playlist IDs so they don't duplicate under visiblePlaylists
    val visiblePlaylists = remember(playlists) {
        playlists.filter { it.id !in autoPlaylistIds }.distinctBy { it.id }
    }

    val headerContent = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = AppleTokens.Gutter),
        ) {
            SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                    when (sortType) {
                        PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
                        PlaylistSortType.NAME -> R.string.sort_by_name
                        PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                        PlaylistSortType.LAST_UPDATED -> R.string.sort_by_last_updated
                    }
                },
                modifier = Modifier.weight(1f, fill = false),
            )

            Spacer(Modifier.weight(1f))

            Text(
                text = pluralStringResource(
                    R.plurals.n_playlist,
                    visiblePlaylists.size,
                    visiblePlaylists.size
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary,
            )

            Spacer(Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LibraryViewType.entries.forEachIndexed { index, type ->
                    ToggleButton(
                        checked = viewType == type,
                        onCheckedChange = { viewType = type },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            LibraryViewType.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    ) {
                        Icon(
                            painter = painterResource(
                                when (type) {
                                    LibraryViewType.LIST -> R.drawable.list
                                    LibraryViewType.GRID -> R.drawable.grid_view
                                }
                            ),
                            contentDescription = null,
                        )
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        when (viewType) {
            LibraryViewType.LIST -> {
                LazyColumn(
                    state = lazyListState,
                    overscrollEffect = heroZoom.listOverscroll(),
                    modifier = Modifier.heroPullZoom(heroZoom),
                    contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                ) {
                    item(
                        key = "title",
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        LargeScreenTitle(title = stringResource(R.string.playlists))
                    }

                    item(
                        key = "filter",
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        filterContent()
                    }

                    item(
                        key = "header",
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        headerContent()
                    }

                    if (showLiked) {
                        item(
                            key = "likedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = likedPlaylist,
                                grid = false,
                                onClick = { navController.navigate("auto_playlist/liked") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showDownloaded) {
                        item(
                            key = "downloadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = downloadPlaylist,
                                grid = false,
                                onClick = { navController.navigate("auto_playlist/downloaded") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showTop) {
                        item(
                            key = "TopPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = topPlaylist,
                                grid = false,
                                onClick = { navController.navigate("top_playlist/$topSize") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showCached) {
                        item(
                            key = "cachePlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = cachePlaylist,
                                grid = false,
                                onClick = { navController.navigate("cache_playlist/cached") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }
                    
                    if (showUploaded) {
                        item(
                            key = "uploadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = uploadedPlaylist,
                                grid = false,
                                onClick = { navController.navigate("auto_playlist/uploaded") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showLocal) {
                        item(
                            key = "localPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = localPlaylist,
                                grid = false,
                                onClick = { navController.navigate("auto_playlist/local") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    val anyAutoPlaylistShown = showLiked || showDownloaded || showTop || showCached || showUploaded || showLocal
                    if (anyAutoPlaylistShown && visiblePlaylists.isNotEmpty()) {
                        item(
                            key = "user_playlists_header",
                            contentType = CONTENT_TYPE_HEADER,
                        ) {
                            NavigationTitle(
                                title = stringResource(R.string.playlists),
                            )
                        }
                    }

                    if (visiblePlaylists.isEmpty() && !anyAutoPlaylistShown) {
                        item(key = "empty_placeholder") {
                        }
                    }

                    items(
                        items = visiblePlaylists,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_PLAYLIST },
                    ) { playlist ->
                        LibraryPlaylistListItem(
                            navController = navController,
                            menuState = menuState,
                            coroutineScope = coroutineScope,
                            playlist = playlist,
                            showIconOnly = libraryIconsOnly,
                        )
                    }
                }

                HideOnScrollFAB(
                    lazyListState = lazyListState,
                    icon = R.drawable.add,
                    onClick = {
                        showCreatePlaylistDialog = true
                    },
                )
            }

            LibraryViewType.GRID -> {
                LazyVerticalGrid(
                    state = lazyGridState,
                    overscrollEffect = heroZoom.listOverscroll(),
                    modifier = Modifier.heroPullZoom(heroZoom),
                    columns = rememberGridColumns(),
                    contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                ) {
                    item(
                        key = "title",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        LargeScreenTitle(title = stringResource(R.string.playlists))
                    }

                    item(
                        key = "filter",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        filterContent()
                    }

                    item(
                        key = "header",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER,
                    ) {
                        headerContent()
                    }

                    if (showLiked) {
                        item(
                            key = "likedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = likedPlaylist,
                                grid = true,
                                onClick = { navController.navigate("auto_playlist/liked") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showDownloaded) {
                        item(
                            key = "downloadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = downloadPlaylist,
                                grid = true,
                                onClick = { navController.navigate("auto_playlist/downloaded") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showTop) {
                        item(
                            key = "TopPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = topPlaylist,
                                grid = true,
                                onClick = { navController.navigate("top_playlist/$topSize") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showCached) {
                        item(
                            key = "cachePlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = cachePlaylist,
                                grid = true,
                                onClick = { navController.navigate("cache_playlist/cached") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showUploaded) {
                        item(
                            key = "uploadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = uploadedPlaylist,
                                grid = true,
                                onClick = { navController.navigate("auto_playlist/uploaded") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    if (showLocal) {
                        item(
                            key = "localPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            AutoPlaylistCard(
                                playlist = localPlaylist,
                                grid = true,
                                onClick = { navController.navigate("auto_playlist/local") },
                                showIconOnly = libraryIconsOnly,
                                menuState = menuState,
                                coroutineScope = coroutineScope,
                            )
                        }
                    }

                    val anyAutoPlaylistShown = showLiked || showDownloaded || showTop || showCached || showUploaded || showLocal
                    if (anyAutoPlaylistShown && visiblePlaylists.isNotEmpty()) {
                        item(
                            key = "user_playlists_header",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = CONTENT_TYPE_HEADER,
                        ) {
                            NavigationTitle(
                                title = stringResource(R.string.playlists),
                            )
                        }
                    }

                    if (visiblePlaylists.isEmpty() && !anyAutoPlaylistShown) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                        }
                    }

                    items(
                        items = visiblePlaylists,
                        key = { it.id },
                        contentType = { CONTENT_TYPE_PLAYLIST },
                    ) { playlist ->
                        LibraryPlaylistGridItem(
                            navController = navController,
                            menuState = menuState,
                            coroutineScope = coroutineScope,
                            playlist = playlist,
                            showIconOnly = libraryIconsOnly,
                        )
                    }
                }

                HideOnScrollFAB(
                    lazyListState = lazyGridState,
                    icon = R.drawable.add,
                    onClick = {
                        showCreatePlaylistDialog = true
                    },
                )
            }
        }

        ListScrollRail(
            lazyListState = lazyListState,
            lazyGridState = lazyGridState,
            isGrid = viewType == LibraryViewType.GRID,
            itemCount = visiblePlaylists.size,
            sectionIndexMap = if (sortType == PlaylistSortType.NAME) {
                remember(visiblePlaylists) {
                    buildAlphabetSectionIndex(visiblePlaylists) { it.playlist.name }
                }
            } else {
                null
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AutoPlaylistCard(
    playlist: Playlist,
    grid: Boolean,
    onClick: () -> Unit,
    showIconOnly: Boolean,
    menuState: MenuState,
    coroutineScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val customUri by rememberPreference(stringPreferencesKey("thumbnail_${playlist.id}"), "")
    val override = customUri.takeIf { it.isNotBlank() }

    val clickMod = Modifier
        .fillMaxWidth()
        .combinedBounceClick(
            onClick = onClick,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                menuState.show {
                    PlaylistMenu(
                        playlist = playlist,
                        coroutineScope = coroutineScope,
                        onDismiss = menuState::dismiss,
                        autoPlaylist = true,
                    )
                }
            },
        )

    Box(modifier) {
        if (grid) {
            PlaylistGridItem(
                playlist = playlist,
                fillMaxWidth = true,
                autoPlaylist = true,
                showIconOnly = showIconOnly,
                thumbnailOverrideUrl = override,
                modifier = clickMod,
            )
        } else {
            PlaylistListItem(
                playlist = playlist,
                autoPlaylist = true,
                showIconOnly = showIconOnly,
                thumbnailOverrideUrl = override,
                trailingContent = {
                    androidx.compose.material3.IconButton(
                        onClick = {
                            menuState.show {
                                PlaylistMenu(
                                    playlist = playlist,
                                    coroutineScope = coroutineScope,
                                    onDismiss = menuState::dismiss,
                                    autoPlaylist = true,
                                )
                            }
                        }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.more_vert),
                            contentDescription = null,
                        )
                    }
                },
                modifier = clickMod,
            )
        }
    }
}
