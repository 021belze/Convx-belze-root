/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import kotlinx.coroutines.flow.combine
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.ExplorePage
import com.music.innertube.pages.HomePage
import com.music.innertube.utils.completed
import com.convx.music.constants.HideExplicitKey
import com.convx.music.constants.HideVideoSongsKey
import com.convx.music.constants.DataSaverEnabledKey
import com.convx.music.constants.HideYoutubeShortsKey
import com.convx.music.constants.InnerTubeCookieKey
import com.convx.music.constants.LocalAlbumsByYearKey
import com.convx.music.constants.LocalOnlyModeKey
import com.convx.music.constants.LocalSongSortDescendingKey
import com.convx.music.constants.LocalSongSortTypeKey
import com.convx.music.constants.PlaylistSortType
import com.convx.music.constants.SongSortType
import com.convx.music.constants.QuickPicks
import com.convx.music.constants.QuickPicksKey
import com.convx.music.constants.ShowWrappedCardKey
import com.convx.music.constants.WrappedSeenKey
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.Album
import com.convx.music.db.entities.LocalItem
import com.convx.music.db.entities.Playlist
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SpeedDialItem
import com.convx.music.extensions.filterVideoSongs
import com.convx.music.extensions.isInternetConnected
import com.convx.music.extensions.isSyncEnabled
import com.convx.music.extensions.toEnum
import com.convx.music.models.MediaMetadata
import com.convx.music.models.SimilarRecommendation
import com.convx.music.models.toMediaMetadata
import com.convx.music.ui.screens.wrapped.WrappedAudioService
import com.convx.music.ui.screens.wrapped.WrappedManager
import com.convx.music.utils.LocalAudioScanner
import com.convx.music.utils.LocalFolderIndex
import com.convx.music.utils.SyncUtils
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random

internal fun resolveHomeHeroCandidates(
    quickPicks: List<Song>?,
    speedDialItems: List<YTItem>,
    keepListening: List<LocalItem>?,
    dailyDiscover: List<DailyDiscoverItem>?,
    forgottenFavorites: List<Song>?,
    homePage: HomePage?,
): List<MediaMetadata> {
    val raw = when {
        !quickPicks.isNullOrEmpty() -> quickPicks.map { it.toMediaMetadata() }
        speedDialItems.any { it is SongItem } -> speedDialItems.filterIsInstance<SongItem>().map { it.toMediaMetadata() }
        keepListening?.any { it is Song } == true -> keepListening.filterIsInstance<Song>().map { it.toMediaMetadata() }
        dailyDiscover?.any { it.recommendation is SongItem } == true -> dailyDiscover.mapNotNull { (it.recommendation as? SongItem)?.toMediaMetadata() }
        !forgottenFavorites.isNullOrEmpty() -> forgottenFavorites.map { it.toMediaMetadata() }
        else -> homePage?.sections?.flatMap { it.items }?.filterIsInstance<SongItem>()?.map { it.toMediaMetadata() }.orEmpty()
    }
    return raw.distinctBy { it.id }.take(20)
}

data class DailyDiscoverItem(
    val seed: Song,
    val recommendation: YTItem,
    val relatedEndpoint: BrowseEndpoint?
)

