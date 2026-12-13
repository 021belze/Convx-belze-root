/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:Suppress("DEPRECATION")

package com.convx.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.content.BroadcastReceiver
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.SQLException
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Binder
import android.os.Build
import android.os.SystemClock

import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import com.convx.music.lyrics.LyricsUtils
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.lastfm.LastFM
import com.convx.music.MainActivity
import com.convx.music.R
import com.convx.music.constants.CURRENT_LYRICS_CACHE_EPOCH
import com.convx.music.constants.EnableLrcLibKey
import com.convx.music.constants.LyricsCacheEpochKey
import com.convx.music.constants.LyricsProviderOrderKey
import com.convx.music.constants.AudioNormalizationKey
import com.convx.music.constants.AudioOffload
import com.convx.music.constants.AudioQuality
import com.convx.music.constants.AudioQualityKey
import com.convx.music.constants.EnableTidalStreamingKey
import com.convx.music.constants.ForceSelectedQualityKey
import com.convx.music.constants.TidalInstanceUrlKey
import com.convx.music.constants.TidalQualityKey
import com.convx.music.constants.AutoLoadMoreKey
import com.convx.music.constants.AutoSkipNextOnErrorKey
import com.convx.music.constants.CrossfadeDurationKey
import com.convx.music.constants.CrossfadeEnabledKey
import com.convx.music.constants.AutoDjMixingEnabledKey
import com.convx.music.constants.CreativeTransitionsEnabledKey
import com.convx.music.constants.CrossfadeGaplessKey
import com.convx.music.constants.DisableLoadMoreWhenRepeatAllKey
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.convx.music.constants.DiscordActivityNameKey
import com.convx.music.constants.DiscordActivityTypeKey
import com.convx.music.constants.DiscordAdvancedModeKey
import com.convx.music.constants.DiscordButton1TextKey
import com.convx.music.constants.DiscordButton1VisibleKey
import com.convx.music.constants.DiscordButton2TextKey
import com.convx.music.constants.DiscordButton2VisibleKey
import com.convx.music.constants.DiscordStatusKey
import com.convx.music.constants.DiscordTokenKey
import com.convx.music.constants.DiscordUseDetailsKey
import com.convx.music.constants.EnableDiscordRPCKey
import com.convx.music.constants.EnableLastFMScrobblingKey
import com.convx.music.constants.HideExplicitKey
import com.convx.music.constants.HideVideoSongsKey
import com.convx.music.constants.DataSaverEnabledKey
import com.convx.music.constants.ListenBrainzEnabledKey
import com.convx.music.constants.ListenBrainzTokenKey
import com.convx.music.constants.HistoryDuration
import com.convx.music.constants.LastFMUseNowPlaying
import com.convx.music.constants.MediaSessionConstants.CommandToggleLike
import com.convx.music.constants.MediaSessionConstants.CommandToggleRepeatMode
import com.convx.music.constants.MediaSessionConstants.CommandToggleShuffle
import com.convx.music.constants.MediaSessionConstants.CommandToggleStartRadio
import com.convx.music.constants.PauseListenHistoryKey
import com.convx.music.constants.PauseOnMute
import com.convx.music.constants.PersistentQueueKey
import com.convx.music.constants.PersistentShuffleAcrossQueuesKey
import com.convx.music.constants.PlayerVolumeKey
import com.convx.music.constants.RememberShuffleAndRepeatKey
import com.convx.music.constants.RepeatModeKey
import com.convx.music.constants.ResumeOnBluetoothConnectKey
import com.convx.music.constants.ScrobbleDelayPercentKey
import com.convx.music.constants.ScrobbleDelaySecondsKey
import com.convx.music.constants.ScrobbleMinSongDurationKey
import com.convx.music.constants.ShowLyricsKey
import com.convx.music.constants.ShuffleModeKey
import com.convx.music.constants.ShufflePlaylistFirstKey
import com.convx.music.constants.PreventDuplicateTracksInQueueKey
import com.convx.music.constants.SimilarContent
import com.convx.music.constants.SkipSilenceInstantKey
import com.convx.music.constants.SkipSilenceKey
import com.convx.music.constants.IpVersionKey
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.Event
import com.convx.music.db.entities.FormatEntity
import com.convx.music.db.entities.LyricsEntity
import com.convx.music.db.entities.RelatedSongMap
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SongEntity
import kotlinx.coroutines.sync.withLock
import com.convx.music.di.DownloadCache
import com.convx.music.di.PlayerCache
import com.convx.music.eq.EqualizerService
import com.convx.music.eq.audio.CustomEqualizerAudioProcessor
import com.convx.music.eq.data.EQProfileRepository
import com.convx.music.extensions.SilentHandler
import com.convx.music.extensions.collect
import com.convx.music.extensions.collectLatest
import com.convx.music.extensions.currentMetadata
import com.convx.music.extensions.findNextMediaItemById
import com.convx.music.extensions.mediaItems
import com.convx.music.extensions.metadata
import com.convx.music.extensions.setOffloadEnabled
import com.convx.music.extensions.toEnum
import com.convx.music.extensions.toMediaItem
import com.convx.music.extensions.toPersistQueue
import com.convx.music.extensions.toQueue
import com.convx.music.lyrics.LyricsHelper
import com.convx.music.models.MediaMetadata
import com.convx.music.models.PersistPlayerState
import com.convx.music.models.PersistQueue
import com.convx.music.models.toMediaMetadata
import com.convx.music.playback.audio.TrackAnalyzerAudioProcessor
import com.convx.music.playback.dj.DjEngine
import com.convx.music.playback.audio.DelayAudioProcessor
import com.convx.music.playback.audio.DjFilterAudioProcessor
import com.convx.music.playback.audio.DjTailAudioProcessor
import com.convx.music.playback.audio.DjMixPlan
import com.convx.music.playback.audio.DjMixTier
import com.convx.music.playback.audio.LosslessStallWatchdogAudioProcessor
import com.convx.music.playback.audio.SilenceDetectorAudioProcessor
import com.convx.music.playback.queues.EmptyQueue
import com.convx.music.playback.queues.Queue
import com.convx.music.playback.queues.YouTubeQueue
import com.convx.music.playback.queues.filterExplicit
import com.convx.music.playback.queues.filterVideoSongs
import com.convx.music.utils.CoilBitmapLoader
import com.convx.music.utils.DiscordRPC
import com.convx.music.utils.NetworkConnectivityObserver
import com.convx.music.utils.ScrobbleManager
import com.convx.music.utils.SyncUtils
import com.convx.music.utils.YTPlayerUtils
import com.convx.music.utils.cipher.PlayerJsFetcher
import com.convx.music.utils.potoken.PoTokenWebView
import com.convx.music.utils.sabr.EjsNTransformSolver
import com.convx.music.utils.tidal.TidalService
import com.convx.music.constants.StopMusicOnTaskClearKey
import com.convx.music.utils.dataStore
import com.convx.music.utils.get
import com.convx.music.utils.reportException
import com.convx.music.widget.vivimusicWidgetManager
import com.convx.music.widget.MusicWidgetReceiver
import com.convx.music.widget.NowPlayingWidgetReceiver
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import android.os.PowerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds

private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L
private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L

// Minimum gap between two DB writes for the same media item from the ~3s
// onPlaybackStatsReady reports.
private const val STATS_WRITE_INTERVAL_MS = 20_000L

internal fun effectiveOffloadEnabled(
    offloadPref: Boolean,
    crossfadeEnabled: Boolean,
    eqActive: Boolean,
    skipSilenceEnabled: Boolean,
    autoDjEnabled: Boolean,
    isLosslessStream: Boolean,
    playbackSpeed: Float = 1f,
    playbackPitch: Float = 1f,
): Boolean = offloadPref &&
    !crossfadeEnabled &&
    !eqActive &&
    !skipSilenceEnabled &&
    !autoDjEnabled &&
    !isLosslessStream &&
    playbackSpeed == 1f &&
    playbackPitch == 1f

internal fun sanitizePlaybackSpeed(speed: Float): Float =
    if (speed.isFinite()) speed.coerceIn(0.25f, 2.0f) else 1f

internal fun sanitizePlaybackPitch(pitch: Float): Float =
    if (pitch.isFinite() && pitch > 0f) pitch.coerceIn(0.5f, 2.0f) else 1f

internal fun pitchToSemitones(pitch: Float): Int =
    kotlin.math.round(12.0 * kotlin.math.log2(sanitizePlaybackPitch(pitch).toDouble()))
        .toInt()
        .coerceIn(-12, 12)

internal fun semitonesToPitch(semitones: Int): Float =
    Math.pow(2.0, semitones.coerceIn(-12, 12) / 12.0).toFloat()

internal fun shouldDisableOffloadBeforePlaybackParams(
    speed: Float,
    pitch: Float,
    currentlyOffloadEnabled: Boolean,
): Boolean = currentlyOffloadEnabled && (speed != 1f || pitch != 1f)

internal object UpcomingPrefetchPolicy {
    data class PrefetchSnapshot(
        val networkGeneration: Long,
        val ipVersion: IpVersion,
        val audioQuality: AudioQuality,
        val dataSaverOn: Boolean = false,
        val losslessOn: Boolean,
        val tidalQuality: String = "",
        val tidalInstanceUrl: String = "",
    )

    fun isSleepTimerStoppingBeforeTrackEnd(
        isTimerActive: Boolean,
        pauseWhenSongEnd: Boolean,
        remainingTimerMs: Long,
        trackDurationMs: Long,
        trackPositionMs: Long,
    ): Boolean {
        if (!isTimerActive) return false
        if (pauseWhenSongEnd) return true
        return if (trackDurationMs != C.TIME_UNSET && trackDurationMs > 0L) {
            val trackRemaining = (trackDurationMs - trackPositionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
            remainingTimerMs <= trackRemaining + 5_000L
        } else {
            remainingTimerMs <= 60_000L
        }
    }

    fun shouldPrefetch(
        currentMediaId: String?,
        nextMediaId: String?,
        repeatMode: Int,
        isOnline: Boolean,
        isMetered: Boolean,
        dataSaverOn: Boolean,
        isNextLocal: Boolean,
        isNextDownloadCompleted: Boolean,
        hasValidCachedUrl: Boolean,
        isSleepTimerStoppingBeforeEnd: Boolean,
        isListenTogetherGuest: Boolean,
        isCasting: Boolean,
        isProbedOrPreloadedByDj: Boolean,
    ): Boolean {
        if (nextMediaId.isNullOrBlank()) return false
        if (nextMediaId == currentMediaId) return false
        if (repeatMode == REPEAT_MODE_ONE) return false
        if (!isOnline || isMetered || dataSaverOn) return false
        if (isNextLocal || isNextDownloadCompleted || hasValidCachedUrl) return false
        if (isSleepTimerStoppingBeforeEnd) return false
        if (isListenTogetherGuest || isCasting || isProbedOrPreloadedByDj) return false
        return true
    }

    fun isSnapshotStillValid(
        before: PrefetchSnapshot,
        after: PrefetchSnapshot,
    ): Boolean = before == after
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@androidx.annotation.OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicService :
    MediaLibraryService(),
    Player.Listener {
    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var lyricsHelper: LyricsHelper

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

    @Inject
    lateinit var equalizerService: EqualizerService

    @Inject
    lateinit var eqProfileRepository: EQProfileRepository

    @Inject
    lateinit var widgetManager: vivimusicWidgetManager

    @Inject
    lateinit var listenTogetherManager: com.convx.music.listentogether.ListenTogetherManager

    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var playerCacheEvictor: DynamicLruCacheEvictor

    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
    private var wasPlayingBeforeAudioFocusLoss = false
    private var hasAudioFocus = false
    private var isDucked = false
    private var reentrantFocusGain = false
    private var audioDeviceCallbackInitialized = false
    private var wasPlayingBeforeVolumeMute = false
    private var isPausedByVolumeMute = false
    var preferredDeviceId: Int? = null //added for audio device switching
        private set//improvement

    private var crossfadeEnabled = false
    private var crossfadeDuration = 5000f
    private var crossfadeGapless = true
    private var crossfadeTriggerJob: Job? = null
    private var beatAlignJob: Job? = null
    private var tempoGlideJob: Job? = null
    private var playQueueJob: Job? = null
    @Volatile
    private var isServiceDestroyed = false

    // Mirrors of settings read at ExoPlayer construction time (initial player +
    // crossfade's secondary player). Kept fresh by the dataStore.data collectors
    // in onCreate so construction never blocks the (Main-dispatcher) service
    // scope on a DataStore read â€” critical on the crossfade path, where a
    // blocking read would stall audio right as the next track needs to start.
    private var cachedSkipSilence = false
    private var cachedSkipSilenceInstant = false
    private var cachedOffloadPref = false
    private var cachedOffloadEnabled = false
    private var cachedEqActive = false
    private var cachedAutoDjEnabled = false
    private var startupQueueRestoreJob: Job? = null

    private val secondaryPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Timber.tag(TAG).e(error, "Secondary player error")
            secondaryPlayer?.let { sec ->
                releasePlayerResources(sec)
                sec.stop()
                sec.clearMediaItems()
                sec.release()
            }
            secondaryPlayer = null
        }
    }

    // SupervisorJob, not Job: a plain Job cancels every sibling the instant ANY
    // child throws uncaught — one bad scope.launch{} (e.g. a playback resolution
    // failure) was cascading into cancelling every other concurrent coroutine
    // under this scope, including unrelated in-flight track resolutions. That
    // showed up as "Parent job is Cancelling" followed by every fallback client
    // failing in under a millisecond for a completely different track — not a
    // real all-clients-blocked failure, just collateral damage from the crash.
    private var scope = CoroutineScope(Dispatchers.Main) + SupervisorJob()

    // Serialized disk writer for queue/player-state persistence: one worker keeps
    // snapshots from overwriting each other and keeps ObjectOutputStream IO (3
    // files per save) off the main and playback threads.
    private val persistenceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // Serialized cache policy worker so MaxSongCacheSizeKey updates and disabled-cache
    // cleanups never race or slam maxBytes back to 0L after re-enabling caching.
    private val cachePolicyScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val cachePolicyGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var currentMaxSongCacheBytes: Long = -1L

    // Forces a fresh offline ProgressiveMediaPeriod to open the chosen fallback playerCache
    // namespace instead of re-selecting a partially cached primary key at byte 0.
    private val forcedOfflineFallbackKeyByMediaId = ConcurrentHashMap<String, String>()

    // Last DB write per media id, to coalesce the ~3s ExoPlayer stats reports.
    private val lastStatsWriteAt = HashMap<String, Long>()
    private val recoveredSongIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var pendingInternalPauses = 0

    private fun pauseInternally() {
        if (!playerInitialized.value || !player.playWhenReady) return
        pendingInternalPauses++
        player.pause()
    }
    private var selfControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var lastSavedQueueKey: String? = null

    private val streamHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = Dns.SYSTEM.lookup(hostname)
                    return when (this@MusicService.ipVersion) {
                        IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                        IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                        IpVersion.AUTO -> addresses
                    }
                }
            })
            .proxySelector(object : java.net.ProxySelector() {
                override fun select(uri: java.net.URI?): List<java.net.Proxy> {
                    val proxy = YouTube.proxy ?: return listOf(java.net.Proxy.NO_PROXY)
                    val host = uri?.host?.lowercase() ?: return listOf(proxy)
                    return if (host == "localhost" || host == "127.0.0.1" || host == "::1") {
                        listOf(java.net.Proxy.NO_PROXY)
                    } else {
                        listOf(proxy)
                    }
                }
                override fun connectFailed(uri: java.net.URI?, sa: java.net.SocketAddress?, ioe: java.io.IOException?) {}
            })
            .proxyAuthenticator { _, response ->
                if (response.request.header("Proxy-Authorization") != null) {
                    return@proxyAuthenticator null
                }
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                }
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // Active track history tracking
    @Volatile
    private var activeSongId: String? = null
    private var activeSongPlayStartTimeMs: Long = 0L
    private var activeSongAccumulatedPlayTimeMs: Long = 0L
    private var activeSongRecorded: Boolean = false
    private var activeSongDurationMs: Long = 0L

    private fun getHistoryThresholdMs(songDurationMs: Long): Long {
        val configuredMs = (dataStore.get(HistoryDuration, 30f) * 1000f).toLong().coerceAtLeast(5_000L)
        return if (songDurationMs > 0L) {
            minOf(configuredMs, maxOf(10_000L, (songDurationMs * 0.3f).toLong()))
        } else {
            minOf(configuredMs, 15_000L)
        }
    }

    private fun recordHistoryForActiveSong(playTimeMs: Long) {
        val songId = activeSongId ?: return
        if (activeSongRecorded) return
        if (dataStore.get(PauseListenHistoryKey, false)) return

        activeSongRecorded = true
        lastStatsWriteAt[songId] = System.currentTimeMillis()

        database.query {
            incrementTotalPlayTime(songId, playTimeMs)
            try {
                insert(
                    Event(
                        songId = songId,
                        timestamp = LocalDateTime.now(),
                        playTime = playTimeMs,
                    ),
                )
            } catch (_: SQLException) {
            }
        }

        if (!isLocalMediaId(songId)) {
            scope.launch(Dispatchers.IO) {
                val playbackUrl = database.format(songId).first()?.playbackUrl
                    ?: YTPlayerUtils.playerResponseForMetadata(songId, null)
                        .getOrNull()?.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                playbackUrl?.let {
                    YouTube.registerPlayback(null, playbackUrl).onFailure {
                        reportException(it)
                    }
                }
            }
        }
    }

    private fun flushActiveSongHistory() {
        val songId = activeSongId ?: return
        if (!activeSongRecorded) {
            val now = System.currentTimeMillis()
            val total = activeSongAccumulatedPlayTimeMs + (if (activeSongPlayStartTimeMs > 0L) (now - activeSongPlayStartTimeMs) else 0L)
            val dur = if (activeSongDurationMs > 0L) activeSongDurationMs else player.duration
            if (total >= getHistoryThresholdMs(dur)) {
                recordHistoryForActiveSong(total)
            }
        }
    }

    private val binder = MusicBinder()

    inner class MusicBinder : Binder() {
        val service: MusicService
            get() = this@MusicService
    }

    private lateinit var connectivityManager: ConnectivityManager
    lateinit var connectivityObserver: NetworkConnectivityObserver
    val waitingForNetworkConnection = MutableStateFlow(false)
    val isNetworkConnected = MutableStateFlow(false)

    fun refreshNetworkStatus(): Boolean {
        val connected = if (::connectivityObserver.isInitialized) {
            connectivityObserver.refreshNow()
        } else {
            false
        }
        isNetworkConnected.value = connected
        return connected
    }

    private val onlineQualityOverrideMediaIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    @Volatile
    private lateinit var audioQuality: com.convx.music.constants.AudioQuality
    @Volatile
    private lateinit var ipVersion: IpVersion

    private var currentQueue: Queue = EmptyQueue
    var queueTitle: String? = null

    val currentMediaMetadata = MutableStateFlow<com.convx.music.models.MediaMetadata?>(null)
    private val currentSong =
        currentMediaMetadata
            .flatMapLatest { mediaMetadata ->
                database.song(mediaMetadata?.id)
            }.stateIn(scope, SharingStarted.Lazily, null)
    private val currentFormat =
        currentMediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    lateinit var playerVolume: MutableStateFlow<Float>
    val isMuted = MutableStateFlow(false)

    private fun isLocalMediaId(id: String?): Boolean =
        id != null && (id.startsWith("content://") || id.startsWith("file://") || id.startsWith("/"))

    private fun effectiveVolume(normGain: Float = linearNormalizationGain): Float =
        if (isMuted.value) 0f else playerVolume.value.coerceIn(0f, 1f) * (if (isDucked) 0.2f else 1f) * normGain.coerceIn(0.15f, 1f)

    private fun applyLiveVolumes() {
        if (!playerInitialized.value || isServiceDestroyed) return
        if (isCrossfading) {
            runCatching { player.volume = effectiveVolume(linearNormalizationGain) * currentFadeInGain }
            runCatching { fadingPlayer?.volume = effectiveVolume(fadingLinearNormalizationGain) * currentFadeOutGain }
        } else {
            runCatching { player.volume = effectiveVolume(linearNormalizationGain) }
        }
    }

    fun toggleMute() {
        val newMutedState = !isMuted.value
        isMuted.value = newMutedState
        // Immediately update player volume (including active fadingPlayer during crossfade)
        applyLiveVolumes()
    }

    fun setMuted(muted: Boolean) {
        isMuted.value = muted
        // Immediately update player volume (including active fadingPlayer during crossfade)
        applyLiveVolumes()
    }

    fun setPreferredAudioDevice(deviceId: Int?) { // this helps us to change between devices
        if (!playerInitialized.value || isServiceDestroyed) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val requested = devices.find { it.id == deviceId }
            val resolvedDevice = when {
                requested == null -> null
                requested.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                    val requestedName = requested.productName?.toString()
                    devices.find { candidate ->
                        candidate.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                            (requestedName == null || candidate.productName?.toString() == requestedName)
                    } ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        devices.find { candidate ->
                            (candidate.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                candidate.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) &&
                                (requestedName == null || candidate.productName?.toString() == requestedName)
                        }
                    } else null
                }
                else -> requested
            }
            player.setPreferredAudioDevice(resolvedDevice)
            secondaryPlayer?.setPreferredAudioDevice(resolvedDevice)
            fadingPlayer?.setPreferredAudioDevice(resolvedDevice)
            preferredDeviceId = resolvedDevice?.id
        }
    }
