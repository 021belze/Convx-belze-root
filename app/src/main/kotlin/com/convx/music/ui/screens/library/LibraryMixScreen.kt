/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.screens.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.convx.music.LocalPlayerAwareWindowInsets
import com.convx.music.LocalPlayerConnection
import com.convx.music.R
import com.convx.music.ui.utils.rememberGridColumns
import com.convx.music.constants.MixViewTypeKey
import com.convx.music.constants.CONTENT_TYPE_HEADER
import com.convx.music.constants.CONTENT_TYPE_PLAYLIST
import com.convx.music.constants.GridItemSize
import com.convx.music.constants.GridItemsSizeKey
import com.convx.music.constants.GridThumbnailHeight
import com.convx.music.constants.LibraryBackgroundMode
import com.convx.music.constants.LibraryBackgroundModeKey
import com.convx.music.constants.LibraryIconsOnlyKey
import com.convx.music.constants.LibraryViewType
import com.convx.music.constants.MixSortDescendingKey
import com.convx.music.constants.MixSortType
import com.convx.music.constants.MixSortTypeKey
import com.convx.music.constants.ShowCachedPlaylistKey
import com.convx.music.constants.ShowDownloadedPlaylistKey
import com.convx.music.constants.ShowLikedPlaylistKey
import com.convx.music.constants.ShowLocalPlaylistKey
import com.convx.music.constants.ShowTopPlaylistKey
import com.convx.music.constants.ShowUploadedPlaylistKey
import com.convx.music.db.entities.Album
import com.convx.music.db.entities.Artist
import com.convx.music.db.entities.Playlist
import com.convx.music.db.entities.PlaylistEntity
import com.convx.music.extensions.reversed
import com.convx.music.ui.component.AlbumGridItem
import com.convx.music.ui.component.AlbumListItem
import com.convx.music.ui.component.ArtistGridItem
import com.convx.music.ui.component.ArtistListItem
import com.convx.music.ui.component.HeroBackground
import com.convx.music.ui.component.LocalMenuState
import com.convx.music.ui.component.PlaylistGridItem
import com.convx.music.ui.component.CreatePlaylistDialog
import com.convx.music.ui.component.GlassCircleButton
import com.convx.music.ui.component.GlassViewToggleButton
import com.convx.music.ui.component.LocalAppPopoverHost
import com.convx.music.ui.component.PopoverAnchorRect
import com.convx.music.ui.component.PopoverDivider
import com.convx.music.ui.component.PopoverMenuItem
import com.convx.music.ui.component.captureAnchorBounds
import com.convx.music.ui.component.hasCustomHomeBackground
import com.convx.music.ui.component.rememberAppBackgroundColor
import com.convx.music.ui.component.PlaylistListItem
import com.convx.music.ui.component.SortHeader
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.component.rememberHeroSource
import com.convx.music.ui.component.rememberHeroTint
import com.convx.music.ui.menu.AlbumMenu
import com.convx.music.ui.menu.ArtistMenu
import com.convx.music.ui.theme.LocalAccentColor
import com.convx.music.ui.menu.PlaylistMenu
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.theme.HeroTintedContent
import com.convx.music.ui.utils.bounceClick
import com.convx.music.ui.utils.combinedBounceClick
import androidx.datastore.preferences.core.stringPreferencesKey
import com.convx.music.utils.rememberEnumPreference
import com.convx.music.constants.LocalOnlyModeKey
import com.convx.music.utils.rememberPreference
import com.convx.music.viewmodels.LibraryMixViewModel
import java.text.Collator
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID
import androidx.compose.ui.platform.LocalLocale

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryMixScreen(
    navController: NavController,
    filterContent: @Composable () -> Unit,
    onOpenAllSongs: () -> Unit = {},
    viewModel: LibraryMixViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    var viewType by rememberEnumPreference(MixViewTypeKey, LibraryViewType.LIST)
    val (sortType, onSortTypeChange) = rememberEnumPreference(
        MixSortTypeKey,
        MixSortType.CREATE_DATE
    )
    val (sortDescending, onSortDescendingChange) = rememberPreference(MixSortDescendingKey, true)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    
    val (libraryIconsOnly) = rememberPreference(LibraryIconsOnlyKey, defaultValue = false)

    val topSize by viewModel.topValue.collectAsState(initial = 50)
    
    val likedThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.LIKED_PLAYLIST_ID}"), "")
    val downloadThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.DOWNLOADED_PLAYLIST_ID}"), "")
    val topThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.TOP_PLAYLIST_ID}"), "")
    val cacheThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.CACHED_PLAYLIST_ID}"), "")
    val uploadedThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.UPLOADED_PLAYLIST_ID}"), "")
    val localThumbnail by rememberPreference(stringPreferencesKey("thumbnail_${PlaylistEntity.LOCAL_PLAYLIST_ID}"), "")

    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlists by viewModel.playlists.collectAsState()

    val libraryBackgroundMode by rememberEnumPreference(LibraryBackgroundModeKey, LibraryBackgroundMode.PLAIN)
    val (pureBlackHero) = rememberPreference(com.convx.music.constants.PureBlackHeroBackgroundKey, false)

    // LibraryBackgroundMode only applies when no custom image is set. Without this
    // the blurred-artwork hero and its scrim kept rendering under the user's own
    // background, so the same picture looked right on Home and wrong here.
    val customBackground = hasCustomHomeBackground()
    val heroArtworkVisible = !customBackground

    val heroUrl = remember(albums, artists, playlists, libraryBackgroundMode, heroArtworkVisible) {
        if (libraryBackgroundMode == LibraryBackgroundMode.THUMBNAIL_BLUR && heroArtworkVisible) {
            (albums + artists + playlists).firstOrNull()?.let {
                when (it) {
                    is Album -> it.album.thumbnailUrl
                    is Artist -> it.artist.thumbnailUrl
                    is Playlist -> it.thumbnails.firstOrNull()
                    else -> null
                }
            }
        } else {
            null
        }
    }
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() <= 0.5f
    val heroSource = rememberHeroSource(staticArt = heroUrl)
    // Shared resolver, so Library falls back the same way Home and Search do instead of
    // resolving the same preference by hand. PureBlackHeroBackgroundKey is strictly gated
    // to dark mode so switching to Light Mode never leaves Library locked to solid black.
    val tint = when {
        pureBlackHero && isDarkTheme -> Color.Black
        customBackground -> rememberAppBackgroundColor(MaterialTheme.colorScheme.background)
        libraryBackgroundMode == LibraryBackgroundMode.THEME -> {
            val fallback = if (isDarkTheme) {
                val primaryBase = MaterialTheme.colorScheme.primary
                if (primaryBase.luminance() > 0.35f) lerp(primaryBase, Color.Black, 0.55f) else primaryBase
            } else {
                lerp(MaterialTheme.colorScheme.background, LocalAccentColor.current, 0.10f)
            }
            rememberAppBackgroundColor(fallback)
        }
        libraryBackgroundMode == LibraryBackgroundMode.PLAIN -> MaterialTheme.colorScheme.background
        else -> rememberHeroTint(heroUrl, adaptToLightMode = true)
    }
    val onTint = AppleTokens.onColor(tint)
    val heroBackdrop = rememberLayerBackdrop()

    // These six are constant for the life of the screen, but were rebuilt on every
    // recomposition and passed straight into keyed lazy items — a new instance each
    // time defeats skipping, so all six rows recomposed on any state change here.
    val allSongsName = stringResource(R.string.queue_all_songs)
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

    val allSongsPlaylist = remember(allSongsName) {
        fixedPlaylist("library_all_songs", allSongsName)
    }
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

    // Every auto playlist except Local is built from YouTube state (likes, YT
    // downloads, listening history, uploads), so local-only mode leaves just the one.
    val (localOnly) = rememberPreference(LocalOnlyModeKey, false)
    val (showLikedPref) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showDownloadedPref) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (showTopPref) = rememberPreference(ShowTopPlaylistKey, true)
    val (showCachedPref) = rememberPreference(ShowCachedPlaylistKey, true)
    val (showUploadedPref) = rememberPreference(ShowUploadedPlaylistKey, true)
    val (showLocal) = rememberPreference(ShowLocalPlaylistKey, true)
    val showLiked = showLikedPref && !localOnly
    val showDownloaded = showDownloadedPref && !localOnly
    val showTop = showTopPref && !localOnly
    val showCached = showCachedPref && !localOnly
    val showUploaded = showUploadedPref && !localOnly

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
    val platformLocale = LocalLocale.current.platformLocale
    val allItems =
        remember(albums, artists, playlists, sortType, sortDescending, platformLocale) {
            val nonAutoPlaylists = playlists.filter { it.id !in autoPlaylistIds }
            var items = albums + nonAutoPlaylists + artists
            val collator = Collator.getInstance(platformLocale)
            collator.strength = Collator.PRIMARY
            items =
                when (sortType) {
                    MixSortType.CREATE_DATE ->
                        items.sortedBy { item ->
                            when (item) {
                                is Album -> item.album.bookmarkedAt
                                is Artist -> item.artist.bookmarkedAt
                                is Playlist -> item.playlist.createdAt
                                else -> LocalDateTime.now()
                            }
                        }

                    MixSortType.NAME ->
                        items.sortedWith(
                            compareBy(collator) { item ->
                                when (item) {
                                    is Album -> item.album.title
                                    is Artist -> item.artist.name
                                    is Playlist -> item.playlist.name
                                    else -> ""
                                }
                            },
                        )

                    MixSortType.LAST_UPDATED ->
                        items.sortedBy { item ->
                            when (item) {
                                is Album -> item.album.lastUpdateTime
                                is Artist -> item.artist.lastUpdateTime
                                is Playlist -> item.playlist.lastUpdateTime
                                else -> LocalDateTime.now()
                            }
                        }
                }.reversed(sortDescending)
            items.distinctBy { item ->
                when (item) {
                    is Album -> "album_${item.id}"
                    is Artist -> "artist_${item.id}"
                    is Playlist -> "playlist_${item.id}"
                    else -> item.id
                }
            }
        }

    val coroutineScope = rememberCoroutineScope()

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onPlaylistCreated = { playlistId ->
                showCreatePlaylistDialog = false
                navController.navigate("local_playlist/$playlistId")
            }
        )
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            when (viewType) {
                LibraryViewType.LIST -> lazyListState.animateScrollToItem(0)
                LibraryViewType.GRID -> lazyGridState.animateScrollToItem(0)
            }
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    val popoverHost = LocalAppPopoverHost.current
    val moreMenuAnchorHolder = remember { object { var rect = PopoverAnchorRect(0f, 0f, 0f, 0f) } }
    var showFallbackMoreMenu by remember { mutableStateOf(false) }

    val headerContent = @Composable {
        val createPlaylistLabel = stringResource(R.string.create_playlist)
        val historyLabel = stringResource(R.string.history)
        val statsLabel = stringResource(R.string.stats)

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
                        MixSortType.CREATE_DATE -> R.string.sort_by_create_date
                        MixSortType.LAST_UPDATED -> R.string.sort_by_last_updated
                        MixSortType.NAME -> R.string.sort_by_name
                    }
                },
                modifier = Modifier.weight(1f),
            )

            Spacer(Modifier.width(8.dp))

            GlassViewToggleButton(
                viewType = viewType,
                onViewTypeChange = { viewType = it },
            )

            Spacer(Modifier.width(8.dp))

            Box {
                GlassCircleButton(
                    onClick = {
                        if (popoverHost != null) {
                            popoverHost.show(moreMenuAnchorHolder.rect) { dismiss ->
                                PopoverMenuItem(
                                    title = createPlaylistLabel,
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.playlist_add),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        dismiss()
                                        showCreatePlaylistDialog = true
                                    },
                                )
                                PopoverDivider()
                                PopoverMenuItem(
                                    title = historyLabel,
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.history),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        dismiss()
                                        navController.navigate("history")
                                    },
                                )
                                PopoverDivider()
                                PopoverMenuItem(
                                    title = statsLabel,
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.stats),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        dismiss()
                                        navController.navigate("stats")
                                    },
                                )
                            }
                        } else {
                            showFallbackMoreMenu = true
                        }
                    },
                    size = 40.dp,
                    modifier = Modifier.captureAnchorBounds { moreMenuAnchorHolder.rect = it },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.more_vert),
                        contentDescription = stringResource(R.string.more_options),
                        modifier = Modifier.size(20.dp),
                    )
                }

                if (popoverHost == null) {
                    DropdownMenu(
                        expanded = showFallbackMoreMenu,
                        onDismissRequest = { showFallbackMoreMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(createPlaylistLabel) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.playlist_add),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                showFallbackMoreMenu = false
                                showCreatePlaylistDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(historyLabel) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.history),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                showFallbackMoreMenu = false
                                navController.navigate("history")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(statsLabel) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.stats),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                showFallbackMoreMenu = false
                                navController.navigate("stats")
                            },
                        )
                    }
                }
            }
        }
    }

    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    HeroBackground(
        // HeroBackground fills its whole box with this tint, opaquely. LibraryScreen draws
        // HomeImageBackground BEHIND this composable, so an opaque tint here hid the user's
        // wallpaper completely — suppressing only the hero artwork (heroArtworkVisible) was
        // never enough, the flat colour underneath still covered it.
        tint = if (customBackground) Color.Transparent else tint,
        heroSource = heroSource,
        showDefaultIcon = libraryBackgroundMode != LibraryBackgroundMode.PLAIN && heroArtworkVisible,
        blurArtwork = libraryBackgroundMode == LibraryBackgroundMode.THUMBNAIL_BLUR && heroArtworkVisible,
        fullBlur = true,
        modifier = Modifier.fillMaxSize(),
    ) {
      if (libraryBackgroundMode == LibraryBackgroundMode.THUMBNAIL_BLUR && heroArtworkVisible && isDarkTheme) {
          // Dark mode needs an extra scrim over blurred artwork; Light mode is already
          // handled by HeroBackground's 72% light frost wash.
          Box(
              modifier = Modifier
                  .matchParentSize()
                  .background(Color.Black.copy(alpha = 0.35f))
          )
      }
      HeroTintedContent(tint = tint, backdrop = heroBackdrop) {
        PullToRefreshBox(
            state = pullRefreshState,
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            indicator = {
                // Only while visible — see HomeScreen: the M3 LoadingIndicator
                // animates forever once composed and pins the app at full frame
                // rate at idle.
                if (isRefreshing || pullRefreshState.distanceFraction > 0f) {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }
        ) {
            Crossfade(
                targetState = viewType,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "library_view_type_crossfade",
            ) { currentViewType ->
                when (currentViewType) {
                    LibraryViewType.LIST ->
                        LazyColumn(
                        state = lazyListState,
                        modifier = Modifier,
                        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                    ) {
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

                        item(
                            key = "allSongsQuickAccess",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistListItem(
                                playlist = allSongsPlaylist,
                                autoPlaylist = true,
                                flat = true,
                                showIconOnly = true,
                                trailingContent = {
                                    Icon(
                                        painter = painterResource(R.drawable.arrow_forward),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bounceClick(onClick = onOpenAllSongs),
                            )
                        }

                        if (showLiked) {
                            item(
                                key = "likedPlaylist",
                                contentType = CONTENT_TYPE_PLAYLIST,
                            ) {
                                PlaylistListItem(
                                    playlist = likedPlaylist,
                                    autoPlaylist = true,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    thumbnailOverrideUrl = likedThumbnail.takeIf { it.isNotBlank() },
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = likedPlaylist,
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
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("auto_playlist/liked")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = likedPlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                                )
                            }
                        }

                        if (showDownloaded) {
                            item(
                                key = "downloadedPlaylist",
                                contentType = CONTENT_TYPE_PLAYLIST,
                            ) {
                                PlaylistListItem(
                                    playlist = downloadPlaylist,
                                    autoPlaylist = true,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    thumbnailOverrideUrl = downloadThumbnail.takeIf { it.isNotBlank() },
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = downloadPlaylist,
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
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("auto_playlist/downloaded")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = downloadPlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                                )
                            }
                        }

                        if (showTop) {
                            item(
                                key = "TopPlaylist",
                                contentType = CONTENT_TYPE_PLAYLIST,
                            ) {
                                PlaylistListItem(
                                    playlist = topPlaylist,
                                    autoPlaylist = true,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    thumbnailOverrideUrl = topThumbnail.takeIf { it.isNotBlank() },
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = topPlaylist,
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
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("top_playlist/$topSize")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = topPlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                                )
                            }
                        }

                        if (showCached) {
                            item(
                                key = "cachePlaylist",
                                contentType = CONTENT_TYPE_PLAYLIST,
                            ) {
                                PlaylistListItem(
                                    playlist = cachePlaylist,
                                    autoPlaylist = true,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    thumbnailOverrideUrl = cacheThumbnail.takeIf { it.isNotBlank() },
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = cachePlaylist,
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
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("cache_playlist/cached")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = cachePlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                            )
                        }
                    }

                    if (showUploaded) {
                        item(
                            key = "uploadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistListItem(
                                playlist = uploadedPlaylist,
                                autoPlaylist = true,
                                flat = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = uploadedThumbnail.takeIf { it.isNotBlank() },
                                trailingContent = {
                                    IconButton(
                                        onClick = {
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = uploadedPlaylist,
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
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("auto_playlist/uploaded")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = uploadedPlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                            )
                        }
                    }

                    if (showLocal) {
                        item(
                            key = "localPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistListItem(
                                playlist = localPlaylist,
                                autoPlaylist = true,
                                flat = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = localThumbnail.takeIf { it.isNotBlank() },
                                trailingContent = {
                                    IconButton(
                                        onClick = {
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = localPlaylist,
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
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("auto_playlist/local")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = localPlaylist,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                        autoPlaylist = true
                                                    )
                                                }
                                            }
                                        ),
                            )
                        }
                    }

                    if (allItems.isNotEmpty()) {
                        item(
                            key = "pinned_collections_divider",
                            contentType = CONTENT_TYPE_HEADER,
                        ) {
                            HorizontalDivider(
                                color = AppleTokens.divider,
                                thickness = 0.6.dp,
                                modifier = Modifier.padding(
                                    horizontal = AppleTokens.Gutter,
                                    vertical = 6.dp,
                                ),
                            )
                        }
                    }

                    items(
                        items = allItems,
                        key = { item ->
                            when (item) {
                                is Album -> "album_${item.id}"
                                is Artist -> "artist_${item.id}"
                                is Playlist -> "playlist_${item.id}"
                                else -> item.id
                            }
                        },
                        contentType = { CONTENT_TYPE_PLAYLIST },
                    ) { item ->
                        when (item) {
                            is Playlist -> {
                                PlaylistListItem(
                                    playlist = item,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.more_vert),
                                                contentDescription = null,
                                            )
                                        }
                                    },
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("local_playlist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            is Artist -> {
                                ArtistListItem(
                                    artist = item,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    ArtistMenu(
                                                        originalArtist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.more_vert),
                                                contentDescription = null,
                                            )
                                        }
                                    },
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("artist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    ArtistMenu(
                                                        originalArtist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            is Album -> {
                                AlbumListItem(
                                    album = item,
                                    isActive = item.id == mediaMetadata?.album?.id,
                                    isPlaying = isPlaying,
                                    flat = true,
                                    showIconOnly = libraryIconsOnly,
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    AlbumMenu(
                                                        originalAlbum = item,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.more_vert),
                                                contentDescription = null,
                                            )
                                        }
                                    },
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("album/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    AlbumMenu(
                                                        originalAlbum = item,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            else -> {}
                        }
                    }
                }

            LibraryViewType.GRID ->
                LazyVerticalGrid(
                    state = lazyGridState,
                    modifier = Modifier,
                    columns = rememberGridColumns(),
                    contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                ) {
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

                    item(
                        key = "allSongsQuickAccess",
                        contentType = CONTENT_TYPE_PLAYLIST,
                    ) {
                        PlaylistGridItem(
                            playlist = allSongsPlaylist,
                            fillMaxWidth = true,
                            autoPlaylist = true,
                            showIconOnly = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounceClick(onClick = onOpenAllSongs)
                                .animateItem(),
                        )
                    }
                    if (showLiked) {
                        item(
                            key = "likedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = likedPlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = likedThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("auto_playlist/liked")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = likedPlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (showDownloaded) {
                        item(
                            key = "downloadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = downloadPlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = downloadThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("auto_playlist/downloaded")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = downloadPlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (showTop) {
                        item(
                            key = "TopPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = topPlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = topThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("top_playlist/$topSize")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = topPlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (showCached) {
                        item(
                            key = "cachePlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = cachePlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = cacheThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("cache_playlist/cached")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = cachePlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (showUploaded) {
                        item(
                            key = "uploadedPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = uploadedPlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = uploadedThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("auto_playlist/uploaded")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = uploadedPlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (showLocal) {
                        item(
                            key = "localPlaylist",
                            contentType = CONTENT_TYPE_PLAYLIST,
                        ) {
                            PlaylistGridItem(
                                playlist = localPlaylist,
                                fillMaxWidth = true,
                                autoPlaylist = true,
                                showIconOnly = true,
                                thumbnailOverrideUrl = localThumbnail.takeIf { it.isNotBlank() },
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .combinedBounceClick(
                                        onClick = {
                                            navController.navigate("auto_playlist/local")
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            menuState.show {
                                                PlaylistMenu(
                                                    playlist = localPlaylist,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                    autoPlaylist = true
                                                )
                                            }
                                        }
                                    )
                                    .animateItem(),
                            )
                        }
                    }

                    if (allItems.isNotEmpty()) {
                        item(
                            key = "pinned_collections_divider",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = CONTENT_TYPE_HEADER,
                        ) {
                            HorizontalDivider(
                                color = AppleTokens.divider,
                                thickness = 0.6.dp,
                                modifier = Modifier.padding(
                                    horizontal = AppleTokens.Gutter,
                                    vertical = 6.dp,
                                ),
                            )
                        }
                    }

                    items(
                        items = allItems,
                        key = { item ->
                            when (item) {
                                is Album -> "album_${item.id}"
                                is Artist -> "artist_${item.id}"
                                is Playlist -> "playlist_${item.id}"
                                else -> item.id
                            }
                        },
                        contentType = { CONTENT_TYPE_PLAYLIST },
                    ) { item ->
                        when (item) {
                            is Playlist -> {
                                PlaylistGridItem(
                                    playlist = item,
                                    fillMaxWidth = true,
                                    showIconOnly = libraryIconsOnly,
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("local_playlist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    PlaylistMenu(
                                                        playlist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            is Artist -> {
                                ArtistGridItem(
                                    artist = item,
                                    fillMaxWidth = true,
                                    showIconOnly = libraryIconsOnly,
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("artist/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    ArtistMenu(
                                                        originalArtist = item,
                                                        coroutineScope = coroutineScope,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            is Album -> {
                                AlbumGridItem(
                                    album = item,
                                    isActive = item.id == mediaMetadata?.album?.id,
                                    isPlaying = isPlaying,
                                    coroutineScope = coroutineScope,
                                    fillMaxWidth = true,
                                    showIconOnly = libraryIconsOnly,
                                    modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .combinedBounceClick(
                                            onClick = {
                                                navController.navigate("album/${item.id}")
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuState.show {
                                                    AlbumMenu(
                                                        originalAlbum = item,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss,
                                                    )
                                                }
                                            },
                                        ),
                                )
                            }

                            else -> {}
                        }
                    }
                }
            }
        }
      }
    }
  }
}