data class CommunityPlaylistItem(
    val playlist: PlaylistItem,
    val songs: List<SongItem>
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val syncUtils: SyncUtils,
    val wrappedManager: WrappedManager,
    private val wrappedAudioService: WrappedAudioService,
) : ViewModel() {
    val isRefreshing = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)
    val isRandomizing = MutableStateFlow(false)

    private val quickPicksEnum = context.dataStore.data.map {
        it[QuickPicksKey].toEnum(QuickPicks.QUICK_PICKS)
    }.distinctUntilChanged()

    val quickPicks = MutableStateFlow<List<Song>?>(null)
    val dailyDiscover = MutableStateFlow<List<DailyDiscoverItem>?>(null)
    val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
    val keepListening = MutableStateFlow<List<LocalItem>?>(null)
    val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
    val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    val homePage = MutableStateFlow<HomePage?>(null)
    val explorePage = MutableStateFlow<ExplorePage?>(null)
    val communityPlaylists = MutableStateFlow<List<CommunityPlaylistItem>?>(null)
    val selectedChip = MutableStateFlow<HomePage.Chip?>(null)
    private val previousHomePage = MutableStateFlow<HomePage?>(null)

    val allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
    val allYtItems = MutableStateFlow<List<YTItem>>(emptyList())

    /** One switch decides whether Home talks to YouTube at all. */
    val localOnlyMode: StateFlow<Boolean> = context.dataStore.data
        .map { it[LocalOnlyModeKey] ?: false }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Local-only Home rows. Room-backed, so a rescan updates them without a reload.
    val localSongs: StateFlow<List<Song>> = context.dataStore.data
        .map { prefs ->
            (prefs[LocalSongSortTypeKey].toEnum(SongSortType.NAME)) to (prefs[LocalSongSortDescendingKey] ?: false)
        }
        .distinctUntilChanged()
        .flatMapLatest { (sortType, descending) -> database.localSongs(sortType, descending) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    // Newest release first by default, not A-Z: an on-device library is something the
    // user assembled over time, so release order says more about it than the alphabet
    // does. Files with no year tag sort last -- SQLite puts NULLs at the end on DESC.
    val localAlbums: StateFlow<List<Album>> = context.dataStore.data
        .map { it[LocalAlbumsByYearKey] ?: true }
        .distinctUntilChanged()
        .flatMapLatest { byYear ->
            if (byYear) database.albumsLocalByYearDesc() else database.albumsLocalByNameAsc()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val localArtists: StateFlow<List<com.convx.music.db.entities.Artist>> = database.artistsLocalByNameAsc()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    // Playlists the user made here — a synced YouTube playlist has a browseId.
    val localPlaylists: StateFlow<List<Playlist>> =
        database.playlists(PlaylistSortType.CREATE_DATE, true)
            .map { playlists -> playlists.filter { it.playlist.browseId == null } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val localFolders = MutableStateFlow<List<LocalFolderIndex.Folder>>(emptyList())

    private val speedDialFallbackPool = MutableStateFlow<List<YTItem>>(emptyList())

    val pinnedSpeedDialIds: StateFlow<Set<String>> =
        database.speedDialDao.getAll()
            .map { pinned -> pinned.map { it.id }.toSet() }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptySet())

    val speedDialItems: StateFlow<List<YTItem>> =
        combine(
            database.speedDialDao.getAll(),
            keepListening,
            quickPicks,
            forgottenFavorites,
            combine(speedDialFallbackPool, homePage) { pool, page -> pool to page },
        ) { pinned, keepListening, quick, forgotten, (fallbackPool, page) ->
            assembleSpeedDialPool(
                pinned = pinned.map { it.toYTItem() },
                keepListening = keepListening,
                quickPicks = quick,
                forgottenFavorites = forgotten,
                fallbackPool = fallbackPool,
                homePageSections = page?.sections,
                maxItems = SPEED_DIAL_MAX_ITEMS,
            )
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    suspend fun getRandomItem(): YTItem? {
        try {
            isRandomizing.value = true
            // Visual feedback for the animation
            kotlinx.coroutines.delay(1000)

            val userSongs = mutableListOf<YTItem>()
            val otherSources = mutableListOf<YTItem>()

            quickPicks.value?.let { songs ->
                userSongs.addAll(songs.map { song ->
                    SongItem(
                        id = song.id,
                        title = song.title,
                        artists = song.artists.map { Artist(name = it.name, id = it.id) },
                        thumbnail = song.thumbnailUrl ?: "",
                        explicit = false
                    )
                })
            }

            keepListening.value?.let { items ->
                items.forEach { item ->
                    when (item) {
                        is Song -> userSongs.add(SongItem(
                            id = item.id,
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            thumbnail = item.thumbnailUrl ?: "",
                            explicit = false
                        ))
                        is Album -> otherSources.add(AlbumItem(
                            browseId = item.id,
                            playlistId = item.album.playlistId ?: "",
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            year = item.album.year,
                            thumbnail = item.thumbnailUrl ?: ""
                        ))
                        else -> {}
                    }
                }
            }

            otherSources.addAll(allYtItems.value)

            // Probability: 80% User Songs, 20% Other Sources
            val item = if (userSongs.isNotEmpty() && (otherSources.isEmpty() || Random.nextFloat() < 0.8f)) {
                userSongs.distinctBy { it.id }.shuffled().firstOrNull()
            } else {
                otherSources.distinctBy { it.id }.shuffled().firstOrNull()
            } ?: userSongs.firstOrNull() ?: otherSources.firstOrNull()

            return item
        } finally {
            isRandomizing.value = false
        }
    }

    val accountName = MutableStateFlow("Guest")
    val accountImageUrl = MutableStateFlow<String?>(null)

    val showWrappedCard: StateFlow<Boolean> = context.dataStore.data.map { prefs ->
        val showWrappedPref = prefs[ShowWrappedCardKey] ?: false
        val seen = prefs[WrappedSeenKey] ?: false
        val isBeforeDate = LocalDate.now().isBefore(LocalDate.of(2026, 2, 1))

        !seen && (isBeforeDate || showWrappedPref)
    }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    val wrappedSeen: StateFlow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[WrappedSeenKey] ?: false
    }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    fun togglePin(item: YTItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val speedDialItem = SpeedDialItem.fromYTItem(item)
            val isPinned = database.speedDialDao.isPinned(speedDialItem.id).first()
            if (isPinned) {
                database.speedDialDao.delete(speedDialItem.id)
            } else {
                database.speedDialDao.insert(speedDialItem)
            }
        }
    }

    fun markWrappedAsSeen() {
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.edit {
                it[WrappedSeenKey] = true
                it[ShowWrappedCardKey] = false
            }
        }
    }
    // Track last processed cookie to avoid unnecessary updates
    private var lastProcessedCookie: String? = null
    // Track if we're currently processing account data
    private var isProcessingAccountData = false
    private val networkSemaphore = Semaphore(4)
    private var chipJob: Job? = null

    private suspend fun getDailyDiscover() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val seeds = database.getRandomLikedSongs(5)
        if (seeds.isEmpty()) return

        // Use a synchronized list to collect results safely from concurrent coroutines
        val items = java.util.Collections.synchronizedList(mutableListOf<DailyDiscoverItem>())

        kotlinx.coroutines.coroutineScope {
            seeds.map { seed ->
                launch(Dispatchers.IO) {
                    networkSemaphore.withPermit {
                        val endpoint = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                        if (endpoint != null) {
                            YouTube.related(endpoint).onSuccess { page ->
                                val recommendations = page.songs
                                    .filter { item ->
                                        if (hideVideoSongs && item.isVideoSong) return@filter false
                                        if (hideExplicit && item.explicit) return@filter false
                                        true
                                    }
                                    .shuffled()

                                // Simple check to avoid immediate duplicate of seed
                                val recommendation = recommendations.firstOrNull { rec ->
                                    rec.id != seed.id
                                }

                                if (recommendation != null) {
                                    items.add(
                                        DailyDiscoverItem(
                                            seed = seed,
                                            recommendation = recommendation,
                                            relatedEndpoint = endpoint
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }

        // Final deduplication just in case multiple seeds recommended the same song
        dailyDiscover.value = items.toList().distinctBy { it.recommendation.id }.shuffled()
    }

    private suspend fun getQuickPicksLocal() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        when (quickPicksEnum.first()) {
            QuickPicks.QUICK_PICKS -> {
                val relatedSongs = database.quickPicks().first().filterVideoSongs(hideVideoSongs)
                val forgotten = database.forgottenFavorites().first().filterVideoSongs(hideVideoSongs).take(8)
                val combined = (relatedSongs + forgotten)
                    .distinctBy { it.id }
                    .shuffled()
                    .take(20)
                quickPicks.value = combined.ifEmpty { relatedSongs.shuffled().take(20) }
            }
            QuickPicks.LAST_LISTEN -> {
                val song = database.latestEvent().first()?.song
                if (song != null && database.hasRelatedSongs(song.id)) {
                    quickPicks.value = database.getRelatedSongs(song.id).first().filterVideoSongs(hideVideoSongs).shuffled().take(20)
                }
            }
        }
    }

    private suspend fun enrichQuickPicksWithYouTubeSimilar() {
        if (quickPicksEnum.first() != QuickPicks.QUICK_PICKS) return
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val recentSong = database.latestEvent().first()?.song ?: return
        val page = networkSemaphore.withPermit {
            val endpoint = YouTube.next(WatchEndpoint(videoId = recentSong.id)).getOrNull()?.relatedEndpoint
                ?: return@withPermit null
            YouTube.related(endpoint).getOrNull()
        } ?: return

        val ytSimilarSongs = mutableListOf<Song>()
        page.songs.take(10).forEach { ytSong ->
            database.song(ytSong.id).first()?.let { localSong ->
                if (!localSong.song.isLocal && (!hideVideoSongs || !localSong.song.isVideo)) {
                    ytSimilarSongs.add(localSong)
                }
            }
        }
        if (ytSimilarSongs.isEmpty()) return

        val existing = quickPicks.value.orEmpty()
        quickPicks.value = (existing + ytSimilarSongs)
            .distinctBy { it.id }
            .shuffled()
            .take(20)
    }

    private suspend fun getCommunityPlaylists() {
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 4
        val artistSeeds = database.mostPlayedArtists(fromTimeStamp, limit = 10).first()
            .filter { it.artist.isYouTubeArtist }
            .shuffled().take(3)
        val songSeeds = database.mostPlayedSongs(fromTimeStamp, limit = 5).first()
            .shuffled().take(2)

        val candidatePlaylists = java.util.Collections.synchronizedList(mutableListOf<PlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            artistSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    networkSemaphore.withPermit {
                        YouTube.artist(seed.id).onSuccess { page ->
                            page.sections.forEach { section ->
                                section.items.filterIsInstance<PlaylistItem>().forEach { playlist ->
                                    if (playlist.author?.name != "YouTube Music" &&
                                        playlist.author?.name != "YouTube" &&
                                        playlist.author?.name != "Playlist" &&
                                        playlist.author?.name != seed.artist.name &&
                                        !playlist.id.startsWith("RD") &&
                                        !playlist.id.startsWith("OLAK")
                                    ) {
                                        candidatePlaylists.add(playlist)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            songSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    networkSemaphore.withPermit {
                        val endpoint = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
                        if (endpoint != null) {
                            YouTube.related(endpoint).onSuccess { page ->
                                page.playlists.forEach { playlist ->
                                    if (playlist.author?.name != "YouTube Music" &&
                                        playlist.author?.name != "YouTube" &&
                                        playlist.author?.name != "Playlist" &&
                                        !playlist.id.startsWith("RD") &&
                                        !playlist.id.startsWith("OLAK")
                                    ) {
                                        candidatePlaylists.add(playlist)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val uniqueCandidates = candidatePlaylists.distinctBy { it.id }.shuffled().take(5)

        val playlists = java.util.Collections.synchronizedList(mutableListOf<CommunityPlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            uniqueCandidates.map { playlist ->
                launch(Dispatchers.IO) {
                    networkSemaphore.withPermit {
                        YouTube.playlist(playlist.id).onSuccess { page ->
                            val songs = page.songs.take(10)
                            if (songs.isNotEmpty()) {
                                // Use song count from the playlist page if available, otherwise use original
                                val songCountText = page.playlist.songCountText ?: playlist.songCountText
                                val updatedPlaylist = playlist.copy(songCountText = songCountText)
                                playlists.add(CommunityPlaylistItem(updatedPlaylist, songs))
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }

        communityPlaylists.value = playlists.shuffled()
    }

    /**
     * Phase 1: Reads all local DB data and immediately drops the loading indicator.
     * Guarantees the UI shows real content before any network call is made.
     */
    private suspend fun loadLocalDataPhase() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)

        getQuickPicksLocal()

        // On-device tracks are the whole of local-only mode, which is a separate Home
        // (see localHomeContent). Leaking them into the online feed put files with no
        // artwork and no metadata beside YouTube rows that have both, so every shelf
        // they landed in looked broken.
        quickPicks.value = quickPicks.value?.filterNot { it.song.isLocal }

        forgottenFavorites.value = database.forgottenFavorites().first()
            .filterVideoSongs(hideVideoSongs).filterNot { it.song.isLocal }.shuffled().take(20)

        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2
        val keepListeningSongs = database.mostPlayedSongs(fromTimeStamp, limit = 15, offset = 5).first()
            .filterVideoSongs(hideVideoSongs).filterNot { it.song.isLocal }.shuffled().take(10)
        val keepListeningAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2).first()
            .filter { !it.album.isLocal && it.album.thumbnailUrl != null }.shuffled().take(5)
        val keepListeningArtists = database.mostPlayedArtists(fromTimeStamp).first()
            .filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null }.shuffled().take(5)
        keepListening.value = (keepListeningSongs + keepListeningAlbums + keepListeningArtists).shuffled()

        // Fallback for Quick Picks when related_song_map / LAST_LISTEN has no entries yet:
        // pull from recent/all-time non-local most-played songs so Quick Picks does not
        // vanish on light or freshly synced profiles.
        if (quickPicks.value.isNullOrEmpty()) {
            val fallbackSongs = keepListeningSongs.ifEmpty {
                database.mostPlayedSongs(0L, limit = 20).first()
                    .filterVideoSongs(hideVideoSongs)
                    .filterNot { it.song.isLocal }
            }
            if (fallbackSongs.isNotEmpty()) {
                quickPicks.value = fallbackSongs.distinctBy { it.id }.shuffled().take(20)
            }
        }

        allLocalItems.value = (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
            .filter { it is Song || it is Album }

        // Deep all-time fallback pool so Speed Dial reliably fills past 6 items
        // (up to 26 items + 1 Shuffle = 27 slots across 3 full 3x3 pages) even when
        // 14-day keepListening is sparse or overlaps with quickPicks.
        val allTimeSongs = database.mostPlayedSongs(0L, limit = 30).first()
            .filterVideoSongs(hideVideoSongs)
            .filterNot { it.song.isLocal }
            .map { it.toSpeedDialSongItem() }
        val allTimeAlbums = database.mostPlayedAlbums(0L, limit = 12).first()
            .filter { !it.album.isLocal && it.album.thumbnailUrl != null }
            .map { it.toSpeedDialAlbumItem() }
        speedDialFallbackPool.value = (allTimeSongs + allTimeAlbums).distinctBy { it.id }
    }

    /**
     * Fetches all three recommendation sources (artists, songs, albums) concurrently
     * using async/awaitAll, replacing the previous sequential mapNotNull chains.
     */
    private suspend fun loadSimilarRecommendations() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2

        coroutineScope {
            val artistDeferreds = database.mostPlayedArtists(fromTimeStamp, limit = 15).first()
                .filter { it.artist.isYouTubeArtist }
                .shuffled().take(4)
                .map { artist ->
                    async(Dispatchers.IO) {
                        networkSemaphore.withPermit {
                            val items = mutableListOf<YTItem>()
                            YouTube.artist(artist.id).onSuccess { page ->
                                page.sections.takeLast(3).forEach { section -> items += section.items }
                            }
                            SimilarRecommendation(
                                title = artist,
                                items = items
                                    .distinctBy { item -> item.id }
                                    .filterExplicit(hideExplicit)
                                    .filterVideoSongs(hideVideoSongs)
                                    .shuffled()
                                    .take(12)
                                    .ifEmpty { return@withPermit null }
                            )
                        }
                    }
                }

            val songDeferreds = database.mostPlayedSongs(fromTimeStamp, limit = 15).first()
                .filter { it.album != null }
                .shuffled().take(3)
                .map { song ->
                    async(Dispatchers.IO) {
                        networkSemaphore.withPermit {
                            val endpoint = YouTube.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint
                                ?: return@withPermit null
                            val page = YouTube.related(endpoint).getOrNull() ?: return@withPermit null
                            SimilarRecommendation(
                                title = song,
                                items = (page.songs.shuffled().take(10) +
                                        page.albums.shuffled().take(5) +
                                        page.artists.shuffled().take(3) +
                                        page.playlists.shuffled().take(3))
                                    .distinctBy { it.id }
                                    .filterExplicit(hideExplicit)
                                    .filterVideoSongs(hideVideoSongs)
                                    .shuffled()
                                    .ifEmpty { return@withPermit null }
                            )
                        }
                    }
                }

            val albumDeferreds = database.mostPlayedAlbums(fromTimeStamp, limit = 10).first()
                .filter { it.album.thumbnailUrl != null }
                .shuffled().take(2)
                .map { album ->
                    async(Dispatchers.IO) {
                        networkSemaphore.withPermit {
                            val items = mutableListOf<YTItem>()
                            YouTube.album(album.id).onSuccess { page ->
                                page.otherVersions.let { items += it }
                            }
                            album.artists.firstOrNull()?.id?.let { artistId ->
                                YouTube.artist(artistId).onSuccess { page ->
                                    page.sections.lastOrNull()?.items?.let { items += it }
                                }
                            }
                            SimilarRecommendation(
                                title = album,
                                items = items
                                    .distinctBy { it.id }
                                    .filterExplicit(hideExplicit)
                                    .filterVideoSongs(hideVideoSongs)
                                    .shuffled()
                                    .take(10)
                                    .ifEmpty { return@withPermit null }
                            )
                        }
                    }
                }

            val results = (artistDeferreds + songDeferreds + albumDeferreds).awaitAll()
            similarRecommendations.value = results.filterNotNull().shuffled()
        }
    }

    /**
     * Phase 2: Fires all network sections concurrently.
     * Because isLoading is already false, each section streams into the UI
     * as its data arrives â€” no spinner blocking the user.
     */
    private suspend fun loadNetworkDataPhase() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)

        kotlinx.coroutines.supervisorScope {
            fun launchShelf(block: suspend () -> Unit) = launch(Dispatchers.IO) {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    reportException(e)
                }
            }

            launchShelf { enrichQuickPicksWithYouTubeSimilar() }
            launchShelf { getDailyDiscover() }
            launchShelf { getCommunityPlaylists() }
            launchShelf { loadSimilarRecommendations() }
            launchShelf {
                YouTube.home().onSuccess { page ->
                    homePage.value = page.copy(
                        sections = page.sections.mapNotNull { section ->
                            val filteredItems = section.items
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .filterYoutubeShorts(hideYoutubeShorts)
                            if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
                        }
                    )
                }.onFailure { reportException(it) }
            }
            launchShelf {
                YouTube.explore().onSuccess { page ->
                    explorePage.value = page.copy(
                        newReleaseAlbums = page.newReleaseAlbums.filterExplicit(hideExplicit)
                    )
                }.onFailure { reportException(it) }
            }
            if (YouTube.cookie != null) {
                launchShelf { loadAccountPlaylists() }
            }
        }

        // Update combined YT items once all network data has settled
        allYtItems.value = similarRecommendations.value?.flatMap { it.items }.orEmpty() +
                homePage.value?.sections?.flatMap { it.items }.orEmpty()
    }

    private suspend fun load(isLocalOnly: Boolean = localOnlyMode.value) {
        isLoading.value = true
        try {
            // Local-only mode never touches the network — the Room flows above already
            // feed Home, so the only thing left to fetch is the folder index.
            if (isLocalOnly) {
                localFolders.value = runCatching { LocalFolderIndex.load(context) }.getOrDefault(emptyList())
                return
            }

            // Phase 1: Local DB only — UI renders immediately after this
            loadLocalDataPhase()
            isLoading.value = false

            // Phase 2: All network sections in parallel — streams in progressively
            loadNetworkDataPhase()
        } finally {
            isLoading.value = false
        }
    }

    /** Pull-to-refresh in local-only mode rescans the device instead of the network. */
    private suspend fun rescanLocal() {
        runCatching { LocalAudioScanner.scanAndInsert(context, database) }
        localFolders.value = runCatching { LocalFolderIndex.load(context) }.getOrDefault(emptyList())
    }

    private val _isLoadingMore = MutableStateFlow(false)
    private var loadMoreJob: Job? = null
    private var consecutiveEmptyContinuationPages = 0

    fun loadMoreYouTubeItems(continuation: String?) {
        if (continuation.isNullOrBlank() || !_isLoadingMore.compareAndSet(false, true)) return

        loadMoreJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)

                val nextSections = kotlinx.coroutines.withTimeoutOrNull(25_000L) {
                    YouTube.home(continuation).getOrNull()
                }
                val currentPage = homePage.value
                if (currentPage?.continuation != continuation) {
                    return@launch
                }
                if (nextSections == null) {
                    homePage.value = currentPage.copy(continuation = null)
                    consecutiveEmptyContinuationPages = 0
                    return@launch
                }

                val filteredNewSections = nextSections.sections.mapNotNull { section ->
                    val filteredItems = section.items
                        .filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs)
                        .filterYoutubeShorts(hideYoutubeShorts)
                    if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
                }
                if (filteredNewSections.isEmpty()) {
                    consecutiveEmptyContinuationPages++
                } else {
                    consecutiveEmptyContinuationPages = 0
                }
                val nextContinuation = resolveNextHomeContinuation(
                    requestedToken = continuation,
                    responseToken = nextSections.continuation,
                    filteredNewSectionCount = filteredNewSections.size,
                    consecutiveEmptyPages = consecutiveEmptyContinuationPages,
                )
                homePage.value = nextSections.copy(
                    chips = currentPage.chips,
                    sections = currentPage.sections + filteredNewSections,
                    continuation = nextContinuation,
                )
            } finally {
                _isLoadingMore.value = false
            }
        }
    }

    fun toggleChip(chip: HomePage.Chip?) {
        loadMoreJob?.cancel()
        loadMoreJob = null
        consecutiveEmptyContinuationPages = 0
        chipJob?.cancel()
        chipJob = null
        if (chip == null || chip == selectedChip.value && previousHomePage.value != null) {
            homePage.value = previousHomePage.value
            previousHomePage.value = null
            selectedChip.value = null
            return
        }

        if (selectedChip.value == null) {
            previousHomePage.value = homePage.value
        }
        selectedChip.value = chip

        chipJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false) || context.dataStore.get(DataSaverEnabledKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                val browseId = chip.endpoint?.browseId ?: "FEmusic_home"
                val nextSections = YouTube.home(browseId = browseId, params = chip.endpoint?.params).getOrThrow()

                homePage.value = nextSections.copy(
                    chips = homePage.value?.chips ?: nextSections.chips,
                    sections = nextSections.sections.map { section ->
                        section.copy(items = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts))
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                timber.log.Timber.tag("HomeViewModel").e(e, "Failed to load mood feed for chip: ${chip.title}")
                homePage.value = previousHomePage.value
                previousHomePage.value = null
                selectedChip.value = null
            }
        }
    }

    private suspend fun loadAccountPlaylists() {
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            accountPlaylists.value = it.items.filterIsInstance<PlaylistItem>()
                .filterNot { it.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts)
        }.onFailure {
            reportException(it)
        }
    }

    fun refresh() {
        if (!isRefreshing.compareAndSet(false, true)) return
        loadMoreJob?.cancel()
        loadMoreJob = null
        consecutiveEmptyContinuationPages = 0
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (localOnlyMode.value) {
                    rescanLocal()
                } else {
                    kotlinx.coroutines.withTimeoutOrNull(30_000L) {
                        load()
                    }
                }
            } finally {
                isRefreshing.value = false
            }
        }
        if (localOnlyMode.value) return
        // Run sync immediately when user manually refreshes (off the main thread, respecting sync preference)
        viewModelScope.launch(Dispatchers.IO) {
            if (context.isSyncEnabled() && context.isInternetConnected()) {
                syncUtils.performFullSync()
            }
        }
    }

    init {

        // Load home data. Collect directly from DataStore so we wait for the persisted
        // LocalOnlyModeKey value rather than racing with StateFlow's initial `false`.
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .first()

            context.dataStore.data
                .map { it[LocalOnlyModeKey] ?: false }
                .distinctUntilChanged()
                .collectLatest { isLocalOnly -> load(isLocalOnly) }
        }

        // Run sync in separate coroutine with cooldown to avoid blocking UI
        viewModelScope.launch(Dispatchers.IO) {
            val isLocalOnly = context.dataStore.data.map { it[LocalOnlyModeKey] ?: false }.first()
            if (!isLocalOnly) syncUtils.tryAutoSync()
        }

        // Prepare wrapped data in background
        viewModelScope.launch(Dispatchers.IO) {
            showWrappedCard.collect { shouldShow ->
                if (shouldShow && !wrappedManager.state.value.isDataReady) {
                    try {
                        wrappedManager.prepare()
                        val state = wrappedManager.state.first { it.isDataReady }
                        val trackMap = state.trackMap
                        if (trackMap.isNotEmpty()) {
                            val firstTrackId = trackMap.entries.first().value
                            wrappedAudioService.prepareTrack(firstTrackId)
                        }
                    } catch (e: Exception) {
                        reportException(e)
                    }
                }
            }
        }

        // Listen for cookie changes and reload account data
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .collect { cookie ->
                    // Avoid processing if already processing
                    if (isProcessingAccountData) return@collect

                    // Always process cookie changes, even if same value (for logout/login scenarios)
                    lastProcessedCookie = cookie
                    isProcessingAccountData = true

                    try {
                        if (cookie != null && cookie.isNotEmpty()) {

                            // Update YouTube.cookie manually to ensure it's set
                            YouTube.cookie = cookie

                            // Fetch new account data
                            YouTube.accountInfo().onSuccess { info ->
                                accountName.value = info.name
                                accountImageUrl.value = info.thumbnailUrl
                            }.onFailure {
                                if (it.message != "Active account info not found in header") {
                                    reportException(it)
                                }
                            }
                        } else {
                            accountName.value = "Guest"
                            accountImageUrl.value = null
                            accountPlaylists.value = null
                        }
                    } finally {
                        isProcessingAccountData = false
                    }
                }
        }

        // Listen for HideYoutubeShorts preference changes and reload account playlists instantly
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: false }
                .distinctUntilChanged()
                .collect {
                    if (YouTube.cookie != null && accountPlaylists.value != null) {
                        loadAccountPlaylists()
                    }
                }
        }
    }
}

internal fun resolveNextHomeContinuation(
    requestedToken: String,
    responseToken: String?,
    filteredNewSectionCount: Int,
    consecutiveEmptyPages: Int = if (filteredNewSectionCount <= 0) 2 else 0,
): String? {
    if (responseToken.isNullOrBlank()) return null
    if (responseToken == requestedToken) return null
    if (filteredNewSectionCount <= 0 && consecutiveEmptyPages >= 2) return null
    return responseToken
}

internal const val SPEED_DIAL_MAX_ITEMS = 26

private fun Song.toSpeedDialSongItem(): SongItem = SongItem(
    id = id,
    title = title,
    artists = artists.map { Artist(name = it.name, id = it.id) },
    thumbnail = thumbnailUrl ?: "",
    explicit = false,
)

private fun Album.toSpeedDialAlbumItem(): AlbumItem = AlbumItem(
    browseId = id,
    playlistId = album.playlistId ?: "",
    title = title,
    artists = artists.map { Artist(name = it.name, id = it.id) },
    year = album.year,
    thumbnail = thumbnailUrl ?: "",
)

/**
 * Builds the deduplicated Speed Dial item pool up to [maxItems] (26 items + 1 Shuffle tile = 27
 * slots = 3 full 3x3 pages on phones) using tiered fallbacks so profiles with short 14-day
 * history still fill past 6 items.
 */
internal fun assembleSpeedDialPool(
    pinned: List<YTItem>,
    keepListening: List<LocalItem>?,
    quickPicks: List<Song>?,
    forgottenFavorites: List<Song>?,
    fallbackPool: List<YTItem>,
    homePageSections: List<HomePage.Section>?,
    maxItems: Int = SPEED_DIAL_MAX_ITEMS,
): List<YTItem> {
    if (maxItems <= 0) return emptyList()
    val filled = ArrayList<YTItem>(maxItems)
    val seenIds = HashSet<String>(maxItems * 2)

    fun addIfNew(item: YTItem) {
        if (filled.size >= maxItems) return
        if (item.id.isNotBlank() && seenIds.add(item.id)) {
            filled.add(item)
        }
    }

    pinned.forEach(::addIfNew)

    if (filled.size < maxItems) {
        keepListening.orEmpty().forEach { item ->
            if (filled.size >= maxItems) return@forEach
            when (item) {
                is Song -> addIfNew(item.toSpeedDialSongItem())
                is Album -> addIfNew(item.toSpeedDialAlbumItem())
                else -> Unit
            }
        }
    }

    if (filled.size < maxItems) {
        quickPicks.orEmpty().forEach { song ->
            if (filled.size >= maxItems) return@forEach
            addIfNew(song.toSpeedDialSongItem())
        }
    }

    if (filled.size < maxItems) {
        forgottenFavorites.orEmpty().forEach { song ->
            if (filled.size >= maxItems) return@forEach
            addIfNew(song.toSpeedDialSongItem())
        }
    }

    if (filled.size < maxItems) {
        fallbackPool.forEach(::addIfNew)
    }

    if (filled.size < maxItems) {
        homePageSections.orEmpty().forEach { section ->
            if (filled.size >= maxItems) return@forEach
            section.items.forEach { item ->
                if (filled.size >= maxItems) return@forEach
                if (!item.thumbnail.isNullOrBlank()) {
                    addIfNew(item)
                }
            }
        }
    }

    return filled
}

