/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback
import timber.log.Timber
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest

import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.database.DatabaseProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.music.innertube.YouTube
import com.convx.music.constants.AudioQuality
import com.convx.music.constants.DownloadQualityKey
import com.convx.music.constants.IpVersionKey
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.FormatEntity
import com.convx.music.db.entities.SongEntity
import com.convx.music.di.DownloadCache
import com.convx.music.di.PlayerCache
import com.convx.music.ui.utils.fullResArtworkDiskCacheKey
import com.convx.music.ui.utils.resize
import com.convx.music.constants.AutoDownloadOnLikeKey
import com.convx.music.utils.YTPlayerUtils
import com.convx.music.utils.enumPreference
import com.convx.music.utils.get
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import com.convx.music.utils.dataStore
import java.util.Locale
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.time.LocalDateTime
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@UnstableApi
@Singleton
class DownloadUtil
@Inject
constructor(
    @ApplicationContext context: Context,
    val database: MusicDatabase,
    val databaseProvider: DatabaseProvider,
    @DownloadCache val downloadCache: SimpleCache,
    @PlayerCache val playerCache: SimpleCache,
) {
    private data class CachedStreamUrl(
        val url: String,
        val userAgent: String,
        val quality: AudioQuality,
        val expiresAtMs: Long,
    )

    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    private val downloadQuality by enumPreference(context, DownloadQualityKey, AudioQuality.HIGH)
    private val ipVersion by enumPreference(context, IpVersionKey, IpVersion.AUTO)
    private val songUrlCache = ConcurrentHashMap<String, CachedStreamUrl>()
    private val appContext: Context = context

    private sealed interface DownloadDbOp {
        data class SingleUpdate(
            val songId: String,
            val isDownloaded: Boolean,
            val dateDownload: LocalDateTime?,
        ) : DownloadDbOp

        data object ReconcileStartup : DownloadDbOp
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dbUpdateChannel = Channel<DownloadDbOp>(Channel.UNLIMITED)
    private val downloadsLock = Any()
    private val removedDuringInit = ConcurrentHashMap.newKeySet<String>()
    val downloadsLoaded = CompletableDeferred<Unit>()

    val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    private fun isLocalSongId(songId: String): Boolean =
        songId.startsWith("content://") || songId.startsWith("file://") || songId.startsWith("/")

    init {
        // Auto-download-on-like watches the `liked` column instead of hooking the
        // like action: the hook used to live in MusicService.toggleLike(), which
        // only the player screen's like button and the media-session action ever
        // reach. Liking from a song/queue/selection menu, a swipe, or the YouTube
        // sync writes the same column and never triggered a download.
        // Gate the Room query behind AutoDownloadOnLikeKey so we don't pay for a
        // full `likedSongIds` query on every song mutation when the feature is off.
        scope.launch {
            var known: Set<String>? = null
            appContext.dataStore.data
                .map { it[AutoDownloadOnLikeKey] ?: false }
                .distinctUntilChanged()
                .flatMapLatest { enabled ->
                    if (!enabled) {
                        flowOf(null)
                    } else {
                        database.likedSongIds()
                            .map { it.toSet() }
                            .distinctUntilChanged()
                    }
                }
                .collect { current ->
                    if (current == null) {
                        known = null
                        return@collect
                    }
                    val previous = known
                    known = current
                    // The first emission is the existing library, not a batch of new
                    // likes — seeding it stops a fresh start from queueing everything.
                    if (previous == null) return@collect
                    downloadsLoaded.await()

                    for (songId in current - previous) {
                        if (isLocalSongId(songId)) continue
                        val existingDownload = downloads.value[songId]
                        if (existingDownload != null && existingDownload.state != Download.STATE_FAILED) continue
                        runCatching {
                            val title = database.songTitle(songId).orEmpty()
                            DownloadService.sendAddDownload(
                                appContext,
                                ExoDownloadService::class.java,
                                DownloadRequest.Builder(songId, songId.toUri())
                                    .setCustomCacheKey(songId)
                                    .setData(title.toByteArray())
                                    .build(),
                                false,
                            )
                        }.onFailure {
                            // Backgrounded apps can be blocked from starting the download
                            // service; losing one auto-download must not kill the collector.
                            Timber.e(it, "Auto-download on like failed for $songId")
                        }
                    }
                }
        }
    }

    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            OkHttpDataSource.Factory(
                OkHttpClient.Builder()
                    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .dns(object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            val addresses = Dns.SYSTEM.lookup(hostname)
                            return when (this@DownloadUtil.ipVersion) {
                                IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                                IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                                IpVersion.AUTO -> addresses
                            }
                        }
                    })
                    .proxySelector(object : java.net.ProxySelector() {
                        override fun select(uri: java.net.URI?): List<java.net.Proxy> =
                            listOf(YouTube.proxy ?: java.net.Proxy.NO_PROXY)

                        override fun connectFailed(
                            uri: java.net.URI?,
                            sa: java.net.SocketAddress?,
                            ioe: java.io.IOException?,
                        ) {}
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
                    .build(),
            ),
        ) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")

            val currentQuality = downloadQuality
            songUrlCache[mediaId]
                ?.takeIf { it.quality == currentQuality && it.expiresAtMs > System.currentTimeMillis() }
                ?.let { cached ->
                    return@Factory dataSpec.buildUpon()
                        .setUri(cached.url.toUri())
                        .setHttpRequestHeaders(mapOf("User-Agent" to cached.userAgent))
                        .build()
                }

            val playbackData = runBlocking(Dispatchers.IO) {
                withTimeout(25_000L) {
                    YTPlayerUtils.playerResponseForPlayback(
                        mediaId,
                        audioQuality = currentQuality,
                        connectivityManager = connectivityManager,
                        context = appContext,
                        // Downloads stay YouTube so the offline cache (keyed by videoId)
                        // never mixes FLAC and Opus bytes.
                        allowLossless = false,
                    )
                }
            }.getOrThrow()
            val format = playbackData.format

            val fallbackThumb = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url?.resize(1200, 1200)
            val resolvedThumb: String? = database.delegate.runInTransaction(
                Callable {
                    database.run {
                        // Always persist the actual downloaded stream format so offline playback
                        // metadata matches the bytes stored in downloadCache (never keep stale FLAC info).
                        upsert(
                            FormatEntity(
                                id = mediaId,
                                itag = format.itag,
                                mimeType = format.mimeType.split(";")[0],
                                codecs = format.mimeType.split("codecs=").getOrNull(1)?.removeSurrounding("\"") ?: "mp4a.40.2",
                                bitrate = format.bitrate,
                                sampleRate = format.audioSampleRate,
                                contentLength = format.contentLength ?: 0L,
                                loudnessDb = playbackData.audioConfig?.loudnessDb,
                                perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                                playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                            ),
                        )

                        val now = LocalDateTime.now()
                        // Targeted UPDATE avoids read-modify-write races that could clobber `liked` or `totalPlayTime`.
                        val updatedRows = updateDownloadStartInfo(mediaId, now, fallbackThumb)
                        if (updatedRows == 0) {
                            insert(
                                SongEntity(
                                    id = mediaId,
                                    title = playbackData.videoDetails?.title ?: "Unknown",
                                    duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
                                    thumbnailUrl = fallbackThumb,
                                    dateDownload = now,
                                    isDownloaded = false,
                                )
                            )
                        }

                        getSongByIdBlocking(mediaId)?.song?.thumbnailUrl ?: fallbackThumb
                    }
                }
            )

            // Enqueue Coil pre-cache outside Room transaction lock so SQLite writes never stall on DiskCache init.
            resolvedThumb?.let { url ->
                val imageLoader = SingletonImageLoader.get(context)
                val fullUrl = url.resize(1200, 1200)
                imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(fullUrl)
                        .diskCacheKey(fullResArtworkDiskCacheKey(fullUrl))
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                )
                val listThumbPx = (48f * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
                listOf(url.resize(544, 544), url.resize(listThumbPx, listThumbPx))
                    .distinct()
                    .forEach { sizedUrl ->
                        imageLoader.enqueue(
                            ImageRequest.Builder(context)
                                .data(sizedUrl)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                        )
                    }
            }

            // Stream URL for caching and downloading — ExoPlayer's CacheWriter handles
            // progressive range requests via standard HTTP Range headers; do not append &range=
            // which conflicts with Google Video CDN and stalls or truncates downloads.
            val streamUrl = playbackData.streamUrl
            val clientUa = playbackData.clientUserAgent

            songUrlCache[mediaId] = CachedStreamUrl(
                url = streamUrl,
                userAgent = clientUa,
                quality = currentQuality,
                expiresAtMs = System.currentTimeMillis() + (playbackData.streamExpiresInSeconds * 1000L),
            )
            dataSpec.buildUpon()
                .setUri(streamUrl.toUri())
                .setHttpRequestHeaders(mapOf("User-Agent" to clientUa))
                .build()
        }

    val downloadNotificationHelper =
        DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

    @OptIn(DelicateCoroutinesApi::class)
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            databaseProvider,
            downloadCache,
            dataSourceFactory,
            Executors.newFixedThreadPool(3),
        ).apply {
            maxParallelDownloads = 3
            // Built to post a notification on a failed download but never actually
            // registered anywhere — a failure produced no system notification, no
            // in-app error state (see the STATE_FAILED handling below/in the menus),
            // nothing. It just silently looked like the download had never happened.
            addListener(
                ExoDownloadService.TerminalStateNotificationHelper(
                    context,
                    downloadNotificationHelper,
                    ExoDownloadService.NOTIFICATION_ID + 1,
                )
            )
            addListener(
                object : DownloadManager.Listener {
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?,
                    ) {
                        synchronized(downloadsLock) {
                            downloads.update { map ->
                                map.toMutableMap().apply {
                                    set(download.request.id, download)
                                }
                            }
                        }

                        // finalException was being dropped on the floor, so a download
                        // that failed left no trace of WHY anywhere — which is exactly
                        // the situation in the "only half my songs download, and the
                        // Hindi ones never do" reports: no way to tell a region block
                        // from a dead stream URL from a network drop. Logged through
                        // Timber so it lands in the in-app log viewer (Settings ->
                        // Content -> Logs) and can be read off a user's device.
                        if (download.state == Download.STATE_FAILED) {
                            songUrlCache.remove(download.request.id)
                            Timber.e(
                                finalException,
                                "Download failed: id=%s title=%s reason=%d",
                                download.request.id,
                                Util.fromUtf8Bytes(download.request.data),
                                download.failureReason,
                            )
                        }

                        when (download.state) {
                            Download.STATE_COMPLETED -> {
                                dbUpdateChannel.trySend(
                                    DownloadDbOp.SingleUpdate(download.request.id, true, LocalDateTime.now())
                                )
                            }
                            Download.STATE_FAILED,
                            Download.STATE_STOPPED,
                            Download.STATE_REMOVING -> {
                                dbUpdateChannel.trySend(
                                    DownloadDbOp.SingleUpdate(download.request.id, false, null)
                                )
                            }
                            else -> {
                            }
                        }
                    }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download,
                    ) {
                        val id = download.request.id
                        songUrlCache.remove(id)
                        synchronized(downloadsLock) {
                            if (!downloadsLoaded.isCompleted) {
                                removedDuringInit.add(id)
                            }
                            downloads.update { map ->
                                if (id !in map) map else map.toMutableMap().apply { remove(id) }
                            }
                        }
                        dbUpdateChannel.trySend(DownloadDbOp.SingleUpdate(id, false, null))
                    }
                }
            )
        }

    init {
        scope.launch {
            for (op in dbUpdateChannel) {
                when (op) {
                    is DownloadDbOp.SingleUpdate -> {
                        runCatching {
                            database.updateDownloadedInfo(op.songId, op.isDownloaded, op.dateDownload)
                        }.onFailure {
                            Timber.e(it, "Failed to update download info in DB for %s", op.songId)
                        }
                    }
                    DownloadDbOp.ReconcileStartup -> {
                        runCatching {
                            val roomDownloadedIds = database.downloadedSongIdsBlocking().toSet()
                            val snapshotStates = synchronized(downloadsLock) {
                                downloads.value.mapValues { it.value.state }
                            }
                            val reconciliation = computeDownloadDbReconciliation(
                                roomDownloadedIds = roomDownloadedIds,
                                downloadStates = snapshotStates,
                            )
                            if (reconciliation.idsToClearInDb.isNotEmpty()) {
                                database.clearDownloadedInfo(reconciliation.idsToClearInDb)
                            }
                            if (reconciliation.idsToMarkDownloadedInDb.isNotEmpty()) {
                                database.markDownloadedInfo(reconciliation.idsToMarkDownloadedInDb, LocalDateTime.now())
                            }
                        }.onFailure {
                            Timber.e(it, "Failed to reconcile download states with DB on startup")
                        }
                    }
                }
            }
        }
        scope.launch {
            try {
                val result = mutableMapOf<String, Download>()
                downloadManager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) {
                        result[cursor.download.request.id] = cursor.download
                    }
                }
                synchronized(downloadsLock) {
                    downloads.update { existing ->
                        (result - removedDuringInit) + existing
                    }
                    removedDuringInit.clear()
                }
            } finally {
                downloadsLoaded.complete(Unit)
            }
            dbUpdateChannel.trySend(DownloadDbOp.ReconcileStartup)
        }
    }

    fun getDownload(songId: String): Flow<Download?> = downloads.map { it[songId] }.distinctUntilChanged()

    fun release() {
        scope.cancel()
    }
}