//

    lateinit var sleepTimer: SleepTimer

    @Inject
    @PlayerCache
    lateinit var playerCache: SimpleCache

    @Inject
    @DownloadCache
    lateinit var downloadCache: SimpleCache

    lateinit var player: ExoPlayer
        private set
    private var secondaryPlayer: ExoPlayer? = null
    private var fadingPlayer: ExoPlayer? = null
    private var isCrossfading = false
    private var crossfadeJob: Job? = null
    private var crossfadeGeneration = 0L
    @Volatile
    private var currentFadeInGain = 0f
    @Volatile
    private var currentFadeOutGain = 1f
    private var duckVolumeRestoreJob: Job? = null

    private lateinit var mediaSession: MediaLibrarySession

    // Tracks if player has been properly initilized
    private val playerInitialized = MutableStateFlow(false)
    val isPlayerReady: kotlinx.coroutines.flow.StateFlow<Boolean> = playerInitialized.asStateFlow()

    // Expose active player flow for UI/Connection updates
    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow = _playerFlow.asStateFlow()

    // Live resolved stream bitrate (mediaId -> bps) so UI badges reflect active Opus/online
    // overrides even when MatroskaExtractor reports -1 and DB retains an offline download FormatEntity.
    private val _activeResolvedBitrate = MutableStateFlow<Pair<String, Int>?>(null)
    val activeResolvedBitrate = _activeResolvedBitrate.asStateFlow()

    private val playerSilenceProcessors = HashMap<Player, SilenceDetectorAudioProcessor>()
    private val playerStallWatchdogs = HashMap<Player, LosslessStallWatchdogAudioProcessor>()
    private val playerEqProcessors = HashMap<Player, CustomEqualizerAudioProcessor>()

    private val instantSilenceSkipEnabled = MutableStateFlow(false)

    private var isAudioEffectSessionOpened = false
    private var openedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
    private var loudnessEnhancerJob: Job? = null
    private var fadingLoudnessEnhancer: LoudnessEnhancer? = null
    private var fadingLoudnessSessionId = C.AUDIO_SESSION_ID_UNSET
    @Volatile
    private var linearNormalizationGain = 1.0f
    @Volatile
    private var fadingLinearNormalizationGain = 1.0f
    @Volatile
    private var cachedAudioNormalizationEnabled = true
    @Volatile
    private var preFetchedIncomingMediaId: String? = null
    @Volatile
    private var preFetchedIncomingLoudnessDb: Double? = null

    private var discordRpc: DiscordRPC? = null
    private var lastPlaybackSpeed = 1.0f
    @Volatile
    private var userPlaybackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
    private val _userPlaybackParametersFlow = MutableStateFlow(PlaybackParameters.DEFAULT)
    val userPlaybackParametersFlow = _userPlaybackParametersFlow.asStateFlow()
    @Volatile
    private var isTempoGliding = false
    private var discordUpdateJob: kotlinx.coroutines.Job? = null

    private var scrobbleManager: ScrobbleManager? = null

    private var listenBrainzEnabled = false
    private var listenBrainzToken = ""
    private var listenBrainzCurrentMediaId: String? = null
    private var listenBrainzCurrentStartTs: Long = 0L
    private var listenBrainzAccumulatedListenMs: Long = 0L
    private var listenBrainzResumeTs: Long = 0L

    val automixItems = MutableStateFlow<List<MediaItem>>(emptyList())

    // Tracks the original queue size to distinguish original items from auto-added ones
    private var originalQueueSize: Int = 0

    private var consecutivePlaybackErr = 0
    private var retryJob: Job? = null
    private var prefetchJob: Job? = null
    private var retryCount = 0
    private var shouldResumeAfterNetworkRecovery = false
    private var lastObservedNetworkGeneration: Long = -1L
    @Volatile
    private var isSongCacheDisabled: Boolean = false
    @Volatile
    private var protectedDisabledCacheMediaId: String? = null
    private var silenceSkipJob: Job? = null

    private data class CachedStreamUrl(
        val url: String,
        val userAgent: String,
        val expiresAtMs: Long,
        val isTidalStream: Boolean = false,
        val bitrate: Int = 0,
    )

    // URL cache for stream URLs - class-level so it can be invalidated on errors
    private val songUrlCache = ConcurrentHashMap<String, CachedStreamUrl>()

    // Pins active playback namespace per mediaId so mid-song download completion cannot swap containers
    private val activeStreamNamespaceByMediaId = ConcurrentHashMap<String, String>()

    // Generation-stamped flag to bypass cache when quality changes - forces fresh stream fetch
    // without an older in-flight resolution clearing a newer rapid quality tap's flag.
    private val bypassCacheGenerationCounter = AtomicLong(0L)
    private val bypassCacheForQualityChange = ConcurrentHashMap<String, Long>()

    // Prevents repeated offline fallback loops when a partially cached track reaches EOF of cached bytes
    private val offlineCacheFallbackAttemptedMediaIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Forces 1x network URL resolution when a partial/unknown-length cache hit reaches EOF online
    private val forceNetworkResolveOnceMediaIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Tracks mediaIds where Tidal lossless fell back to YouTube standard audio
    private val tidalFallbackToStandardMediaIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun evictAllNetworkPools() {
        runCatching { streamHttpClient.connectionPool.evictAll() }
        runCatching { YTPlayerUtils.evictConnectionPool() }
        runCatching { YouTube.evictConnectionPool() }
        runCatching { TidalService.evictConnectionPool() }
        runCatching { PoTokenWebView.evictConnectionPool() }
        runCatching { PlayerJsFetcher.evictConnectionPool() }
        runCatching { EjsNTransformSolver.evictConnectionPool() }
    }

    private fun liveProtectedMediaIds(): Set<String> = buildSet {
        if (playerInitialized.value) {
            player.currentMediaItem?.mediaId?.let(::add)
        }
        fadingPlayer?.currentMediaItem?.mediaId?.let(::add)
        secondaryPlayer?.currentMediaItem?.mediaId?.let(::add)
        djEngine.currentProbeMediaId()?.let(::add)
        protectedDisabledCacheMediaId?.let(::add)
    }

    private fun syncEvictorProtectedMediaIds() {
        playerCacheEvictor.setProtectedMediaIds(liveProtectedMediaIds())
    }

    private fun syncAudioOffloadState() {
        if (!playerInitialized.value || isServiceDestroyed) return
        val currentMediaId = player.currentMediaItem?.mediaId
        val isLossless = currentMediaId != null && losslessStreamMediaIds.contains(currentMediaId)
        val params = player.playbackParameters
        val enabled = effectiveOffloadEnabled(
            offloadPref = cachedOffloadPref,
            crossfadeEnabled = crossfadeEnabled || isCrossfading,
            eqActive = cachedEqActive,
            skipSilenceEnabled = cachedSkipSilence,
            autoDjEnabled = cachedAutoDjEnabled,
            isLosslessStream = isLossless,
            playbackSpeed = params.speed,
            playbackPitch = params.pitch,
        )
        cachedOffloadEnabled = enabled
        player.setOffloadEnabled(enabled)
        secondaryPlayer?.setOffloadEnabled(enabled)
    }

    fun setUserPlaybackParameters(speed: Float, pitch: Float) {
        if (!playerInitialized.value || isServiceDestroyed) return
        val safeSpeed = sanitizePlaybackSpeed(speed)
        val safePitch = sanitizePlaybackPitch(pitch)
        val nextParams = PlaybackParameters(safeSpeed, safePitch)

        tempoGlideJob?.cancel()
        tempoGlideJob = null
        isTempoGliding = false
        userPlaybackParameters = nextParams
        _userPlaybackParametersFlow.value = nextParams

        val disableOffloadFirst = shouldDisableOffloadBeforePlaybackParams(
            speed = safeSpeed,
            pitch = safePitch,
            currentlyOffloadEnabled = cachedOffloadEnabled,
        )
        if (disableOffloadFirst) {
            cachedOffloadEnabled = false
            player.setOffloadEnabled(false)
            secondaryPlayer?.setOffloadEnabled(false)
        }
        secondaryPlayer?.let { sec ->
            if (sec.playbackParameters != nextParams) {
                runCatching { sec.playbackParameters = nextParams }
            }
        }
        if (player.playbackParameters != nextParams) {
            player.playbackParameters = nextParams
        } else if (!disableOffloadFirst) {
            syncAudioOffloadState()
        }
    }

    private fun stopAndPrepareAt(
        index: Int,
        positionMs: Long,
        resumePlayback: Boolean,
    ): Boolean {
        if (!playerInitialized.value || isServiceDestroyed) return false
        if (index == C.INDEX_UNSET || index !in 0 until player.mediaItemCount) return false
        cancelActiveCrossfade(restoreVolume = true)
        player.stop()
        player.seekTo(index, positionMs.coerceAtLeast(0L))
        if (!resumePlayback || castConnectionHandler?.isCasting?.value == true) {
            pauseInternally()
        }
        player.prepare()
        if (resumePlayback && castConnectionHandler?.isCasting?.value != true) {
            if (requestAudioFocus()) {
                player.play()
            }
        }
        return true
    }

    private fun trimBoundedCollections() {
        val protectedIds = runCatching { activeStreamNamespaceByMediaId.keys.toSet() }.getOrDefault(emptySet())
        val now = System.currentTimeMillis()
        if (songUrlCache.size > 64) {
            songUrlCache.entries.removeIf { (k, v) ->
                k.substringBefore('#') !in protectedIds && v.expiresAtMs <= now
            }
            if (songUrlCache.size > 64) {
                val excess = songUrlCache.keys.filter { it.substringBefore('#') !in protectedIds }
                    .take((songUrlCache.size - 48).coerceAtLeast(0))
                excess.forEach { songUrlCache.remove(it) }
            }
        }
        fun trimSet(set: MutableSet<String>, cap: Int) {
            if (set.size > cap) {
                val dropCount = set.size - (cap * 3 / 4)
                val toRemove = set.filter { it !in protectedIds }.take(dropCount.coerceAtLeast(0))
                set.removeAll(toRemove.toSet())
            }
        }
        trimSet(losslessStreamMediaIds, 64)
        trimSet(forceStandardAudioMediaIds, 64)
        trimSet(tidalFallbackToStandardMediaIds, 64)
        trimSet(recoveredSongIds, 128)
        if (activeStreamNamespaceByMediaId.size > 32) {
            val activeId = activeSongId
            activeStreamNamespaceByMediaId.keys.filter { it != activeId }
                .take(activeStreamNamespaceByMediaId.size - 16)
                .forEach { activeStreamNamespaceByMediaId.remove(it) }
        }
    }

    fun liveProtectedMediaIdsSnapshot(): Set<String> = liveProtectedMediaIds()

    fun removeSongFromCacheSafely(songId: String) {
        scope.launch {
            val protectedIds = liveProtectedMediaIds()
            if (songId in protectedIds) return@launch
            withContext(Dispatchers.IO) {
                val keys = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
                    .filter { it == songId || it.startsWith("$songId#") }
                for (key in keys) {
                    if (!playerCacheEvictor.isKeyProtected(key)) {
                        runCatching { playerCache.removeResource(key) }
                    }
                }
            }
        }
    }

    fun clearSongCacheSafely() {
        scope.launch {
            val protectedIds = liveProtectedMediaIds()
            playerCacheEvictor.setProtectedMediaIds(protectedIds)
            withContext(Dispatchers.IO) {
                val keys = runCatching { playerCache.keys.toList() }.getOrDefault(emptyList())
                for (key in keys) {
                    val baseId = key.substringBefore('#')
                    if (baseId !in protectedIds && key !in protectedIds && !playerCacheEvictor.isKeyProtected(key)) {
                        runCatching { playerCache.removeResource(key) }
                    }
                }
                songUrlCache.keys.toList().forEach { key ->
                    val baseId = key.substringBefore('#')
                    if (baseId !in protectedIds && key !in protectedIds) {
                        songUrlCache.remove(key)
                    }
                }
            }
        }
    }

    // Enhanced error tracking for strict retry management
    private var currentMediaIdRetryCount = mutableMapOf<String, Int>()
    private val MAX_RETRY_PER_SONG = 3
    private val RETRY_DELAY_MS = 1000L

    // Tracks which mediaIds resolved to a Tidal lossless stream, so the
    // stall watchdog only acts on lossless playback.
    private val losslessStreamMediaIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Set once a track has stalled/parsing-errored too many times on lossless —
    // the next resolve for this mediaId skips Tidal and goes straight to
    // the plain YouTube stream (see forceStandardAudio in YTPlayerUtils).
    private val forceStandardAudioMediaIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Separate from currentMediaIdRetryCount (real PlaybackExceptions): counts
    // silent-stall recoveries, which never throw an exception.
    private val losslessStallCount = ConcurrentHashMap<String, Int>()
    private val MAX_LOSSLESS_STALLS_BEFORE_FALLBACK = 2


    // All DJ analysis, pre-analysis and transition decisions live here; this
    // service only carries out what it decides. Owns its own coroutine scope,
    // so it survives `scope` being replaced on service restart.
    private val djEngine: DjEngine by lazy {
        DjEngine(
            database = database,
            createProbePlayer = { createExoPlayer(publishAsActive = false) },
            onProbeStateChanged = { syncEvictorProtectedMediaIds() },
        )
    }

    /** BPM / key / tier readout for the UI, owned by the engine. */
    val djState get() = djEngine.state

    // Track failed songs to prevent infinite retry loops
    private val recentlyFailedSongs = mutableSetOf<String>()
    private var failedSongsClearJob: Job? = null

    // Google Cast support
    var castConnectionHandler: CastConnectionHandler? = null
        private set
    val castConnectionHandlerFlow = MutableStateFlow<CastConnectionHandler?>(null)

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (!player.isPlaying) {
                        scope.launch(Dispatchers.IO) {
                            discordRpc?.closeRPC()
                        }
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (player.isPlaying) {
                        scope.launch {
                            currentSong.value?.let { song ->
                                updateDiscordRPC(song)
                            }
                        }
                    }
                }
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesAdded(addedDevices)
            if (!audioDeviceCallbackInitialized) {
                audioDeviceCallbackInitialized = true
                return
            }
            if (!playerInitialized.value || isCrossfading) return
            val hasBluetooth = addedDevices?.any {
                it.isSink && (
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                            ))
                    )
            } == true

            if (hasBluetooth &&
                castConnectionHandler?.isCasting?.value != true &&
                dataStore.get(ResumeOnBluetoothConnectKey, false)
            ) {
                if (player.playbackState == Player.STATE_READY && !player.isPlaying) {
                    player.play()
                }
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesRemoved(removedDevices)
            val currentPrefId = preferredDeviceId ?: return
            if (removedDevices?.any { it.id == currentPrefId } == true) {
                preferredDeviceId = null
                if (playerInitialized.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { player.setPreferredAudioDevice(null) }
                    runCatching { secondaryPlayer?.setPreferredAudioDevice(null) }
                    runCatching { fadingPlayer?.setPreferredAudioDevice(null) }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true

        // media3's own interception point for the platform refusing a foreground
        // promotion (SDK 31+, and stricter again on 16). Without a listener set,
        // media3 lets ForegroundServiceStartNotAllowedException propagate out of
        // its posted Handler callback and the process dies — which is the
        // SM-A566B/Android 16 crash. CrashHandler catches it as a last resort,
        // but that is a global uncaught-exception net; this is the supported hook
        // and it keeps the service alive. Nothing to recover here: the OS refused
        // the promotion, so playback simply stays unpromoted until it next starts
        // from the foreground.
        // Qualified: this class also implements Player.Listener, so a bare `Listener`
        // resolves to that inherited one instead of the service's.
        setListener(object : MediaSessionService.Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                Timber.tag(TAG).w("Foreground promotion refused by platform — staying unpromoted")
            }
        })

        // Player rediness reset to false
        playerInitialized.value = false

        // 3. Connect the processor to the service
        // handled in createExoPlayer

        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.music_player),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            val pending = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.music_player))
                .setContentText("")
                .setSmallIcon(R.drawable.convx_notification)
                .setContentIntent(pending)
                .setOngoing(true)
                .build()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to create foreground notification")
            reportException(e)
        }

        val baseNotificationProvider = DefaultMediaNotificationProvider(
            this,
            { NOTIFICATION_ID },
            CHANNEL_ID,
            R.string.music_player
        ).apply {
            setSmallIcon(R.drawable.convx_notification)
        }
        setMediaNotificationProvider(
            SafeMediaNotificationProvider(
                delegate = baseNotificationProvider,
                isDestroyed = { isServiceDestroyed },
                onNotificationBuilt = { built -> lastMediaNotification = built },
                postFallbackNotification = { updated ->
                    val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            this@MusicService,
                            android.Manifest.permission.POST_NOTIFICATIONS,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (canPost) {
                        runCatching {
                            NotificationManagerCompat.from(this@MusicService)
                                .notify(updated.notificationId, updated.notification)
                        }
                    }
                },
            ),
        )
        player = createExoPlayer(publishAsActive = true, publishToFlow = true)
        player.addListener(this@MusicService)
        sleepTimer = SleepTimer(player) {
            if (isCrossfading) {
                cancelActiveCrossfade(restoreVolume = true)
            }
            if (castConnectionHandler?.isCasting?.value == true) {
                castConnectionHandler?.pause()
            } else {
                player.pause()
            }
        }
        player.addListener(sleepTimer)

        // Mark player as initialized after successful creation
        playerInitialized.value = true
        Timber.tag(TAG).d("Player successfully initialized")

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        setupAudioFocusRequest()

        mediaLibrarySessionCallback.apply {
            toggleLike = ::toggleLike
            toggleStartRadio = ::toggleStartRadio
            toggleLibrary = ::toggleLibrary
            onPlaybackResumptionRequest = ::restorePersistedQueueForResumption
        }
        mediaSession =
            MediaLibrarySession
                .Builder(this, player, mediaLibrarySessionCallback)
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).setBitmapLoader(CoilBitmapLoader(this, scope))
                .build()
        // Restore repeat and shuffle mode if remember option is enabled
        if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
            player.repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)
            player.shuffleModeEnabled = dataStore.get(ShuffleModeKey, false)
        }

        // Keep a connected controller so that notification works
        val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        selfControllerFuture = controllerFuture
        controllerFuture.addListener(
            { runCatching { controllerFuture.get() } },
            MoreExecutors.directExecutor(),
        )

        connectivityManager = getSystemService()!!
        connectivityObserver = NetworkConnectivityObserver(this)
        isNetworkConnected.value = connectivityObserver.networkStatus.value

        database.query {
            deleteStaleLyrics()
        }

        scope.launch(Dispatchers.IO) {
            val savedEpoch = dataStore.data.map { it[LyricsCacheEpochKey] ?: 0 }.first()
            if (savedEpoch < CURRENT_LYRICS_CACHE_EPOCH) {
                // Defer non-manual lyrics purge until online so offline downloaded tracks retain cached lyrics.
                isNetworkConnected.first { it }
                val stillNeeded = dataStore.data.map { it[LyricsCacheEpochKey] ?: 0 }.first() < CURRENT_LYRICS_CACHE_EPOCH
                if (stillNeeded) {
                    database.deleteNonManualLyrics()
                    lyricsHelper.evictCache()
                    dataStore.edit { it[LyricsCacheEpochKey] = CURRENT_LYRICS_CACHE_EPOCH }
                }
            }
        }

        val screenStateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(screenStateReceiver, screenStateFilter)

        audioDeviceCallbackInitialized = false
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)

        audioQuality = dataStore.get(AudioQualityKey).toEnum(com.convx.music.constants.AudioQuality.AUTO)
        ipVersion = dataStore.get(IpVersionKey).toEnum(IpVersion.AUTO)
        playerVolume = MutableStateFlow(dataStore.get(PlayerVolumeKey, 1f).coerceIn(0f, 1f))

        // Initialize Google Cast and observe runtime setting toggles
        initializeCast()
        scope.launch {
            dataStore.data
                .map { it[com.convx.music.constants.EnableGoogleCastKey] ?: true }
                .distinctUntilChanged()
                .drop(1)
                .collect { enabled ->
                    if (enabled && castConnectionHandler == null) {
                        initializeCast()
                    } else if (!enabled) {
                        castConnectionHandler?.release()
                        castConnectionHandler = null
                        castConnectionHandlerFlow.value = null
                    }
                }
        }

        // 4. Watch for EQ profile changes — CustomEqualizerAudioProcessor applies coefficients
        // seamlessly on the live audio stream without flushing/seeking the player.
        scope.launch {
            eqProfileRepository.activeProfile.collect { profile ->
                cachedEqActive = profile != null
                if (profile != null) {
                    equalizerService.applyProfile(profile)
                } else {
                    equalizerService.disable()
                }
                syncAudioOffloadState()
            }
        }

        scope.launch {
            connectivityObserver.networkStatus.collect { isConnected ->
                isNetworkConnected.value = isConnected
                if (!isConnected) {
                    cancelUpcomingPrefetch()
                    val activeId = player.currentMediaItem?.mediaId
                    if (activeId != null && playerInitialized.value) {
                        val isOverrideOrLossless =
                            onlineQualityOverrideMediaIds.contains(activeId) ||
                                losslessStreamMediaIds.contains(activeId) ||
                                bypassCacheForQualityChange.containsKey(activeId)
                        val isOnlineOverride = onlineQualityOverrideMediaIds.contains(activeId)
                        val shouldCheckFallback = isOnlineOverride ||
                            waitingForNetworkConnection.value ||
                            player.playbackState == Player.STATE_BUFFERING ||
                            player.playbackState == Player.STATE_IDLE
                        onlineQualityOverrideMediaIds.clear()
                        if (shouldCheckFallback) {
                            val pos = player.currentPosition.coerceAtLeast(0L)
                            val dur = player.duration.coerceAtLeast(0L)
                            val fallbackResult = checkOfflineFallbackSource(activeId, isOverrideOrLossless, pos, dur)
                            val (hasOfflineSource, isDownloadFallback, fallbackCacheKey) = fallbackResult
                            if (hasOfflineSource && playerInitialized.value &&
                                player.currentMediaItem?.mediaId == activeId && !isNetworkConnected.value
                            ) {
                                if (!isDownloadFallback) {
                                    offlineCacheFallbackAttemptedMediaIds.add(activeId)
                                    if (fallbackCacheKey != null) {
                                        forcedOfflineFallbackKeyByMediaId[activeId] = fallbackCacheKey
                                    }
                                }
                                waitingForNetworkConnection.value = false
                                bypassCacheForQualityChange.remove(activeId)
                                losslessStreamMediaIds.remove(activeId)
                                val wasPlaying = player.playWhenReady || player.isPlaying
                                val idx = player.currentMediaItemIndex
                                stopAndPrepareAt(idx, pos, wasPlaying)
                            }
                        }
                    } else {
                        onlineQualityOverrideMediaIds.clear()
                    }
                }
                // Update Discord RPC when network becomes available
                if (isConnected && discordRpc != null && player.isPlaying) {
                    val mediaId = player.currentMetadata?.id
                    if (mediaId != null) {
                        database.song(mediaId).first()?.let { song ->
                            updateDiscordRPC(song)
                        }
                    }
                }
            }
        }

        lastObservedNetworkGeneration = connectivityObserver.networkGeneration.value
        scope.launch {
            connectivityObserver.networkGeneration.collect { generation ->
                if (generation == lastObservedNetworkGeneration) return@collect
                lastObservedNetworkGeneration = generation
                Timber.tag(TAG).i("Validated network switched (generation=$generation); evicting stale sockets & URL cache")
                cancelUpcomingPrefetch()
                withContext(Dispatchers.IO) {
                    evictAllNetworkPools()
                }
                songUrlCache.clear()
                offlineCacheFallbackAttemptedMediaIds.clear()
                forcedOfflineFallbackKeyByMediaId.clear()
                tidalFallbackToStandardMediaIds.clear()
                com.convx.music.utils.tidal.TidalService.resetCircuitBreaker()
                retryCount = 0
                consecutivePlaybackErr = 0
                currentMediaIdRetryCount.clear()
                recentlyFailedSongs.clear()

                if (!playerInitialized.value || isServiceDestroyed) return@collect
                val needsRecovery = waitingForNetworkConnection.value ||
                    shouldResumeAfterNetworkRecovery ||
                    (player.currentMediaItem != null &&
                        (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_BUFFERING) &&
                        (player.playWhenReady || player.playerError != null))
                if (needsRecovery) {
                    triggerRetry(forceReResolve = true)
                }
            }
        }

        // Seed disabled-cache flag synchronously before any queue restoration can open cache spans.
        val initialCacheSizeMb = dataStore.get(com.convx.music.constants.MaxSongCacheSizeKey, 1024)
        isSongCacheDisabled = initialCacheSizeMb == 0
        currentMaxSongCacheBytes = when (initialCacheSizeMb) {
            -1 -> -1L
            0 -> 0L
            else -> initialCacheSizeMb * 1024L * 1024L
        }

        // Watch for audio quality and stream source setting changes
        scope.launch {
            dataStore.data
                .map { it[com.convx.music.constants.MaxSongCacheSizeKey] ?: 1024 }
                .distinctUntilChanged()
                .collect { sizeMb ->
                    isSongCacheDisabled = sizeMb == 0
                    val newMaxBytes = when (sizeMb) {
                        -1 -> -1L
                        0 -> 0L
                        else -> sizeMb * 1024L * 1024L
                    }
                    currentMaxSongCacheBytes = newMaxBytes
                    val gen = cachePolicyGeneration.incrementAndGet()
                    val activeId = player.currentMediaItem?.mediaId
                    protectedDisabledCacheMediaId = if (sizeMb == 0) activeId else null
                    syncEvictorProtectedMediaIds()
                    cachePolicyScope.launch {
                        if (cachePolicyGeneration.get() != gen) return@launch
                        playerCacheEvictor.updateMaxBytes(playerCache, newMaxBytes, protectedMediaId = activeId)
                    }
                }
        }
        var isFirstQualityEmit = true
        var lastQualityComposite: List<String>? = null
        scope.launch {
            dataStore.data
                .map { prefs ->
                    val dataSaverOn = prefs[DataSaverEnabledKey] ?: false
                    val ytQuality = if (dataSaverOn) {
                        com.convx.music.constants.AudioQuality.LOW
                    } else {
                        prefs[AudioQualityKey]?.let { value ->
                            com.convx.music.constants.AudioQuality.entries.find { it.name == value }
                        } ?: com.convx.music.constants.AudioQuality.AUTO
                    }
                    val tidalOn = prefs[EnableTidalStreamingKey] ?: false
                    val tidalQuality = prefs[TidalQualityKey].orEmpty()
                    val forceSelected = prefs[ForceSelectedQualityKey] ?: false
                    val tidalUrl = prefs[TidalInstanceUrlKey].orEmpty()
                    listOf(
                        ytQuality.name,
                        tidalOn.toString(),
                        tidalQuality,
                        forceSelected.toString(),
                        tidalUrl,
                        dataSaverOn.toString(),
                    ) to ytQuality
                }
                .distinctUntilChanged { old, new -> old.first == new.first }
                .collectLatest { (composite, newQuality) ->
                    val prevComposite = lastQualityComposite
                    lastQualityComposite = composite
                    val oldQuality = audioQuality
                    audioQuality = newQuality

                    // Skip reload on first emit (app startup)
                    if (isFirstQualityEmit) {
                        isFirstQualityEmit = false
                        Timber.tag("MusicService").i("QUALITY INIT: $newQuality")
                        return@collectLatest
                    }

                    val tidalOn = composite[1].toBoolean()
                    val forceSelected = composite[3].toBoolean()
                    val dataSaverOn = composite[5].toBoolean()
                    val qualityChanged = prevComposite == null || prevComposite[0] != composite[0]

                    Timber.tag("MusicService").i("QUALITY/SOURCE CHANGED: $oldQuality -> $newQuality (settings=$composite)")
                    cancelUpcomingPrefetch()
                    val activeIdForPrune = if (playerInitialized.value) player.currentMediaItem?.mediaId else null
                    songUrlCache.keys.removeIf { key ->
                        activeIdForPrune == null || (key != activeIdForPrune && !key.startsWith("$activeIdForPrune#"))
                    }
                    tidalFallbackToStandardMediaIds.clear()
                    forceStandardAudioMediaIds.clear()
                    losslessStallCount.clear()
                    com.convx.music.utils.tidal.TidalService.resetCircuitBreaker()

                    // Never evict or reload downloaded or local tracks when changing streaming quality;
                    // the new setting will automatically apply to subsequent online streams.
                    val mediaId = player.currentMediaItem?.mediaId ?: return@collectLatest
                    if (isLocalMediaId(mediaId)) return@collectLatest

                    val isOnline = isNetworkConnected.value
                    val isDownloaded = withContext(Dispatchers.IO) {
                        runCatching {
                            val completed = downloadUtil.downloads.value[mediaId]?.state == Download.STATE_COMPLETED ||
                                downloadUtil.downloadManager.downloadIndex.getDownload(mediaId)?.state == Download.STATE_COMPLETED
                            completed && downloadCache.isCached(mediaId, 0, 1)
                        }.getOrDefault(false)
                    }
                    if (!playerInitialized.value || player.currentMediaItem?.mediaId != mediaId) return@collectLatest

                    if (isDownloaded) {
                        val wasOnlineOverride = onlineQualityOverrideMediaIds.contains(mediaId)
                        if (!isOnline) {
                            onlineQualityOverrideMediaIds.remove(mediaId)
                            Timber.tag("MusicService").i("SKIP QUALITY RELOAD: $mediaId is already downloaded offline")
                            return@collectLatest
                        }
                        if (dataSaverOn || (!qualityChanged && !tidalOn)) {
                            // Never re-stream a downloaded track over mobile data when Data Saver
                            // is enabled or Tidal is turned off; only reload if returning from an
                            // active online override back to the local downloadCache.
                            onlineQualityOverrideMediaIds.remove(mediaId)
                            if (!wasOnlineOverride) {
                                Timber.tag("MusicService").i("SKIP QUALITY RELOAD: $mediaId stays on local download (dataSaver=$dataSaverOn, tidal=$tidalOn)")
                                return@collectLatest
                            }
                        } else if (qualityChanged || (tidalOn && !forceSelected)) {
                            onlineQualityOverrideMediaIds.add(mediaId)
                        } else {
                            onlineQualityOverrideMediaIds.remove(mediaId)
                            if (!wasOnlineOverride) {
                                Timber.tag("MusicService").i("SKIP QUALITY RELOAD: $mediaId stays on local download")
                                return@collectLatest
                            }
                        }
                    } else {
                        if (!QualityChangeCachePolicy.shouldReloadOnQualityChange(isDownloaded = false, isOnline = isOnline)) {
                            onlineQualityOverrideMediaIds.remove(mediaId)
                            return@collectLatest
                        }
                        onlineQualityOverrideMediaIds.remove(mediaId)
                    }

                    val currentPosition = player.currentPosition.coerceAtLeast(0L)
                    val wasPlaying = player.playWhenReady || player.isPlaying
                    val currentIndex = player.currentMediaItemIndex

                    if (currentIndex != C.INDEX_UNSET && currentIndex in 0 until player.mediaItemCount) {
                        cancelActiveCrossfade(restoreVolume = true)
                        player.stop()
                        djEngine.releaseProbe()
                    }

                    // Clear only streaming player cache & cached URLs (never delete offline downloadCache).
                    clearPlayerCacheForMedia(mediaId)
                    songUrlCache.keys.removeAll { it == mediaId || it.startsWith("$mediaId#") }

                    // Re-verify active item after IO suspension before seeking/preparing.
                    if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) return@collectLatest

                    Timber.tag("MusicService").i("RELOADING STREAM: $mediaId at position ${currentPosition}ms")

                    // Set generation-stamped bypass flag only when resolving a streaming override
                    // (never leave stale bypass when returning a downloaded track back to local downloadCache).
                    if (!isDownloaded || onlineQualityOverrideMediaIds.contains(mediaId)) {
                        bypassCacheForQualityChange[mediaId] = bypassCacheGenerationCounter.incrementAndGet()
                        Timber.tag("MusicService").d("Set bypass cache flag for $mediaId")
                    } else {
                        bypassCacheForQualityChange.remove(mediaId)
                    }

                    val liveIndex = player.currentMediaItemIndex
                    stopAndPrepareAt(liveIndex, currentPosition, wasPlaying)
                }
        }

        // Watch for IP version changes
        var isFirstIpVersionEmit = true
        scope.launch {
            dataStore.data
                .map { it[IpVersionKey]?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO }
                .distinctUntilChanged()
                .collect { newIpVersion ->
                    val oldIpVersion = ipVersion
                    ipVersion = newIpVersion

                    if (isFirstIpVersionEmit) {
                        isFirstIpVersionEmit = false
                        return@collect
                    }

                    Timber.tag("MusicService").i("IP VERSION CHANGED: $oldIpVersion -> $newIpVersion")
                    cancelUpcomingPrefetch()
                    songUrlCache.clear()
                    withContext(Dispatchers.IO) {
                        evictAllNetworkPools()
                    }

                    // Skip reload when offline, playing a local file, or playing a completed offline download.
                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    if (!isNetworkConnected.value || isLocalMediaId(mediaId)) return@collect
                    val isDownloaded = withContext(Dispatchers.IO) {
                        runCatching {
                            val completed = downloadUtil.downloads.value[mediaId]?.state == Download.STATE_COMPLETED ||
                                downloadUtil.downloadManager.downloadIndex.getDownload(mediaId)?.state == Download.STATE_COMPLETED
                            completed && downloadCache.isCached(mediaId, 0, 1)
                        }.getOrDefault(false)
                    }
                    if (isDownloaded && !onlineQualityOverrideMediaIds.contains(mediaId)) return@collect
                    if (!playerInitialized.value || player.currentMediaItem?.mediaId != mediaId) return@collect

                    val currentPosition = player.currentPosition.coerceAtLeast(0L)
                    val currentIndex = player.currentMediaItemIndex
                    val wasPlaying = player.playWhenReady || player.isPlaying

                    stopAndPrepareAt(currentIndex, currentPosition, wasPlaying)
                }
        }

        combine(playerVolume, isMuted) { _, _ ->
            effectiveVolume()
        }.collectLatest(scope) {
            applyLiveVolumes()
        }

        playerVolume.debounce(1000).collect(scope) { volume ->
            dataStore.edit { settings ->
                settings[PlayerVolumeKey] = volume
            }
        }

        currentSong.debounce(1000).collect(scope) { song ->
            updateNotification()
            updateWidgetUI(player.isPlaying)
        }

        currentMediaMetadata
            .map { it?.id }
            .distinctUntilChanged()
            .flatMapLatest { mediaId ->
                if (mediaId == null) flowOf(null)
                else database.lyrics(mediaId).map { it?.lyrics }.distinctUntilChanged().drop(1)
            }
            .collect(scope) {
                updateWidgetUI(player.isPlaying, progressOnly = false)
            }

        combine(
            currentMediaMetadata.distinctUntilChangedBy { it?.id },
            isNetworkConnected,
            dataStore.data.map { prefs ->
                Triple(
                    (prefs[ShowLyricsKey] ?: true) && (prefs[DataSaverEnabledKey] != true),
                    (prefs[LyricsProviderOrderKey].orEmpty()) to (prefs[EnableLrcLibKey] ?: true),
                    prefs[LyricsCacheEpochKey] ?: 0,
                )
            }.distinctUntilChanged(),
        ) { mediaMetadata, isOnline, lyricsPrefs ->
            Triple(mediaMetadata, isOnline, lyricsPrefs.first)
        }.collectLatest(scope) { (mediaMetadata, isOnline, showLyrics) ->
            if (showLyrics && mediaMetadata != null) {
                val existing = database.lyrics(mediaMetadata.id).first()
                if (com.convx.music.lyrics.LyricsProviderRegistry.isManualProvider(existing?.provider)) return@collectLatest // Never overwrite manual lyrics

                val isNotFound = existing?.lyrics == LyricsEntity.LYRICS_NOT_FOUND
                val allowedProviders = com.convx.music.lyrics.LyricsProviderRegistry.allKnownProviders
                val isSynced = existing?.lyrics?.let { LyricsUtils.TIME_REGEX.containsMatchIn(it) } == true
                val isCorrupted = existing != null && isSynced && mediaMetadata.duration > 0 && !LyricsUtils.isValidLrcForDuration(existing.lyrics, mediaMetadata.duration)

                if (existing == null || existing.provider !in allowedProviders || (isCorrupted && !isNotFound)) {
                    if (!isOnline) return@collectLatest
                    // Short yield so initial audio stream buffer gets network bandwidth priority
                    kotlinx.coroutines.delay(250L)
                    var resolvedDurationSec = mediaMetadata.duration
                    if (resolvedDurationSec <= 0) {
                        var waitedMs = 0L
                        while (waitedMs < 1500L && player.currentMediaItem?.mediaId == mediaMetadata.id) {
                            val liveMs = activeSongDurationMs.takeIf { it > 0L }
                                ?: player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                            if (liveMs != null && liveMs > 0L) {
                                resolvedDurationSec = (liveMs / 1000L).toInt().coerceAtLeast(1)
                                break
                            }
                            kotlinx.coroutines.delay(150L)
                            waitedMs += 150L
                        }
                    }
                    val effectiveMetadata = if (resolvedDurationSec > 0 && resolvedDurationSec != mediaMetadata.duration) {
                        mediaMetadata.copy(duration = resolvedDurationSec)
                    } else {
                        mediaMetadata
                    }
                    val lyricsWithProvider = lyricsHelper.getLyrics(effectiveMetadata)
                    val latestBeforeWrite = database.lyrics(mediaMetadata.id).first()
                    if (com.convx.music.lyrics.LyricsProviderRegistry.isManualProvider(latestBeforeWrite?.provider)) return@collectLatest
                    if (lyricsWithProvider.lyrics.isNotBlank() && lyricsWithProvider.lyrics != LyricsEntity.LYRICS_NOT_FOUND) {
                        database.query {
                            upsert(
                                LyricsEntity(
                                    id = mediaMetadata.id,
                                    lyrics = lyricsWithProvider.lyrics,
                                    provider = lyricsWithProvider.provider,
                                ),
                            )
                            if (isCorrupted) {
                                updateLyricsOffset(mediaMetadata.id, 0)
                            }
                        }
                    } else if (latestBeforeWrite == null &&
                        lyricsWithProvider.lyrics == LyricsEntity.LYRICS_NOT_FOUND &&
                        lyricsWithProvider.shouldPersistNotFound &&
                        effectiveMetadata.duration > 0
                    ) {
                        database.query {
                            upsert(
                                LyricsEntity(
                                    id = mediaMetadata.id,
                                    lyrics = LyricsEntity.LYRICS_NOT_FOUND,
                                    provider = "Unknown",
                                ),
                            )
                        }
                    }
                }
            }
        }

        dataStore.data
            .map { (it[SkipSilenceKey] ?: false) to (it[SkipSilenceInstantKey] ?: false) }
            .distinctUntilChanged()
            .collectLatest(scope) { (skipSilence, instantSkip) ->
                cachedSkipSilence = skipSilence
                cachedSkipSilenceInstant = instantSkip

                val nativeSkip = skipSilence && !instantSkip
                player.skipSilenceEnabled = nativeSkip
                secondaryPlayer?.skipSilenceEnabled = nativeSkip

                val enableInstant = skipSilence && instantSkip
                instantSilenceSkipEnabled.value = enableInstant

                playerSilenceProcessors.values.forEach { processor ->
                    processor.instantModeEnabled = enableInstant
                    if (!enableInstant) {
                        processor.resetTracking()
                    }
                }

                if (!enableInstant) {
                    silenceSkipJob?.cancel()
                }
                syncAudioOffloadState()
            }

        combine(
            currentFormat,
            dataStore.data
                .map { it[AudioNormalizationKey] ?: true }
                .distinctUntilChanged(),
        ) { format, normalizeAudio ->
            format to normalizeAudio
        }.collectLatest(scope) { (format, normalizeAudio) ->
            cachedAudioNormalizationEnabled = normalizeAudio
            setupLoudnessEnhancer()
        }

        dataStore.data
            .map { it[AudioOffload] ?: false }
            .distinctUntilChanged()
            .collectLatest(scope) { offloadPref ->
                cachedOffloadPref = offloadPref
                syncAudioOffloadState()
            }

        dataStore.data
            .map { it[DiscordTokenKey] to (it[EnableDiscordRPCKey] ?: true) }
            .debounce(300)
            .distinctUntilChanged()
            .collect(scope) { (key, enabled) ->
                discordRpc?.shutdownRPC()
                discordRpc = null
                if (key != null && enabled) {
                    discordRpc = DiscordRPC(this, key)
                    if (player.playbackState == Player.STATE_READY && player.playWhenReady) {
                        currentSong.value?.let {
                            updateDiscordRPC(it, true)
                        }
                    }
                }
            }

        // Watch all Discord customization preferences
        dataStore.data
            .map {
                listOf(
                    it[DiscordUseDetailsKey],
                    it[DiscordAdvancedModeKey],
                    it[DiscordStatusKey],
                    it[DiscordButton1TextKey],
                    it[DiscordButton1VisibleKey],
                    it[DiscordButton2TextKey],
                    it[DiscordButton2VisibleKey],
                    it[DiscordActivityTypeKey],
                    it[DiscordActivityNameKey]
                )
            }
            .debounce(300)
            .distinctUntilChanged()
            .collect(scope) {
                if (player.playbackState == Player.STATE_READY) {
                    currentSong.value?.let { song ->
                        updateDiscordRPC(song, true)
                    }
                }
            }

        dataStore.data
            .map { it[EnableLastFMScrobblingKey] ?: false }
            .debounce(300)
            .distinctUntilChanged()
            .collect(scope) { enabled ->
                if (enabled && scrobbleManager == null) {
                    val delayPercent = dataStore.get(ScrobbleDelayPercentKey, LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT)
                    val minSongDuration = dataStore.get(ScrobbleMinSongDurationKey, LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION)
                    val delaySeconds = dataStore.get(ScrobbleDelaySecondsKey, LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS)
                    scrobbleManager = ScrobbleManager(
                        scope,
                        minSongDuration = minSongDuration,
                        scrobbleDelayPercent = delayPercent,
                        scrobbleDelaySeconds = delaySeconds
                    )
                    scrobbleManager?.useNowPlaying = dataStore.get(LastFMUseNowPlaying, false)
                } else if (!enabled && scrobbleManager != null) {
                    scrobbleManager?.destroy()
                    scrobbleManager = null
                }
            }

        dataStore.data
            .map { it[LastFMUseNowPlaying] ?: false }
            .distinctUntilChanged()
            .collectLatest(scope) {
                scrobbleManager?.useNowPlaying = it
            }

        dataStore.data
            .map {
                val listenBrainz = it[ListenBrainzEnabledKey] ?: false
                val dataSaver = it[DataSaverEnabledKey] ?: false
                if (dataSaver) false else listenBrainz
            }
            .distinctUntilChanged()
            .collect(scope) { listenBrainzEnabled = it }

        dataStore.data
            .map { it[ListenBrainzTokenKey] ?: "" }
            .distinctUntilChanged()
            .collect(scope) { listenBrainzToken = it }

        dataStore.data
            .map { prefs ->
                Triple(
                    prefs[ScrobbleDelayPercentKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT,
                    prefs[ScrobbleMinSongDurationKey] ?: LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION,
                    prefs[ScrobbleDelaySecondsKey] ?: LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS
                )
            }
            .distinctUntilChanged()
            .collect(scope) { (delayPercent, minSongDuration, delaySeconds) ->
                scrobbleManager?.let {
                    it.scrobbleDelayPercent = delayPercent
                    it.minSongDuration = minSongDuration
                    it.scrobbleDelaySeconds = delaySeconds
                }
            }

        combine(
            dataStore.data.map { prefs ->
                Triple(
                    prefs[CrossfadeEnabledKey] ?: false,
                    prefs[CrossfadeDurationKey] ?: 5f,
                    prefs[CrossfadeGaplessKey] ?: true
                )
            },
            listenTogetherManager.roomState
        ) { (enabled, duration, gapless), roomState ->
            // Disable crossfade if user is in a listen together room
            Triple(enabled && roomState == null, duration, gapless)
        }
            .distinctUntilChanged()
            .collect(scope) { (enabled, duration, gapless) ->
                crossfadeEnabled = enabled
                crossfadeDuration = duration * 1000f // Convert to ms
                crossfadeGapless = gapless
                syncAudioOffloadState()
                if (playerInitialized.value && !isServiceDestroyed) {
                    if (!enabled) {
                        crossfadeTriggerJob?.cancel()
                        crossfadeTriggerJob = null
                        if (isCrossfading && listenTogetherManager.roomState.value != null) {
                            cancelActiveCrossfade(restoreVolume = true)
                        }
                    } else if (player.isPlaying && !isCrossfading) {
                        scheduleCrossfade()
                    }
                }
            }

        dataStore.data
            .map { it[AutoDjMixingEnabledKey] ?: false }
            .distinctUntilChanged()
            .collect(scope) {
                cachedAutoDjEnabled = it
                // Sync analyzer position (preventing bogus 0ms BeatGrid on mid-song ON) and
                // release any active 4x probe when toggled OFF.
                djEngine.onEnabledChanged(it, if (playerInitialized.value) player else null)
                syncAudioOffloadState()
                if (it && playerInitialized.value && player.isPlaying && !isCrossfading) {
                    scheduleCrossfade()
                }
            }

        dataStore.data
            .map { it[CreativeTransitionsEnabledKey] ?: false }
            .distinctUntilChanged()
            .collect(scope) { djEngine.creativeEnabled = it }

        if (dataStore.get(PersistentQueueKey, true)) {
            startupQueueRestoreJob = scope.launch {
                val (restoredQueue, restoredAutomix, restoredState) = loadPersistedQueueSnapshot()

                if (!isActive) return@launch
                playerInitialized.first { it }
                if (!isActive) return@launch

                if (restoredState != null && restoredState.volume > 0f) {
                    playerVolume.value = restoredState.volume.coerceIn(0f, 1f)
                }

                if (restoredAutomix != null) {
                    runCatching {
                        automixItems.value = restoredAutomix.items.map { it.toMediaItem() }
                    }.onFailure { error ->
                        Timber.tag(TAG).w(error, "Failed to restore automix queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                }

                // Do not hijack playback if user already started a queue during startup.
                if (player.mediaItemCount > 0 || currentQueue !== EmptyQueue) {
                    pendingPlayOnQueueRestore = false
                    return@launch
                }

                if (restoredQueue != null) {
                    runCatching {
                        val queue = restoredQueue.toQueue()
                        val targetIndex = restoredState?.currentMediaItemIndex?.takeIf { it >= 0 }
                        val targetPos = restoredState?.currentPosition?.coerceAtLeast(0L)
                        val shouldPlay = pendingPlayOnQueueRestore
                        pendingPlayOnQueueRestore = false
                        playQueue(
                            queue = queue,
                            playWhenReady = shouldPlay,
                            initialMediaItemIndexOverride = targetIndex,
                            initialPositionOverride = targetPos,
                            preserveShuffle = true,
                        )
                    }.onFailure { error ->
                        pendingPlayOnQueueRestore = false
                        Timber.tag(TAG).w(error, "Failed to restore persisted queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                } else {
                    pendingPlayOnQueueRestore = false
                    if (player.mediaItemCount == 0 && !player.isPlaying) {
                        runCatching {
                            ServiceCompat.stopForeground(this@MusicService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        }
                    }
                }
            }
        }

        // Save queue periodically every 30s while playing (or once after pause/change),
        // skipping redundant disk serialization when state is unchanged.
        scope.launch {
            while (isActive) {
                delay(30.seconds)
                if (!dataStore.get(PersistentQueueKey, true)) continue
                if (player.isPlaying) {
                    saveQueueToDisk(syncToDisk = false, skipIfUnchanged = true)
                }
            }
        }
    }

    private fun createExoPlayer(
        publishAsActive: Boolean = true,
        publishToFlow: Boolean = publishAsActive,
    ): ExoPlayer {
        val eqProcessor = CustomEqualizerAudioProcessor()
        if (publishAsActive) {
            equalizerService.addAudioProcessor(eqProcessor)
        }

        val silenceProcessor = SilenceDetectorAudioProcessor(
            minSilenceDurationUs = 3_000_000L, // 3s instead of 2s
            silenceThreshold = 128,           // 128 instead of 256
            onLongSilence = if (publishAsActive) ({ handleLongSilenceDetected() }) else ({})
        )

        val stallWatchdog = LosslessStallWatchdogAudioProcessor(
            onStallDetected = if (publishAsActive) ({ handleLosslessStallDetected() }) else ({})
        )

        lateinit var bpmAnalyzerRef: TrackAnalyzerAudioProcessor
        val bpmAnalyzer = TrackAnalyzerAudioProcessor(
            onAnalysisReady = { snapshot -> djEngine.onAnalysisReady(bpmAnalyzerRef, snapshot) },
            analysisEnabled = { djEngine.enabled },
        )
        bpmAnalyzerRef = bpmAnalyzer

        val djFilter = DjFilterAudioProcessor()
        val djTail = DjTailAudioProcessor()
        val djDelay = DelayAudioProcessor()

        // Set initial state from the cached mirrors (kept fresh by the
        // dataStore.data collectors in onCreate) rather than blocking here —
        // this runs on the crossfade path too, where a blocking DataStore read
        // would stall audio right as the next track needs to start.
        silenceProcessor.instantModeEnabled = publishAsActive && cachedSkipSilence && cachedSkipSilenceInstant

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(createMediaSourceFactory())
            .setRenderersFactory(
                createRenderersFactory(
                    eqProcessor, silenceProcessor, stallWatchdog, bpmAnalyzer, djFilter, djTail, djDelay,
                )
            )
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        15_000,   // Min buffer: 15s (was 50s)
                        30_000,   // Max buffer: 30s (was 50s)
                        750,      // Buffer for playback: 750ms — start audio as soon as we have it
                        1_500     // Buffer for playback after re-buffer: 1.5s
                    )
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build()
            )
            .setHandleAudioBecomingNoisy(publishAsActive)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setSeekBackIncrementMs(5000)
            .setSeekForwardIncrementMs(5000)
            .setDeviceVolumeControlEnabled(publishAsActive)
            .build()

        if (publishAsActive) {
            playerSilenceProcessors[player] = silenceProcessor
            playerStallWatchdogs[player] = stallWatchdog
            playerEqProcessors[player] = eqProcessor
        }
        djEngine.registerPlayer(player, bpmAnalyzer, djFilter, djTail, djDelay)

        player.apply {
                setOffloadEnabled(if (publishAsActive) cachedOffloadEnabled else false)
                skipSilenceEnabled = publishAsActive && cachedSkipSilence && !cachedSkipSilenceInstant

                // Cleanup handled manually in onDestroy/release
            }
        if (publishToFlow) _playerFlow.value = player
        syncEvictorProtectedMediaIds()
        return player
    }

    private fun releasePlayerResources(target: Player?) {
        if (target == null) return
        playerSilenceProcessors.remove(target)
        playerStallWatchdogs.remove(target)
        playerEqProcessors.remove(target)?.let { equalizerService.removeAudioProcessor(it) }
        djEngine.unregisterPlayer(target)
    }

    private fun setupAudioFocusRequest() {
        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { focusChange ->
                handleAudioFocusChange(focusChange)
            }
            .setAcceptsDelayedFocusGain(true)
            .build()
    }

    private fun handleAudioFocusChange(focusChange: Int) {
        when (focusChange) {

            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT -> {
                hasAudioFocus = true
                isDucked = false
                duckVolumeRestoreJob?.cancel()
                duckVolumeRestoreJob = null

                if (wasPlayingBeforeAudioFocusLoss && !player.isPlaying && !reentrantFocusGain) {
                    reentrantFocusGain = true
                    scope.launch {
                        delay(300)
                        if (hasAudioFocus && wasPlayingBeforeAudioFocusLoss && !player.isPlaying) {
                            // Don't start local playback if casting
                            if (castConnectionHandler?.isCasting?.value != true) {
                                player.play()
                            }
                            wasPlayingBeforeAudioFocusLoss = false
                        }
                        reentrantFocusGain = false
                    }
                }

                applyLiveVolumes()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                isDucked = false
                duckVolumeRestoreJob?.cancel()
                duckVolumeRestoreJob = null
                retryJob?.cancel()
                retryJob = null
                shouldResumeAfterNetworkRecovery = false
                waitingForNetworkConnection.value = false
                wasPlayingBeforeAudioFocusLoss = false
                if (isCrossfading) {
                    cancelActiveCrossfade(restoreVolume = true)
                }
                if (player.playWhenReady || player.isPlaying) {
                    pauseInternally()
                }
                fadingPlayer?.pause()
                abandonAudioFocus()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                isDucked = false
                duckVolumeRestoreJob?.cancel()
                duckVolumeRestoreJob = null
                beatAlignJob?.cancel()
                beatAlignJob = null
                wasPlayingBeforeAudioFocusLoss = player.playWhenReady || player.isPlaying
                if (player.playWhenReady || player.isPlaying) {
                    pauseInternally()
                }
                fadingPlayer?.pause()
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasAudioFocus = true
                isDucked = true
                applyLiveVolumes()
                if (player.playWhenReady || player.isPlaying || isCrossfading) {
                    // Safety net: some devices deliver CAN_DUCK and never follow
                    // up with AUDIOFOCUS_GAIN, leaving volume at 20% indefinitely.
                    duckVolumeRestoreJob?.cancel()
                    duckVolumeRestoreJob = scope.launch {
                        delay(DUCK_RESTORE_MS)
                        if (isActive) {
                            isDucked = false
                            applyLiveVolumes()
                            Timber.tag(TAG).w("Restoring volume after unreleased audio duck")
                        }
                        duckVolumeRestoreJob = null
                    }
                }
                lastAudioFocusState = focusChange
            }

            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> {
                hasAudioFocus = true
                isDucked = false
                duckVolumeRestoreJob?.cancel()
                duckVolumeRestoreJob = null
                applyLiveVolumes()
                lastAudioFocusState = focusChange
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        audioFocusRequest?.let { request ->
            return when (audioManager.requestAudioFocus(request)) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                    hasAudioFocus = true
                    true
                }
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                    hasAudioFocus = false
                    wasPlayingBeforeAudioFocusLoss = true
                    false
                }
                else -> {
                    hasAudioFocus = false
                    false
                }
            }
        }
        return false
    }

    private fun abandonAudioFocus() {
        hasAudioFocus = false
        audioFocusRequest?.let { request ->
            runCatching { audioManager.abandonAudioFocusRequest(request) }
        }
    }

    private suspend fun loadPersistedQueueSnapshot(): Triple<PersistQueue?, PersistQueue?, PersistPlayerState?> =
        withContext(Dispatchers.IO) {
            val queueFile = filesDir.resolve(PERSISTENT_QUEUE_FILE)
            val queueObj = if (queueFile.exists()) {
                runCatching {
                    queueFile.inputStream().use { fis ->
                        CompatObjectInputStream(fis).use { oos -> oos.readObject() as PersistQueue }
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read persisted queue, clearing corrupt queue file")
                    runCatching { queueFile.delete() }
                }.getOrNull()
            } else null

            val automixFile = filesDir.resolve(PERSISTENT_AUTOMIX_FILE)
            val automixObj = if (automixFile.exists()) {
                runCatching {
                    automixFile.inputStream().use { fis ->
                        CompatObjectInputStream(fis).use { oos -> oos.readObject() as PersistQueue }
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read automix queue, clearing corrupt automix file")
                    runCatching { automixFile.delete() }
                }.getOrNull()
            } else null

            val playerStateFile = filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)
            val stateObj = if (playerStateFile.exists()) {
                runCatching {
                    playerStateFile.inputStream().use { fis ->
                        CompatObjectInputStream(fis).use { oos -> oos.readObject() as PersistPlayerState }
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read player state, clearing corrupt player state file")
                    runCatching { playerStateFile.delete() }
                }.getOrNull()
            } else null

            Triple(queueObj, automixObj, stateObj)
        }

    private suspend fun restorePersistedQueueForResumption(): MediaItemsWithStartPosition? {
        if (!dataStore.get(PersistentQueueKey, true)) return null
        playerInitialized.first { it }

        suspend fun awaitActiveQueueOrReturnLoaded(): MediaItemsWithStartPosition? {
            while (true) {
                val (loaded, jobToAwait) = withContext(Dispatchers.Main) {
                    if (isServiceDestroyed) return@withContext Pair(null as MediaItemsWithStartPosition?, null as Job?)
                    if (player.mediaItemCount > 0) {
                        return@withContext Pair(
                            MediaItemsWithStartPosition(
                                player.mediaItems,
                                player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1),
                                player.currentPosition.coerceAtLeast(0L),
                            ),
                            null,
                        )
                    }
                    // Await an in-flight queue load or startup restore instead of cancelling it, so
                    // both SystemUI getRecentMediaItem and Bluetooth Play see a consistent player + currentQueue.
                    val inFlight = playQueueJob?.takeIf { it.isActive }
                        ?: startupQueueRestoreJob?.takeIf { it.isActive }
                    Pair(null, inFlight)
                }
                if (loaded != null) return loaded
                if (jobToAwait != null) {
                    jobToAwait.join()
                    continue
                }
                return null
            }
        }

        awaitActiveQueueOrReturnLoaded()?.let { return it }

        val (restoredQueue, restoredAutomix, restoredState) = loadPersistedQueueSnapshot()
        if (restoredQueue == null || restoredQueue.items.isEmpty()) return null

        while (true) {
            val (result, lateJob) = withContext(Dispatchers.Main) {
                if (isServiceDestroyed) return@withContext Pair(null as MediaItemsWithStartPosition?, null as Job?)
                if (player.mediaItemCount > 0) {
                    return@withContext Pair(
                        MediaItemsWithStartPosition(
                            player.mediaItems,
                            player.currentMediaItemIndex.coerceIn(0, player.mediaItemCount - 1),
                            player.currentPosition.coerceAtLeast(0L),
                        ),
                        null,
                    )
                }
                val inFlight = playQueueJob?.takeIf { it.isActive }
                    ?: startupQueueRestoreJob?.takeIf { it.isActive }
                if (inFlight != null) {
                    return@withContext Pair(null, inFlight)
                }
                if (restoredState != null && restoredState.volume > 0f) {
                    playerVolume.value = restoredState.volume.coerceAtLeast(0f).coerceAtMost(1f)
                }
                if (restoredAutomix != null) {
                    runCatching {
                        automixItems.value = restoredAutomix.items.map { it.toMediaItem() }
                    }
                }
                val queue = restoredQueue.toQueue()
                currentQueue = queue
                queueTitle = restoredQueue.title
                val items = restoredQueue.items.map { it.toMediaItem() }
                originalQueueSize = items.size
                val targetIndex = (restoredState?.currentMediaItemIndex?.takeIf { it >= 0 }
                    ?: restoredQueue.mediaItemIndex).coerceIn(0, items.lastIndex)
                val targetPos = (restoredState?.currentPosition?.coerceAtLeast(0L)
                    ?: restoredQueue.position.coerceAtLeast(0L))
                Pair(MediaItemsWithStartPosition(items, targetIndex, targetPos), null)
            }
            if (lateJob != null) {
                lateJob.join()
                continue
            }
            return result
        }
    }

    private fun clearPersistedQueueFiles() {
        runCatching { filesDir.resolve(PERSISTENT_QUEUE_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete() }
        runCatching { filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete() }
    }

    fun hasAudioFocusForPlayback(): Boolean {
        return hasAudioFocus
    }

    private fun waitOnNetworkError() {
        if (player.playWhenReady || player.isPlaying) {
            shouldResumeAfterNetworkRecovery = true
        }
        if (retryCount >= MAX_RETRY_COUNT) {
            pauseWaitingForNetwork()
            return
        }

        waitingForNetworkConnection.value = true
        if (retryJob?.isActive == true) return

        retryJob?.cancel()
        retryJob = scope.launch {
            while (isActive && retryCount < MAX_RETRY_COUNT) {
                val delayMs = minOf(3000L * (1 shl retryCount), 30000L)
                Timber.tag(TAG).d("Waiting ${delayMs}ms before retry attempt ${retryCount + 1}/$MAX_RETRY_COUNT")
                delay(delayMs)
                if (!isActive) return@launch
                retryCount++
                if (refreshNetworkStatus() || isNetworkConnected.value) {
                    lastObservedNetworkGeneration = connectivityObserver.networkGeneration.value
                    withContext(Dispatchers.IO) {
                        evictAllNetworkPools()
                    }
                    songUrlCache.clear()
                    triggerRetry(forceReResolve = true)
                    return@launch
                }
            }
            if (isActive && retryCount >= MAX_RETRY_COUNT) {
                pauseWaitingForNetwork()
            }
        }
    }

    private fun pauseWaitingForNetwork() {
        Timber.tag(TAG).w("Network retry limit reached offline; pausing cleanly while keeping queue & metadata intact")
        if (player.playWhenReady || player.isPlaying) {
            shouldResumeAfterNetworkRecovery = true
        }
        retryJob?.cancel()
        retryJob = null
        retryCount = 0
        waitingForNetworkConnection.value = true
        pauseInternally()
        updateWidgetUI(false)
    }

    fun retryCurrentStream() {
        if (!playerInitialized.value || isServiceDestroyed) return
        if (castConnectionHandler?.isCasting?.value == true) return
        val idx = player.currentMediaItemIndex
        if (idx == C.INDEX_UNSET || idx !in 0 until player.mediaItemCount) return
        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId != null && !isLocalMediaId(mediaId)) {
            songUrlCache.keys.removeIf { it == mediaId || it.startsWith("$mediaId#") }
            forceNetworkResolveOnceMediaIds.add(mediaId)
        }
        waitingForNetworkConnection.value = false
        retryJob?.cancel()
        retryJob = null
        retryCount = 0
        mediaId?.let(::resetRetryCount)
        val currentPosition = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition.coerceAtLeast(0L)
        stopAndPrepareAt(idx, currentPosition, resumePlayback = true)
    }

    private fun triggerRetry(forceReResolve: Boolean = false) {
        waitingForNetworkConnection.value = false
        val jobToCancel = retryJob
        retryJob = null
        jobToCancel?.cancel()

        if (!playerInitialized.value || isServiceDestroyed) return
        if (player.currentMediaItem != null) {
            // Stop and seek before preparing on network recovery or active states so ExoPlayer
            // re-resolves the DataSource cleanly against the newly active network interface.
            if (forceReResolve || retryCount > 3 || player.playbackState != Player.STATE_IDLE) {
                Timber.tag(TAG).d("Refreshing stream source at current position (forceReResolve=$forceReResolve, retryCount=$retryCount)")
                val idx = player.currentMediaItemIndex
                if (idx == C.INDEX_UNSET || idx !in 0 until player.mediaItemCount) {
                    handleFinalFailure()
                    return
                }
                val currentPosition = player.currentPosition.coerceAtLeast(0L)
                cancelActiveCrossfade(restoreVolume = true)
                player.stop()
                player.seekTo(idx, currentPosition)
            }
            player.prepare()
            if (shouldResumeAfterNetworkRecovery && castConnectionHandler?.isCasting?.value != true) {
                if (requestAudioFocus()) {
                    player.play()
                }
            }
        }
    }

    private fun skipOnError() {
        /**
         * Auto skip to the next media item on error.
         *
         * When offline, scan ahead for the next locally available / downloaded / cached track
         * instead of giving up after 3 uncached online items.
         */
        if (!isNetworkConnected.value && !connectivityObserver.isCurrentlyConnected()) {
            val count = player.mediaItemCount
            if (count <= 0) {
                pauseWaitingForNetwork()
                return
            }
            val startIdx = player.nextMediaItemIndex
            if (startIdx == C.INDEX_UNSET || startIdx !in 0 until count) {
                pauseWaitingForNetwork()
                return
            }
            val currentIdx = player.currentMediaItemIndex
            val timeline = player.currentTimeline
            val repeatMode = player.repeatMode
            val navRepeatMode = QualityChangeCachePolicy.offlineNavigationRepeatMode(
                repeatMode = repeatMode,
                repeatModeOne = REPEAT_MODE_ONE,
                repeatModeOff = REPEAT_MODE_OFF,
            )
            val shuffleEnabled = player.shuffleModeEnabled
            val candidates = buildList {
                val visited = HashSet<Int>(count)
                if (currentIdx in 0 until count) visited.add(currentIdx)
                var idx = startIdx
                while (idx != C.INDEX_UNSET && idx in 0 until count && visited.add(idx)) {
                    add(idx to player.getMediaItemAt(idx).mediaId)
                    idx = timeline.getNextWindowIndex(idx, navRepeatMode, shuffleEnabled)
                }
            }
            if (candidates.isEmpty()) {
                pauseWaitingForNetwork()
                return
            }
            retryJob?.cancel()
            retryJob = scope.launch {
                val match = withContext(Dispatchers.IO) {
                    candidates.firstOrNull { (_, id) ->
                        isLocalMediaId(id) ||
                            runCatching {
                                val completed = downloadUtil.downloads.value[id]?.state == Download.STATE_COMPLETED ||
                                    downloadUtil.downloadManager.downloadIndex.getDownload(id)?.state == Download.STATE_COMPLETED
                                (completed && downloadCache.isCached(id, 0, 1)) ||
                                    findOfflinePlayablePlayerCacheKey(id, isDownloadCompleted = completed, position = 0L) != null
                            }.getOrDefault(false)
                    }
                }
                if (!playerInitialized.value || isServiceDestroyed) return@launch
                if (match != null) {
                    val (targetIdx, targetId) = match
                    if (targetIdx in 0 until player.mediaItemCount &&
                        player.getMediaItemAt(targetIdx).mediaId == targetId
                    ) {
                        consecutivePlaybackErr = 0
                        waitingForNetworkConnection.value = false
                        player.seekTo(targetIdx, C.TIME_UNSET)
                        player.prepare()
                        if (castConnectionHandler?.isCasting?.value != true) {
                            player.play()
                        }
                        return@launch
                    }
                }
                pauseWaitingForNetwork()
            }
            return
        }

        /**
         * To prevent a "runaway diesel engine" scenario, force the user to take action after
         * too many errors come up too quickly. Pause to show player "stopped" state
         */
        consecutivePlaybackErr += 2
        val nextWindowIndex = player.nextMediaItemIndex

        if (consecutivePlaybackErr <= MAX_CONSECUTIVE_ERR && nextWindowIndex != C.INDEX_UNSET) {
            player.seekTo(nextWindowIndex, C.TIME_UNSET)
            player.prepare()
            // Don't start local playback if casting
            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }

        player.pause()
        consecutivePlaybackErr = 0
    }

    private fun stopOnError() {
        player.pause()
        // Drop the foreground service so Media3 dismisses its notification
        // instead of leaving a stale "paused" one that reappears forever after
        // a swipe-away. Playback is dead here and has to be restarted anyway;
        // Media3 re-foregrounds automatically the next time audio starts.
        stopSelf()
        currentMediaMetadata.value = null
        updateWidgetUI(false)
    }

    private fun updateNotification() {
        mediaSession.setCustomLayout(
            listOf(
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            if (currentSong.value?.song?.liked ==
                                true
                            ) {
                                R.string.action_remove_like
                            } else {
                                R.string.action_like
                            },
                        ),
                    )
                    .setIconResId(if (currentSong.value?.song?.liked == true) R.drawable.ic_heart else R.drawable.ic_heart_outline)
                    .setSessionCommand(CommandToggleLike)
                    .setEnabled(currentSong.value != null)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            when (player.repeatMode) {
                                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                                else -> R.string.repeat_mode_off
                            },
                        ),
                    ).setIconResId(
                        when (player.repeatMode) {
                            REPEAT_MODE_OFF -> R.drawable.repeat
                            REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                            REPEAT_MODE_ALL -> R.drawable.repeat_on
                            else -> R.drawable.repeat
                        },
                    ).setSessionCommand(CommandToggleRepeatMode)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(getString(if (player.shuffleModeEnabled) R.string.action_shuffle_off else R.string.action_shuffle_on))
                    .setIconResId(if (player.shuffleModeEnabled) R.drawable.shuffle_on else R.drawable.shuffle)
                    .setSessionCommand(CommandToggleShuffle)
                    .build(),
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.start_radio))
                    .setIconResId(R.drawable.radio)
                    .setSessionCommand(CommandToggleStartRadio)
                    .setEnabled(currentSong.value != null)
                    .build(),
            ),
        )
    }

    private suspend fun recoverSong(
        mediaId: String,
        playbackData: YTPlayerUtils.PlaybackData? = null
    ) {
        if (isLocalMediaId(mediaId)) return
        if (!recoveredSongIds.add(mediaId) && playbackData == null) return
        try {
            val song = database.song(mediaId).first()
            val mediaMetadata = withContext(Dispatchers.Main) {
                player.findNextMediaItemById(mediaId)?.metadata
            } ?: run {
                recoveredSongIds.remove(mediaId)
                return
            }
            val duration = song?.song?.duration?.takeIf { it != -1 }
                ?: mediaMetadata.duration.takeIf { it != -1 }
                ?: (playbackData?.videoDetails ?: YTPlayerUtils.playerResponseForMetadata(mediaId)
                    .getOrNull()?.videoDetails)?.lengthSeconds?.toInt()
                ?: -1
            database.query {
                if (song == null) insert(mediaMetadata.copy(duration = duration))
                else {
                    val targetDuration = if (song.song.duration == -1) duration else song.song.duration
                    val targetIsVideo = mediaMetadata.isVideoSong
                    if (song.song.duration != targetDuration || song.song.isVideo != targetIsVideo) {
                        updateSongRecoveryInfo(mediaId, targetDuration, targetIsVideo)
                    }
                }
            }
            trimBoundedCollections()
            if (!database.hasRelatedSongs(mediaId)) {
                val relatedEndpoint =
                    YouTube.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint
                        ?: return
                val relatedPage = YouTube.related(relatedEndpoint).getOrNull() ?: return
                database.transaction {
                    relatedPage.songs
                        .map(SongItem::toMediaMetadata)
                        .onEach(::insert)
                        .map {
                            RelatedSongMap(
                                songId = mediaId,
                                relatedSongId = it.id
                            )
                        }
                        .forEach(::insert)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            recoveredSongIds.remove(mediaId)
            throw e
        } catch (e: Exception) {
            recoveredSongIds.remove(mediaId)
            Timber.tag(TAG).w(e, "recoverSong failed for $mediaId")
        }
    }

    fun playQueue(
        queue: Queue,
        playWhenReady: Boolean = true,
        initialMediaItemIndexOverride: Int? = null,
        initialPositionOverride: Long? = null,
        preserveShuffle: Boolean = false,
    ) {
        if (isServiceDestroyed) return
        if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + SupervisorJob()

        // Safety Check : Ensuring player is initilized
        if (!playerInitialized.value) {
            Timber.tag(TAG).w("playQueue called before player initialization, queuing request")
            playQueueJob?.cancel()
            playQueueJob = scope.launch {
                playerInitialized.first { it }
                if (!isServiceDestroyed) {
                    playQueue(queue, playWhenReady, initialMediaItemIndexOverride, initialPositionOverride, preserveShuffle)
                }
            }
            return
        }

        cancelActiveCrossfade(restoreVolume = true)
        cancelUpcomingPrefetch()
        djEngine.releaseProbe()
        retryJob?.cancel()
        retryJob = null
        shouldResumeAfterNetworkRecovery = false
        waitingForNetworkConnection.value = false
        startupQueueRestoreJob?.cancel()
        startupQueueRestoreJob = null
        playQueueJob?.cancel()
        currentQueue = queue
        queueTitle = null
        val persistShuffleAcrossQueues = dataStore.get(PersistentShuffleAcrossQueuesKey, false)
        if (!preserveShuffle && !persistShuffleAcrossQueues) {
            player.shuffleModeEnabled = false
        }
        // Reset original queue size when starting a new queue
        originalQueueSize = 0
        if (queue.preloadItem != null) {
            player.setMediaItem(queue.preloadItem!!.toMediaItem())
            player.prepare()
            player.playWhenReady = playWhenReady
        }
        playQueueJob = scope.launch(SilentHandler) {
            val initialStatus =
                withContext(Dispatchers.IO) {
                    queue.getInitialStatus()
                        .filterExplicit(dataStore.get(HideExplicitKey, false))
                        .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(DataSaverEnabledKey, false))
                }
            if (!isActive || isServiceDestroyed || currentQueue !== queue) return@launch
            if (queue.preloadItem != null && player.playbackState == STATE_IDLE) return@launch
            if (initialStatus.title != null) {
                queueTitle = initialStatus.title
            }
            if (initialStatus.items.isEmpty()) return@launch
            // Track original queue size for shuffle playlist first feature
            originalQueueSize = initialStatus.items.size
            val clampedIndex = (initialMediaItemIndexOverride ?: initialStatus.mediaItemIndex)
                .coerceIn(0, initialStatus.items.lastIndex)
            val targetPos = (initialPositionOverride ?: initialStatus.position).coerceAtLeast(0L)

            if (queue.preloadItem != null) {
                val preloadedId = if (player.mediaItemCount > 0) player.getMediaItemAt(0).mediaId else null
                val shouldResetWithOverride = player.mediaItemCount == 0 ||
                    (initialMediaItemIndexOverride != null &&
                        initialStatus.items.getOrNull(clampedIndex)?.mediaId != preloadedId)
                if (shouldResetWithOverride) {
                    val effectivePlay = playWhenReady || pendingPlayOnQueueRestore
                    pendingPlayOnQueueRestore = false
                    player.setMediaItems(
                        initialStatus.items,
                        clampedIndex,
                        targetPos,
                    )
                    player.prepare()
                    player.playWhenReady = effectivePlay
                    if (targetPos > 0L) {
                        djEngine.onTrackSeeked(player, targetPos, initialStatus.items[clampedIndex].mediaId)
                    }
                } else {
                    // Never throw away the user's tapped preloadItem if YouTube /next omitted it,
                    // returned a counterpart ID, or filters shifted indices.
                    val matchedIndex = if (initialStatus.items.getOrNull(clampedIndex)?.mediaId == preloadedId) {
                        clampedIndex
                    } else {
                        initialStatus.items.indexOfFirst { it.mediaId == preloadedId }
                    }
                    if (matchedIndex >= 0) {
                        if (queue.preloadItem?.title.isNullOrBlank()) {
                            player.replaceMediaItem(0, initialStatus.items[matchedIndex])
                        }
                        if (matchedIndex > 0) {
                            player.addMediaItems(0, initialStatus.items.subList(0, matchedIndex))
                        }
                        if (matchedIndex + 1 < initialStatus.items.size) {
                            player.addMediaItems(
                                initialStatus.items.subList(matchedIndex + 1, initialStatus.items.size)
                            )
                        }
                        originalQueueSize = player.mediaItemCount
                        if (targetPos > 0L) {
                            player.seekTo(matchedIndex, targetPos)
                            djEngine.onTrackSeeked(player, targetPos, initialStatus.items[matchedIndex].mediaId)
                        }
                    } else {
                        player.addMediaItems(initialStatus.items)
                        originalQueueSize = player.mediaItemCount
                        if (targetPos > 0L) {
                            player.seekTo(0, targetPos)
                            djEngine.onTrackSeeked(player, targetPos, preloadedId)
                        }
                    }
                    if (pendingPlayOnQueueRestore) {
                        pendingPlayOnQueueRestore = false
                        player.playWhenReady = true
                    }
                }
            } else {
                val effectivePlay = playWhenReady || pendingPlayOnQueueRestore
                pendingPlayOnQueueRestore = false
                player.setMediaItems(
                    initialStatus.items,
                    clampedIndex,
                    targetPos,
                )
                player.prepare()
                player.playWhenReady = effectivePlay
                if (targetPos > 0L) {
                    djEngine.onTrackSeeked(player, targetPos, initialStatus.items[clampedIndex].mediaId)
                }
            }

            // Rebuild shuffle order if shuffle is enabled
            if (player.shuffleModeEnabled) {
                val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
            }
        }
    }

    fun startRadioSeamlessly() {
        // Safety Check: Ensure Player is initilized
        if (!playerInitialized.value) {
            Timber.tag(TAG).w("startRadioSeamlessly called before player initialization")
            return
        }

        val currentMediaMetadata = player.currentMetadata ?: return

        val currentIndex = player.currentMediaItemIndex
        val currentMediaId = currentMediaMetadata.id
        if (isLocalMediaId(currentMediaId)) return

        scope.launch(SilentHandler) {
            // Use simple videoId to let YouTube personalize recommendations
            val radioQueue = YouTubeQueue(
                endpoint = WatchEndpoint(
                    videoId = currentMediaId
                )
            )

            try {
                val initialStatus = withContext(Dispatchers.IO) {
                    radioQueue.getInitialStatus()
                        .filterExplicit(dataStore.get(HideExplicitKey, false))
                        .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(DataSaverEnabledKey, false))
                }

                if (initialStatus.title != null) {
                    queueTitle = initialStatus.title
                }

                // Filter radio items to exclude current media item
                val radioItems = initialStatus.items.filter { item ->
                    item.mediaId != currentMediaId
                }

                if (radioItems.isNotEmpty()) {
                    val itemCount = player.mediaItemCount

                    if (itemCount > currentIndex + 1) {
                        player.removeMediaItems(currentIndex + 1, itemCount)
                    }

                    player.addMediaItems(currentIndex + 1, radioItems)
                    if (player.shuffleModeEnabled) {
                        val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                    }
                }

                currentQueue = radioQueue
            } catch (e: Exception) {
                // Fallback: try with related endpoint
                try {
                    val nextResult = withContext(Dispatchers.IO) {
                        YouTube.next(WatchEndpoint(videoId = currentMediaId)).getOrNull()
                    }
                    nextResult?.relatedEndpoint?.let { relatedEndpoint ->
                        val relatedPage = withContext(Dispatchers.IO) {
                            YouTube.related(relatedEndpoint).getOrNull()
                        }
                        relatedPage?.songs?.let { songs ->
                            val radioItems = songs
                                .filter { it.id != currentMediaId }
                                .map { it.toMediaItem() }
                                .filterExplicit(dataStore.get(HideExplicitKey, false))
                                .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(DataSaverEnabledKey, false))

                            if (radioItems.isNotEmpty()) {
                                val itemCount = player.mediaItemCount
                                if (itemCount > currentIndex + 1) {
                                    player.removeMediaItems(currentIndex + 1, itemCount)
                                }
                                player.addMediaItems(currentIndex + 1, radioItems)
                                if (player.shuffleModeEnabled) {
                                    val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                                    applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Silent fail
                }
            }
        }
    }

    fun getAutomixAlbum(albumId: String) {
        scope.launch(SilentHandler) {
            YouTube
                .album(albumId)
                .onSuccess {
                    getAutomix(it.album.playlistId)
                }
        }
    }

    fun getAutomix(playlistId: String) {
        if (dataStore.get(SimilarContent, true) &&
            !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) && player.repeatMode == REPEAT_MODE_ALL)) {
            scope.launch(SilentHandler) {
                try {
                    // Try primary method
                    YouTube.next(WatchEndpoint(playlistId = playlistId))
                        .onSuccess { firstResult ->
                            YouTube.next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
                                .onSuccess { secondResult ->
                                    automixItems.value = secondResult.items.map { song ->
                                        song.toMediaItem()
                                    }
                                }
                                .onFailure {
                                    // Fallback: use first result items
                                    if (firstResult.items.isNotEmpty()) {
                                        automixItems.value = firstResult.items.map { song ->
                                            song.toMediaItem()
                                        }
                                    }
                                }
                        }
                        .onFailure {
                            // Fallback: try with radio format
                            val currentSong = player.currentMetadata
                            if (currentSong != null && !isLocalMediaId(currentSong.id)) {
                                // Use simple videoId for better personalized recommendations
                                YouTube.next(WatchEndpoint(
                                    videoId = currentSong.id
                                )).onSuccess { radioResult ->
                                    val filteredItems = radioResult.items
                                        .filter { it.id != currentSong.id }
                                        .map { it.toMediaItem() }
                                    if (filteredItems.isNotEmpty()) {
                                        automixItems.value = filteredItems
                                    }
                                }.onFailure {
                                    // Final fallback: try related endpoint
                                    YouTube.next(WatchEndpoint(videoId = currentSong.id)).getOrNull()?.relatedEndpoint?.let { relatedEndpoint ->
                                        YouTube.related(relatedEndpoint).onSuccess { relatedPage ->
                                            val relatedItems = relatedPage.songs
                                                .filter { it.id != currentSong.id }
                                                .map { it.toMediaItem() }
                                            if (relatedItems.isNotEmpty()) {
                                                automixItems.value = relatedItems

                                            }
                                        }
                                    }
                                }
                            }
                        }
                } catch (_: Exception) {
                    // Silent fail
                }
            }
        }
    }

    fun addToQueueAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        addToQueue(listOf(item))
    }

    fun playNextAutomix(
        item: MediaItem,
        position: Int,
    ) {
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        playNext(listOf(item))
    }

    fun clearAutomix() {
        automixItems.value = emptyList()
    }

    fun dismissPlaybackSession() {
        clearAutomix()
        cancelUpcomingPrefetch()
        if (!playerInitialized.value || isServiceDestroyed) return
        cancelActiveCrossfade(restoreVolume = true)
        player.stop()
        player.clearMediaItems()
    }

    private fun cancelUpcomingPrefetch() {
        prefetchJob?.cancel()
        prefetchJob = null
    }

    private fun scheduleUpcomingPrefetch() {
        cancelUpcomingPrefetch()
        if (!playerInitialized.value || isServiceDestroyed) return
        if (!player.playWhenReady || player.playbackState != Player.STATE_READY) return
        val activeAtSchedule = player.currentMediaItem?.mediaId ?: return

        prefetchJob = scope.launch {
            delay(1500L)
            if (!isActive || !playerInitialized.value || isServiceDestroyed) return@launch
            if (!player.playWhenReady || player.playbackState != Player.STATE_READY) return@launch
            val currentId = player.currentMediaItem?.mediaId ?: return@launch
            if (currentId != activeAtSchedule) return@launch

            val nextIndex = player.nextMediaItemIndex
            if (nextIndex == C.INDEX_UNSET || nextIndex !in 0 until player.mediaItemCount) return@launch
            val nextItem = player.getMediaItemAt(nextIndex)
            val nextId = nextItem.mediaId
            val nextMeta = nextItem.metadata
            val repeatMode = player.repeatMode
            val durationMs = player.duration
            val positionMs = player.currentPosition
            val sleepStopping = UpcomingPrefetchPolicy.isSleepTimerStoppingBeforeTrackEnd(
                isTimerActive = ::sleepTimer.isInitialized && sleepTimer.isActive,
                pauseWhenSongEnd = ::sleepTimer.isInitialized && sleepTimer.pauseWhenSongEnd,
                remainingTimerMs = if (::sleepTimer.isInitialized) sleepTimer.remainingTimeMs() else 0L,
                trackDurationMs = durationMs,
                trackPositionMs = positionMs,
            )
            val isGuest = ::listenTogetherManager.isInitialized &&
                listenTogetherManager.isInRoom &&
                (!listenTogetherManager.isHost || !listenTogetherManager.canControl.value)
            val isCastingNow = castConnectionHandler?.isCasting?.value == true
            val isDjBusy = djEngine.currentProbeMediaId() == nextId ||
                secondaryPlayer?.currentMediaItem?.mediaId == nextId

            val resolved = withContext(Dispatchers.IO) {
                val dataSaverOn = dataStore.get(DataSaverEnabledKey, false)
                val forceSelectedQuality = dataStore.get(ForceSelectedQualityKey, false)
                val losslessOn = !forceSelectedQuality && dataStore.get(EnableTidalStreamingKey, false)
                val tidalQualityPref = dataStore.get(TidalQualityKey).orEmpty()
                val tidalUrlPref = dataStore.get(TidalInstanceUrlKey).orEmpty()
                val qualitySnapshot = if (dataSaverOn) {
                    AudioQuality.LOW
                } else {
                    dataStore.get(AudioQualityKey)?.let { value ->
                        AudioQuality.entries.find { it.name == value }
                    } ?: AudioQuality.AUTO
                }
                val ipSnapshot = dataStore.get(IpVersionKey)?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO
                val isMetered = runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
                val isOnline = isNetworkConnected.value
                val isNextLocal = isLocalMediaId(nextId)
                val nextDlState = if (isNextLocal) {
                    null
                } else {
                    downloadUtil.downloads.value[nextId]?.state
                        ?: if (!downloadUtil.downloadsLoaded.isCompleted) {
                            runCatching {
                                downloadUtil.downloadManager.downloadIndex.getDownload(nextId)?.state
                            }.getOrNull()
                        } else {
                            null
                        }
                }
                val isNextDownloadActiveOrCompleted = !isNextLocal && (
                    nextDlState == Download.STATE_DOWNLOADING ||
                        nextDlState == Download.STATE_QUEUED ||
                        nextDlState == Download.STATE_RESTARTING ||
                        (nextDlState == Download.STATE_COMPLETED &&
                            runCatching { downloadCache.isCached(nextId, 0, 1) }.getOrDefault(false))
                    )
                val forceStandard = forceStandardAudioMediaIds.contains(nextId) ||
                    tidalFallbackToStandardMediaIds.contains(nextId)
                val effKey = QualityChangeCachePolicy.resolveStreamCacheKey(
                    mediaId = nextId,
                    isDownloadCompleted = false,
                    isOnlineOverride = false,
                    losslessOn = losslessOn,
                    forceStandard = forceStandard,
                    audioQualityName = qualitySnapshot.name,
                    bypassDownloadCache = true,
                )
                val existingPlayerCacheKeys = runCatching {
                    playerCache.keys.filter { it.startsWith("$nextId#") }
                }.getOrDefault(emptyList())
                val hasDownloadEntry = nextDlState != null ||
                    runCatching { downloadCache.getCachedBytes(nextId, 0L, Long.MAX_VALUE) > 0L }.getOrDefault(false)
                val isAlreadyCachedInPlayer = !isNextLocal && QualityChangeCachePolicy.findPlayableCacheKey(
                    mediaId = nextId,
                    preferredKey = effKey,
                    position = 0L,
                    requestedLength = C.LENGTH_UNSET.toLong(),
                    chunkLength = CHUNK_LENGTH,
                    isOnline = true,
                    allowLegacyPlainKey = !hasDownloadEntry,
                    extraExistingKeys = existingPlayerCacheKeys,
                    contentLengthForKey = { key ->
                        ContentMetadata.getContentLength(playerCache.getContentMetadata(key))
                    },
                    isCachedAt = { key, pos, len ->
                        playerCache.isCached(key, pos, len)
                    },
                ) != null
                val nowMs = System.currentTimeMillis()
                val hasValidCachedUrl = isAlreadyCachedInPlayer || songUrlCache.entries.any { (k, v) ->
                    (k == effKey || k.startsWith("${effKey}_")) && v.expiresAtMs > nowMs + 60_000L
                }

                if (!UpcomingPrefetchPolicy.shouldPrefetch(
                        currentMediaId = currentId,
                        nextMediaId = nextId,
                        repeatMode = repeatMode,
                        isOnline = isOnline,
                        isMetered = isMetered,
                        dataSaverOn = dataSaverOn,
                        isNextLocal = isNextLocal,
                        isNextDownloadCompleted = isNextDownloadActiveOrCompleted,
                        hasValidCachedUrl = hasValidCachedUrl,
                        isSleepTimerStoppingBeforeEnd = sleepStopping,
                        isListenTogetherGuest = isGuest,
                        isCasting = isCastingNow,
                        isProbedOrPreloadedByDj = isDjBusy,
                    )
                ) {
                    return@withContext null
                }

                val snapshotBefore = UpcomingPrefetchPolicy.PrefetchSnapshot(
                    networkGeneration = connectivityObserver.networkGeneration.value,
                    ipVersion = ipSnapshot,
                    audioQuality = qualitySnapshot,
                    dataSaverOn = dataSaverOn,
                    losslessOn = losslessOn,
                    tidalQuality = tidalQualityPref,
                    tidalInstanceUrl = tidalUrlPref,
                )

                val dbSong = if (nextMeta == null) runCatching { database.song(nextId).first() }.getOrNull() else null
                val knownTitle = nextMeta?.title ?: dbSong?.song?.title
                val knownArtist = nextMeta?.artists?.joinToString(", ") { it.name }
                    ?: dbSong?.artists?.joinToString(", ") { it.name }
                val knownDuration = nextMeta?.duration ?: dbSong?.song?.duration
                val knownAlbum = nextMeta?.album?.title ?: dbSong?.album?.title

                val playback = withTimeoutOrNull(20_000L) {
                    YTPlayerUtils.playerResponseForPlayback(
                        nextId,
                        audioQuality = snapshotBefore.audioQuality,
                        connectivityManager = connectivityManager,
                        context = this@MusicService,
                        forceStandardAudio = forceStandard,
                        knownTitle = knownTitle,
                        knownArtist = knownArtist,
                        knownDuration = knownDuration,
                        knownAlbum = knownAlbum,
                    ).getOrNull()
                } ?: return@withContext null

                val dataSaverAfter = dataStore.get(DataSaverEnabledKey, false)
                val qualityAfter = if (dataSaverAfter) {
                    AudioQuality.LOW
                } else {
                    dataStore.get(AudioQualityKey)?.let { value ->
                        AudioQuality.entries.find { it.name == value }
                    } ?: AudioQuality.AUTO
                }
                val snapshotAfter = UpcomingPrefetchPolicy.PrefetchSnapshot(
                    networkGeneration = connectivityObserver.networkGeneration.value,
                    ipVersion = dataStore.get(IpVersionKey)?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO,
                    audioQuality = qualityAfter,
                    dataSaverOn = dataSaverAfter,
                    losslessOn = !dataStore.get(ForceSelectedQualityKey, false) &&
                        dataStore.get(EnableTidalStreamingKey, false),
                    tidalQuality = dataStore.get(TidalQualityKey).orEmpty(),
                    tidalInstanceUrl = dataStore.get(TidalInstanceUrlKey).orEmpty(),
                )
                if (!isActive || isServiceDestroyed ||
                    !UpcomingPrefetchPolicy.isSnapshotStillValid(snapshotBefore, snapshotAfter)
                ) {
                    return@withContext null
                }

                val dlStateAfter = downloadUtil.downloads.value[nextId]?.state
                    ?: if (!downloadUtil.downloadsLoaded.isCompleted) {
                        runCatching {
                            downloadUtil.downloadManager.downloadIndex.getDownload(nextId)?.state
                        }.getOrNull()
                    } else {
                        null
                    }
                val shouldSkipFormatOverwrite = dlStateAfter == Download.STATE_COMPLETED ||
                    dlStateAfter == Download.STATE_DOWNLOADING ||
                    dlStateAfter == Download.STATE_QUEUED ||
                    dlStateAfter == Download.STATE_RESTARTING
                val format = playback.format
                if (!shouldSkipFormatOverwrite) {
                    val newMimeType = format.mimeType.split(";")[0]
                    val newCodecs = format.mimeType.split("codecs=").getOrNull(1)?.removeSurrounding("\"") ?: "mp3"
                    val loudnessDb = playback.audioConfig?.loudnessDb
                    val perceptualLoudnessDb = playback.audioConfig?.perceptualLoudnessDb
                    try {
                        val existingFormat = database.getFormatBlocking(nextId)
                        val inheritedContentLength = if (existingFormat != null &&
                            existingFormat.itag == format.itag &&
                            existingFormat.mimeType == newMimeType
                        ) {
                            existingFormat.contentLength
                        } else {
                            0L
                        }
                        database.upsert(
                            FormatEntity(
                                id = nextId,
                                itag = format.itag,
                                mimeType = newMimeType,
                                codecs = newCodecs,
                                bitrate = format.bitrate,
                                sampleRate = format.audioSampleRate,
                                contentLength = format.contentLength ?: inheritedContentLength,
                                loudnessDb = loudnessDb ?: existingFormat?.loudnessDb,
                                perceptualLoudnessDb = perceptualLoudnessDb ?: existingFormat?.perceptualLoudnessDb,
                                playbackUrl = playback.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                                    ?: existingFormat?.playbackUrl,
                            )
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag(TAG).w(e, "Prefetch FormatEntity upsert failed for $nextId")
                    }
                }
                Triple(playback, snapshotBefore, format)
            } ?: return@launch

            // Commit to songUrlCache and tidalFallbackToStandardMediaIds on Main thread so it is
            // serialized with all Main-thread cancelUpcomingPrefetch() / songUrlCache.clear() calls.
            if (!isActive || isServiceDestroyed || !playerInitialized.value) return@launch
            val (playback, snapshotBefore, format) = resolved
            if (connectivityObserver.networkGeneration.value != snapshotBefore.networkGeneration ||
                ipVersion != snapshotBefore.ipVersion ||
                audioQuality != snapshotBefore.audioQuality
            ) {
                return@launch
            }
            if (playback.isTidalStream) {
                tidalFallbackToStandardMediaIds.remove(nextId)
            } else if (snapshotBefore.losslessOn) {
                tidalFallbackToStandardMediaIds.add(nextId)
            }
            val formatDiscriminator = QualityChangeCachePolicy.buildFormatDiscriminator(format.mimeType, format.itag)
            val actualKey = QualityChangeCachePolicy.resolveActualStreamCacheKey(
                mediaId = nextId,
                isDownloadCompleted = false,
                isOnlineOverride = false,
                isTidalStream = playback.isTidalStream,
                audioQualityName = snapshotBefore.audioQuality.name,
                formatDiscriminator = formatDiscriminator,
                bypassDownloadCache = true,
            )
            songUrlCache[actualKey] = CachedStreamUrl(
                url = playback.streamUrl,
                userAgent = playback.clientUserAgent,
                expiresAtMs = System.currentTimeMillis() + (playback.streamExpiresInSeconds * 1000L),
                isTidalStream = playback.isTidalStream,
                bitrate = format.bitrate,
            )
            trimBoundedCollections()
            Timber.tag(TAG).d("Prefetched upcoming stream URL for $nextId (key=$actualKey, tidal=${playback.isTidalStream})")
        }
    }

    fun playNext(items: List<MediaItem>) {
        // If queue is empty or player is idle, play immediately instead
        if (player.mediaItemCount == 0 || player.playbackState == STATE_IDLE) {
            cancelActiveCrossfade(restoreVolume = true)
            player.setMediaItems(items)
            player.prepare()
            // Don't start local playback if casting
            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }

        // Remove duplicates if enabled
        if (dataStore.get(PreventDuplicateTracksInQueueKey, false)) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            // Remove from highest index to lowest to maintain index stability
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        val insertIndex = player.currentMediaItemIndex + 1
        val shuffleEnabled = player.shuffleModeEnabled

        // Insert items immediately after the current item in the window/index space
        player.addMediaItems(insertIndex, items)
        player.prepare()

        if (shuffleEnabled) {
            // Rebuild shuffle order so that newly inserted items are played next
            val timeline = player.currentTimeline
            if (!timeline.isEmpty) {
                val size = timeline.windowCount
                val currentIndex = player.currentMediaItemIndex

                // Newly inserted indices are a contiguous range [insertIndex, insertIndex + items.size)
                val newIndices = (insertIndex until (insertIndex + items.size)).toSet()

                // Collect existing shuffle traversal order excluding current index
                val orderAfter = mutableListOf<Int>()
                var idx = currentIndex
                while (true) {
                    idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, /*shuffleModeEnabled=*/true)
                    if (idx == C.INDEX_UNSET) break
                    if (idx != currentIndex) orderAfter.add(idx)
                }

                val prevList = mutableListOf<Int>()
                var pIdx = currentIndex
                while (true) {
                    pIdx = timeline.getPreviousWindowIndex(pIdx, Player.REPEAT_MODE_OFF, /*shuffleModeEnabled=*/true)
                    if (pIdx == C.INDEX_UNSET) break
                    if (pIdx != currentIndex) prevList.add(pIdx)
                }
                prevList.reverse() // preserve original forward order

                val existingOrder = (prevList + orderAfter).filter { it != currentIndex && it !in newIndices }

                // Build new shuffle order: current -> newly inserted (in insertion order) -> rest
                val nextBlock = (insertIndex until (insertIndex + items.size)).toList()
                val finalOrder = IntArray(size)
                // Tracks which window indices have already been placed, so the
                // safety-net fill below is an O(1) lookup per slot instead of an
                // O(n) IntArray.contains scan â€” O(n^2) on a large queue otherwise.
                val placed = BooleanArray(size)
                var pos = 0
                finalOrder[pos++] = currentIndex
                placed[currentIndex] = true
                nextBlock.forEach { if (it in 0 until size) { finalOrder[pos++] = it; placed[it] = true } }
                existingOrder.forEach { if (pos < size) { finalOrder[pos++] = it; placed[it] = true } }

                // Fill any missing indices (safety) to ensure a full permutation
                if (pos < size) {
                    for (i in 0 until size) {
                        if (!placed[i]) {
                            finalOrder[pos++] = i
                            if (pos == size) break
                        }
                    }
                }

                player.setShuffleOrder(DefaultShuffleOrder(finalOrder, System.currentTimeMillis()))
            }
        }
        if (!isCrossfading && player.isPlaying) {
            scheduleCrossfade()
        }
    }

    fun addToQueue(items: List<MediaItem>) {
        // Remove duplicates if enabled
        if (dataStore.get(PreventDuplicateTracksInQueueKey, false)) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            // Remove from highest index to lowest to maintain index stability
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        player.addMediaItems(items)
        if (player.shuffleModeEnabled) {
            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
        }
        player.prepare()
    }

    private suspend fun liveCurrentSong(): com.convx.music.db.entities.Song? {
        val (mediaId, metadata) = withContext(Dispatchers.Main) {
            if (!playerInitialized.value || isServiceDestroyed) null to null
            else player.currentMediaItem?.mediaId to player.currentMetadata
        }
        if (mediaId.isNullOrBlank()) return null
        val isLocal = isLocalMediaId(mediaId)
        return withContext(Dispatchers.IO) {
            database.getSongByIdBlocking(mediaId) ?: run {
                if (metadata != null) {
                    try {
                        database.insert(metadata) { it.copy(isLocal = isLocal) }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag(TAG).w(e, "Failed to insert liveCurrentSong metadata for $mediaId")
                    }
                    database.getSongByIdBlocking(mediaId)
                } else {
                    null
                }
            }
        }
    }

    private val songToggleMutex = kotlinx.coroutines.sync.Mutex()

    fun toggleLibrary() {
        scope.launch {
            var feedbackTokenToSend: String? = null
            songToggleMutex.withLock {
                val songToToggle = liveCurrentSong() ?: return@withLock
                val canSyncYouTube = !isLocalMediaId(songToToggle.id) && !songToToggle.song.isLocal
                val isInLibrary = songToToggle.song.inLibrary != null
                val token = if (canSyncYouTube) {
                    if (isInLibrary) songToToggle.song.libraryRemoveToken else songToToggle.song.libraryAddToken
                } else {
                    null
                }
                feedbackTokenToSend = token

                // Update local database synchronously on IO under mutex so rapid taps never race
                withContext(Dispatchers.IO) {
                    database.update(songToToggle.song.toggleLibrary(syncToYouTube = canSyncYouTube && token == null))
                }
                if (playerInitialized.value && !isServiceDestroyed) {
                    currentMediaMetadata.value = player.currentMetadata
                }
            }
            // Send YouTube feedback outside the mutex so network latency never blocks subsequent taps
            feedbackTokenToSend?.let { token ->
                withContext(Dispatchers.IO) {
                    runCatching { YouTube.feedback(listOf(token)) }
                }
            }
        }
    }

    fun toggleLike() {
        scope.launch {
            var songToSync: SongEntity? = null
            songToggleMutex.withLock {
                val songToToggle = liveCurrentSong() ?: return@withLock
                val canSyncYouTube = !isLocalMediaId(songToToggle.id) && !songToToggle.song.isLocal
                val toggled = songToToggle.song.localToggleLike()
                val song = if (toggled.liked && toggled.inLibrary == null) {
                    toggled.copy(inLibrary = LocalDateTime.now())
                } else {
                    toggled
                }
                withContext(Dispatchers.IO) {
                    database.update(song)
                }
                if (canSyncYouTube) {
                    songToSync = song
                }
                if (playerInitialized.value && !isServiceDestroyed) {
                    currentMediaMetadata.value = player.currentMetadata
                }
            }
            songToSync?.let { song ->
                withContext(Dispatchers.IO) {
                    syncUtils.likeSong(song)
                }
            }
        }
    }

    fun toggleStartRadio() {
        startRadioSeamlessly()
    }

    private fun setupLoudnessEnhancer() {
        loudnessEnhancerJob?.cancel()
        loudnessEnhancerJob = scope.launch {
            try {
                val normalizeAudio = withContext(Dispatchers.IO) {
                    dataStore.data.map { it[AudioNormalizationKey] ?: true }.first()
                }
                if (!normalizeAudio) {
                    releaseLoudnessEnhancer()
                    Timber.tag(TAG).d("setupLoudnessEnhancer: normalization disabled")
                    return@launch
                }

                val currentMediaId = player.currentMediaItem?.mediaId ?: return@launch
                val format = withContext(Dispatchers.IO) {
                    database.format(currentMediaId).first()
                }
                if (!isActive || player.currentMediaItem?.mediaId != currentMediaId) return@launch

                Timber.tag(TAG).d("Format loudnessDb: ${format?.loudnessDb}, perceptualLoudnessDb: ${format?.perceptualLoudnessDb}")
                val loudness = format?.loudnessDb ?: format?.perceptualLoudnessDb
                val clampedGain = loudness?.let { ((-it.toFloat()) * 100).toInt().coerceIn(MIN_GAIN_MB, MAX_GAIN_MB) }

                val liveSessionId = player.audioSessionId
                if (loudnessEnhancer != null && loudnessEnhancerSessionId != liveSessionId) {
                    releaseLoudnessEnhancerInternal()
                }
                if (liveSessionId == C.AUDIO_SESSION_ID_UNSET || liveSessionId <= 0) {
                    // Session not ready yet: apply linear attenuation fallback immediately for negative gain
                    // so the track never blasts loud before onAudioSessionIdChanged fires.
                    linearNormalizationGain = if (clampedGain != null && clampedGain < 0) {
                        Math.pow(10.0, clampedGain / 2000.0).toFloat().coerceIn(0.15f, 1.0f)
                    } else {
                        1.0f
                    }
                    applyLiveVolumes()
                    Timber.tag(TAG).w("setupLoudnessEnhancer: invalid audioSessionId ($liveSessionId), using linear fallback gain=$linearNormalizationGain")
                    return@launch
                }

                if (clampedGain == null || clampedGain == 0) {
                    linearNormalizationGain = 1.0f
                    runCatching { loudnessEnhancer?.enabled = false }
                    applyLiveVolumes()
                    Timber.tag(TAG).d("Normalization neutral or unavailable; keeping LoudnessEnhancer disabled to preserve direct audio path")
                    return@launch
                }

                if (loudnessEnhancer == null) {
                    try {
                        loudnessEnhancer = LoudnessEnhancer(liveSessionId)
                        loudnessEnhancerSessionId = liveSessionId
                        Timber.tag(TAG).d("LoudnessEnhancer created for sessionId=$liveSessionId")
                    } catch (e: Exception) {
                        reportException(e)
                        loudnessEnhancer = null
                        loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
                        linearNormalizationGain = if (clampedGain < 0) {
                            Math.pow(10.0, clampedGain / 2000.0).toFloat().coerceIn(0.15f, 1.0f)
                        } else {
                            1.0f
                        }
                        applyLiveVolumes()
                        return@launch
                    }
                }

                try {
                    loudnessEnhancer?.setTargetGain(clampedGain)
                    loudnessEnhancer?.enabled = true
                    linearNormalizationGain = 1.0f
                    applyLiveVolumes()
                    Timber.tag(TAG).i("LoudnessEnhancer gain applied: $clampedGain mB")
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to apply loudness enhancement")
                    reportException(e)
                    releaseLoudnessEnhancerInternal()
                    linearNormalizationGain = if (clampedGain < 0) {
                        Math.pow(10.0, clampedGain / 2000.0).toFloat().coerceIn(0.15f, 1.0f)
                    } else {
                        1.0f
                    }
                    applyLiveVolumes()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                releaseLoudnessEnhancerInternal()
            }
        }
    }

    private fun releaseLoudnessEnhancer() {
        loudnessEnhancerJob?.cancel()
        loudnessEnhancerJob = null
        releaseLoudnessEnhancerInternal()
        releaseFadingLoudnessEnhancer()
        linearNormalizationGain = 1.0f
        applyLiveVolumes()
    }

    private fun releaseLoudnessEnhancerInternal() {
        try {
            loudnessEnhancer?.release()
            Timber.tag(TAG).d("LoudnessEnhancer released")
        } catch (e: Exception) {
            reportException(e)
            Timber.tag(TAG).e(e, "Error releasing LoudnessEnhancer: ${e.message}")
        } finally {
            loudnessEnhancer = null
            loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
        }
    }

    private fun releaseFadingLoudnessEnhancer() {
        try {
            fadingLoudnessEnhancer?.release()
        } catch (e: Exception) {
            reportException(e)
            Timber.tag(TAG).e(e, "Error releasing fading LoudnessEnhancer: ${e.message}")
        } finally {
            fadingLoudnessEnhancer = null
            fadingLoudnessSessionId = C.AUDIO_SESSION_ID_UNSET
            fadingLinearNormalizationGain = 1.0f
        }
    }

    private fun openAudioEffectSession() {
        val currentSessionId = player.audioSessionId
        if (currentSessionId == C.AUDIO_SESSION_ID_UNSET || currentSessionId <= 0) return
        if (isAudioEffectSessionOpened && openedAudioEffectSessionId == currentSessionId) return
        if (isAudioEffectSessionOpened && openedAudioEffectSessionId != C.AUDIO_SESSION_ID_UNSET) {
            sendBroadcast(
                Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, openedAudioEffectSessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                },
            )
        }
        isAudioEffectSessionOpened = true
        openedAudioEffectSessionId = currentSessionId
        setupLoudnessEnhancer()
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, currentSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        super.onAudioSessionIdChanged(audioSessionId)
        if (!playerInitialized.value || isServiceDestroyed) return
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
            closeAudioEffectSession()
            return
        }
        val isBufferingOrReady =
            player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
        if (isBufferingOrReady && player.playWhenReady) {
            openAudioEffectSession()
        } else {
            setupLoudnessEnhancer()
        }
    }

    private fun closeAudioEffectSession() {
        if (!isAudioEffectSessionOpened) return
        val sessionToClose = if (openedAudioEffectSessionId != C.AUDIO_SESSION_ID_UNSET) openedAudioEffectSessionId else player.audioSessionId
        isAudioEffectSessionOpened = false
        openedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
        releaseLoudnessEnhancer()
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionToClose)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            },
        )
    }

    private var previousMediaItemIndex = C.INDEX_UNSET

    private fun handleTrackTransitionSideEffects(
        mediaItem: MediaItem?,
        reason: Int,
        isCrossfadeSwap: Boolean,
    ) {
        cancelUpcomingPrefetch()
        val wasTempoGliding = isTempoGliding || tempoGlideJob?.isActive == true
        tempoGlideJob?.cancel()
        tempoGlideJob = null
        isTempoGliding = false
        if (!isCrossfadeSwap && wasTempoGliding && playerInitialized.value && !isServiceDestroyed) {
            runCatching { player.playbackParameters = userPlaybackParameters }
        }
        val transitionMediaId = mediaItem?.mediaId
        val previousActiveSongId = activeSongId
        onlineQualityOverrideMediaIds.retainAll { it == transitionMediaId }
        offlineCacheFallbackAttemptedMediaIds.retainAll { it == transitionMediaId }
        forceNetworkResolveOnceMediaIds.retainAll { it == transitionMediaId }
        bypassCacheForQualityChange.keys.retainAll { it == transitionMediaId }
        forcedOfflineFallbackKeyByMediaId.keys.retainAll { it == transitionMediaId }
        val protectedIds = liveProtectedMediaIds()
        activeStreamNamespaceByMediaId.keys.retainAll { it in protectedIds }
        forceStandardAudioMediaIds.retainAll { it in protectedIds }
        losslessStallCount.keys.retainAll { it in protectedIds }
        tidalFallbackToStandardMediaIds.retainAll { it in protectedIds }
        flushActiveSongHistory()
        activeSongId = mediaItem?.mediaId
        val releaseDisabledPreviousSong = isSongCacheDisabled &&
            previousActiveSongId != null &&
            previousActiveSongId != transitionMediaId &&
            previousActiveSongId == protectedDisabledCacheMediaId
        if (releaseDisabledPreviousSong) {
            protectedDisabledCacheMediaId = null
        }
        syncEvictorProtectedMediaIds()
        if (releaseDisabledPreviousSong && previousActiveSongId != null) {
            val gen = cachePolicyGeneration.get()
            cachePolicyScope.launch {
                if (cachePolicyGeneration.get() != gen || !isSongCacheDisabled || currentMaxSongCacheBytes != 0L) return@launch
                if (activeSongId != previousActiveSongId) {
                    val existingExtra = runCatching {
                        playerCache.keys.filter { it.startsWith("$previousActiveSongId#") }
                    }.getOrDefault(emptyList())
                    QualityChangeCachePolicy.resolveCandidateCacheKeys(
                        previousActiveSongId,
                        "$previousActiveSongId#stream_HIGH",
                        extraExistingKeys = existingExtra,
                    ).forEach { key ->
                        if (cachePolicyGeneration.get() != gen || !isSongCacheDisabled || currentMaxSongCacheBytes != 0L) {
                            return@launch
                        }
                        if (!playerCacheEvictor.isKeyProtected(key)) {
                            runCatching { playerCache.removeResource(key) }
                        }
                    }
                }
                if (cachePolicyGeneration.get() == gen && isSongCacheDisabled && currentMaxSongCacheBytes == 0L) {
                    playerCacheEvictor.updateMaxBytes(playerCache, 0L)
                }
            }
        } else if (isSongCacheDisabled) {
            val gen = cachePolicyGeneration.get()
            cachePolicyScope.launch {
                if (cachePolicyGeneration.get() == gen && isSongCacheDisabled && currentMaxSongCacheBytes == 0L) {
                    playerCacheEvictor.updateMaxBytes(playerCache, 0L)
                }
            }
        }
        syncAudioOffloadState()
        trimBoundedCollections()
        activeSongPlayStartTimeMs = if (player.isPlaying) System.currentTimeMillis() else 0L
        activeSongAccumulatedPlayTimeMs = 0L
        activeSongRecorded = false
        activeSongDurationMs = player.duration.coerceAtLeast(0L)
        if (player.isPlaying) {
            startWidgetUpdates()
        }

        previousMediaItemIndex = player.currentMediaItemIndex

        playerStallWatchdogs[player]?.let { watchdog ->
            watchdog.armed = mediaItem?.mediaId?.let { losslessStreamMediaIds.contains(it) } == true
            watchdog.resetForNewTrack()
        }
        if (isCrossfadeSwap) {
            djEngine.onCrossfadeSwapped(player, mediaItem?.mediaId)
            currentMediaMetadata.value = player.currentMetadata
            preferredDeviceId?.let { setPreferredAudioDevice(it) }
            val preSession = player.audioSessionId
            openAudioEffectSession()
            // Avoid double setupLoudnessEnhancer() when openAudioEffectSession() already launched it.
            if (preSession == C.AUDIO_SESSION_ID_UNSET || preSession <= 0) {
                setupLoudnessEnhancer()
            }
        } else {
            djEngine.releaseProbe()
            djEngine.onTrackChanged(player, mediaItem?.mediaId)
            setupLoudnessEnhancer()
        }

        lastPlaybackSpeed = -1.0f // force update song

        discordUpdateJob?.cancel()

        scrobbleManager?.onSongStop()
        checkAndSubmitListenBrainzFinished()
        if ((player.playWhenReady || (isCrossfadeSwap && beatAlignJob?.isActive == true)) &&
            (player.playbackState == Player.STATE_READY || isCrossfadeSwap)
        ) {
            scrobbleManager?.onSongStart(player.currentMetadata, duration = player.duration)
            player.currentMediaItem?.mediaId?.let { mediaId ->
                val now = System.currentTimeMillis()
                if (listenBrainzCurrentMediaId != mediaId) {
                    listenBrainzCurrentMediaId = mediaId
                    listenBrainzCurrentStartTs = now
                    listenBrainzAccumulatedListenMs = 0L
                    listenBrainzResumeTs = now
                } else if (listenBrainzResumeTs == 0L) {
                    listenBrainzResumeTs = now
                }
                checkAndSubmitListenBrainzPlayingNow(mediaId)
            }
        }

        // Sync Cast when media changes and Cast is connected
        // Skip if this change was triggered by Cast sync (to prevent loops)
        if (castConnectionHandler?.isCasting?.value == true &&
            castConnectionHandler?.isSyncingFromCast != true &&
            mediaItem != null) {
            val metadata = mediaItem.metadata
            if (metadata != null) {
                val navigated = castConnectionHandler?.navigateToMediaIfInQueue(metadata.id) ?: false
                if (!navigated) {
                    castConnectionHandler?.loadMedia(metadata)
                }
            }
        }

        // Auto load more songs from queue
        if (dataStore.get(AutoLoadMoreKey, true) &&
            reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
            player.mediaItemCount - player.currentMediaItemIndex <= 5 &&
            currentQueue.hasNextPage() &&
            !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) && player.repeatMode == REPEAT_MODE_ALL)
        ) {
            scope.launch(SilentHandler) {
                val mediaItems = withContext(Dispatchers.IO) {
                    currentQueue.nextPage()
                        .filterExplicit(dataStore.get(HideExplicitKey, false))
                        .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(DataSaverEnabledKey, false))
                }
                if (player.playbackState != STATE_IDLE && mediaItems.isNotEmpty()) {
                    player.addMediaItems(mediaItems)
                    if (player.shuffleModeEnabled) {
                        val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                    }
                }
            }
        }

        // Save state when media item changes
        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
        if (isCrossfadeSwap) {
            scheduleCrossfade()
        }
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        Timber.tag(TAG).d(
            "SKIP_DEBUG onMediaItemTransition: reason=$reason (0=REPEAT,1=AUTO,2=SEEK,3=PLAYLIST_CHANGED) " +
                "newIndex=${player.currentMediaItemIndex} newId=${mediaItem?.mediaId} " +
                "prevTrackedIndex=$previousMediaItemIndex mediaItemCount=${player.mediaItemCount} " +
                "repeatMode=${player.repeatMode} shuffle=${player.shuffleModeEnabled}"
        )
        if (isCrossfading) {
            cancelActiveCrossfade(restoreVolume = true)
        }
        // Force Repeat One if the player ignored it and auto-advanced
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val repeatMode = player.repeatMode
            if (repeatMode == REPEAT_MODE_ONE &&
                previousMediaItemIndex != C.INDEX_UNSET &&
                previousMediaItemIndex != player.currentMediaItemIndex) {

                Timber.tag(TAG).d("SKIP_DEBUG onMediaItemTransition: forcing repeat-one seekTo($previousMediaItemIndex)")
                player.seekTo(previousMediaItemIndex, 0)
            }
        }
        handleTrackTransitionSideEffects(
            mediaItem = mediaItem,
            reason = reason,
            isCrossfadeSwap = false,
        )
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        // Self-healing re-arm: the DataSourceResolver may populate
        // losslessStreamMediaIds slightly after onMediaItemTransition already
        // checked it (first play with no preload buffer). By STATE_READY the
        // resolver has definitely run for the current item.
        if (playbackState == Player.STATE_READY) {
            player.currentMediaItem?.mediaId?.let { mediaId ->
                playerStallWatchdogs[player]?.armed = losslessStreamMediaIds.contains(mediaId)
            }
        } else if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            playerStallWatchdogs[player]?.armed = false
        }

        // Force Repeat All if the player ignored it and ended playback
        if (playbackState == Player.STATE_ENDED) {
            val repeatMode = player.repeatMode
            if (repeatMode == REPEAT_MODE_ALL && player.mediaItemCount > 0) {
                player.seekTo(0, 0)
                player.prepare()
                player.play()
            }
        }

        // Save state when playback state changes (but not during silence skipping)
        if (dataStore.get(PersistentQueueKey, true) && !isSilenceSkipping) {
            saveQueueToDisk()
        }

        if (playbackState == Player.STATE_READY) {
            consecutivePlaybackErr = 0
            retryCount = 0
            shouldResumeAfterNetworkRecovery = false
            waitingForNetworkConnection.value = false
            retryJob?.cancel()

            // Reset retry count for current song on successful playback
            player.currentMediaItem?.mediaId?.let { mediaId ->
                forceNetworkResolveOnceMediaIds.remove(mediaId)
                resetRetryCount(mediaId)
                Timber.tag(TAG).d("Playback successful for $mediaId, reset retry count")
            }
            scheduleCrossfade()
            scheduleUpcomingPrefetch()
        }

        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            cancelUpcomingPrefetch()
            scrobbleManager?.onSongStop()
            checkAndSubmitListenBrainzFinished()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Safety net: if local player tries to start while casting, immediately pause it
        if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
            pauseInternally()
            return
        }

        if (!playWhenReady) {
            cancelUpcomingPrefetch()
            beatAlignJob?.cancel()
            beatAlignJob = null
        }

        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            if (playWhenReady) {
                pendingInternalPauses = 0
                isPausedByVolumeMute = false
            } else if (pendingInternalPauses > 0) {
                pendingInternalPauses--
            } else {
                retryJob?.cancel()
                retryJob = null
                waitingForNetworkConnection.value = false
                shouldResumeAfterNetworkRecovery = false
                wasPlayingBeforeAudioFocusLoss = false
                if (!isPausedByVolumeMute) {
                    wasPlayingBeforeVolumeMute = false
                }
            }
        }

        if (playWhenReady) {
            setupLoudnessEnhancer()
            if (player.playbackState == Player.STATE_READY) {
                scheduleUpcomingPrefetch()
            }
        }
    }

    override fun onEvents(
        player: Player,
        events: Player.Events,
    ) {
        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED
            )
        ) {
            scheduleCrossfade()
            val isBufferingOrReady =
                player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
            if (isBufferingOrReady && player.playWhenReady) {
                val focusGranted = requestAudioFocus()
                if (focusGranted) {
                    openAudioEffectSession()
                } else {
                    pauseInternally()
                }
            } else if (!(isCrossfading && beatAlignJob?.isActive == true)) {
                closeAudioEffectSession()
            }
        }
        if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
            currentMediaMetadata.value = player.currentMetadata
        }

        // Widget and Discord RPC updates
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            if (player.isPlaying) {
                activeSongPlayStartTimeMs = System.currentTimeMillis()
                if (activeSongDurationMs <= 0L && player.duration > 0L) {
                    activeSongDurationMs = player.duration
                }
            } else {
                if (activeSongPlayStartTimeMs > 0L) {
                    activeSongAccumulatedPlayTimeMs += (System.currentTimeMillis() - activeSongPlayStartTimeMs)
                    activeSongPlayStartTimeMs = 0L
                }
                flushActiveSongHistory()
            }
            updateWidgetUI(player.isPlaying)
            restartWidgetProgressTicker()
            if (player.isPlaying) {
                startWidgetUpdates()
            } else {
                stopWidgetUpdates()
            }
            if (!player.isPlaying && !events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                scope.launch {
                    discordRpc?.close()
                }
            }
        }

        // Update Discord RPC when media item changes or playback starts
        if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
            val mediaId = player.currentMetadata?.id
            if (mediaId != null) {
                scope.launch {
                    // Fetch song from database to get full info
                    database.song(mediaId).first()?.let { song ->
                        updateDiscordRPC(song)
                    }
                }
            }
        }

        // Scrobbling
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            scrobbleManager?.onPlayerStateChanged(player.isPlaying, player.currentMetadata, duration = player.duration)

            if (player.isPlaying) {
                player.currentMediaItem?.mediaId?.let { mediaId ->
                    val now = System.currentTimeMillis()
                    if (listenBrainzCurrentMediaId != mediaId) {
                        checkAndSubmitListenBrainzFinished()
                        listenBrainzCurrentMediaId = mediaId
                        listenBrainzCurrentStartTs = now
                        listenBrainzAccumulatedListenMs = 0L
                        listenBrainzResumeTs = now
                    } else if (listenBrainzResumeTs == 0L) {
                        listenBrainzResumeTs = now
                    }
                    checkAndSubmitListenBrainzPlayingNow(mediaId)
                }
            } else {
                if (listenBrainzResumeTs > 0L) {
                    listenBrainzAccumulatedListenMs += (System.currentTimeMillis() - listenBrainzResumeTs).coerceAtLeast(0L)
                    listenBrainzResumeTs = 0L
                }
            }
        }

    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        updateNotification()
        if (shuffleModeEnabled) {
            // If queue is empty, don't shuffle
            if (player.mediaItemCount == 0) return

            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            val currentIndex = player.currentMediaItemIndex
            val totalCount = player.mediaItemCount

            applyShuffleOrder(currentIndex, totalCount, shufflePlaylistFirst)
        }

        // Save shuffle mode to preferences
        if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
            scope.launch {
                dataStore.edit { settings ->
                    settings[ShuffleModeKey] = shuffleModeEnabled
                }
            }
        }

        // Save state when shuffle mode changes
        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
        if (!isCrossfading && player.isPlaying) {
            scheduleCrossfade()
        }
        scheduleUpcomingPrefetch()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        updateNotification()
        if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
            scope.launch {
                dataStore.edit { settings ->
                    settings[RepeatModeKey] = repeatMode
                }
            }
        }

        // Save state when repeat mode changes
        if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk()
        }
        if (!isCrossfading && player.isPlaying) {
            scheduleCrossfade()
        }
        if (repeatMode == REPEAT_MODE_ONE) {
            cancelUpcomingPrefetch()
        } else {
            scheduleUpcomingPrefetch()
        }
    }

    /**
     * Applies a new shuffle order to the player, maintaining the current item's position.
     * If `shufflePlaylistFirst` is true, it attempts to shuffle original items separately from added items.
     */
    private fun applyShuffleOrder(
        currentIndex: Int,
        totalCount: Int,
        shufflePlaylistFirst: Boolean
    ) {
        if (totalCount == 0) return

        if (shufflePlaylistFirst && originalQueueSize > 0 && originalQueueSize < totalCount) {
            // Shuffle original items and added items separately
            val originalIndices = (0 until originalQueueSize).filter { it != currentIndex }.toMutableList()
            val addedIndices = (originalQueueSize until totalCount).filter { it != currentIndex }.toMutableList()

            originalIndices.shuffle()
            addedIndices.shuffle()

            val shuffledIndices = IntArray(totalCount)
            var pos = 0
            shuffledIndices[pos++] = currentIndex

            if (currentIndex < originalQueueSize) {
                originalIndices.forEach { shuffledIndices[pos++] = it }
                addedIndices.forEach { shuffledIndices[pos++] = it }
            } else {
                (0 until originalQueueSize).shuffled().forEach { shuffledIndices[pos++] = it }
                addedIndices.forEach { shuffledIndices[pos++] = it }
            }
            player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
        } else {
            val shuffledIndices = IntArray(totalCount) { it }
            shuffledIndices.shuffle()
            // Ensure current item is first in the shuffle order
            val currentItemIndexInShuffled = shuffledIndices.indexOf(currentIndex)
            if (currentItemIndexInShuffled != -1) { // Should always be true if totalCount > 0
                val temp = shuffledIndices[0]
                shuffledIndices[0] = shuffledIndices[currentItemIndexInShuffled]
                shuffledIndices[currentItemIndexInShuffled] = temp
            }
            player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
        }
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        super.onPlaybackParametersChanged(playbackParameters)

        if (!isCrossfading && !isTempoGliding) {
            userPlaybackParameters = playbackParameters
            _userPlaybackParametersFlow.value = playbackParameters
        }

        // Offload can't do speed/pitch: an offloaded AudioTrack either ignores
        // PlaybackParams or rejects them outright depending on the device, so a
        // tempo/transpose change lands on a sink that can't honour it.
        syncAudioOffloadState()

        if (!isTempoGliding && playbackParameters.speed != lastPlaybackSpeed) {
            lastPlaybackSpeed = playbackParameters.speed
            // A pending crossfade was scheduled as a wall-clock delay derived from
            // the OLD speed — re-derive it. Skipped mid-transition and during DJ tempo glide.
            if (!isCrossfading) scheduleCrossfade()
            discordUpdateJob?.cancel()

            // update scheduling thingy
            discordUpdateJob = scope.launch {
                delay(1000)
                if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
                    currentSong.value?.let { song ->
                        updateDiscordRPC(song)
                    }
                }
            }
        }
    }

    /**
     * Extracts the HTTP response code from an error's cause chain.
     * Returns null if no HTTP response code is found.
     */
    private fun getHttpResponseCode(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    /**
     * Enriches the onPlayerError log so a client report of just "IO unspecified
     * (2000)" is diagnosable from logcat alone: HTTP status, network state,
     * retry count, media source, and the full cause chain.
     */
    private fun logPlayerErrorDetail(error: PlaybackException, mediaId: String?) {
        val httpCode = getHttpResponseCode(error)?.toString() ?: "-"
        val transport = runCatching {
            val net = connectivityManager.activeNetwork
            if (net == null) "none"
            else {
                val caps = connectivityManager.getNetworkCapabilities(net)
                when {
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "WIFI"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "CELLULAR"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "ETHERNET"
                    else -> "OTHER"
                }
            }
        }.getOrDefault("unknown")
        val source = player.currentMediaItem?.localConfiguration?.uri?.let { uri ->
            "${uri.host ?: "?"}(${uri.path?.length ?: 0}p,${uri.query?.length ?: 0}q)"
        } ?: "?"
        val retries = mediaId?.let { currentMediaIdRetryCount[it] ?: 0 } ?: 0

        Timber.tag(TAG).w(
            "Player error detail | mediaId=$mediaId | errorCode=${error.errorCode} | http=$httpCode | " +
                "net=${if (isNetworkConnected.value) "connected" else "disconnected"}/$transport | " +
                "retries=$retries | source=$source | state=${player.playbackState}"
        )
        var cause = error.cause
        var depth = 0
        while (cause != null && depth < 6) {
            Timber.tag(TAG).w("Player error cause #$depth: ${cause::class.java.simpleName}: ${cause.message}")
            cause = cause.cause
            depth++
        }
    }

    /**
     * Checks if the error is caused by an expired/forbidden URL (HTTP 403).
     * This typically happens when a YouTube stream URL expires.
     */
    private fun isExpiredUrlError(error: PlaybackException): Boolean {
        val responseCode = getHttpResponseCode(error)
        return responseCode == 403
    }

    /**
     * Checks if the error is a Range Not Satisfiable error (HTTP 416).
     * This happens when cached data doesn't match the actual stream size.
     */
    private fun isRangeNotSatisfiableError(error: PlaybackException): Boolean {
        val responseCode = getHttpResponseCode(error)
        return responseCode == 416
    }

    /**
     * Checks if the error is a "page needs to be reloaded" error.
     * This is a YouTube-specific error that requires refreshing the stream.
     */
    private fun isPageReloadError(error: PlaybackException): Boolean {
        val errorMessage = error.message?.lowercase() ?: ""
        val causeMessage = error.cause?.message?.lowercase() ?: ""
        val innerCauseMessage = error.cause?.cause?.message?.lowercase() ?: ""

        val reloadKeywords = listOf(
            "page needs to be reloaded",
            "pagina deve essere ricaricata",
            "la pagina deve essere ricaricata",
            "page must be reloaded",
            "reload",
            "ricaricata"
        )

        return reloadKeywords.any { keyword ->
            errorMessage.contains(keyword) ||
            causeMessage.contains(keyword) ||
            innerCauseMessage.contains(keyword)
        }
    }

    private fun isTimeoutError(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }.any { cause ->
            (cause is PlaybackException && cause.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) ||
                cause is java.net.SocketTimeoutException ||
                (cause is java.io.InterruptedIOException &&
                    cause.message?.contains("timeout", ignoreCase = true) == true)
        }

    private fun isNetworkRelatedError(error: PlaybackException): Boolean {
        // Don't treat specific errors as network errors - they need special handling
        if (isExpiredUrlError(error) || isRangeNotSatisfiableError(error) || isPageReloadError(error)) {
            return false
        }
        return generateSequence<Throwable>(error) { it.cause }.any { cause ->
            (cause is PlaybackException && (
                cause.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    cause.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    cause.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE
                )) ||
                cause is java.net.ConnectException ||
                cause is java.net.UnknownHostException ||
                cause is java.net.SocketException ||
                cause is java.net.SocketTimeoutException ||
                cause is java.net.NoRouteToHostException ||
                (cause is java.io.InterruptedIOException &&
                    cause.message?.contains("timeout", ignoreCase = true) == true)
        }
    }

    /**
     * Checks if the error is caused by AudioTrack write or initialization failures.
     * These errors indicate the audio renderer is in a corrupted/invalid state.
     */
    private fun isAudioRendererError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
                (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
    }

    /**
     * Checks if the error is a parsing error (container or manifest unsupported).
     */
    private fun isParsingError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
    }

    /**
     * Samsung's resource manager reclaims the FLAC hardware decoder mid-playback.
     */
    private fun isDecoderReclaimError(error: PlaybackException): Boolean {
        if (error.errorCode != PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) return false
        val msg = error.cause?.message ?: return false
        return msg.contains("reclaim", ignoreCase = true)
    }

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)

        // Safety check : ensuring player is still initialized
        if (!playerInitialized.value) {
            Timber.tag(TAG).e(error, "Player error occurred but player not initialized")
            return
        }

        val mediaId = player.currentMediaItem?.mediaId
        logPlayerErrorDetail(error, mediaId)
        Timber.tag(TAG).w(error, "Player error occurred for $mediaId: errorCode=${error.errorCode}, message=${error.message}")
        reportException(error)

        // Check if this song has failed too many times
        if (mediaId != null && hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Song $mediaId has exceeded retry limit, skipping")
            if (isCrossfading) cancelActiveCrossfade(restoreVolume = true)
            markSongAsFailed(mediaId)
            handleFinalFailure()
            return
        }

        if (isCrossfading) {
            cancelActiveCrossfade(restoreVolume = true)
        }

        // Handle specific error types with strict strategies (avoid evicting valid
        // cache on offline, AudioTrack, or Samsung codec reclaim events).
        when {
            isUnresolvedCachedStreamException(error) -> {
                val wasPlaying = player.playWhenReady || player.isPlaying
                if (wasPlaying) shouldResumeAfterNetworkRecovery = true
                val isOnlineNow = isNetworkConnected.value || connectivityObserver.isCurrentlyConnected()
                if (isOnlineNow && mediaId != null) {
                    Timber.tag(TAG).i("Partial/unknown-length cache reached EOF online for $mediaId; forcing 1x stream URL resolve")
                    incrementRetryCount(mediaId)
                    forceNetworkResolveOnceMediaIds.add(mediaId)
                    waitingForNetworkConnection.value = false
                    triggerRetry(forceReResolve = true)
                } else {
                    Timber.tag(TAG).i("Partial/unknown-length cache reached EOF offline for $mediaId")
                    if (mediaId != null) {
                        forceNetworkResolveOnceMediaIds.remove(mediaId)
                        val pos = player.currentPosition.coerceAtLeast(0L)
                        val dur = player.duration.coerceAtLeast(0L)
                        val isOverrideOrLossless =
                            onlineQualityOverrideMediaIds.contains(mediaId) ||
                                losslessStreamMediaIds.contains(mediaId) ||
                                bypassCacheForQualityChange.containsKey(mediaId)
                        scope.launch {
                            val fallbackResult = checkOfflineFallbackSource(mediaId, isOverrideOrLossless, pos, dur)
                            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                                return@launch
                            }
                            val (hasOfflineSource, isDownloadFallback, fallbackCacheKey) = fallbackResult
                            if (hasOfflineSource) {
                                Timber.tag(TAG).i("Offline partial-cache EOF for $mediaId; falling back to fuller local source (download=$isDownloadFallback)")
                                if (!isDownloadFallback) {
                                    offlineCacheFallbackAttemptedMediaIds.add(mediaId)
                                    if (fallbackCacheKey != null) {
                                        forcedOfflineFallbackKeyByMediaId[mediaId] = fallbackCacheKey
                                    }
                                }
                                onlineQualityOverrideMediaIds.remove(mediaId)
                                bypassCacheForQualityChange.remove(mediaId)
                                losslessStreamMediaIds.remove(mediaId)
                                waitingForNetworkConnection.value = false
                                val idx = player.currentMediaItemIndex
                                if (stopAndPrepareAt(idx, pos, wasPlaying)) {
                                    return@launch
                                }
                            }
                            if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
                                skipOnError()
                            } else {
                                waitOnNetworkError()
                            }
                        }
                        return
                    }
                    if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
                        skipOnError()
                    } else {
                        waitOnNetworkError()
                    }
                }
                return
            }
            isDecoderReclaimError(error) -> {
                Timber.tag(TAG).d("FLAC decoder reclaim detected, retrying with fresh codec")
                handleDecoderReclaimError(mediaId)
                return
            }
            isAudioRendererError(error) -> {
                Timber.tag(TAG).d("AudioTrack error detected (${error.errorCode}), performing safe recovery")
                handleAudioRendererError(mediaId)
                return
            }
            isRangeNotSatisfiableError(error) -> {
                Timber.tag(TAG).d("Range Not Satisfiable (416) detected, performing strict recovery")
                handleRangeNotSatisfiableError(mediaId)
                return
            }
            isPageReloadError(error) -> {
                Timber.tag(TAG).d("Page reload error detected, performing strict recovery")
                handlePageReloadError(mediaId)
                return
            }
            isExpiredUrlError(error) -> {
                Timber.tag(TAG).d("Expired URL (403) detected, refreshing stream URL")
                handleExpiredUrlError(mediaId)
                return
            }
            isParsingError(error) -> {
                Timber.tag(TAG).d("Parsing error detected (${error.errorCode}), attempting recovery")
                handleParsingError(mediaId)
                return
            }

            (isNetworkConnected.value &&
                connectivityObserver.isCurrentlyConnected() &&
                isTimeoutError(error) &&
                mediaId != null &&
                (currentMediaIdRetryCount[mediaId] ?: 0) < 2) -> {
                Timber.tag(TAG).d("Online timeout detected for $mediaId; evicting pools & retrying fast")
                scope.launch(Dispatchers.IO) { evictAllNetworkPools() }
                handleGenericIOError(mediaId)
                return
            }

            !isNetworkConnected.value || !connectivityObserver.isCurrentlyConnected() || isNetworkRelatedError(error) -> {
                if (!connectivityObserver.isCurrentlyConnected()) {
                    isNetworkConnected.value = false
                }
                val wasPlaying = player.playWhenReady || player.isPlaying
                if (wasPlaying) {
                    shouldResumeAfterNetworkRecovery = true
                }
                scope.launch(Dispatchers.IO) {
                    evictAllNetworkPools()
                }
                // If the active track is downloaded or cached offline, check downloadCache and
                // playerCache on IO and fall back cleanly instead of stalling in waitOnNetworkError().
                if (mediaId != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.coerceAtLeast(0L)
                    val isOverrideOrLossless =
                        onlineQualityOverrideMediaIds.contains(mediaId) ||
                            losslessStreamMediaIds.contains(mediaId) ||
                            bypassCacheForQualityChange.containsKey(mediaId)
                    scope.launch {
                        val fallbackResult = checkOfflineFallbackSource(mediaId, isOverrideOrLossless, pos, dur)
                        if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                            return@launch
                        }
                        val (hasOfflineSource, isDownloadFallback, fallbackCacheKey) = fallbackResult
                        if (hasOfflineSource) {
                            Timber.tag(TAG).i("Network error on offline-available track $mediaId (download=$isDownloadFallback); falling back to local cache")
                            if (!isDownloadFallback) {
                                offlineCacheFallbackAttemptedMediaIds.add(mediaId)
                                if (fallbackCacheKey != null) {
                                    forcedOfflineFallbackKeyByMediaId[mediaId] = fallbackCacheKey
                                }
                            }
                            onlineQualityOverrideMediaIds.remove(mediaId)
                            bypassCacheForQualityChange.remove(mediaId)
                            losslessStreamMediaIds.remove(mediaId)
                            waitingForNetworkConnection.value = false
                            val idx = player.currentMediaItemIndex
                            if (stopAndPrepareAt(idx, pos, wasPlaying)) {
                                return@launch
                            }
                        }
                        if (!isNetworkConnected.value && dataStore.get(AutoSkipNextOnErrorKey, false)) {
                            Timber.tag(TAG).d("Offline track unavailable locally; scanning queue for next offline track")
                            skipOnError()
                        } else {
                            Timber.tag(TAG).d("Network-related error detected, waiting for connection")
                            waitOnNetworkError()
                        }
                    }
                    return
                }
                Timber.tag(TAG).d("Network-related error detected, waiting for connection")
                waitOnNetworkError()
                return
            }
        }

        // Permanent playback errors wrapped inside DataSource / Loader exceptions must fail fast
        // rather than looping 3x25s inside handleGenericIOError.
        val hasPermanentFailure = generateSequence<Throwable>(error) { it.cause }.any { cause ->
            (cause is PlaybackException &&
                cause.errorCode == PlaybackException.ERROR_CODE_REMOTE_ERROR) ||
                cause.message?.let { msg ->
                    msg.contains("Sign in to confirm", ignoreCase = true) ||
                        msg.contains("Video unavailable", ignoreCase = true) ||
                        msg.contains("Private video", ignoreCase = true) ||
                        msg.contains("age-restricted", ignoreCase = true)
                } == true
        }
        if (hasPermanentFailure) {
            Timber.tag(TAG).w("Permanent playback failure detected for $mediaId, skipping IO retry loop")
            if (mediaId != null) markSongAsFailed(mediaId)
            handleFinalFailure()
            return
        }

        // For IO_UNSPECIFIED, IO_BAD_HTTP_STATUS, and online connection timeouts, try recovery first
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            Timber.tag(TAG).d("IO error detected (${error.errorCode}), attempting recovery")
            handleGenericIOError(mediaId)
            return
        }

        // Final fallback
        if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
            Timber.tag(TAG).d("Auto-skipping to next track due to unrecoverable error")
            skipOnError()
        } else {
            Timber.tag(TAG).d("Stopping playback due to unrecoverable error")
            stopOnError()
        }
    }

    /**
     * Clears only the resolved stream URLs and decryption state for [mediaId] while
     * preserving already-cached audio bytes in `playerCache`.
     */
    private suspend fun clearStreamUrlCacheForMedia(mediaId: String) {
        Timber.tag(TAG).d("Clearing stream URL cache for $mediaId")
        activeStreamNamespaceByMediaId.remove(mediaId)
        songUrlCache.keys.removeIf { it == mediaId || it.startsWith("$mediaId#") }

        try {
            YTPlayerUtils.forceRefreshForVideoSuspend(mediaId)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to clear decryption caches for $mediaId")
        }
    }

    /**
     * Suspends until URL cache, player cache, and decryption state are cleared off the main thread
     * so subsequent `player.prepare()` never reads stale bytes.
     */
    private suspend fun clearPlayerCacheForMedia(mediaId: String) {
        Timber.tag(TAG).d("Clearing streaming cache for $mediaId")
        withContext(Dispatchers.IO) {
            val matchingKeys = buildSet {
                addAll(QualityChangeCachePolicy.resolveCandidateCacheKeys(mediaId, "$mediaId#stream_HIGH"))
                runCatching { playerCache.keys }.getOrNull()?.forEach { existing ->
                    if (existing == mediaId || existing.startsWith("$mediaId#")) add(existing)
                }
            }
            for (key in matchingKeys) {
                try {
                    playerCache.removeResource(key)
                    Timber.tag(TAG).d("Cleared player cache for $key")
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to clear player cache for $key")
                }
            }
        }

        clearStreamUrlCacheForMedia(mediaId)
    }

    /**
     * Checks if a song has exceeded the retry limit.
     */
    private fun hasExceededRetryLimit(mediaId: String): Boolean {
        val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
        return currentRetries >= MAX_RETRY_PER_SONG
    }

    /**
     * Increments the retry count for a song.
     */
    private fun incrementRetryCount(mediaId: String) {
        val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
        currentMediaIdRetryCount[mediaId] = currentRetries + 1
        Timber.tag(TAG).d("Retry count for $mediaId: ${currentRetries + 1}/$MAX_RETRY_PER_SONG")
    }

    /**
     * Resets the retry count for a song (called on successful playback).
     */
    private fun resetRetryCount(mediaId: String) {
        currentMediaIdRetryCount.remove(mediaId)
        recentlyFailedSongs.remove(mediaId)
    }

    /**
     * Marks a song as failed to prevent further retry attempts.
     */
    private fun markSongAsFailed(mediaId: String) {
        recentlyFailedSongs.add(mediaId)
        currentMediaIdRetryCount.remove(mediaId)

        // Schedule cleanup of failed songs list after 5 minutes
        failedSongsClearJob?.cancel()
        failedSongsClearJob = scope.launch {
            delay(5 * 60 * 1000L) // 5 minutes
            recentlyFailedSongs.clear()
            Timber.tag(TAG).d("Cleared recently failed songs list")
        }
    }

    /**
     * Handles parsing errors by clearing caches and retrying.
     */
    private fun handleParsingError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        // A parsing-unsupported error on a lossless stream is a permanent format
        // issue, not a transient one — retrying the same Tidal/Spine URL will
        // never succeed. Skip straight to the standard-audio fallback instead
        // of looping retries against the same broken source.
        if (losslessStreamMediaIds.contains(mediaId)) {
            triggerLosslessFallback(mediaId)
            return
        }

        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            djEngine.releaseProbe()

            // Mark the song to bypass cache on next resolution
            bypassCacheForQualityChange[mediaId] = bypassCacheGenerationCounter.incrementAndGet()
            clearPlayerCacheForMedia(mediaId)

            delay(RETRY_DELAY_MS)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }

            // Re-prepare the player at the captured resume position with clean container parsing
            val currentIndex = player.currentMediaItemIndex
            if (!stopAndPrepareAt(currentIndex, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Timber.tag(TAG).d("Retrying playback for $mediaId after parsing error (pos=${resumePos}ms)")
        }
    }

    /**
     * Handles AudioTrack errors (write failed, init failed) with safe recovery.
     * These errors indicate the audio renderer is corrupted and needs careful reset.
     */
    private fun handleAudioRendererError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            try {
                // Stop playback immediately to stop and reset the renderer
                cancelActiveCrossfade(restoreVolume = true)
                player.stop()
                Timber.tag(TAG).d("Stopped playback due to AudioTrack error")

                // Wait longer for audio renderer to settle before retry
                delay(RETRY_DELAY_MS * 3) // 3 seconds instead of 1 second

                // Check if player is still initialized and on the same track before recovery
                if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                    Timber.tag(TAG).w("Aborting AudioTrack recovery (initialized=${playerInitialized.value}, current=${player.currentMediaItem?.mediaId})")
                    return@launch
                }

                val currentIndex = player.currentMediaItemIndex
                if (!stopAndPrepareAt(currentIndex, resumePos, false)) {
                    Timber.tag(TAG).w("Invalid media item index during AudioTrack recovery")
                    handleFinalFailure()
                    return@launch
                }

                Timber.tag(TAG).d("Retrying playback for $mediaId after AudioTrack error")

                if (wasPlaying) {
                    delay(500) // Brief delay to allow renderer to be ready
                    if (hasAudioFocus && playerInitialized.value && !isServiceDestroyed &&
                        player.currentMediaItem?.mediaId == mediaId
                    ) {
                        if (castConnectionHandler?.isCasting?.value != true) {
                            player.play()
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Error during AudioTrack error recovery")
                handleFinalFailure()
            }
        }
    }

    /**
     * Handles Samsung FLAC decoder reclaim: pause, wait for codec to free, re-prepare fresh.
     */
    private fun handleDecoderReclaimError(mediaId: String?) {
        if (mediaId == null) { handleFinalFailure(); return }
        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying
        retryJob?.cancel()
        retryJob = scope.launch {
            Timber.tag(TAG).d("Decoder reclaim: stopping, waiting 2s, re-prepare for $mediaId")
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            delay(2000)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }
            val idx = player.currentMediaItemIndex
            if (!stopAndPrepareAt(idx, resumePos, false)) {
                handleFinalFailure()
                return@launch
            }
            if (wasPlaying) {
                delay(500)
                if (hasAudioFocus && playerInitialized.value && !isServiceDestroyed &&
                    player.currentMediaItem?.mediaId == mediaId
                ) {
                    if (castConnectionHandler?.isCasting?.value != true) {
                        player.play()
                    }
                }
            }
        }
    }

    /**
     * Handles Range Not Satisfiable (416) errors with strict recovery.
     * This error occurs when cached data doesn't match the actual stream size.
     */
    private fun handleRangeNotSatisfiableError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            djEngine.releaseProbe()
            clearPlayerCacheForMedia(mediaId)
            delay(RETRY_DELAY_MS)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }

            val currentIndex = player.currentMediaItemIndex
            if (!stopAndPrepareAt(currentIndex, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Timber.tag(TAG).d("Retrying playback for $mediaId after 416 error (pos=${resumePos}ms)")
        }
    }

    /**
     * Handles "page needs to be reloaded" errors with strict recovery.
     * This requires clearing decryption caches and getting fresh stream URLs.
     */
    private fun handlePageReloadError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            Timber.tag(TAG).d("Handling page reload error for $mediaId")
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            djEngine.releaseProbe()
            clearPlayerCacheForMedia(mediaId)

            delay(RETRY_DELAY_MS)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }

            val currentIndex = player.currentMediaItemIndex
            if (!stopAndPrepareAt(currentIndex, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Timber.tag(TAG).d("Retrying playback for $mediaId after page reload error")
        }
    }

    /**
     * Handles expired URL (403) errors by clearing caches and retrying.
     */
    private fun handleExpiredUrlError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            clearStreamUrlCacheForMedia(mediaId)
            delay(RETRY_DELAY_MS)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }

            val currentIndex = player.currentMediaItemIndex
            if (!stopAndPrepareAt(currentIndex, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Timber.tag(TAG).d("Retrying playback for $mediaId after 403 error")
        }
    }

    /**
     * Handles generic IO errors with recovery attempt.
     */
    private fun handleGenericIOError(mediaId: String?) {
        if (mediaId == null) {
            handleFinalFailure()
            return
        }

        incrementRetryCount(mediaId)
        val attempt = currentMediaIdRetryCount[mediaId] ?: 1
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            if (attempt <= 1) {
                clearStreamUrlCacheForMedia(mediaId)
            } else {
                djEngine.releaseProbe()
                clearPlayerCacheForMedia(mediaId)
            }
            delay(RETRY_DELAY_MS)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }

            val currentIndex = player.currentMediaItemIndex
            if (!stopAndPrepareAt(currentIndex, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Timber.tag(TAG).d("Retrying playback for $mediaId after generic IO error")
        }
    }

    /**
     * Handles final failure when all recovery attempts have been exhausted.
     */
    private fun handleFinalFailure() {
        if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
            Timber.tag(TAG).d("All recovery attempts exhausted, auto-skipping to next track")
            skipOnError()
        } else {
            Timber.tag(TAG).d("All recovery attempts exhausted, stopping playback")
            stopOnError()
        }
    }

    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
        super.onDeviceVolumeChanged(volume, muted)
        val pauseOnMute = dataStore.get(PauseOnMute, false)

        if ((volume == 0 || muted) && pauseOnMute) {
            beatAlignJob?.cancel()
            beatAlignJob = null
            if (player.isPlaying) {
                wasPlayingBeforeVolumeMute = true
                isPausedByVolumeMute = true
                pauseInternally()
            }
        } else if (volume > 0 && !muted && pauseOnMute) {
            if (wasPlayingBeforeVolumeMute && !player.isPlaying && castConnectionHandler?.isCasting?.value != true) {
                wasPlayingBeforeVolumeMute = false
                isPausedByVolumeMute = false
                player.play()
            }
        }
    }

    private fun createCacheDataSource(): CacheDataSource.Factory {
        val delegateSinkFactory = androidx.media3.datasource.cache.CacheDataSink.Factory()
            .setCache(playerCache)
            .setFragmentSize(2 * 1024 * 1024L)
        val dynamicWriteSinkFactory = androidx.media3.datasource.DataSink.Factory {
            val delegate = delegateSinkFactory.createDataSink()
            object : androidx.media3.datasource.DataSink {
                private var writingEnabled = false

                override fun open(dataSpec: androidx.media3.datasource.DataSpec) {
                    writingEnabled = !isSongCacheDisabled
                    if (writingEnabled) {
                        delegate.open(dataSpec)
                    }
                }

                override fun write(buffer: ByteArray, offset: Int, length: Int) {
                    if (writingEnabled) {
                        delegate.write(buffer, offset, length)
                    }
                }

                override fun close() {
                    if (writingEnabled) {
                        writingEnabled = false
                        delegate.close()
                    }
                }
            }
        }
        val okHttpFactory = OkHttpDataSource.Factory(streamHttpClient)
        val unresolvedGuardFactory = DataSource.Factory {
            val delegate = okHttpFactory.createDataSource()
            object : DataSource {
                private var isEofProbe = false
                private var openedSpecUri: android.net.Uri? = null

                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                    delegate.addTransferListener(transferListener)
                }

                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val scheme = dataSpec.uri.scheme?.lowercase()
                    if (scheme != "http" && scheme != "https") {
                        val key = dataSpec.key
                        if (key != null) {
                            val isDownloadCompleted = downloadUtil.downloads.value[key]?.state == Download.STATE_COMPLETED ||
                                (!downloadUtil.downloadsLoaded.isCompleted && runCatching {
                                    downloadUtil.downloadManager.downloadIndex.getDownload(key)?.state == Download.STATE_COMPLETED
                                }.getOrDefault(false))
                            val dlLen = ContentMetadata.getContentLength(downloadCache.getContentMetadata(key))
                            val playerLen = ContentMetadata.getContentLength(playerCache.getContentMetadata(key))
                            val isDownloadEof = QualityChangeCachePolicy.isDownloadCacheEofProbe(
                                isDownloadCompleted = isDownloadCompleted,
                                hasHeaderFromByteZero = downloadCache.isCached(key, 0L, 1L),
                                position = dataSpec.position,
                                downloadContentLength = dlLen,
                            )
                            val isPlayerEof = playerLen > 0L &&
                                dataSpec.position >= playerLen &&
                                playerCache.isCached(key, 0L, 1L) &&
                                playerCache.isCached(key, (playerLen - 1L).coerceAtLeast(0L), 1L)
                            if (isDownloadEof || isPlayerEof) {
                                isEofProbe = true
                                openedSpecUri = dataSpec.uri
                                return 0L
                            }
                        }
                        throw UnresolvedCachedStreamException(
                            "Unresolved non-HTTP stream URI (${dataSpec.uri}) for key=${dataSpec.key}"
                        )
                    }
                    isEofProbe = false
                    openedSpecUri = null
                    return delegate.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    if (isEofProbe) C.RESULT_END_OF_INPUT else delegate.read(buffer, offset, length)

                override fun getUri() = if (isEofProbe) openedSpecUri else delegate.uri

                override fun getResponseHeaders(): MutableMap<String, MutableList<String>> =
                    if (isEofProbe) mutableMapOf() else delegate.responseHeaders

                override fun close() {
                    if (isEofProbe) {
                        isEofProbe = false
                        openedSpecUri = null
                    } else {
                        delegate.close()
                    }
                }
            }
        }
        val playerCacheFactory = CacheDataSource
            .Factory()
            .setCache(playerCache)
            .setCacheWriteDataSinkFactory(dynamicWriteSinkFactory)
            .setUpstreamDataSourceFactory(unresolvedGuardFactory)
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)
        val bypassablePlayerCacheFactory = DataSource.Factory {
            val cachedDs = playerCacheFactory.createDataSource()
            val directDs = unresolvedGuardFactory.createDataSource()
            object : DataSource {
                private var activeDs: DataSource? = null
                private val listeners = mutableListOf<androidx.media3.datasource.TransferListener>()

                init {
                    // Nothing until open()
                }

                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                    listeners.add(transferListener)
                    cachedDs.addTransferListener(transferListener)
                    directDs.addTransferListener(transferListener)
                }

                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val key = dataSpec.key
                    val bypassPlayerCache = isSongCacheDisabled &&
                        (key == null || !playerCache.isCached(key, dataSpec.position, 1L))
                    val target = if (bypassPlayerCache) directDs else cachedDs
                    activeDs = target
                    return target.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    activeDs?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

                override fun getUri() = activeDs?.uri

                override fun getResponseHeaders(): MutableMap<String, MutableList<String>> =
                    activeDs?.responseHeaders ?: mutableMapOf()

                override fun close() {
                    try {
                        activeDs?.close()
                    } finally {
                        activeDs = null
                    }
                }
            }
        }
        return CacheDataSource
            .Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(bypassablePlayerCacheFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)
    }

    // Flag to prevent queue saving during silence skip operations
    private var isSilenceSkipping = false

    private fun handleLongSilenceDetected() {
        if (!instantSilenceSkipEnabled.value) return
        scope.launch {
            if (silenceSkipJob?.isActive == true) return@launch
            val expectedMediaId = player.currentMediaItem?.mediaId ?: return@launch
            silenceSkipJob = scope.launch {
                // Debounce so short fades or transitions do not trigger a jump.
                delay(200)
                performInstantSilenceSkip(expectedMediaId)
            }
        }
    }

    private suspend fun performInstantSilenceSkip(expectedMediaId: String) {
        if (!playerInitialized.value || isServiceDestroyed) return
        if (!player.isPlaying || isCrossfading) return
        if (player.currentMediaItem?.mediaId != expectedMediaId) return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

        isSilenceSkipping = true
        try {
            var hops = 0
            val silenceProcessor = playerSilenceProcessors[player] ?: return
            while (coroutineContext.isActive &&
                instantSilenceSkipEnabled.value &&
                player.isPlaying &&
                !isCrossfading &&
                player.currentMediaItem?.mediaId == expectedMediaId &&
                silenceProcessor.isCurrentlySilent()
            ) {
                val current = player.currentPosition
                val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)

                if (target <= current) break

                // Reset silence tracking before seeking to prevent immediate re-trigger
                silenceProcessor.resetTracking()
                player.seekTo(target)
                hops++

                if (hops >= 60 || target >= duration - 1000) break

                delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
            }
            if (hops > 0) {
                Timber.tag(TAG).d("Silence skip: jumped $hops times")
            }
        } finally {
            isSilenceSkipping = false
        }
    }

    private var stallRecoveryJob: Job? = null

    /** Lossless/Atmos stream stopped producing audio while position kept
     *  advancing — no PlaybackException, so onPlayerError never fires for this.
     *  Fired from the audio renderer thread; hop to [scope] (Main) before
     *  touching the player. */
    private fun handleLosslessStallDetected() {
        scope.launch {
            if (stallRecoveryJob?.isActive == true) return@launch
            stallRecoveryJob = scope.launch {
                if (!playerInitialized.value || isServiceDestroyed) return@launch
                if (!player.isPlaying || isCrossfading) return@launch
                val mediaId = player.currentMediaItem?.mediaId ?: return@launch
                if (!losslessStreamMediaIds.contains(mediaId)) return@launch

                val posNow = player.currentPosition
                val durNow = player.duration
                // Ignore intro silence (<3s) and natural music silence near the end of the track (<10s remaining)
                if (posNow < 3000L || (durNow != C.TIME_UNSET && durNow > 0L && (durNow - posNow) < 10_000L)) {
                    Timber.tag(TAG).d("Ignoring stall detection near track boundary (pos=$posNow, dur=$durNow)")
                    return@launch
                }
                val count = (losslessStallCount[mediaId] ?: 0) + 1
                losslessStallCount[mediaId] = count
                Timber.tag(TAG).w("Playback stall detected for $mediaId (lossless=true, attempt $count)")

                if (count > MAX_LOSSLESS_STALLS_BEFORE_FALLBACK) {
                    triggerLosslessFallback(mediaId)
                    return@launch
                }

                val resumePos = (posNow - 1500L).coerceAtLeast(0L)
                val wasPlaying = player.playWhenReady || player.isPlaying
                pauseInternally()
                delay(150)
                if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                    return@launch
                }
                val idx = player.currentMediaItemIndex
                if (!stopAndPrepareAt(idx, resumePos, false)) {
                    handleFinalFailure()
                    return@launch
                }
                delay(300)
                if (wasPlaying && hasAudioFocus && playerInitialized.value && !isServiceDestroyed &&
                    player.currentMediaItem?.mediaId == mediaId
                ) {
                    if (castConnectionHandler?.isCasting?.value != true) player.play()
                }
            }
        }
    }

    /** Gives up on lossless for this track: force the plain YouTube stream on
     *  the next resolve, disarm the watchdog, re-prepare from the current
     *  position, and let the user know. */
    private fun triggerLosslessFallback(mediaId: String) {
        if (!playerInitialized.value || isServiceDestroyed) return
        Timber.tag(TAG).w("Falling back to standard audio for $mediaId after repeated lossless failures")

        forceStandardAudioMediaIds.add(mediaId)
        tidalFallbackToStandardMediaIds.add(mediaId)
        bypassCacheForQualityChange[mediaId] = bypassCacheGenerationCounter.incrementAndGet()
        losslessStreamMediaIds.remove(mediaId)
        losslessStallCount.remove(mediaId)
        playerStallWatchdogs[player]?.armed = false
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.playWhenReady || player.isPlaying

        retryJob?.cancel()
        retryJob = scope.launch {
            cancelActiveCrossfade(restoreVolume = true)
            player.stop()
            djEngine.releaseProbe()
            clearPlayerCacheForMedia(mediaId)
            if (!playerInitialized.value || isServiceDestroyed || player.currentMediaItem?.mediaId != mediaId) {
                return@launch
            }
            val idx = player.currentMediaItemIndex
            if (!stopAndPrepareAt(idx, resumePos, wasPlaying)) {
                handleFinalFailure()
                return@launch
            }

            Toast.makeText(
                this@MusicService,
                getString(R.string.lossless_fallback_to_standard_audio),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun updateDiscordRPC(song: Song, showFeedback: Boolean = false) {
        val useDetails = dataStore.get(DiscordUseDetailsKey, false)
        val advancedMode = dataStore.get(DiscordAdvancedModeKey, false)

        val status = if (advancedMode) dataStore.get(DiscordStatusKey, "online") else "online"
        val b1Text = if (advancedMode) dataStore.get(DiscordButton1TextKey, "") else ""
        val b1Visible = if (advancedMode) dataStore.get(DiscordButton1VisibleKey, true) else true
        val b2Text = if (advancedMode) dataStore.get(DiscordButton2TextKey, "") else ""
        val b2Visible = if (advancedMode) dataStore.get(DiscordButton2VisibleKey, true) else true
        val activityType = if (advancedMode) dataStore.get(DiscordActivityTypeKey, "listening") else "listening"
        val activityName = if (advancedMode) dataStore.get(DiscordActivityNameKey, "") else ""

        discordUpdateJob?.cancel()
        discordUpdateJob = scope.launch {
            discordRpc?.updateSong(
                song,
                player.currentPosition,
                player.playbackParameters.speed,
                useDetails,
                status,
                b1Text,
                b1Visible,
                b2Text,
                b2Visible,
                activityType,
                activityName
            )?.onFailure {
                // Rate limited or error
                if (showFeedback) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this@MusicService, "Discord RPC update failed: ${it.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun createDataSourceFactory(): DataSource.Factory {
        val localFactory = DefaultDataSource.Factory(this)
        val cacheDataSourceFactory = createCacheDataSource()
        return DataSource.Factory {
            var pinnedKey: String? = null
            var pinnedIsDownload = false
            var hasResolvedInThisPeriod = false
            val cacheDataSource = ResolvingDataSource(
                cacheDataSourceFactory.createDataSource(),
                ResolvingDataSource.Resolver { dataSpec ->
                    val mediaId = dataSpec.key ?: error("No media id")

                    // Local files (content://, file://, /storage/) - skip YouTube resolution
                    if (isLocalMediaId(mediaId)) {
                        return@Resolver dataSpec
                    }

                    val isDownloadCompleted = downloadUtil.downloads.value[mediaId]?.state == Download.STATE_COMPLETED ||
                        (!downloadUtil.downloadsLoaded.isCompleted && runCatching {
                            downloadUtil.downloadManager.downloadIndex.getDownload(mediaId)?.state == Download.STATE_COMPLETED
                        }.getOrDefault(false))
                    val dlLen = if (isDownloadCompleted) {
                        ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId))
                    } else {
                        C.LENGTH_UNSET.toLong()
                    }
                    val hasDlHeader = isDownloadCompleted && downloadCache.isCached(mediaId, 0L, 1L)
                    val isDownloaded = isDownloadCompleted && downloadCache.isCached(mediaId, dataSpec.position, 1L)
                    val isDownloadEofProbe = QualityChangeCachePolicy.isDownloadCacheEofProbe(
                        isDownloadCompleted = isDownloadCompleted,
                        hasHeaderFromByteZero = hasDlHeader,
                        position = dataSpec.position,
                        downloadContentLength = dlLen,
                    )
                    val isOnline = if (isNetworkConnected.value) {
                        true
                    } else {
                        connectivityObserver.isCurrentlyConnected().also { connected ->
                            if (connected) isNetworkConnected.value = true
                        }
                    }
                    if (isOnline) {
                        forcedOfflineFallbackKeyByMediaId.remove(mediaId)
                    }
                    val isOnlineOverride = isOnline && onlineQualityOverrideMediaIds.contains(mediaId)
                    val forceNetworkResolve = if (isOnline) {
                        forceNetworkResolveOnceMediaIds.contains(mediaId)
                    } else {
                        forceNetworkResolveOnceMediaIds.remove(mediaId)
                        false
                    }
                    val effectiveForceNetworkResolve = forceNetworkResolve && !hasResolvedInThisPeriod
                    val capturedBypassGen = bypassCacheForQualityChange[mediaId]
                    val bypassQualityCache = capturedBypassGen != null
                    if (bypassQualityCache || effectiveForceNetworkResolve) {
                        pinnedKey = null
                        pinnedIsDownload = false
                    }
                    val activePinnedKey = pinnedKey
                    val isPinnedNonDownload = activePinnedKey != null && !pinnedIsDownload
                    val shouldBypassCache = if (effectiveForceNetworkResolve) {
                        true
                    } else if (isDownloadCompleted) {
                        isOnlineOverride
                    } else {
                        bypassQualityCache
                    }

                    if (!isPinnedNonDownload &&
                        (isDownloaded || isDownloadEofProbe) &&
                        QualityChangeCachePolicy.shouldServeFromDownloadCache(true, shouldBypassCache, isOnline)
                    ) {
                        bypassCacheForQualityChange.remove(mediaId)
                        if (_activeResolvedBitrate.value?.first == mediaId) {
                            _activeResolvedBitrate.value = null
                        }
                        pinnedKey = mediaId
                        pinnedIsDownload = true
                        activeStreamNamespaceByMediaId[mediaId] = mediaId
                        scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                        return@Resolver dataSpec
                    }

                    val forceSelectedQuality = dataStore.get(ForceSelectedQualityKey, false)
                    val losslessOn = !forceSelectedQuality && dataStore.get(EnableTidalStreamingKey, false)
                    val forceStandard = forceStandardAudioMediaIds.contains(mediaId) ||
                        tidalFallbackToStandardMediaIds.contains(mediaId)
                    val hasAnyDownloadEntry = isDownloadCompleted ||
                        downloadUtil.downloads.value.containsKey(mediaId) ||
                        downloadCache.getCachedBytes(mediaId, 0L, Long.MAX_VALUE) > 0L
                    val allowLegacyPlainKey = !hasAnyDownloadEntry
                    val effKey = if (isPinnedNonDownload && !bypassQualityCache && !effectiveForceNetworkResolve) {
                        activePinnedKey!!
                    } else {
                        QualityChangeCachePolicy.resolveStreamCacheKey(
                            mediaId = mediaId,
                            isDownloadCompleted = isDownloadCompleted,
                            isOnlineOverride = isOnlineOverride,
                            losslessOn = losslessOn,
                            forceStandard = forceStandard,
                            audioQualityName = audioQuality.name,
                            bypassDownloadCache = true,
                        )
                    }
                    val existingKeys = runCatching {
                        playerCache.keys.filter { it.startsWith("$mediaId#") }
                    }.getOrDefault(emptyList())

                    if (!bypassQualityCache || !isOnline) {
                        val matchedCacheKey = if (forceNetworkResolve) {
                            null
                        } else if (isPinnedNonDownload && !isOnline) {
                            // Keep an active offline ProgressiveMediaPeriod strictly on its pinned
                            // container namespace; uncached offsets fall through to error recovery
                            // (stopAndPrepareAt) with a fresh extractor instead of triggering
                            // ParserException and wiping offline caches.
                            val pinned = activePinnedKey!!
                            val pinnedLen = ContentMetadata.getContentLength(playerCache.getContentMetadata(pinned))
                            val canServePinned = QualityChangeCachePolicy.canServeFromPlayerCache(
                                isOnline = false,
                                position = dataSpec.position,
                                requestedLength = dataSpec.length,
                                contentLength = pinnedLen,
                                chunkLength = CHUNK_LENGTH,
                                isCachedAt = { pos, len -> playerCache.isCached(pinned, pos, len) },
                            )
                            if (canServePinned) pinned else null
                        } else {
                            val forcedKey = if (!isOnline) forcedOfflineFallbackKeyByMediaId[mediaId] else null
                            val forcedMatch = if (forcedKey != null) {
                                val forcedLen = ContentMetadata.getContentLength(playerCache.getContentMetadata(forcedKey))
                                val ok = QualityChangeCachePolicy.canServeFromPlayerCache(
                                    isOnline = false,
                                    position = dataSpec.position,
                                    requestedLength = dataSpec.length,
                                    contentLength = forcedLen,
                                    chunkLength = CHUNK_LENGTH,
                                    isCachedAt = { pos, len -> playerCache.isCached(forcedKey, pos, len) },
                                )
                                if (ok) forcedKey else null
                            } else {
                                null
                            }
                            forcedMatch ?: QualityChangeCachePolicy.findPlayableCacheKey(
                                mediaId = mediaId,
                                preferredKey = effKey,
                                position = dataSpec.position,
                                requestedLength = dataSpec.length,
                                chunkLength = CHUNK_LENGTH,
                                isOnline = isOnline,
                                allowLegacyPlainKey = allowLegacyPlainKey,
                                extraExistingKeys = existingKeys,
                                contentLengthForKey = { key ->
                                    ContentMetadata.getContentLength(playerCache.getContentMetadata(key))
                                },
                                isCachedAt = { key, pos, len ->
                                    playerCache.isCached(key, pos, len)
                                },
                            )
                        }
                        if (matchedCacheKey != null) {
                            bypassCacheForQualityChange.remove(mediaId)
                            pinnedKey = matchedCacheKey
                            pinnedIsDownload = false
                            activeStreamNamespaceByMediaId[mediaId] = matchedCacheKey
                            if (matchedCacheKey.endsWith("#flac")) {
                                losslessStreamMediaIds.add(mediaId)
                            } else {
                                losslessStreamMediaIds.remove(mediaId)
                            }
                            val cachedBitrate = songUrlCache[matchedCacheKey]?.bitrate?.takeIf { it > 0 }
                            if (cachedBitrate != null) {
                                _activeResolvedBitrate.value = mediaId to cachedBitrate
                            } else if (_activeResolvedBitrate.value?.first == mediaId) {
                                _activeResolvedBitrate.value = null
                            }
                            scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                            scope.launch { syncAudioOffloadState() }
                            return@Resolver if (matchedCacheKey == dataSpec.key) {
                                dataSpec
                            } else {
                                dataSpec.buildUpon().setKey(matchedCacheKey).build()
                            }
                        }

                        if (!isOnline) {
                            bypassCacheForQualityChange.remove(mediaId)
                            throw PlaybackException(
                                getString(R.string.error_no_internet),
                                java.io.IOException("Offline and no cached bytes for $mediaId at offset ${dataSpec.position}"),
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            )
                        }

                        val nowMs = System.currentTimeMillis()
                        val urlHitEntry = if (!effectiveForceNetworkResolve) {
                            val direct = songUrlCache[effKey]?.takeIf { it.expiresAtMs > nowMs }
                            if (direct != null) {
                                effKey to direct
                            } else if (effKey.startsWith("$mediaId#stream_")) {
                                songUrlCache.entries
                                    .firstOrNull { (k, v) -> k.startsWith("${effKey}_") && v.expiresAtMs > nowMs }
                                    ?.let { it.key to it.value }
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        urlHitEntry?.let { (hitKey, cached) ->
                            scope.launch(Dispatchers.IO) { recoverSong(mediaId) }
                            if (cached.isTidalStream) {
                                losslessStreamMediaIds.add(mediaId)
                                tidalFallbackToStandardMediaIds.remove(mediaId)
                            } else {
                                losslessStreamMediaIds.remove(mediaId)
                            }
                            if (cached.bitrate > 0) {
                                _activeResolvedBitrate.value = mediaId to cached.bitrate
                            }
                            pinnedKey = hitKey
                            pinnedIsDownload = false
                            activeStreamNamespaceByMediaId[mediaId] = hitKey
                            scope.launch { syncAudioOffloadState() }
                            return@Resolver dataSpec.buildUpon()
                                .setKey(hitKey)
                                .setUri(cached.url.toUri())
                                .setHttpRequestHeaders(mapOf("User-Agent" to cached.userAgent))
                                .build()
                        }
                    } else {
                        Timber.tag("MusicService").i("BYPASSING CACHE for $mediaId due to quality change")
                    }

                    Timber.tag("MusicService").i("FETCHING STREAM: $mediaId | quality=$audioQuality")
                    val fetchStart = SystemClock.elapsedRealtime()
                    val resolveGen = bypassCacheGenerationCounter.get()

                    val playbackData = try {
                        runBlocking(Dispatchers.IO) {
                            withTimeout(25_000L) {
                                val currentMeta = currentMediaMetadata.value?.takeIf { it.id == mediaId }
                                val dbSong = if (currentMeta == null) database.song(mediaId).first() else null

                                val knownTitle = currentMeta?.title ?: dbSong?.song?.title
                                val knownArtist = currentMeta?.artists?.joinToString(", ") { it.name }
                                    ?: dbSong?.artists?.joinToString(", ") { it.name }
                                val knownDuration = currentMeta?.duration ?: dbSong?.song?.duration
                                val knownAlbum = currentMeta?.album?.title ?: dbSong?.album?.title

                                YTPlayerUtils.playerResponseForPlayback(
                                    mediaId,
                                    audioQuality = audioQuality,
                                    connectivityManager = connectivityManager,
                                    context = this@MusicService,
                                    forceStandardAudio = forceStandard,
                                    knownTitle = knownTitle,
                                    knownArtist = knownArtist,
                                    knownDuration = knownDuration,
                                    knownAlbum = knownAlbum,
                                )
                            }
                        }.getOrElse { throwable ->
                            when (throwable) {
                                is PlaybackException -> throw throwable

                                is kotlinx.coroutines.TimeoutCancellationException -> {
                                    throw PlaybackException(
                                        getString(R.string.error_timeout),
                                        throwable,
                                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                                    )
                                }

                                is java.net.ConnectException, is java.net.UnknownHostException -> {
                                    throw PlaybackException(
                                        getString(R.string.error_no_internet),
                                        throwable,
                                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                                    )
                                }

                                is java.net.SocketTimeoutException -> {
                                    throw PlaybackException(
                                        getString(R.string.error_timeout),
                                        throwable,
                                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                                    )
                                }

                                else -> throw PlaybackException(
                                    throwable.message ?: getString(R.string.error_unknown),
                                    throwable,
                                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                                )
                            }
                        }
                    } finally {
                        if (capturedBypassGen != null && bypassCacheForQualityChange.remove(mediaId, capturedBypassGen)) {
                            Timber.tag("MusicService").d("Cleared bypass cache flag for $mediaId after resolve attempt")
                        }
                        Timber.tag(TAG).i("Stream fetch for $mediaId took ${SystemClock.elapsedRealtime() - fetchStart}ms")
                    }

                    val nonNullPlayback = playbackData ?: throw PlaybackException(
                        getString(R.string.error_unknown),
                        IllegalStateException("playerResponseForPlayback returned null for $mediaId"),
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                    )
                    if (bypassCacheGenerationCounter.get() != resolveGen) {
                        Timber.tag(TAG).d("Superseded stream resolve for $mediaId (gen=$resolveGen); skipping shared state mutation")
                        return@Resolver dataSpec.buildUpon()
                            .setUri(nonNullPlayback.streamUrl.toUri())
                            .setHttpRequestHeaders(mapOf("User-Agent" to nonNullPlayback.clientUserAgent))
                            .build()
                    }
                    run {
                        val format = nonNullPlayback.format
                        val loudnessDb = nonNullPlayback.audioConfig?.loudnessDb
                        val perceptualLoudnessDb = nonNullPlayback.audioConfig?.perceptualLoudnessDb

                        Timber.tag(TAG).d("Storing format for $mediaId with loudnessDb: $loudnessDb, perceptualLoudnessDb: $perceptualLoudnessDb")
                        if (loudnessDb == null && perceptualLoudnessDb == null) {
                            Timber.tag(TAG).w("No loudness data available from YouTube for video: $mediaId")
                        }

                        val dlState = downloadUtil.downloads.value[mediaId]?.state
                        val shouldSkipFormatOverwrite = isDownloadCompleted ||
                            dlState == Download.STATE_COMPLETED ||
                            dlState == Download.STATE_DOWNLOADING ||
                            (isDownloadCompleted && isOnlineOverride)
                        if (!shouldSkipFormatOverwrite) {
                            val newMimeType = format.mimeType.split(";")[0]
                            val newCodecs = format.mimeType.split("codecs=").getOrNull(1)?.removeSurrounding("\"") ?: "mp3"
                            database.query {
                                val existingFormat = getFormatBlocking(mediaId)
                                val inheritedContentLength = if (existingFormat != null &&
                                    existingFormat.itag == format.itag &&
                                    existingFormat.mimeType == newMimeType
                                ) {
                                    existingFormat.contentLength
                                } else {
                                    0L
                                }
                                upsert(
                                    FormatEntity(
                                        id = mediaId,
                                        itag = format.itag,
                                        mimeType = newMimeType,
                                        codecs = newCodecs,
                                        bitrate = format.bitrate,
                                        sampleRate = format.audioSampleRate,
                                        contentLength = format.contentLength ?: inheritedContentLength,
                                        loudnessDb = loudnessDb ?: existingFormat?.loudnessDb,
                                        perceptualLoudnessDb = perceptualLoudnessDb ?: existingFormat?.perceptualLoudnessDb,
                                        playbackUrl = nonNullPlayback.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                                            ?: existingFormat?.playbackUrl
                                    )
                                )
                            }
                        }
                        scope.launch(Dispatchers.IO) { recoverSong(mediaId, nonNullPlayback) }

                        val streamUrl = nonNullPlayback.streamUrl
                        val clientUa = nonNullPlayback.clientUserAgent
                        Timber.tag(TAG).d("DataSourceResolver: resolved mediaId=$mediaId isTidalStream=${nonNullPlayback.isTidalStream} streamUrl=${streamUrl.take(120)}")

                        if (nonNullPlayback.isTidalStream) {
                            losslessStreamMediaIds.add(mediaId)
                            tidalFallbackToStandardMediaIds.remove(mediaId)
                        } else {
                            losslessStreamMediaIds.remove(mediaId)
                            if (losslessOn) {
                                tidalFallbackToStandardMediaIds.add(mediaId)
                            }
                        }

                        val formatDiscriminator = QualityChangeCachePolicy.buildFormatDiscriminator(format.mimeType, format.itag)
                        val actualKey = QualityChangeCachePolicy.resolveActualStreamCacheKey(
                            mediaId = mediaId,
                            isDownloadCompleted = isDownloadCompleted,
                            isOnlineOverride = isOnlineOverride,
                            isTidalStream = nonNullPlayback.isTidalStream,
                            audioQualityName = audioQuality.name,
                            formatDiscriminator = formatDiscriminator,
                            bypassDownloadCache = true,
                        )
                        pinnedKey = actualKey
                        pinnedIsDownload = false
                        hasResolvedInThisPeriod = true
                        activeStreamNamespaceByMediaId[mediaId] = actualKey

                        songUrlCache[actualKey] = CachedStreamUrl(
                            url = streamUrl,
                            userAgent = clientUa,
                            expiresAtMs = System.currentTimeMillis() + (nonNullPlayback.streamExpiresInSeconds * 1000L),
                            isTidalStream = nonNullPlayback.isTidalStream,
                            bitrate = format.bitrate,
                        )
                        if (format.bitrate > 0) {
                            _activeResolvedBitrate.value = mediaId to format.bitrate
                        }
                        trimBoundedCollections()
                        scope.launch { syncAudioOffloadState() }

                        return@Resolver dataSpec.buildUpon()
                            .setKey(actualKey)
                            .setUri(streamUrl.toUri())
                            .setHttpRequestHeaders(mapOf("User-Agent" to clientUa))
                            .build()
                    }
                }
            )
            object : DataSource {
                private var activeDataSource: DataSource? = null
                private var localDataSource: DataSource? = null
                private val transferListeners = mutableListOf<androidx.media3.datasource.TransferListener>()

                private fun getOrCreateLocalDataSource(): DataSource {
                    localDataSource?.let { return it }
                    return localFactory.createDataSource().also { ds ->
                        transferListeners.forEach { ds.addTransferListener(it) }
                        localDataSource = ds
                    }
                }

                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                    transferListeners.add(transferListener)
                    cacheDataSource.addTransferListener(transferListener)
                    localDataSource?.addTransferListener(transferListener)
                }

                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val uriStr = dataSpec.uri.toString()
                    val isLocal = isLocalMediaId(dataSpec.key) ||
                        uriStr.startsWith("content://") ||
                        uriStr.startsWith("file://") ||
                        dataSpec.uri.scheme == null && uriStr.startsWith("/")
                    val target = if (isLocal) getOrCreateLocalDataSource() else cacheDataSource
                    activeDataSource = target
                    return target.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    activeDataSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

                override fun getUri() = activeDataSource?.uri

                override fun getResponseHeaders(): MutableMap<String, MutableList<String>> =
                    activeDataSource?.responseHeaders ?: mutableMapOf()

                override fun close() {
                    try {
                        activeDataSource?.close()
                    } finally {
                        activeDataSource = null
                    }
                }
            }
        }
    }

    private fun findOfflinePlayablePlayerCacheKey(
        mediaId: String,
        isDownloadCompleted: Boolean,
        position: Long = 0L,
    ): String? {
        val forceSelectedQuality = dataStore.get(ForceSelectedQualityKey, false)
        val losslessOn = !forceSelectedQuality && dataStore.get(EnableTidalStreamingKey, false)
        val forceStandard = forceStandardAudioMediaIds.contains(mediaId) ||
            tidalFallbackToStandardMediaIds.contains(mediaId)
        val preferredKey = QualityChangeCachePolicy.resolveStreamCacheKey(
            mediaId = mediaId,
            isDownloadCompleted = isDownloadCompleted,
            isOnlineOverride = false,
            losslessOn = losslessOn,
            forceStandard = forceStandard,
            audioQualityName = audioQuality.name,
            bypassDownloadCache = true,
        )
        val hasAnyDownloadEntry = isDownloadCompleted ||
            downloadUtil.downloads.value.containsKey(mediaId) ||
            downloadCache.getCachedBytes(mediaId, 0L, Long.MAX_VALUE) > 0L
        val allowLegacyPlainKey = !hasAnyDownloadEntry
        val existingKeys = runCatching {
            playerCache.keys.filter { it.startsWith("$mediaId#") }
        }.getOrDefault(emptyList())
        return QualityChangeCachePolicy.findPlayableCacheKey(
            mediaId = mediaId,
            preferredKey = preferredKey,
            position = position,
            requestedLength = C.LENGTH_UNSET.toLong(),
            chunkLength = CHUNK_LENGTH,
            isOnline = false,
            allowLegacyPlainKey = allowLegacyPlainKey,
            extraExistingKeys = existingKeys,
            contentLengthForKey = { key -> ContentMetadata.getContentLength(playerCache.getContentMetadata(key)) },
            isCachedAt = { key, pos, len -> playerCache.isCached(key, pos, len) },
        )
    }

    private suspend fun checkOfflineFallbackSource(
        mediaId: String,
        isOverrideOrLossless: Boolean,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
    ): Triple<Boolean, Boolean, String?> = withContext(Dispatchers.IO) {
        runCatching {
            val completed = downloadUtil.downloads.value[mediaId]?.state == Download.STATE_COMPLETED ||
                downloadUtil.downloadManager.downloadIndex.getDownload(mediaId)?.state == Download.STATE_COMPLETED
            val dlLen = if (completed) ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId)) else -1L
            val dlBytePos = if (positionMs > 0L && durationMs > 0L && dlLen > 0L) {
                ((positionMs.toDouble() / durationMs.toDouble()) * dlLen).toLong().coerceIn(0L, (dlLen - 1L).coerceAtLeast(0L))
            } else {
                0L
            }
            val hasDownload = completed && downloadCache.isCached(mediaId, dlBytePos, 1L)
            if (hasDownload) {
                Triple(true, true, null)
            } else if (!offlineCacheFallbackAttemptedMediaIds.contains(mediaId)) {
                val forceSelectedQuality = dataStore.get(ForceSelectedQualityKey, false)
                val losslessOn = !forceSelectedQuality && dataStore.get(EnableTidalStreamingKey, false)
                val preferredKey = QualityChangeCachePolicy.resolveStreamCacheKey(
                    mediaId = mediaId,
                    isDownloadCompleted = false,
                    isOnlineOverride = false,
                    losslessOn = losslessOn,
                    forceStandard = forceStandardAudioMediaIds.contains(mediaId) ||
                        tidalFallbackToStandardMediaIds.contains(mediaId),
                    audioQualityName = audioQuality.name,
                    bypassDownloadCache = true,
                )
                val hasAnyDownloadEntry = completed ||
                    downloadUtil.downloads.value.containsKey(mediaId) ||
                    downloadCache.getCachedBytes(mediaId, 0L, Long.MAX_VALUE) > 0L
                val existingKeys = runCatching {
                    playerCache.keys.filter { it.startsWith("$mediaId#") }
                }.getOrDefault(emptyList())
                val currentActiveKey = activeStreamNamespaceByMediaId[mediaId]
                val candidates = QualityChangeCachePolicy.resolveCandidateCacheKeys(
                    mediaId = mediaId,
                    preferredKey = preferredKey,
                    allowLegacyPlainKey = !hasAnyDownloadEntry,
                    extraExistingKeys = existingKeys,
                )
                val fallbackKey = candidates.firstOrNull { candidate ->
                    if (candidate == currentActiveKey) return@firstOrNull false
                    if (!isOverrideOrLossless && currentActiveKey == null && candidate == preferredKey) return@firstOrNull false
                    if (!playerCache.isCached(candidate, 0L, 1L)) return@firstOrNull false
                    if (positionMs > 0L && durationMs > 0L) {
                        val keyLen = ContentMetadata.getContentLength(playerCache.getContentMetadata(candidate))
                        if (keyLen > 0L) {
                            val byteOffset = ((positionMs.toDouble() / durationMs.toDouble()) * keyLen)
                                .toLong()
                                .coerceIn(0L, (keyLen - 1L).coerceAtLeast(0L))
                            playerCache.isCached(candidate, byteOffset, 1L)
                        } else {
                            true
                        }
                    } else {
                        true
                    }
                }
                Triple(fallbackKey != null, false, fallbackKey)
            } else {
                Triple(false, false, null)
            }
        }.getOrDefault(Triple(false, false, null))
    }

    private fun createMediaSourceFactory() =
        DefaultMediaSourceFactory(
            createDataSourceFactory(),
            androidx.media3.extractor.DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setMp3ExtractorFlags(androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
        ).setLoadErrorHandlingPolicy(
            object : DefaultLoadErrorHandlingPolicy() {
                override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                    val ex = loadErrorInfo.exception
                    if (isUnresolvedCachedStreamException(ex) || ex is ParserException) {
                        return C.TIME_UNSET
                    }
                    val httpCode = generateSequence<Throwable>(ex) { it.cause }
                        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                        .firstOrNull()?.responseCode
                    if (httpCode == 403 || httpCode == 416) {
                        return C.TIME_UNSET
                    }
                    return super.getRetryDelayMsFor(loadErrorInfo)
                }
            }
        )

    private fun createRenderersFactory(
        eqProcessor: CustomEqualizerAudioProcessor,
        silenceProcessor: SilenceDetectorAudioProcessor,
        stallWatchdog: LosslessStallWatchdogAudioProcessor,
        bpmAnalyzer: TrackAnalyzerAudioProcessor,
        djFilter: DjFilterAudioProcessor,
        djTail: DjTailAudioProcessor,
        djDelay: DelayAudioProcessor,
    ) =
        object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ) = DefaultAudioSink
                .Builder(this@MusicService)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessorChain(
                    DefaultAudioSink.DefaultAudioProcessorChain(
                        // 2. Inject processor into audio pipeline
                        arrayOf(
                            eqProcessor,
                            silenceProcessor,
                            stallWatchdog,
                            bpmAnalyzer,
                            djFilter,
                            djTail,
                            djDelay,
                        ),
                        SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                        SonicAudioProcessor(),
                    ),
                ).build()
        }

    // ExoPlayer state must be read on its application thread (main), so only the
    // file IO goes to the worker; the single worker serializes saves so a newer
    // snapshot can't be overwritten by an older one.
    private fun saveQueueToDisk(
        syncToDisk: Boolean = false,
        skipIfUnchanged: Boolean = false,
    ): Job? {
        val queue = currentQueue
        val title = queueTitle
        val items = player.mediaItems.mapNotNull { it.metadata }
        if (items.isEmpty()) return null
        val mediaItemIndex = player.currentMediaItemIndex
        val position = player.currentPosition
        val playWhenReady = player.playWhenReady
        val repeatMode = player.repeatMode
        val shuffleModeEnabled = player.shuffleModeEnabled
        val volume = playerVolume.value
        val playbackState = player.playbackState
        val automixItems = automixItems.value.mapNotNull { it.metadata }
        val stateKey = "${items.size}:$mediaItemIndex:${position / 5000L}:$playWhenReady:$repeatMode:$shuffleModeEnabled:$volume:${automixItems.size}:${items.getOrNull(mediaItemIndex)?.id}"
        if (skipIfUnchanged && stateKey == lastSavedQueueKey) return null
        lastSavedQueueKey = stateKey
        return persistenceScope.launch {
            persistQueueToDisk(
                queue = queue,
                title = title,
                items = items,
                mediaItemIndex = mediaItemIndex,
                position = position,
                playWhenReady = playWhenReady,
                repeatMode = repeatMode,
                shuffleModeEnabled = shuffleModeEnabled,
                volume = volume,
                playbackState = playbackState,
                automixItems = automixItems,
                syncToDisk = syncToDisk,
            )
        }
    }

    private fun persistQueueToDisk(
        queue: Queue,
        title: String?,
        items: List<MediaMetadata>,
        mediaItemIndex: Int,
        position: Long,
        playWhenReady: Boolean,
        repeatMode: Int,
        shuffleModeEnabled: Boolean,
        volume: Float,
        playbackState: Int,
        automixItems: List<MediaMetadata>,
        syncToDisk: Boolean = false,
    ) {
        try {
            // Save current queue with proper type information
            val persistQueue = queue.toPersistQueue(
                title = title,
                items = items,
                mediaItemIndex = mediaItemIndex,
                position = position
            )

            val persistAutomix =
                PersistQueue(
                    title = "automix",
                    items = automixItems,
                    mediaItemIndex = 0,
                    position = 0,
                )

            // Save player state
            val persistPlayerState = PersistPlayerState(
                playWhenReady = playWhenReady,
                repeatMode = repeatMode,
                shuffleModeEnabled = shuffleModeEnabled,
                volume = volume,
                currentPosition = position,
                currentMediaItemIndex = mediaItemIndex,
                playbackState = playbackState
            )

            fun writeAtomically(fileName: String, obj: Any) {
                val target = filesDir.resolve(fileName)
                val tmp = filesDir.resolve("$fileName.tmp")
                tmp.outputStream().use { fos ->
                    ObjectOutputStream(fos).use { oos ->
                        oos.writeObject(obj)
                        oos.flush()
                        fos.flush()
                        if (syncToDisk) {
                            runCatching { fos.fd.sync() }
                        }
                    }
                }
                if (!tmp.renameTo(target)) {
                    target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                }
            }

            runCatching {
                writeAtomically(PERSISTENT_QUEUE_FILE, persistQueue)
                Timber.tag(TAG).d("Queue saved successfully")
            }.onFailure {
                Timber.tag(TAG).e(it, "Failed to save queue")
                reportException(it)
            }

            runCatching {
                writeAtomically(PERSISTENT_AUTOMIX_FILE, persistAutomix)
                Timber.tag(TAG).d("Automix saved successfully")
            }.onFailure {
                Timber.tag(TAG).e(it, "Failed to save automix")
                reportException(it)
            }

            runCatching {
                writeAtomically(PERSISTENT_PLAYER_STATE_FILE, persistPlayerState)
                Timber.tag(TAG).d("Player state saved successfully")
            }.onFailure {
                Timber.tag(TAG).e(it, "Failed to save player state")
                reportException(it)
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during queue save operation")
            reportException(e)
        }
    }

    override fun onDestroy() {
        isServiceDestroyed = true
        isRunning = false
        playerInitialized.value = false
        _activeResolvedBitrate.value = null
        flushActiveSongHistory()
        val finalSaveJob = if (dataStore.get(PersistentQueueKey, true)) {
            saveQueueToDisk(syncToDisk = true)
        } else null
        recoveredSongIds.clear()
        activeStreamNamespaceByMediaId.clear()
        forcedOfflineFallbackKeyByMediaId.clear()
        forceStandardAudioMediaIds.clear()
        losslessStallCount.clear()
        tidalFallbackToStandardMediaIds.clear()
        protectedDisabledCacheMediaId = null
        pendingInternalPauses = 0
        syncEvictorProtectedMediaIds()

        startupQueueRestoreJob?.cancel()
        startupQueueRestoreJob = null
        playQueueJob?.cancel()
        playQueueJob = null
        cancelUpcomingPrefetch()
        crossfadeGeneration++
        crossfadeTriggerJob?.cancel()
        crossfadeJob?.cancel()
        beatAlignJob?.cancel()
        tempoGlideJob?.cancel()
        loudnessEnhancerJob?.cancel()
        discordUpdateJob?.cancel()
        stopWidgetUpdates()
        widgetProgressJob?.cancel()
        widgetProgressJob = null
        scope.cancel()
        cachePolicyScope.cancel()
        if (finalSaveJob != null) {
            finalSaveJob.invokeOnCompletion { persistenceScope.cancel() }
        } else {
            persistenceScope.cancel()
        }
        selfControllerFuture?.let { future ->
            runCatching { MediaController.releaseFuture(future) }
        }
        selfControllerFuture = null

        runCatching { unregisterReceiver(screenStateReceiver) }
        runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching { connectivityObserver.unregister() }
        castConnectionHandler?.release()
        castConnectionHandler = null
        castConnectionHandlerFlow.value = null
        discordRpc?.shutdownRPC()
        discordRpc = null
        closeAudioEffectSession()
        releaseLoudnessEnhancerInternal()
        releaseFadingLoudnessEnhancer()
        preFetchedIncomingMediaId = null
        preFetchedIncomingLoudnessDb = null
        abandonAudioFocus()
        djEngine.release()
        sleepTimer.release()
        secondaryPlayer?.let { sec ->
            sec.removeListener(secondaryPlayerListener)
            releasePlayerResources(sec)
            runCatching {
                sec.stop()
                sec.clearMediaItems()
                sec.release()
            }
        }
        secondaryPlayer = null
        fadingPlayer?.let { fading ->
            fading.removeListener(this)
            fading.removeListener(sleepTimer)
            releasePlayerResources(fading)
            runCatching {
                fading.stop()
                fading.clearMediaItems()
                fading.release()
            }
        }
        fadingPlayer = null
        isCrossfading = false
        mediaLibrarySessionCallback.release()
        mediaSession.release()
        player.removeListener(this)
        player.removeListener(sleepTimer)
        releasePlayerResources(player)
        equalizerService.release()
        player.release()
        syncEvictorProtectedMediaIds()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

    /**
     * The user swiped the app out of recents.
     *
     * This is where "stop music on task clear" has to live. It used to be handled in
     * MainActivity.onDestroy() behind an `isFinishing` check, and neither half of that
     * holds for a task swipe: the activity is destroyed by the system rather than
     * finishing, so `isFinishing` is false, and onDestroy is not guaranteed to run at all.
     * The setting therefore only ever fired when someone backed out of the app
     * deliberately -- never on the gesture it is named for.
     *
     * onTaskRemoved is the callback Android delivers precisely for this, and the service
     * is the thing still holding playback, so it is also the thing that can stop it.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (dataStore.get(StopMusicOnTaskClearKey, false)) {
            Timber.tag(TAG).d("Task removed with stop-on-task-clear enabled, stopping playback")
            cancelActiveCrossfade(restoreVolume = false)
            djEngine.releaseProbe()
            releaseFadingLoudnessEnhancer()
            player.stop()
            // stopSelf as well as stop(): a paused-but-alive session leaves the
            // notification sitting in the shade after the app is gone, which reads as the
            // setting not having worked even though the audio did stop.
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onUpdateNotification(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ) {
        if (isServiceDestroyed) return
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
        } catch (e: IllegalStateException) {
            if (isForegroundServiceStartNotAllowed(e)) {
                Timber.tag(TAG).w(e, "onUpdateNotification FGS promotion refused — retrying without FGS")
                if (startInForegroundRequired) {
                    runCatching { super.onUpdateNotification(session, false) }
                }
            } else {
                throw e
            }
        }
    }

    @Volatile
    private var lastMediaNotification: androidx.media3.session.MediaNotification? = null

    private fun ensureForegroundForCommand() {
        runCatching {
            val cached = lastMediaNotification
            if (cached != null) {
                ServiceCompat.startForeground(
                    this,
                    cached.notificationId,
                    cached.notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
                return
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.music_player),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            val pending = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.music_player))
                .setContentText(player.currentMediaItem?.mediaMetadata?.title ?: "")
                .setSmallIcon(R.drawable.convx_notification)
                .setContentIntent(pending)
                .setOngoing(true)
                .build()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        }.onFailure { e ->
            Timber.tag(TAG).e(e, "Failed to ensure foreground notification")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isServiceDestroyed) return START_NOT_STICKY
        val startedAsFgs = intent?.getBooleanExtra(MusicWidgetReceiver.EXTRA_STARTED_AS_FOREGROUND, false) == true
        if (startedAsFgs) {
            ensureForegroundForCommand()
        }
        when (intent?.action) {
            MusicWidgetReceiver.ACTION_PLAY_PAUSE -> {
                if (player.mediaItemCount == 0 && (currentQueue === EmptyQueue || playQueueJob?.isActive == true)) {
                    pendingPlayOnQueueRestore = true
                } else if (player.isPlaying) {
                    player.pause()
                } else {
                    if (player.playbackState == Player.STATE_ENDED) {
                        player.seekTo(player.currentMediaItemIndex.coerceAtLeast(0), 0L)
                        player.prepare()
                    } else if (player.playbackState == Player.STATE_IDLE) {
                        player.prepare()
                    }
                    player.play()
                }
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_LIKE -> {
                toggleLike()
            }
            MusicWidgetReceiver.ACTION_NEXT -> {
                player.seekToNext()
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_PREVIOUS -> {
                player.seekToPrevious()
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_UPDATE_WIDGET,
            com.convx.music.widget.TurntableWidgetReceiver.ACTION_UPDATE_TURNTABLE_WIDGET -> {
                updateWidgetUI(player.isPlaying)
                restartWidgetProgressTicker()
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Updates all app widgets with current playback state
     */
    /**
     * Repaints widget progress once a second, and only when that is actually worth
     * doing. Gated three ways deliberately: stop when paused (position isn't
     * moving), stop when the screen is off (nobody can see it), and stop when no
     * Now Playing widget is placed (nothing to repaint). Without those gates this
     * is a permanent once-a-second wakeup for no visible benefit.
     */
    @Volatile
    private var pendingPlayOnQueueRestore = false
    private var widgetProgressJob: Job? = null
    private val widgetUpdateSeq = AtomicLong(0L)
    @Volatile
    private var latestFullWidgetSeq = 0L

    private fun restartWidgetProgressTicker() {
        widgetProgressJob?.cancel()
        if (!player.isPlaying) return

        val appWidgetManager = AppWidgetManager.getInstance(this)
        val hasProgressWidget =
            appWidgetManager.getAppWidgetIds(ComponentName(this, NowPlayingWidgetReceiver::class.java)).isNotEmpty() ||
                appWidgetManager.getAppWidgetIds(ComponentName(this, MusicWidgetReceiver::class.java)).isNotEmpty() ||
                appWidgetManager.getAppWidgetIds(ComponentName(this, com.convx.music.widget.LyricsWidgetReceiver::class.java)).isNotEmpty()
        if (!hasProgressWidget) return

        widgetProgressJob = scope.launch {
            val powerManager = getSystemService(PowerManager::class.java)
            while (isActive) {
                delay(WIDGET_PROGRESS_INTERVAL_MS)
                if (powerManager?.isInteractive != false) {
                    updateWidgetUI(player.isPlaying, progressOnly = true)
                }
            }
        }
    }

    private fun updateWidgetUI(isPlaying: Boolean, progressOnly: Boolean = false) {
        val seq = widgetUpdateSeq.incrementAndGet()
        if (!progressOnly) {
            latestFullWidgetSeq = seq
        }
        scope.launch {
            if (progressOnly && seq < latestFullWidgetSeq) return@launch
            try {
                val songData = currentSong.value
                val song = songData?.song
                val songTitle = song?.title ?: getString(R.string.no_song_playing)
                val artistName = songData?.artists?.joinToString(", ") { it.name } ?: getString(R.string.tap_to_open)
                val isLiked = songData?.song?.liked == true

                widgetManager.updateWidgets(
                    title = songTitle,
                    artist = artistName,
                    artworkUri = song?.thumbnailUrl,
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                    duration = if (player.duration != C.TIME_UNSET) player.duration else 0,
                    currentPosition = player.currentPosition,
                    mediaId = song?.id,
                    progressOnly = progressOnly,
                    shouldSkip = { progressOnly && seq < latestFullWidgetSeq },
                )
            } catch (e: Exception) {
                // Widget not added to home screen or other error
            }
        }
    }

    private var widgetUpdateJob: Job? = null

    private fun startWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = scope.launch {
            while (isActive) {
                if (player.isPlaying && !activeSongRecorded && activeSongId != null) {
                    val currentPlayTime = activeSongAccumulatedPlayTimeMs + (if (activeSongPlayStartTimeMs > 0L) (System.currentTimeMillis() - activeSongPlayStartTimeMs) else 0L)
                    val dur = if (activeSongDurationMs > 0L) activeSongDurationMs else player.duration
                    if (currentPlayTime >= getHistoryThresholdMs(dur)) {
                        recordHistoryForActiveSong(currentPlayTime)
                        break
                    }
                } else if (activeSongRecorded) {
                    break
                }
                delay(1000)
            }
        }
    }

    private fun stopWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = null
    }

    private fun shareSong() {
        val songData = currentSong.value
        val songId = songData?.song?.id ?: return

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=$songId")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(Intent.createChooser(shareIntent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    /**
     * Get the stream URL for a given media ID.
     * This is used for Google Cast to send the audio URL to Chromecast.
     */
    suspend fun getStreamInfo(mediaId: String): Pair<String, String?>? {
        return withContext(Dispatchers.IO) {
            try {
                val playbackData = YTPlayerUtils.playerResponseForPlayback(
                    videoId = mediaId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                    context = this@MusicService,
                    allowLossless = false,
                ).getOrNull() ?: return@withContext null
                playbackData.streamUrl to playbackData.format.mimeType
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to get stream URL for Cast")
                null
            }
        }
    }

    suspend fun getStreamUrl(mediaId: String): String? = getStreamInfo(mediaId)?.first

    /**
     * Initialize Google Cast support
     */
    private fun initializeCast() {
        if (dataStore.get(com.convx.music.constants.EnableGoogleCastKey, true)) {
            try {
                castConnectionHandler = CastConnectionHandler(this, scope, this)
                castConnectionHandlerFlow.value = castConnectionHandler
                castConnectionHandler?.initialize()
                timber.log.Timber.d("Google Cast initialized")
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to initialize Google Cast")
            }
        }
    }


    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        Timber.tag(TAG).d(
            "SKIP_DEBUG onPositionDiscontinuity: reason=$reason (0=REPEAT,1=SEEK,2=SEEK_ADJUSTMENT," +
                "3=SKIP,4=REMOVE,5=INTERNAL) oldIndex=${oldPosition.mediaItemIndex} " +
                "oldId=${oldPosition.mediaItem?.mediaId} newIndex=${newPosition.mediaItemIndex} " +
                "newId=${newPosition.mediaItem?.mediaId} crossfadeEnabled=$crossfadeEnabled"
        )
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            cancelActiveCrossfade(restoreVolume = true)
            djEngine.onTrackSeeked(player, newPosition.positionMs, newPosition.mediaItem?.mediaId)
            scheduleCrossfade()
        }
    }

    private fun scheduleCrossfade() {
        crossfadeTriggerJob?.cancel()
        crossfadeTriggerJob = null
        if (!crossfadeEnabled || player.duration == C.TIME_UNSET || player.duration <= crossfadeDuration) {
            djEngine.releaseProbe()
            return
        }
        if (crossfadeGapless && isNextItemGapless()) {
            djEngine.releaseProbe()
            return
        }
        if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) {
            djEngine.releaseProbe()
            return
        }

        val targetMediaId = player.currentMediaItem?.mediaId
        val targetIndex = if (player.repeatMode == REPEAT_MODE_ONE) {
            player.currentMediaItemIndex
        } else {
            player.nextMediaItemIndex
        }
        val incomingItem = if (targetIndex != C.INDEX_UNSET) player.getMediaItemAt(targetIndex) else null
        if (incomingItem == null || djEngine.currentProbeMediaId() != incomingItem.mediaId) {
            djEngine.releaseProbe()
        }

        // With DJ mixing on this is snapped to a phrase boundary, and pulled to
        // an outro drop where the energy profile shows one. Otherwise it is the
        // plain `duration - crossfadeDuration` it has always been.
        val triggerTime = djEngine.transitionPointMs(
            targetMediaId,
            player.duration,
            crossfadeDuration.toLong(),
        )
        val mediaDelayMs = triggerTime - player.currentPosition
        if (mediaDelayMs <= 0) return
        // delay() counts wall-clock, triggerTime is media time: at 0.5x tempo the
        // trigger is twice as far away in real seconds, at 2x it is half. Unscaled,
        // a user who touched the tempo slider got crossfades firing mid-song or
        // after the track had already ended.
        val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        val delayMs = (mediaDelayMs / speed).toLong()

        if (incomingItem != null) {
            val incomingId = incomingItem.mediaId
            if (cachedAudioNormalizationEnabled && preFetchedIncomingMediaId != incomingId) {
                scope.launch(Dispatchers.IO) {
                    val fmt = runCatching { database.format(incomingId).first() }.getOrNull()
                    preFetchedIncomingMediaId = incomingId
                    preFetchedIncomingLoudnessDb = fmt?.loudnessDb ?: fmt?.perceptualLoudnessDb
                }
            }
            if (djEngine.enabled) {
                djEngine.hydrate(upcomingMediaIds(targetIndex))
                djEngine.schedulePreAnalysis(
                    item = incomingItem,
                    afterMs = delayMs - DjEngine.PROBE_LEAD_MS,
                    guardMediaId = targetMediaId,
                    currentMediaId = { player.currentMediaItem?.mediaId },
                )
            }
        }

        crossfadeTriggerJob = scope.launch {
            delay(delayMs)
            if (isActive && crossfadeEnabled && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId && !sleepTimer.pauseWhenSongEnd) {
                val liveDuration = player.duration
                if (liveDuration == C.TIME_UNSET || liveDuration <= crossfadeDuration) {
                    return@launch
                }
                val liveTriggerTime = djEngine.transitionPointMs(
                    targetMediaId,
                    liveDuration,
                    crossfadeDuration.toLong(),
                )
                val prematureToleranceMs = 1500L
                if (player.currentPosition < liveTriggerTime - prematureToleranceMs) {
                    scheduleCrossfade()
                } else {
                    startCrossfade()
                }
            }
        }
    }

    /** Media ids of the next few queue entries in actual playback (shuffle/repeat) order, for analysis hydration. */
    private fun upcomingMediaIds(fromIndex: Int): List<String> {
        val ids = mutableListOf<String>()
        player.currentMediaItem?.mediaId?.let(ids::add)
        val timeline = player.currentTimeline
        val indices = collectUpcomingWindowIndices(
            firstIndex = fromIndex,
            maxCount = DJ_HYDRATE_LOOKAHEAD,
            nextIndexOf = { idx ->
                if (timeline.isEmpty) C.INDEX_UNSET
                else timeline.getNextWindowIndex(idx, player.repeatMode, player.shuffleModeEnabled)
            },
        )
        for (idx in indices) {
            if (idx in 0 until player.mediaItemCount) {
                ids.add(player.getMediaItemAt(idx).mediaId)
            }
        }
        return ids
    }

    private fun isNextItemGapless(): Boolean {
        val current = player.currentMediaItem?.mediaMetadata ?: return false
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return false
        val next = player.getMediaItemAt(nextIndex).mediaMetadata
        return isGaplessAlbumTransition(
            repeatMode = player.repeatMode,
            currentAlbumTitle = current.albumTitle?.toString(),
            nextAlbumTitle = next.albumTitle?.toString(),
        )
    }

    private var crossfadeSyncListener: Player.Listener? = null

    private fun extractShuffleOrder(timeline: Timeline): IntArray? {
        if (timeline.isEmpty) return null
        val count = timeline.windowCount
        val visited = BooleanArray(count)
        val result = ArrayList<Int>(count)
        var idx = timeline.getFirstWindowIndex(true)
        while (idx != C.INDEX_UNSET && idx in 0 until count && !visited[idx]) {
            visited[idx] = true
            result.add(idx)
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
        }
        if (result.size < count) {
            for (i in 0 until count) {
                if (!visited[i]) result.add(i)
            }
        }
        return result.toIntArray()
    }

    private fun cancelActiveCrossfade(restoreVolume: Boolean = true) {
        crossfadeGeneration++
        crossfadeTriggerJob?.cancel()
        crossfadeTriggerJob = null
        val activeCrossfadeJob = crossfadeJob
        crossfadeJob = null
        activeCrossfadeJob?.cancel()
        beatAlignJob?.cancel()
        beatAlignJob = null
        val wasTempoGliding = isTempoGliding || tempoGlideJob?.isActive == true
        tempoGlideJob?.cancel()
        tempoGlideJob = null
        isTempoGliding = false

        crossfadeSyncListener?.let { listener ->
            if (playerInitialized.value) {
                runCatching { player.removeListener(listener) }
            }
        }
        crossfadeSyncListener = null

        secondaryPlayer?.let { sec ->
            sec.removeListener(secondaryPlayerListener)
            releasePlayerResources(sec)
            runCatching {
                sec.stop()
                sec.clearMediaItems()
                sec.release()
            }
        }
        secondaryPlayer = null

        djEngine.stopTailEffects(fadingPlayer, if (playerInitialized.value) player else null)
        djEngine.openFilters(if (playerInitialized.value) player else null, fadingPlayer)

        fadingPlayer?.let { fading ->
            fading.removeListener(this)
            fading.removeListener(sleepTimer)
            releasePlayerResources(fading)
            runCatching {
                fading.stop()
                fading.clearMediaItems()
                fading.release()
            }
        }
        fadingPlayer = null
        releaseFadingLoudnessEnhancer()
        isCrossfading = false
        currentFadeInGain = 0f
        currentFadeOutGain = 1f
        if (playerInitialized.value && !isServiceDestroyed) {
            if (djEngine.activePlanNeedsSpeedReset || wasTempoGliding) {
                runCatching { player.playbackParameters = userPlaybackParameters }
            }
            if (restoreVolume) {
                applyLiveVolumes()
            }
        }
        syncEvictorProtectedMediaIds()
        djEngine.clearActivePlan(if (playerInitialized.value) player.currentMediaItem?.mediaId else null)
    }

    private fun startCrossfade() {
        if (isCrossfading || isServiceDestroyed) return
        djEngine.releaseProbe()

        val savedRepeatMode = player.repeatMode
        val savedShuffleEnabled = player.shuffleModeEnabled
        val existingShuffleOrder = if (savedShuffleEnabled) extractShuffleOrder(player.currentTimeline) else null

        // For repeat-one, crossfade back into the same track
        val targetIndex = if (savedRepeatMode == REPEAT_MODE_ONE) {
            player.currentMediaItemIndex
        } else {
            player.nextMediaItemIndex
        }
        if (targetIndex == C.INDEX_UNSET) return

        val outgoingMediaId = player.currentMediaItem?.mediaId
        val incomingMediaId = player.getMediaItemAt(targetIndex).mediaId
        // Flush the outgoing track's now-complete energy profile before the
        // player is handed over — this is the only moment its outro exists.
        outgoingMediaId?.let { djEngine.captureEnergyProfile(player, it) }
        val djMixPlan = djEngine.planTransition(
            outgoingMediaId,
            incomingMediaId,
            outgoingDurationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
        )

        val secPlayer = createExoPlayer(publishAsActive = true, publishToFlow = false)
        secondaryPlayer = secPlayer
        secPlayer.addListener(secondaryPlayerListener)

        if (djMixPlan != null && djMixPlan.tier != DjMixTier.PLAIN_CROSSFADE) {
            secPlayer.setOffloadEnabled(false)
            secPlayer.playbackParameters =
                PlaybackParameters(djMixPlan.incomingSpeedAdjustment, djMixPlan.incomingPitchAdjustment)
            Timber.tag(TAG).d(
                "DJ mix: ${djMixPlan.tier} tempo=${djMixPlan.incomingSpeedAdjustment} " +
                    "pitch=${djMixPlan.incomingPitchShiftSemitones} semitones"
            )
        } else {
            // Preserve the user's custom speed/pitch across plain crossfades.
            secPlayer.playbackParameters = userPlaybackParameters
        }

        val itemCount = player.mediaItemCount
        val items = ArrayList<MediaItem>(itemCount)
        for (i in 0 until itemCount) {
            items.add(player.getMediaItemAt(i))
        }

        secPlayer.setMediaItems(items)
        val incomingStartMs = if (djMixPlan != null && djMixPlan.tier != DjMixTier.PLAIN_CROSSFADE) {
            djEngine.incomingStartMs(incomingMediaId)
        } else {
            0L
        }
        Timber.tag("DjEngine").d(
            "CROSSFADE start | outgoing=${outgoingMediaId} at ${player.currentPosition}ms/" +
                "${player.duration}ms | incoming=${incomingMediaId} seek=${incomingStartMs}ms | " +
                "fade=${crossfadeDuration.toLong()}ms"
        )
        secPlayer.seekTo(targetIndex, incomingStartMs)
        djEngine.prepareIncomingAnalysis(secPlayer, incomingMediaId, incomingStartMs)
        secPlayer.volume = 0f

        // Preserve existing shuffle permutation & repeat state without re-shuffling.
        secPlayer.repeatMode = savedRepeatMode
        if (existingShuffleOrder != null) {
            secPlayer.setShuffleOrder(DefaultShuffleOrder(existingShuffleOrder, System.currentTimeMillis()))
        }
        secPlayer.shuffleModeEnabled = savedShuffleEnabled

        preferredDeviceId?.let { id ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val dev = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .find { it.id == id && it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                secPlayer.setPreferredAudioDevice(dev)
            }
        }

        secPlayer.prepare()
        djEngine.armIncomingFilter(secPlayer)
        djEngine.startTailEffect(player, secPlayer, crossfadeDuration.toLong())
        startIncomingOnBeat(secPlayer, djMixPlan, outgoingMediaId)

        performCrossfadeSwap()
    }

    /**
     * Releases the incoming player exactly on one of the outgoing track's
     * beats, which is the difference between two tracks playing at the same
     * tempo and two tracks actually beatmatched.
     */
    private fun startIncomingOnBeat(secPlayer: ExoPlayer, plan: DjMixPlan?, outgoingMediaId: String?) {
        if (plan == null || plan.tier == DjMixTier.PLAIN_CROSSFADE) {
            secPlayer.playWhenReady = true
            return
        }

        val grid = djEngine.analysisFor(outgoingMediaId)?.grid?.takeIf { it.bpm > 0f }
        if (grid == null) {
            Timber.tag("DjEngine").d("START incoming immediately (no usable beat grid)")
            secPlayer.playWhenReady = true
            return
        }

        beatAlignJob?.cancel()
        beatAlignJob = scope.launch {
            // Wait for incoming stream (including YT Premium WEB_REMIX 1.5-5s resolve)
            // to reach STATE_READY BEFORE measuring beat offset against fadingPlayer.
            val ready = djEngine.awaitIncomingReady(secPlayer)
            if (!isActive || isServiceDestroyed || !isCrossfading || secPlayer !== player) return@launch
            val fading = fadingPlayer
            if (fading == null || !fading.playWhenReady) return@launch
            if (!ready) {
                if (secPlayer.playbackState != Player.STATE_ENDED) {
                    runCatching { secPlayer.playWhenReady = true }
                }
                return@launch
            }
            val position = fading.currentPosition.coerceAtLeast(0L)
            val waitMs = (grid.beatAtOrAfter(position) - position).toLong()
            if (waitMs in 1..MAX_BEAT_ALIGN_WAIT_MS) {
                Timber.tag("DjEngine").d("START incoming in ${waitMs}ms, on the next outgoing beat")
                delay(waitMs)
            }
            if (isActive &&
                !isServiceDestroyed &&
                isCrossfading &&
                secPlayer === player &&
                fadingPlayer?.playWhenReady == true &&
                secPlayer.playbackState != Player.STATE_ENDED
            ) {
                runCatching { secPlayer.playWhenReady = true }
            }
        }
    }

    /**
     * Unwinds the transition's tempo lock gradually instead of snapping.
     */
    private fun glideSpeedBackToNormal() {
        val target = player
        val targetParams = userPlaybackParameters
        val parameters = runCatching { target.playbackParameters }.getOrNull() ?: return
        val startSpeed = parameters.speed
        val startPitch = parameters.pitch
        val targetSpeed = targetParams.speed
        val targetPitch = targetParams.pitch
        if (kotlin.math.abs(startSpeed - targetSpeed) <= 0.001f &&
            kotlin.math.abs(startPitch - targetPitch) <= 0.001f
        ) return

        if (kotlin.math.abs(startSpeed - targetSpeed) <= 0.02f &&
            kotlin.math.abs(startPitch - targetPitch) <= 0.001f
        ) {
            isTempoGliding = true
            try {
                runCatching { target.playbackParameters = targetParams }
            } finally {
                isTempoGliding = false
            }
            return
        }

        tempoGlideJob?.cancel()
        var currentGlideJob: Job? = null
        currentGlideJob = scope.launch {
            isTempoGliding = true
            var completed = false
            try {
                val steps = TEMPO_GLIDE_STEPS
                for (i in 1..steps) {
                    val progress = i / steps.toFloat()
                    runCatching {
                        target.playbackParameters = PlaybackParameters(
                            startSpeed + (targetSpeed - startSpeed) * progress,
                            startPitch + (targetPitch - startPitch) * progress,
                        )
                    }
                    delay(TEMPO_GLIDE_MS / steps)
                }
                runCatching { target.playbackParameters = targetParams }
                completed = true
            } finally {
                if (tempoGlideJob === currentGlideJob) {
                    tempoGlideJob = null
                    isTempoGliding = false
                }
                if (completed) {
                    lastPlaybackSpeed = targetParams.speed
                    if (playerInitialized.value && !isServiceDestroyed && !isCrossfading && player.isPlaying) {
                        scheduleCrossfade()
                    }
                }
            }
        }
        tempoGlideJob = currentGlideJob
    }

    private fun performCrossfadeSwap() {
        val nextPlayer = secondaryPlayer ?: return
        isCrossfading = true
        currentFadeInGain = 0f
        currentFadeOutGain = 1f
        crossfadeJob?.cancel()
        val currentPlayer = player

        // Preserve outgoing player's LoudnessEnhancer brake until cleanupCrossfade() so the
        // outgoing track never surges +3..+15 dB at t=0 of the swap.
        loudnessEnhancerJob?.cancel()
        loudnessEnhancerJob = null
        releaseFadingLoudnessEnhancer()
        fadingLoudnessEnhancer = loudnessEnhancer
        fadingLoudnessSessionId = loudnessEnhancerSessionId
        fadingLinearNormalizationGain = linearNormalizationGain
        loudnessEnhancer = null
        loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
        val incomingMediaId = nextPlayer.currentMediaItem?.mediaId
        val preLoudness = if (incomingMediaId != null && preFetchedIncomingMediaId == incomingMediaId) {
            preFetchedIncomingLoudnessDb
        } else {
            null
        }
        linearNormalizationGain = if (cachedAudioNormalizationEnabled && preLoudness != null) {
            val preGainMb = ((-preLoudness.toFloat()) * 100).toInt().coerceIn(MIN_GAIN_MB, MAX_GAIN_MB)
            if (preGainMb < 0) Math.pow(10.0, preGainMb / 2000.0).toFloat().coerceIn(0.15f, 1.0f) else 1.0f
        } else {
            1.0f
        }

        fadingPlayer = currentPlayer
        player = nextPlayer
        pendingInternalPauses = 0
        _playerFlow.value = player
        secondaryPlayer = null

        fadingPlayer?.removeListener(this)
        fadingPlayer?.removeListener(sleepTimer)
        // Prevent the outgoing player from auto-advancing into the next track (double audio)
        // or letting SilenceSkippingAudioProcessor chop off DJ tail effects.
        fadingPlayer?.let { fading ->
            runCatching {
                fading.repeatMode = REPEAT_MODE_OFF
                fading.shuffleModeEnabled = false
                fading.skipSilenceEnabled = false
                val fadingIdx = fading.currentMediaItemIndex
                if (fadingIdx != C.INDEX_UNSET && fadingIdx + 1 < fading.mediaItemCount) {
                    fading.removeMediaItems(fadingIdx + 1, fading.mediaItemCount)
                }
            }
        }

        crossfadeSyncListener?.let { oldListener ->
            runCatching { currentPlayer.removeListener(oldListener) }
        }
        val syncListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val fading = fadingPlayer
                if (isCrossfading && fading != null) {
                    if (isPlaying) {
                        fading.play()
                    } else if (!player.playWhenReady) {
                        fading.pause()
                    }
                } else {
                    runCatching { player.removeListener(this) }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                val fading = fadingPlayer
                if (isCrossfading && fading != null) {
                    fading.playWhenReady = playWhenReady
                } else {
                    runCatching { player.removeListener(this) }
                }
            }
        }
        crossfadeSyncListener = syncListener
        player.addListener(syncListener)

        nextPlayer.removeListener(secondaryPlayerListener)
        nextPlayer.addListener(this)
        nextPlayer.addListener(sleepTimer)

        sleepTimer.player = player

        try {
            (mediaSession as MediaSession).player = player
        } catch (e: Exception) {
            timber.log.Timber.e(e, "Failed to swap player in MediaSession")
        }

        handleTrackTransitionSideEffects(
            mediaItem = player.currentMediaItem,
            reason = Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            isCrossfadeSwap = true,
        )

        val generation = ++crossfadeGeneration
        crossfadeJob = scope.launch {
            val duration = crossfadeDuration.toLong().coerceAtLeast(100L)
            val steps = (duration / 40L).toInt().coerceIn(40, 180)
            val stepTime = (duration / steps).coerceAtLeast(16L)
            var completedNormally = false
            var stalledOrErrored = false

            try {
                for (i in 0..steps) {
                    if (!isActive || generation != crossfadeGeneration) break
                    // Pause volume ramp while paused or buffering, with a 10s watchdog for buffer stalls.
                    // Keep applying live mute/volume/ducking to fadingPlayer while waiting.
                    var bufferStalledMs = 0L
                    while (!player.isPlaying && isActive && generation == crossfadeGeneration) {
                        applyLiveVolumes()
                        delay(100)
                        if (player.playWhenReady) {
                            bufferStalledMs += 100L
                            if (bufferStalledMs >= 10_000L) {
                                Timber.tag(TAG).w("Crossfade incoming player stalled buffering; aborting fade cleanly")
                                stalledOrErrored = true
                                break
                            }
                        } else {
                            bufferStalledMs = 0L
                        }
                    }
                    if (!isActive || generation != crossfadeGeneration || stalledOrErrored) break

                    val progress = i / steps.toFloat()
                    val (fadeIn, fadeOut) = computeCrossfadeVolumes(progress)
                    currentFadeInGain = fadeIn
                    currentFadeOutGain = fadeOut

                    try {
                        applyLiveVolumes()
                        djEngine.driveFilterSweep(fadingPlayer, player, progress)
                    } catch (e: Exception) {
                        stalledOrErrored = true
                        break
                    }

                    delay(stepTime)
                }
                completedNormally = isActive && generation == crossfadeGeneration && !stalledOrErrored
            } finally {
                if (generation == crossfadeGeneration) {
                    if (!completedNormally && !isServiceDestroyed && playerInitialized.value && player.playWhenReady) {
                        // Smooth 180ms micro-ramp instead of an abrupt jump on stall/abort.
                        withContext(kotlinx.coroutines.NonCancellable) {
                            val startIn = currentFadeInGain
                            val startOut = currentFadeOutGain
                            val rampSteps = 6
                            for (r in 1..rampSteps) {
                                if (generation != crossfadeGeneration || isServiceDestroyed) break
                                val frac = r / rampSteps.toFloat()
                                currentFadeInGain = startIn + (1f - startIn) * frac
                                currentFadeOutGain = startOut * (1f - frac)
                                applyLiveVolumes()
                                delay(30L)
                            }
                        }
                    }
                    if (generation == crossfadeGeneration) {
                        currentFadeInGain = 1f
                        currentFadeOutGain = 0f
                        runCatching { fadingPlayer?.volume = 0f }
                        runCatching { player.volume = effectiveVolume(linearNormalizationGain) }
                        runCatching { cleanupCrossfade(completedNormally = completedNormally) }
                    }
                }
            }
        }
    }

    private fun cleanupCrossfade(completedNormally: Boolean = true) {
        beatAlignJob?.cancel()
        beatAlignJob = null
        crossfadeSyncListener?.let { listener ->
            if (playerInitialized.value) {
                runCatching { player.removeListener(listener) }
            }
        }
        crossfadeSyncListener = null
        // Stop the effects before reopening the filters, not after: a running
        // loop-filter ramp would otherwise re-close the high-pass on a player
        // that is now the primary one.
        djEngine.stopTailEffects(fadingPlayer, player)
        djEngine.openFilters(player, fadingPlayer)
        releasePlayerResources(fadingPlayer)
        val outgoingMediaId = fadingPlayer?.currentMediaItem?.mediaId
        fadingPlayer?.stop()
        fadingPlayer?.clearMediaItems()
        fadingPlayer?.release()
        fadingPlayer = null
        releaseFadingLoudnessEnhancer()
        isCrossfading = false
        currentFadeInGain = 0f
        currentFadeOutGain = 1f
        syncEvictorProtectedMediaIds()
        val protectedAfterFade = liveProtectedMediaIds()
        if (outgoingMediaId != null && outgoingMediaId !in protectedAfterFade) {
            activeStreamNamespaceByMediaId.remove(outgoingMediaId)
            forceStandardAudioMediaIds.remove(outgoingMediaId)
            losslessStallCount.remove(outgoingMediaId)
            tidalFallbackToStandardMediaIds.remove(outgoingMediaId)
        }
        if (isSongCacheDisabled) {
            val gen = cachePolicyGeneration.get()
            cachePolicyScope.launch {
                if (cachePolicyGeneration.get() != gen || !isSongCacheDisabled || currentMaxSongCacheBytes != 0L) return@launch
                if (outgoingMediaId != null && activeSongId != outgoingMediaId) {
                    val existingExtra = runCatching {
                        playerCache.keys.filter { it.startsWith("$outgoingMediaId#") }
                    }.getOrDefault(emptyList())
                    QualityChangeCachePolicy.resolveCandidateCacheKeys(
                        outgoingMediaId,
                        "$outgoingMediaId#stream_HIGH",
                        extraExistingKeys = existingExtra,
                    ).forEach { key ->
                        if (cachePolicyGeneration.get() != gen || !isSongCacheDisabled || currentMaxSongCacheBytes != 0L) {
                            return@launch
                        }
                        if (!playerCacheEvictor.isKeyProtected(key)) {
                            runCatching { playerCache.removeResource(key) }
                        }
                    }
                }
                if (cachePolicyGeneration.get() == gen && isSongCacheDisabled && currentMaxSongCacheBytes == 0L) {
                    playerCacheEvictor.updateMaxBytes(playerCache, 0L)
                }
            }
        }
        if (completedNormally) {
            sleepTimer.notifySongTransition()
        }

        if (djEngine.activePlanNeedsSpeedReset) {
            glideSpeedBackToNormal()
        }
        djEngine.clearActivePlan(if (playerInitialized.value) player.currentMediaItem?.mediaId else null)
    }

    private fun updateListenBrainz(title: String, artistNames: String, releaseName: String, durationMs: Long, isFinished: Boolean, startMs: Long = 0, endMs: Long = 0, positionMs: Long = 0) {
        val cleanToken = listenBrainzToken.trim()
        if (!listenBrainzEnabled || cleanToken.isBlank()) return
        scope.launch {
            if (isFinished) {
                com.convx.music.ui.screens.settings.ListenBrainzManager.submitFinished(
                    context = this@MusicService,
                    token = cleanToken,
                    title = title,
                    artistNames = artistNames,
                    releaseName = releaseName,
                    durationMs = durationMs,
                    startMs = startMs,
                    endMs = endMs
                )
            } else {
                com.convx.music.ui.screens.settings.ListenBrainzManager.submitPlayingNow(
                    context = this@MusicService,
                    token = cleanToken,
                    title = title,
                    artistNames = artistNames,
                    releaseName = releaseName,
                    durationMs = durationMs,
                    positionMs = positionMs
                )
            }
        }
    }

    private fun checkAndSubmitListenBrainzFinished() {
        val now = System.currentTimeMillis()
        if (listenBrainzResumeTs > 0L) {
            listenBrainzAccumulatedListenMs += (now - listenBrainzResumeTs).coerceAtLeast(0L)
            listenBrainzResumeTs = 0L
        }
        val mediaId = listenBrainzCurrentMediaId
        val startTs = listenBrainzCurrentStartTs
        val listenedMs = listenBrainzAccumulatedListenMs
        listenBrainzCurrentStartTs = 0L
        listenBrainzCurrentMediaId = null
        listenBrainzAccumulatedListenMs = 0L
        listenBrainzResumeTs = 0L

        if (mediaId != null && startTs > 0L && listenedMs > 0L) {
            scope.launch {
                val mediaMetadata = player.mediaItems.find { it.mediaId == mediaId }?.metadata
                val dbSong = if (mediaMetadata == null) database.song(mediaId).first() else null

                val title = mediaMetadata?.title ?: dbSong?.song?.title ?: return@launch
                val artistNames = mediaMetadata?.artists?.joinToString(" & ") { it.name }
                    ?: dbSong?.artists?.joinToString(" & ") { it.name } ?: ""
                val releaseName = mediaMetadata?.album?.title ?: dbSong?.album?.title ?: ""
                val durationMs = mediaMetadata?.duration?.takeIf { it > 0 }?.times(1000L)
                    ?: dbSong?.song?.duration?.takeIf { it > 0 }?.times(1000L) ?: 0L

                val minRequiredMs = if (durationMs > 0L) {
                    minOf(durationMs / 2L, 240_000L).coerceAtLeast(minOf(durationMs, 5_000L))
                } else {
                    30_000L
                }
                if (listenedMs < minRequiredMs) return@launch

                updateListenBrainz(title, artistNames, releaseName, durationMs, isFinished = true, startMs = startTs, endMs = now)
            }
        }
    }

    private fun checkAndSubmitListenBrainzPlayingNow(mediaId: String) {
        scope.launch {
            val mediaMetadata = player.mediaItems.find { it.mediaId == mediaId }?.metadata
            val dbSong = if (mediaMetadata == null) database.song(mediaId).first() else null

            val title = mediaMetadata?.title ?: dbSong?.song?.title ?: return@launch
            val artistNames = mediaMetadata?.artists?.joinToString(" & ") { it.name }
                ?: dbSong?.artists?.joinToString(" & ") { it.name } ?: ""
            val releaseName = mediaMetadata?.album?.title ?: dbSong?.album?.title ?: ""
            val durationMs = mediaMetadata?.duration?.takeIf { it != -1 }?.times(1000L)
                ?: dbSong?.song?.duration?.takeIf { it != -1 }?.times(1000L) ?: 0L

            updateListenBrainz(title, artistNames, releaseName, durationMs, isFinished = false)
        }
    }

    companion object {
        /** Widget progress repaint cadence while playing with the screen on. */
        private const val WIDGET_PROGRESS_INTERVAL_MS = 1000L
        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val YOUTUBE_PLAYLIST = "youtube_playlist"
        const val SEARCH = "search"
        const val SHUFFLE_ACTION = "__shuffle__"

        const val CHANNEL_ID = "music_channel_01"
        const val NOTIFICATION_ID = 888
        const val ERROR_CODE_NO_STREAM = 1000001
        private const val CHUNK_LENGTH = 10 * 1024 * 1024L // 10MB chunk instead of 512KB to prevent cutoffs
        const val PERSISTENT_QUEUE_FILE = "persistent_queue.data"
        const val PERSISTENT_AUTOMIX_FILE = "persistent_automix.data"
        const val PERSISTENT_PLAYER_STATE_FILE = "persistent_player_state.data"
        const val MAX_CONSECUTIVE_ERR = 5
        const val MAX_RETRY_COUNT = 10
        // Constants for audio normalization
        private const val MAX_GAIN_MB = 300 // Maximum gain in millibels (3 dB)
        private const val MIN_GAIN_MB = -1500 // Minimum gain in millibels (-15 dB)

        private const val TAG = "MusicService"

        /** Queue entries ahead of the current one to hydrate analysis for. */
        private const val DJ_HYDRATE_LOOKAHEAD = 3

        /** Longest we will hold the incoming track back to land on a beat â€”
         *  one beat at 60 BPM. Anything longer means the grid is wrong. */
        private const val MAX_BEAT_ALIGN_WAIT_MS = 1_000L

        /** Roughly 8-16 beats of smooth tempo glide (~120ms/step) after a DJ transition. */
        private const val TEMPO_GLIDE_MS = 6_000L
        private const val TEMPO_GLIDE_STEPS = 50

        /** Ceiling on how long an audio duck is allowed to hold the volume at
         *  20% before it is force-restored (some devices never send the gain). */
        private const val DUCK_RESTORE_MS = 10_000L

        @Volatile
        var isRunning = false
            private set

        /**
         * Damped constant-gain S-curve for crossfade volume ramps.
         * Keeps `fadeIn + fadeOut <= 1.05` across `0..1` (eliminating the +3 dB midpoint
         * bulge of raw sin/cos) while keeping smooth ease-in/ease-out endpoints.
         */
        internal fun computeCrossfadeVolumes(progress: Float): Pair<Float, Float> {
            val t = progress.coerceIn(0f, 1f)
            val s = t * t * (3f - 2f * t)
            val eqIn = sin(t * (PI / 2.0)).toFloat()
            val eqOut = cos(t * (PI / 2.0)).toFloat()
            val fadeIn = (s * 0.90f + eqIn * 0.10f).coerceIn(0f, 1f)
            val fadeOut = ((1f - s) * 0.90f + eqOut * 0.10f).coerceIn(0f, 1f)
            return fadeIn to fadeOut
        }

        /**
         * Returns true only when two distinct sequential tracks share an album title.
         * Never blocks `REPEAT_MODE_ONE` (which repeats the same track into itself).
         */
        internal fun isGaplessAlbumTransition(
            repeatMode: Int,
            currentAlbumTitle: String?,
            nextAlbumTitle: String?,
        ): Boolean {
            if (repeatMode == REPEAT_MODE_ONE) return false
            return currentAlbumTitle != null && currentAlbumTitle == nextAlbumTitle
        }

        /**
         * Walks up to [maxCount] upcoming window indices following the provided timeline step
         * function (honoring shuffle & repeat) while avoiding cycles.
         */
        internal fun collectUpcomingWindowIndices(
            firstIndex: Int,
            maxCount: Int,
            nextIndexOf: (Int) -> Int,
        ): List<Int> {
            if (firstIndex == C.INDEX_UNSET || maxCount <= 0) return emptyList()
            val result = ArrayList<Int>(maxCount)
            val visited = HashSet<Int>(maxCount)
            var index = firstIndex
            while (index != C.INDEX_UNSET && result.size < maxCount && visited.add(index)) {
                result.add(index)
                index = nextIndexOf(index)
            }
            return result
        }
    }
}

/**
 * Tolerates serialVersionUID mismatches on `com.convx.music.models.*` persisted queue/state
 * classes across app upgrades when the serialized field names and type codes still match.
 */
internal class CompatObjectInputStream(
    inputStream: java.io.InputStream,
) : ObjectInputStream(inputStream) {
    override fun readClassDescriptor(): java.io.ObjectStreamClass {
        val streamDesc = super.readClassDescriptor()
        if (!streamDesc.name.startsWith("com.convx.music.models.")) return streamDesc
        val localClass = runCatching { Class.forName(streamDesc.name) }.getOrNull() ?: return streamDesc
        val localDesc = java.io.ObjectStreamClass.lookup(localClass) ?: return streamDesc
        if (streamDesc.serialVersionUID == localDesc.serialVersionUID) return streamDesc
        val streamFields = streamDesc.fields.map { it.name to (it.typeString ?: it.typeCode.toString()) }
        val localFields = localDesc.fields.map { it.name to (it.typeString ?: it.typeCode.toString()) }
        return if (streamFields == localFields) localDesc else streamDesc
    }
}
