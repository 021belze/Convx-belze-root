/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.net.ConnectivityManager

import androidx.media3.common.PlaybackException
import com.music.innertube.NewPipeExtractor
import com.music.innertube.YouTube
import com.music.innertube.models.YouTubeClient
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_CREATOR
import com.convx.music.utils.BotDetectionMitigator
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_VR_1_43_32
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_VR_1_61_48
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_VR_NO_AUTH
import com.music.innertube.models.YouTubeClient.Companion.IOS
import com.music.innertube.models.YouTubeClient.Companion.IPADOS
import com.music.innertube.models.YouTubeClient.Companion.MOBILE
import com.music.innertube.models.YouTubeClient.Companion.TVHTML5
import com.music.innertube.models.YouTubeClient.Companion.TVHTML5_SIMPLY_EMBEDDED_PLAYER
import com.music.innertube.models.YouTubeClient.Companion.VISIONOS
import com.music.innertube.models.YouTubeClient.Companion.WEB
import com.music.innertube.models.YouTubeClient.Companion.WEB_CREATOR
import com.music.innertube.models.YouTubeClient.Companion.WEB_REMIX
import com.music.innertube.models.response.PlayerResponse
import com.convx.music.constants.AudioQuality
import com.convx.music.constants.ForceSelectedQualityKey
import com.convx.music.constants.EnableTidalStreamingKey
import com.convx.music.constants.TidalInstanceUrlKey
import com.convx.music.constants.TidalQuality
import com.convx.music.constants.TidalQualityKey
import com.convx.music.utils.tidal.TidalService
import com.convx.music.utils.cipher.CipherDeobfuscator
import com.convx.music.utils.YTPlayerUtils.MAIN_CLIENT
import com.convx.music.utils.YTPlayerUtils.STREAM_FALLBACK_CLIENTS
import com.convx.music.utils.YTPlayerUtils.validateStatus
import com.convx.music.utils.potoken.PoTokenGenerator
import com.convx.music.utils.potoken.PoTokenResult
import com.convx.music.utils.sabr.EjsNTransformSolver
import com.convx.music.utils.PlaybackLogLevel
import com.convx.music.utils.PlaybackLogManager
import com.music.innertube.models.IpVersion
import com.music.innertube.models.WatchEndpoint
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Response
import timber.log.Timber
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private class PlayabilityPlaybackException(
    val playabilityStatus: String,
    reason: String,
) : PlaybackException(reason, null, ERROR_CODE_REMOTE_ERROR)

/** Higher first. Ranks Tidal search-result candidates so the matcher below tries
 *  the best-quality candidate first instead of Tidal's own (unordered w.r.t.
 *  quality) search result order. */
private fun tidalQualityRank(audioQuality: String?): Int = when (audioQuality?.uppercase(java.util.Locale.US)) {
    "HI_RES_LOSSLESS", "HI_RES" -> 3
    "LOSSLESS" -> 2
    "HIGH" -> 1
    else -> 0
}

object YTPlayerUtils {
    private const val logTag = "YTPlayerUtils"
    private const val TAG = "YTPlayerUtils"

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(16, 5, java.util.concurrent.TimeUnit.MINUTES))
        .dispatcher(
            okhttp3.Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            }
        )
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val addresses = Dns.SYSTEM.lookup(hostname)
                return when (YouTube.ipVersion) {
                    IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                    IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                    IpVersion.AUTO -> addresses
                }
            }
        })
        .proxySelector(object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> = listOfNotNull(YouTube.proxy ?: Proxy.NO_PROXY)
            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
                Timber.tag(TAG).e(ioe, "Proxy connection failed for URI: $uri")
            }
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
        .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /**
     * Derives an [OkHttpClient] sharing [httpClient]'s [okhttp3.ConnectionPool], [okhttp3.Dispatcher],
     * [Dns] (when [ipVersionProvider] is null, enabling full TCP/TLS connection reuse across clients),
     * proxy selector, and proxy authenticator while customizing timeouts.
     */
    fun deriveHttpClient(
        ipVersionProvider: (() -> IpVersion)? = null,
        connectTimeoutSec: Long,
        readTimeoutSec: Long,
        writeTimeoutSec: Long,
    ): OkHttpClient = httpClient.newBuilder()
        .apply {
            if (ipVersionProvider != null) {
                dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        val addresses = Dns.SYSTEM.lookup(hostname)
                        return when (ipVersionProvider()) {
                            IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                            IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                            IpVersion.AUTO -> addresses
                        }
                    }
                })
            }
        }
        .connectTimeout(connectTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun evictConnectionPool() {
        httpClient.connectionPool.evictAll()
    }

    private data class TrackPlaybackMeta(
        val title: String,
        val artists: List<String>,
        val album: String,
        val duration: Int?,
        val meta: PlayerResponse?,
    )

    private suspend fun resolveTrackPlaybackMeta(
        videoId: String,
        playlistId: String?,
        knownTitle: String?,
        knownArtist: String?,
        knownDuration: Int?,
        knownAlbum: String?,
    ): TrackPlaybackMeta {
        if (!knownTitle.isNullOrBlank() && !knownArtist.isNullOrBlank()) {
            val artists = knownArtist.split(",").map { it.trim() }.filter { it.isNotBlank() }
            return TrackPlaybackMeta(
                title = knownTitle,
                artists = artists,
                album = knownAlbum.orEmpty(),
                duration = knownDuration,
                meta = null,
            )
        }

        val (currentSong, meta) = coroutineScope {
            val nextDeferred = async {
                val nextResult = YouTube.next(WatchEndpoint(videoId = videoId)).getOrNull()
                nextResult?.items?.getOrNull(nextResult.currentIndex ?: 0)
                    ?: nextResult?.items?.firstOrNull()
            }
            val metaDeferred = async {
                playerResponseForMetadata(videoId, playlistId).getOrNull()
            }
            nextDeferred.await() to metaDeferred.await()
        }

        val resolvedTitle = currentSong?.title ?: meta?.videoDetails?.title.orEmpty()
        val resolvedArtists: List<String> = if (currentSong?.artists?.isNotEmpty() == true) {
            currentSong.artists.map { it.name }
        } else {
            listOf(
                meta?.videoDetails?.author.orEmpty()
                    .replace(Regex("(?i)\\s*-\\s*topic\\b"), "")
                    .replace(Regex("(?i)\\s*VEVO\\b"), "")
                    .trim()
            ).filter { it.isNotBlank() }
        }
        val resolvedAlbum = currentSong?.album?.name.orEmpty()
        val resolvedDuration = currentSong?.duration ?: knownDuration

        return TrackPlaybackMeta(
            title = resolvedTitle,
            artists = resolvedArtists,
            album = resolvedAlbum,
            duration = resolvedDuration,
            meta = meta,
        )
    }

    private val poTokenGenerator = PoTokenGenerator()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nonWebRemixLoginRequiredCount = AtomicInteger(0)
    private val preferWebRemixSession = AtomicBoolean(false)
    private val hasPremiumAudioInSession = AtomicBoolean(false)
    @Volatile
    private var lastObservedCookie: String? = null

    /**
     * Client used for fast, low-latency stream resolution.
     * ANDROID_VR clients don't require PoToken and start instantly.
     * Note: ANDROID_VR has loginSupported=false, so metadata like audioConfig and
     * playbackTracking must be supplemented from an authenticated client (WEB_REMIX)
     * when the user is logged in.
     */
    private val MAIN_CLIENT: YouTubeClient = ANDROID_VR_1_43_32

    /** Used when a player response omits streamingData.expiresInSeconds — 6h, YouTube's usual value. */
    private const val DEFAULT_STREAM_EXPIRY_SECONDS = 21600

    /**
     * Client used to fetch metadata (audioConfig, playbackTracking) when the user is
     * logged in. This ensures remote YouTube history is correctly updated.
     */
    private val METADATA_CLIENT: YouTubeClient = WEB_REMIX

    /**
     * Tried in order when [MAIN_CLIENT] cannot produce a stream.
     *
     * IOS is first, and that ordering is measured rather than assumed. Probing the live
     * API (2026-08-19) against a track YouTube had bot-flagged, every one of ANDROID_VR
     * (both versions), ANDROID_MUSIC, IOS_MUSIC, TVHTML5 and WEB_REMIX came back
     * LOGIN_REQUIRED / "Sign in to confirm you're not a bot" or UNPLAYABLE -- and IOS
     * returned OK with direct URLs. Across five popular tracks IOS answered 5/5.
     *
     * It used to sit ninth. So the common failure -- one bot-flagged track -- cost eight
     * doomed round trips, several of them generating a PoToken first, before reaching the
     * client that works. That is the shape users describe as "playing very late", and when
     * one of those eight stalls it is the shape they describe as "song not playing".
     *
     * ANDROID_VR stays as MAIN_CLIENT: when it is not flagged it is fast and offers more
     * audio formats (4 vs IOS's 2), so it remains the better first choice. This array is
     * purely the recovery path.
     *
     * VISIONOS was added 2026-08-19 ahead of IOS: an unreleased/internal client YouTube
     * hasn't started bot-flagging yet, unlike IOS which the 2026-08-19 probe caught 5/5
     * but user reports since then show failing on bot-flagged tracks too. IOS kept second
     * since it still works when VISIONOS doesn't.
     *
     * IPADOS answered 0/5 in the same probe and is kept only for completeness.
     */
    private val STREAM_FALLBACK_CLIENTS: Array<YouTubeClient> = arrayOf(
        VISIONOS,
        IOS,
        ANDROID_VR_1_61_48,
        WEB_REMIX,
        TVHTML5_SIMPLY_EMBEDDED_PLAYER,  // Try embedded player first for age-restricted content
        TVHTML5,
        ANDROID_CREATOR,
        IPADOS,
        ANDROID_VR_NO_AUTH,
        MOBILE,
        WEB,
        WEB_CREATOR
    )
    /**
     * Every client playback may try, in the order it tries them.
     *
     * Exposed for [YouTubeClientProbe] only. Deliberately derived from the same values the
     * player path uses, so a probe result always describes the chain that actually runs.
     */
    internal val allStreamClients: List<YouTubeClient>
        get() = listOf(MAIN_CLIENT) + STREAM_FALLBACK_CLIENTS

    data class PlaybackData(
        val audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        val videoDetails: PlayerResponse.VideoDetails?,
        val playbackTracking: PlayerResponse.PlaybackTracking?,
        val format: PlayerResponse.StreamingData.Format,
        val streamUrl: String,
        val streamExpiresInSeconds: Int,
        /** True when the stream is lossless FLAC sourced from TIDAL (hifi-api). */
        val isTidalStream: Boolean = false,
        val clientUserAgent: String = YouTubeClient.USER_AGENT_WEB,
    )
    /**
     * Custom player response intended to use for playback.
     * Stream URLs come from [MAIN_CLIENT] or [STREAM_FALLBACK_CLIENTS] for fast loading.
     * Metadata (audioConfig, playbackTracking) come from [METADATA_CLIENT] (WEB_REMIX)
     * when the user is logged in, to ensure remote history recording works correctly.
     */
    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        context: android.content.Context? = null,
        /** Downloads pass false so the offline copy stays YouTube; playback allows lossless. */
        allowLossless: Boolean = true,
        /** Set when a specific track has already failed lossless playback too many
         *  times (stall/parsing errors) — skips the Tidal intercept
         *  entirely and resolves the plain YouTube stream for this call only. */
        forceStandardAudio: Boolean = false,
        knownTitle: String? = null,
        knownArtist: String? = null,
        knownDuration: Int? = null,
        knownAlbum: String? = null,
    ): Result<PlaybackData> {
        // ── Lossless (TIDAL) intercept (opt-in, off by default) ───────────────
        if (context != null && !forceStandardAudio && allowLossless) {
            val forceSelectedQuality = context.dataStore.get(ForceSelectedQualityKey, false)
            if (!forceSelectedQuality && context.dataStore.get(EnableTidalStreamingKey, false) && !TidalService.isCircuitOpen()) {
                Timber.tag(TAG).d("Lossless enabled — trying TIDAL for videoId=$videoId")
                var completedWithoutTimeout = false
                val tidalResult = withTimeoutOrNull(6_000L) {
                    try {
                        val trackMeta = resolveTrackPlaybackMeta(videoId, playlistId, knownTitle, knownArtist, knownDuration, knownAlbum)
                        val title = trackMeta.title
                        if (title.isBlank()) {
                            completedWithoutTimeout = true
                            return@withTimeoutOrNull null
                        }

                        val artistNames = trackMeta.artists
                        val query = "$title ${artistNames.joinToString(" ")}"
                            .replace("&", " ").replace(",", " ")
                            .replace(Regex("\\s+"), " ").trim()

                        val wantedTitle = title.lowercase(java.util.Locale.ROOT)
                        val wantedArtists = artistNames.map { it.lowercase(java.util.Locale.ROOT) }
                        val wantedDuration = trackMeta.duration?.takeIf { it > 0 }
                        val customUrl = context.dataStore.get(TidalInstanceUrlKey, "").ifBlank { null }

                        val candidates = TidalService.search(query, customUrl)
                        val matchingCandidates = candidates.filter { c ->
                            val ct = c.title.lowercase(java.util.Locale.ROOT)
                            val ca = c.artistNames.map { it.lowercase(java.util.Locale.ROOT) }
                            val titleOk = ct.contains(wantedTitle) || wantedTitle.contains(ct)
                            val artistOk = wantedArtists.isEmpty() || wantedArtists.any { w ->
                                ca.any { it.contains(w) || w.contains(it) }
                            }
                            val candidateDuration = c.duration?.takeIf { it > 0 }
                            val durationOk = if (wantedDuration != null && candidateDuration != null) {
                                kotlin.math.abs(candidateDuration - wantedDuration) <= 10
                            } else {
                                ct == wantedTitle
                            }
                            titleOk && artistOk && durationOk
                        }.sortedByDescending { tidalQualityRank(it.audioQuality) }

                        if (matchingCandidates.isEmpty()) {
                            Timber.tag(TAG).d("TIDAL: no match for \"$query\" — falling back")
                            completedWithoutTimeout = true
                            return@withTimeoutOrNull null
                        }

                        val quality = runCatching {
                            TidalQuality.valueOf(context.dataStore.get(TidalQualityKey, TidalQuality.LOSSLESS.name))
                        }.getOrDefault(TidalQuality.LOSSLESS)

                        var best: com.convx.music.utils.tidal.TidalTrack? = null
                        var streamInfo: com.convx.music.utils.tidal.TidalService.TidalStreamInfo? = null
                        for (candidate in matchingCandidates) {
                            val info = TidalService.streamInfo(candidate.id, quality.toApiValue(), customUrl)
                            if (info != null) {
                                best = candidate
                                streamInfo = info
                                break
                            }
                        }
                        if (best == null || streamInfo == null) {
                            Timber.tag(TAG).d("TIDAL: no stream URL among ${matchingCandidates.size} match(es) for \"$query\" — falling back")
                            completedWithoutTimeout = true
                            return@withTimeoutOrNull null
                        }

                        val streamUrl = streamInfo.url
                        val actualMime = streamInfo.mimeType ?: "audio/flac; codecs=\"flac\""
                        val normalizedMime = when {
                            actualMime.contains(";") -> actualMime
                            !streamInfo.codecs.isNullOrBlank() -> "$actualMime; codecs=\"${streamInfo.codecs}\""
                            actualMime.contains("flac", ignoreCase = true) -> "$actualMime; codecs=\"flac\""
                            actualMime.contains("mp4", ignoreCase = true) || actualMime.contains("aac", ignoreCase = true) ->
                                "$actualMime; codecs=\"mp4a.40.2\""
                            else -> actualMime
                        }
                        val actualSampleRate = streamInfo.sampleRate ?: 44100
                        val actualBitrate = when {
                            normalizedMime.contains("flac", ignoreCase = true) ->
                                if (actualSampleRate >= 88_200 || (streamInfo.bitDepth ?: 16) >= 24) 2_822_000 else 1_411_000
                            normalizedMime.contains("mp4", ignoreCase = true) || normalizedMime.contains("aac", ignoreCase = true) -> 320_000
                            actualSampleRate >= 88_200 || (streamInfo.bitDepth ?: 16) >= 24 -> 2_822_000
                            else -> 1_411_000
                        }
                        val actualQuality = streamInfo.audioQuality ?: quality.toApiValue()

                        Timber.tag(TAG).i("Tidal: streaming \"${best.title}\" (id=${best.id}, $actualQuality, ${actualSampleRate}Hz) for videoId=$videoId")
                        completedWithoutTimeout = true
                        PlaybackData(
                            audioConfig      = trackMeta.meta?.playerConfig?.audioConfig,
                            videoDetails     = trackMeta.meta?.videoDetails,
                            playbackTracking = trackMeta.meta?.playbackTracking,
                            format           = PlayerResponse.StreamingData.Format(
                                itag             = 9999,
                                url              = streamUrl,
                                mimeType         = normalizedMime,
                                bitrate          = actualBitrate,
                                width            = null,
                                height           = null,
                                contentLength    = null,
                                quality          = actualQuality,
                                fps              = null,
                                qualityLabel     = null,
                                averageBitrate   = null,
                                audioQuality     = actualQuality,
                                approxDurationMs = best.duration?.let { (it * 1000L).toString() },
                                audioSampleRate  = actualSampleRate,
                                audioChannels    = 2,
                                loudnessDb       = null,
                                lastModified     = null,
                                signatureCipher  = null,
                                cipher           = null,
                                audioTrack       = null,
                            ),
                            streamUrl              = streamUrl,
                            streamExpiresInSeconds = 3600,
                            isTidalStream          = true,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag(TAG).d("TIDAL intercept exception: ${e.message}")
                        completedWithoutTimeout = true
                        null
                    }
                }

                if (tidalResult != null) return Result.success(tidalResult)
                if (!completedWithoutTimeout) {
                    TidalService.recordTimeoutFailure()
                }
                Timber.tag(TAG).d("TIDAL intercept failed or returned null — falling back to YouTube")
            }
        }
        // ── End TIDAL intercept ──────────────────────────────────────────────

        val firstAttempt = resolvePlaybackData(videoId, playlistId, audioQuality, connectivityManager)

        // A geo-restricted video fails the same way on a retry — rotating a
        // guest session or re-attempting as-is can't fix a region block, so
        // don't waste the one retry on it either way.
        val firstAttemptFailure = firstAttempt.exceptionOrNull()
        val firstAttemptStatus = (firstAttemptFailure as? PlayabilityPlaybackException)?.playabilityStatus
        val isGeoRestricted = BotDetectionMitigator.isGeoError(firstAttemptFailure?.message)
        val isPermanentError = BotDetectionMitigator.isPermanentPlayabilityError(firstAttemptFailure?.message)
        val isAgeOrContentRestricted = BotDetectionMitigator.isAgeOrContentCheckError(firstAttemptStatus, firstAttemptFailure?.message)
        val isNetworkOrTimeout = BotDetectionMitigator.isNetworkOrTimeoutError(firstAttemptFailure)

        if (firstAttempt.isFailure && !isGeoRestricted && !isPermanentError && !isAgeOrContentRestricted && !isNetworkOrTimeout) {
            // visitorData rides in every request's client context independent of
            // login — cookie/dataSyncId are separate fields — so a flagged
            // visitorData can trigger bot detection on a signed-in session just
            // as it does for a guest. A bare same-identity retry reproduces the
            // exact same rejection; rotating visitorData actually changes
            // something and is what gives a signed-in user a real chance too,
            // without touching their login cookie or dataSyncId.
            val label = if (YouTube.cookie == null) "guest" else "signed-in user"
            Timber.tag(TAG).w("Playback failed for $label. Rotating session and retrying...")
            PlaybackLogManager.log(PlaybackLogLevel.BOT, "Playback failed for $label", "Triggering bot detection mitigation (rotating guest session)")
            BotDetectionMitigator.rotateGuestSession()
            val retryResult = resolvePlaybackData(videoId, playlistId, audioQuality, connectivityManager)
            retryResult.onSuccess { BotDetectionMitigator.notifyPlaybackSuccess() }
            return retryResult
        }

        firstAttempt.onSuccess { BotDetectionMitigator.notifyPlaybackSuccess() }
        return firstAttempt
    }

    private suspend fun resolvePlaybackData(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
    ): Result<PlaybackData> = runCatching {
        Timber.tag(logTag).d("Fetching player response for videoId: $videoId, playlistId: $playlistId")
        PlaybackLogManager.log(PlaybackLogLevel.INFO, "Resolving playback data", "Video: $videoId")
        // Check if this is an uploaded/privately owned track
        val isUploadedTrack = playlistId == "MLPT" || playlistId?.contains("MLPT") == true

        val isLoggedIn = YouTube.cookie != null
        if (lastObservedCookie != YouTube.cookie) {
            lastObservedCookie = YouTube.cookie
            nonWebRemixLoginRequiredCount.set(0)
            preferWebRemixSession.set(false)
            hasPremiumAudioInSession.set(false)
        }
        Timber.tag(logTag).d("Session authentication status: ${if (isLoggedIn) "Logged in" else "Not logged in"}")

        var signatureTimestampValue: Int? = null
        var signatureTimestampFetched = false
        suspend fun signatureTimestampFor(client: YouTubeClient): Int? {
            if (!client.useSignatureTimestamp) return null
            if (!signatureTimestampFetched) {
                signatureTimestampValue = getSignatureTimestampOrNull(videoId).timestamp
                signatureTimestampFetched = true
                Timber.tag(logTag).d("Signature timestamp obtained lazily: $signatureTimestampValue")
            }
            return signatureTimestampValue
        }

        // Generate PoToken ONLY if MAIN_CLIENT uses it
        var poToken: PoTokenResult? = null
        var poTokenAttempted = false
        val sessionId = (if (isLoggedIn) YouTube.dataSyncId else null) ?: YouTube.visitorData
        if (MAIN_CLIENT.useWebPoTokens && sessionId != null) {
            poTokenAttempted = true
            Timber.tag(logTag).d("Generating PoToken for MAIN_CLIENT with sessionId")
            try {
                poToken = poTokenGenerator.getWebClientPoToken(videoId, sessionId)
                if (poToken != null) {
                    Timber.tag(logTag).d("PoToken generated successfully")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(logTag).e(e, "PoToken generation failed: ${e.message}")
            }
        }

        // Fetch metadata from WEB_REMIX lightly without spinning up a cold PoTokenWebView or eager NewPipe parse
        // inside the 1500ms timeout (cancelling mid-init would leak PoTokenWebView).
        var lastTransportError: Throwable? = null
        var (mainPlayerResponse, metadataResponse) = coroutineScope {
            val mainDeferred = async {
                Timber.tag(logTag).d("Attempting to get player response using MAIN_CLIENT: ${MAIN_CLIENT.clientName}")
                PlaybackLogManager.log(PlaybackLogLevel.DEBUG, "Trying ${MAIN_CLIENT.clientName} (Main)")
                try {
                    val result = YouTube.player(videoId, playlistId, MAIN_CLIENT, signatureTimestampFor(MAIN_CLIENT), poToken?.playerRequestPoToken)
                    result.exceptionOrNull()?.let { err ->
                        if (err is CancellationException) throw err
                        lastTransportError = err
                    }
                    result.getOrNull()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastTransportError = e
                    Timber.tag(logTag).w(e, "MAIN_CLIENT failed, will proceed to fallback clients")
                    null
                }
            }
            val metaDeferred = async {
                if (isLoggedIn) {
                    Timber.tag(logTag).d("Fetching metadata from METADATA_CLIENT (WEB_REMIX) for authenticated tracking")
                    try {
                        val metaResult = YouTube.player(
                            videoId, playlistId, METADATA_CLIENT,
                            signatureTimestamp = null, poToken = null
                        )
                        metaResult.exceptionOrNull()?.let { err ->
                            if (err is CancellationException) throw err
                        }
                        metaResult.getOrNull().also { response ->
                            Timber.tag(logTag).d("Metadata response obtained: ${response?.playabilityStatus?.status}")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag(logTag).e(e, "Failed to fetch metadata from METADATA_CLIENT")
                        null
                    }
                } else {
                    null
                }
            }
            val mainResp = mainDeferred.await()
            val metaResp = withTimeoutOrNull(2000L) { metaDeferred.await() }
            if (metaDeferred.isActive) {
                metaDeferred.cancel()
            }
            mainResp to metaResp
        }

        // Fail fast when DNS / host is completely unreachable instead of hammering 12 more doomed clients.
        if (mainPlayerResponse == null && metadataResponse == null) {
            val transport = lastTransportError
            val isUnreachableHost = transport != null && generateSequence(transport) { it.cause }.any {
                it is java.net.UnknownHostException || it is java.net.ConnectException
            }
            if (isUnreachableHost && transport != null) {
                Timber.tag(logTag).w(transport, "Host unreachable on MAIN_CLIENT; failing fast")
                throw transport
            }
        }

        var usedAgeRestrictedClient: YouTubeClient? = null
        val wasOriginallyAgeRestricted: Boolean

        // Check if MAIN_CLIENT response indicates age-restricted.
        // NOTE: Do NOT include LOGIN_REQUIRED here — ANDROID_VR returns LOGIN_REQUIRED as a
        // bot-detection / client-not-supported signal, NOT a content age gate. Treating it as
        // age-restricted incorrectly reroutes every bot-flagged request through WEB_CREATOR
        // and causes streaming failures for logged-in users.
        val mainStatus = mainPlayerResponse?.playabilityStatus?.status
        val isAgeRestrictedFromResponse = mainStatus in listOf(
            "AGE_CHECK_REQUIRED",
            "AGE_VERIFICATION_REQUIRED",
            "CONTENT_CHECK_REQUIRED"
        )
        wasOriginallyAgeRestricted = isAgeRestrictedFromResponse

        if (isAgeRestrictedFromResponse && isLoggedIn) {
            // Age-restricted: use WEB_CREATOR directly (no NewPipe needed from here)
            Timber.tag(logTag).d("Age-restricted detected, using WEB_CREATOR")
            Timber.tag(TAG).i("Age-restricted: using WEB_CREATOR for videoId=$videoId")
            val creatorResult = YouTube.player(videoId, playlistId, WEB_CREATOR, null, null)
            creatorResult.exceptionOrNull()?.let { err ->
                if (err is CancellationException) throw err
            }
            val creatorResponse = creatorResult.getOrNull()
            if (creatorResponse?.playabilityStatus?.status == "OK") {
                Timber.tag(logTag).d("WEB_CREATOR works for age-restricted content")
                mainPlayerResponse = creatorResponse
                usedAgeRestrictedClient = WEB_CREATOR
            }
        }

        // Fetch audioConfig and playbackTracking from the metadata client if available (authenticated)
        // Fall back to mainPlayerResponse (or the winning fallback client response) if unavailable
        val audioConfig = metadataResponse?.playerConfig?.audioConfig ?: mainPlayerResponse?.playerConfig?.audioConfig
        val videoDetails = metadataResponse?.videoDetails ?: mainPlayerResponse?.videoDetails
        val playbackTracking = metadataResponse?.playbackTracking ?: mainPlayerResponse?.playbackTracking
        var format: PlayerResponse.StreamingData.Format? = null
        var streamUrl: String? = null
        var streamExpiresInSeconds: Int? = null
        var streamPlayerResponse: PlayerResponse? = null
        var resolvedClientUserAgent: String = MAIN_CLIENT.userAgent
        var retryMainPlayerResponse: PlayerResponse? = if (usedAgeRestrictedClient != null) mainPlayerResponse else null

        // Check current status
        val currentStatus = mainPlayerResponse?.playabilityStatus?.status
        var isAgeRestricted = currentStatus in listOf(
            "AGE_CHECK_REQUIRED",
            "AGE_VERIFICATION_REQUIRED",
            "CONTENT_CHECK_REQUIRED"
        )

        if (isAgeRestricted) {
            Timber.tag(logTag).d("Content is still age-restricted (status: $currentStatus), will try fallback clients")
            Timber.tag(TAG).i("Age-restricted content detected: videoId=$videoId, status=$currentStatus")
        }

        // Check if this is a privately owned track (uploaded song)
        val isPrivateTrack = isUploadedTrack ||
            mainPlayerResponse?.videoDetails?.musicVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"

        // Where to enter the fallback chain.
        //   private track   -> skip to TVHTML5, which is the one that serves uploads
        //   age-restricted  -> skip MAIN_CLIENT, start at the top of the fallbacks
        //   main failed     -> skip MAIN_CLIENT, start at the top of the fallbacks
        //   otherwise       -> -1, meaning try MAIN_CLIENT's own streams first
        //
        // Resolved by identity, not by a literal index. The comment here used to say
        // "index 1 = TVHTML5" while index 1 was actually WEB_REMIX -- the array had been
        // reordered and the magic number silently stopped meaning what it claimed. Any
        // future reordering now moves this with it.
        if (isLoggedIn && metadataResponse?.streamingData?.adaptiveFormats?.any { isPremiumAudioFormatMetadata(it) } == true) {
            hasPremiumAudioInSession.set(true)
        }

        val preferAuthenticatedPremium =
            !isPrivateTrack && !isAgeRestricted && usedAgeRestrictedClient == null &&
                shouldPreferAuthenticatedForPremium(
                    isLoggedIn = isLoggedIn,
                    audioQuality = audioQuality,
                    isMetered = connectivityManager.isActiveNetworkMetered,
                    mainPlayerResponse = mainPlayerResponse,
                    metadataResponse = metadataResponse,
                    sessionHasPremiumAudio = hasPremiumAudioInSession.get(),
                )

        val prioritizeWebRemix =
            !isPrivateTrack && !isAgeRestricted && usedAgeRestrictedClient == null && isLoggedIn &&
                (preferWebRemixSession.get() || nonWebRemixLoginRequiredCount.get() >= 2)

        val fallbackClientsList = when {
            preferAuthenticatedPremium ->
                listOf(WEB_REMIX, MAIN_CLIENT) + STREAM_FALLBACK_CLIENTS.filterNot { it == WEB_REMIX || it == MAIN_CLIENT }
            prioritizeWebRemix ->
                listOf(WEB_REMIX) + STREAM_FALLBACK_CLIENTS.filterNot { it == WEB_REMIX }
            else ->
                STREAM_FALLBACK_CLIENTS.toList()
        }

        val mainIsOk = mainPlayerResponse?.playabilityStatus?.status == "OK"
        val startIndex = when {
            isPrivateTrack -> fallbackClientsList.indexOf(TVHTML5).coerceAtLeast(0)
            isAgeRestricted || mainPlayerResponse == null -> 0
            preferAuthenticatedPremium -> 0
            prioritizeWebRemix && !mainIsOk -> 0
            else -> -1
        }

        var lastPlayabilityStatus: String? = null
        var lastPlayabilityReason: String? = null
        if (startIndex >= 0) {
            val seedStatus = mainPlayerResponse?.playabilityStatus?.status
            val seedReason = mainPlayerResponse?.playabilityStatus?.reason
            if (seedStatus != null && seedStatus != "OK") {
                lastPlayabilityStatus = seedStatus
                lastPlayabilityReason = seedReason
            }
        }
        var lastStreamFailureReason: String? = null
        var resolvedSuccess = false

        for (clientIndex in (startIndex until fallbackClientsList.size)) {
            // reset for each client
            format = null
            streamUrl = null
            streamExpiresInSeconds = null

            // decide which client to use for streams and load its player response
            val client: YouTubeClient
            if (clientIndex == -1) {
                // try with streams from main client first (use retry response if available)
                client = MAIN_CLIENT
                streamPlayerResponse = retryMainPlayerResponse ?: mainPlayerResponse
                Timber.tag(logTag).d("Trying stream from MAIN_CLIENT: ${client.clientName}")
            } else {
                // after main client use fallback clients
                client = fallbackClientsList[clientIndex]
                Timber.tag(logTag).d("Trying fallback client ${clientIndex + 1}/${fallbackClientsList.size}: ${client.clientName}")
                PlaybackLogManager.log(PlaybackLogLevel.DEBUG, "Trying fallback [${clientIndex + 1}/${fallbackClientsList.size}]", client.clientName)

                val cachedMainResponse = if (client == MAIN_CLIENT) (retryMainPlayerResponse ?: mainPlayerResponse) else null
                if (cachedMainResponse != null) {
                    Timber.tag(logTag).d("Reusing already-fetched MAIN_CLIENT response as fallback")
                    streamPlayerResponse = cachedMainResponse
                } else {
                    if (client.loginRequired && !isLoggedIn && YouTube.cookie == null) {
                        // skip client if it requires login but user is not logged in
                        Timber.tag(logTag).d("Skipping client ${client.clientName} - requires login but user is not logged in")
                        continue
                    }

                    // Lazily generate PoToken at most once per resolution so two web clients
                    // (WEB_REMIX + TVHTML5) can never stall 2x15s > MusicService's 25s timeout.
                    if (client.useWebPoTokens && poToken == null && !poTokenAttempted && sessionId != null) {
                        poTokenAttempted = true
                        Timber.tag(logTag).d("Lazily generating PoToken for fallback web client: ${client.clientName}")
                        try {
                            poToken = poTokenGenerator.getWebClientPoToken(videoId, sessionId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag(logTag).e(e, "Lazy PoToken generation failed")
                        }
                    }

                    Timber.tag(logTag).d("Fetching player response for fallback client: ${client.clientName}")
                    // Only pass poToken for clients that support it
                    val clientPoToken = if (client.useWebPoTokens) poToken?.playerRequestPoToken else null
                    // Skip signature timestamp for age-restricted (faster), use it for normal content
                    val clientSigTimestamp =
                        if (wasOriginallyAgeRestricted) null else signatureTimestampFor(client)
                    val fallbackResult = YouTube.player(videoId, playlistId, client, clientSigTimestamp, clientPoToken)
                    fallbackResult.exceptionOrNull()?.let { err ->
                        if (err is CancellationException) throw err
                        lastTransportError = err
                    }
                    streamPlayerResponse = fallbackResult.getOrNull()
                }
            }

            // process current client response
            if (streamPlayerResponse?.playabilityStatus?.status == "OK") {
                Timber.tag(logTag).d("Player response status OK for client: ${client.clientName}")
                PlaybackLogManager.log(PlaybackLogLevel.INFO, "Player response OK", client.clientName)

                // Check if formats have direct URLs (no signatureCipher needed)
                val hasDirectUrls = streamPlayerResponse.streamingData?.adaptiveFormats
                    ?.any { !it.url.isNullOrEmpty() } == true
                val hasSignatureCipher = streamPlayerResponse.streamingData?.adaptiveFormats
                    ?.any { !it.signatureCipher.isNullOrEmpty() || !it.cipher.isNullOrEmpty() } == true

                Timber.tag(logTag).d("URL check: hasDirectUrls=$hasDirectUrls, hasSignatureCipher=$hasSignatureCipher")

                // Skip NewPipe - use direct URLs or custom cipher in findUrlOrNull
                val responseToUse = streamPlayerResponse

                val candidateFormats = findCandidateFormats(
                    playerResponse = responseToUse,
                    audioQuality = audioQuality,
                    isMetered = connectivityManager.isActiveNetworkMetered,
                )

                if (candidateFormats.isEmpty()) {
                    Timber.tag(logTag).d("No suitable format found for client: ${client.clientName}")
                    lastStreamFailureReason = "No suitable audio format (${client.clientName})"
                    continue
                }

                val currentClient = if (clientIndex == -1) {
                    usedAgeRestrictedClient ?: MAIN_CLIENT
                } else {
                    client
                }
                fun appendPoToken(url: String, token: String?): String =
                    if (token == null) url else "$url${if ("?" in url) "&" else "?"}pot=$token"

                var clientSucceeded = false
                for (candidateFormat in candidateFormats) {
                    format = candidateFormat
                    Timber.tag(logTag).d("Trying format: ${candidateFormat.mimeType}, bitrate: ${candidateFormat.bitrate}")

                    val resolvedUrl = findUrlOrNull(candidateFormat, videoId, responseToUse, skipNewPipe = wasOriginallyAgeRestricted)
                    if (resolvedUrl == null) {
                        Timber.tag(logTag).d("Stream URL not found for format (${client.clientName}, itag=${candidateFormat.itag})")
                        lastStreamFailureReason = if (hasSignatureCipher && !hasDirectUrls) {
                            "Cipher/n-param decryption failed (${client.clientName})"
                        } else {
                            "Could not resolve stream URL (${client.clientName})"
                        }
                        format = null
                        continue
                    }

                    val rawStreamUrl = resolvedUrl.url
                    var workingUrl = rawStreamUrl
                    val hasNParam = rawStreamUrl.contains("?n=") || rawStreamUrl.contains("&n=")
                    val isWebJsClient = currentClient.useWebPoTokens ||
                        currentClient == WEB ||
                        currentClient == WEB_CREATOR ||
                        currentClient == TVHTML5 ||
                        currentClient == TVHTML5_SIMPLY_EMBEDDED_PLAYER ||
                        !candidateFormat.signatureCipher.isNullOrBlank() ||
                        !candidateFormat.cipher.isNullOrBlank()
                    val needsNTransform = isWebJsClient && hasNParam && !resolvedUrl.nAlreadyTransformed

                    var nTransformed = !needsNTransform
                    var triedCipherFallback = false
                    if (needsNTransform) {
                        try {
                            Timber.tag(logTag).d("Applying n-transform to stream URL for ${currentClient.clientName}")
                            val transformed = EjsNTransformSolver.transformNParamInUrl(rawStreamUrl)
                            if (transformed != rawStreamUrl) {
                                workingUrl = transformed
                                nTransformed = true
                                Timber.tag(logTag).d("N-transform applied successfully")
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag(logTag).e(e, "N-transform failed: ${e.message}")
                        }
                    }

                    // If &n= is present on a Web/cipher stream and EJS left it untouched, try
                    // CipherDeobfuscator BEFORE trusting validateStatus(bytes=0-0) — byte 0 passes
                    // unthrottled on throttled &n= URLs and stalls mid-song.
                    if (needsNTransform && !nTransformed) {
                        triedCipherFallback = true
                        try {
                            val fallbackTransformed = CipherDeobfuscator.transformNParamInUrl(rawStreamUrl)
                            if (fallbackTransformed != rawStreamUrl) {
                                workingUrl = fallbackTransformed
                                nTransformed = true
                                Timber.tag(logTag).d("Fallback CipherDeobfuscator n-transform applied before validation")
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag(logTag).e(e, "Pre-validation CipherDeobfuscator n-transform error")
                        }
                    }

                    if (currentClient.useWebPoTokens && poToken?.streamingDataPoToken != null) {
                        Timber.tag(logTag).d("Appending pot= parameter to stream URL")
                        workingUrl = appendPoToken(workingUrl, poToken.streamingDataPoToken)
                    }

                    streamExpiresInSeconds = streamPlayerResponse.streamingData?.expiresInSeconds
                    if (streamExpiresInSeconds == null) {
                        Timber.tag(logTag).w("Stream expiration time not found — defaulting to ${DEFAULT_STREAM_EXPIRY_SECONDS}s")
                        streamExpiresInSeconds = DEFAULT_STREAM_EXPIRY_SECONDS
                    }

                    val urlHost = try { java.net.URL(workingUrl).host } catch (e: Exception) { "unknown" }
                    Timber.tag(logTag).d("Stream URL host: $urlHost, pot length: ${poToken?.streamingDataPoToken?.length ?: 0}")

                    val isPrivatelyOwned = streamPlayerResponse.videoDetails?.musicVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
                    resolvedClientUserAgent = currentClient.userAgent

                    if (isPrivatelyOwned) {
                        streamUrl = workingUrl
                        Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId, private=true")
                        clientSucceeded = true
                        break
                    }

                    if (nTransformed && validateStatus(workingUrl, currentClient.userAgent)) {
                        streamUrl = workingUrl
                        Timber.tag(logTag).d("Stream validated successfully with client: ${currentClient.clientName}")
                        PlaybackLogManager.log(PlaybackLogLevel.INFO, "Stream validated", currentClient.clientName)
                        Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId")
                        if (isLoggedIn && currentClient.loginSupported && format != null && isPremiumAudioFormatMetadata(format)) {
                            hasPremiumAudioInSession.set(true)
                        }
                        if (currentClient == WEB_REMIX) {
                            preferWebRemixSession.set(true)
                        } else {
                            nonWebRemixLoginRequiredCount.set(0)
                            preferWebRemixSession.set(false)
                        }
                        clientSucceeded = true
                        break
                    } else {
                        Timber.tag(logTag).d("Stream validation failed for client: ${currentClient.clientName} (nTransformed=$nTransformed)")

                        var nTransformWorked = false
                        if (needsNTransform && !triedCipherFallback) {
                            try {
                                val cipherTransformed = CipherDeobfuscator.transformNParamInUrl(rawStreamUrl)
                                if (cipherTransformed != rawStreamUrl) {
                                    val candidateUrl = if (currentClient.useWebPoTokens) {
                                        appendPoToken(cipherTransformed, poToken?.streamingDataPoToken)
                                    } else {
                                        cipherTransformed
                                    }
                                    Timber.tag(logTag).d("CipherDeobfuscator n-transform applied, re-validating...")
                                    if (validateStatus(candidateUrl, currentClient.userAgent)) {
                                        Timber.tag(logTag).d("N-transformed URL VALIDATED OK!")
                                        streamUrl = candidateUrl
                                        resolvedClientUserAgent = currentClient.userAgent
                                        nTransformWorked = true
                                        Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId (cipher n-transform)")
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.tag(logTag).e(e, "CipherDeobfuscator n-transform error")
                            }
                        }

                        if (nTransformWorked) {
                            if (isLoggedIn && currentClient.loginSupported && format != null && isPremiumAudioFormatMetadata(format)) {
                                hasPremiumAudioInSession.set(true)
                            }
                            if (currentClient == WEB_REMIX) {
                                preferWebRemixSession.set(true)
                            } else {
                                nonWebRemixLoginRequiredCount.set(0)
                                preferWebRemixSession.set(false)
                            }
                            clientSucceeded = true
                            break
                        } else {
                            lastStreamFailureReason = if (needsNTransform && !nTransformed) {
                                "Throttle n-transform failed (${currentClient.clientName})"
                            } else {
                                "Stream URL rejected/403 (${currentClient.clientName})"
                            }
                            streamUrl = null
                            format = null
                            streamExpiresInSeconds = null
                        }
                    }
                }
                if (clientSucceeded) {
                    resolvedSuccess = true
                    break
                }
            } else {
                val status = streamPlayerResponse?.playabilityStatus?.status
                val reason = streamPlayerResponse?.playabilityStatus?.reason
                if (status != null) {
                    val newPriority = BotDetectionMitigator.playabilityPriority(status, reason)
                    val prevPriority = BotDetectionMitigator.playabilityPriority(lastPlayabilityStatus, lastPlayabilityReason)
                    val shouldUpdate = newPriority > prevPriority ||
                        (newPriority == prevPriority && lastPlayabilityReason.isNullOrBlank() && !reason.isNullOrBlank())
                    if (shouldUpdate) {
                        lastPlayabilityStatus = status
                        lastPlayabilityReason = reason
                    }
                    if (status == "LOGIN_REQUIRED" && client != WEB_REMIX && isLoggedIn) {
                        nonWebRemixLoginRequiredCount.incrementAndGet()
                    }
                }
                val logStatus = status ?: "Unknown"
                val logReason = reason ?: "No reason"
                Timber.tag(logTag).d("Player response status not OK: $logStatus, reason: $logReason")
                PlaybackLogManager.log(PlaybackLogLevel.WARNING, "Client failed: ${client.clientName}", "$logStatus: $logReason")
            }
        }

        if (!resolvedSuccess) {
            val hasDefinitivePlayability = lastPlayabilityStatus != null &&
                lastPlayabilityStatus != "OK" &&
                BotDetectionMitigator.playabilityPriority(lastPlayabilityStatus, lastPlayabilityReason) >= 4
            if (hasDefinitivePlayability) {
                val errorReason = lastPlayabilityReason ?: lastPlayabilityStatus!!
                Timber.tag(logTag).e("Definitive playability status ($lastPlayabilityStatus): $errorReason")
                throw PlayabilityPlaybackException(
                    playabilityStatus = lastPlayabilityStatus!!,
                    reason = errorReason,
                )
            }
            if (lastStreamFailureReason != null) {
                Timber.tag(logTag).e("Stream resolution failed after OK response: $lastStreamFailureReason")
                throw Exception(lastStreamFailureReason)
            }
            if (lastPlayabilityStatus != null && lastPlayabilityStatus != "OK") {
                val errorReason = lastPlayabilityReason ?: lastPlayabilityStatus
                Timber.tag(logTag).e("Playability status not OK ($lastPlayabilityStatus): $errorReason")
                throw PlayabilityPlaybackException(
                    playabilityStatus = lastPlayabilityStatus,
                    reason = errorReason,
                )
            }
            if (streamPlayerResponse == null) {
                Timber.tag(logTag).e("Bad stream player response - all clients failed")
                throw Exception("Bad stream player response", lastTransportError)
            }
        }

        if (format == null) {
            Timber.tag(logTag).e("Could not find format")
            throw Exception(lastStreamFailureReason ?: "Could not find format")
        }

        if (streamUrl == null) {
            Timber.tag(logTag).e("Could not find stream url")
            throw Exception(lastStreamFailureReason ?: "Could not find stream url")
        }

        // format + streamUrl came from a response that DID succeed, so a missing
        // expiry here is the genuinely rare case (a client omitting the field) —
        // default rather than throw away an otherwise-playable stream.
        val expiresInSeconds = streamExpiresInSeconds ?: DEFAULT_STREAM_EXPIRY_SECONDS

        Timber.tag(logTag).d("Successfully obtained playback data with format: ${format.mimeType}, bitrate: ${format.bitrate}")
        val finalAudioConfig = audioConfig ?: streamPlayerResponse?.playerConfig?.audioConfig
        val finalVideoDetails = videoDetails ?: streamPlayerResponse?.videoDetails
        val finalPlaybackTracking = playbackTracking ?: streamPlayerResponse?.playbackTracking
        PlaybackData(
            finalAudioConfig,
            finalVideoDetails,
            finalPlaybackTracking,
            format,
            streamUrl,
            expiresInSeconds,
            clientUserAgent = resolvedClientUserAgent,
        )
    }.onFailure { e ->
        if (e is CancellationException) throw e
        Timber.tag(logTag).e(e, "Playback resolution failed")
        PlaybackLogManager.log(PlaybackLogLevel.ERROR, "Playback failed", "${e::class.simpleName}: ${e.message}")
    }
    /**
     * Simple player response intended to use for metadata only.
     * Stream URLs of this response might not work so don't use them.
     */
    suspend fun playerResponseForMetadata(
        videoId: String,
        playlistId: String? = null,
    ): Result<PlayerResponse> {
        Timber.tag(logTag).d("Fetching metadata-only player response for videoId: $videoId using MAIN_CLIENT: ${MAIN_CLIENT.clientName}")
        return YouTube.player(videoId, playlistId, client = WEB_REMIX) // ANDROID_VR does not work with history
            .onSuccess { Timber.tag(logTag).d("Successfully fetched metadata") }
            .onFailure { Timber.tag(logTag).e(it, "Failed to fetch metadata") }
    }

    private fun isSupportedAudioCodec(mimeType: String): Boolean {
        val mime = mimeType.lowercase(java.util.Locale.ROOT)
        val rejected = listOf("ec-3", "ac-3", "eac3", "iamf", "dtse", "ac-4")
        if (rejected.any { mime.contains(it) }) return false
        return mime.contains("opus") || mime.contains("mp4a")
    }

    internal fun isSupportedAudioFormat(format: PlayerResponse.StreamingData.Format): Boolean {
        if (!format.isAudio) return false
        val hasLocation = !format.url.isNullOrBlank() ||
            !format.signatureCipher.isNullOrBlank() ||
            !format.cipher.isNullOrBlank()
        if (!hasLocation) return false
        return isSupportedAudioCodec(format.mimeType)
    }

    /**
     * Recognizes YouTube Music Premium high-bitrate audio formats (e.g. Opus 256k VBR itag 774
     * reporting ~256-300kbps, or AAC 256k itag 141) from format metadata without requiring a
     * decrypted stream URL, so parallel WEB_REMIX metadata responses can detect Premium eligibility.
     */
    internal fun isPremiumAudioFormatMetadata(format: PlayerResponse.StreamingData.Format): Boolean {
        if (!format.isAudio) return false
        if (!isSupportedAudioCodec(format.mimeType)) return false
        return format.itag == 774 ||
            format.itag == 141 ||
            format.audioQuality.equals("AUDIO_QUALITY_HIGH", ignoreCase = true) ||
            format.bitrate >= 200_000
    }

    internal fun shouldPreferAuthenticatedForPremium(
        isLoggedIn: Boolean,
        audioQuality: AudioQuality,
        isMetered: Boolean,
        mainPlayerResponse: PlayerResponse?,
        metadataResponse: PlayerResponse?,
        sessionHasPremiumAudio: Boolean,
    ): Boolean {
        if (!isLoggedIn) return false
        val wantsHighBitrate = when (audioQuality) {
            AudioQuality.HIGH -> true
            AudioQuality.AUTO -> !isMetered
            AudioQuality.LOW -> false
        }
        if (!wantsHighBitrate) return false

        val mainAudioFormats = mainPlayerResponse?.streamingData?.adaptiveFormats
            ?.filter { isSupportedAudioFormat(it) }
            .orEmpty()
        if (mainAudioFormats.any { isPremiumAudioFormatMetadata(it) }) return false
        val mainMaxBitrate = mainAudioFormats.maxOfOrNull { it.bitrate } ?: 0

        val metaAudioFormats = metadataResponse?.streamingData?.adaptiveFormats
            ?.filter { it.isAudio && isSupportedAudioCodec(it.mimeType) }
            .orEmpty()
        val metaPremiumFormats = metaAudioFormats.filter { isPremiumAudioFormatMetadata(it) }
        val metaMaxPremiumBitrate = metaPremiumFormats.maxOfOrNull { it.bitrate } ?: 0
        if (metaPremiumFormats.isNotEmpty() && metaMaxPremiumBitrate > mainMaxBitrate + 40_000) {
            return true
        }
        val metaProvedNoPremium =
            metadataResponse?.playabilityStatus?.status == "OK" &&
                metaAudioFormats.isNotEmpty() &&
                metaPremiumFormats.isEmpty()
        return sessionHasPremiumAudio && !metaProvedNoPremium
    }

    internal fun findCandidateFormats(
        playerResponse: PlayerResponse,
        audioQuality: AudioQuality,
        isMetered: Boolean,
    ): List<PlayerResponse.StreamingData.Format> {
        val audioFormats = playerResponse.streamingData?.adaptiveFormats
            ?.filter { isSupportedAudioFormat(it) }
            .orEmpty()
        val original = audioFormats.filter { it.isOriginal }
        val candidates = original.ifEmpty { audioFormats }
        val sorted = candidates.sortedByDescending {
            it.bitrate * when (audioQuality) {
                AudioQuality.AUTO -> if (isMetered) -1 else 1
                AudioQuality.HIGH -> 1
                AudioQuality.LOW -> -1
            } + (if (it.mimeType.startsWith("audio/webm")) 10240 else 0)
        }
        val first = sorted.firstOrNull() ?: return emptyList()
        val alternateContainer = sorted.firstOrNull { cand ->
            cand.itag != first.itag &&
                cand.mimeType.startsWith("audio/webm") != first.mimeType.startsWith("audio/webm")
        } ?: sorted.drop(1).firstOrNull()
        return listOfNotNull(first, alternateContainer).distinctBy { it.itag }
    }

    /**
     * Checks if the stream url returns a successful status using a cancellable OkHttp call.
     */
    private suspend fun validateStatus(url: String, userAgent: String = YouTubeClient.USER_AGENT_WEB): Boolean {
        Timber.tag(logTag).d("Validating stream URL status")
        try {
            val request = okhttp3.Request.Builder()
                .get()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-0")
                .build()

            val call = httpClient.newCall(request)
            suspendCancellableCoroutine<Response> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response) { _, res, _ -> runCatching { res.close() } }
                        } else {
                            response.close()
                        }
                    }
                })
            }.use { response ->
                val isSuccessful = response.isSuccessful || response.code == 206
                Timber.tag(logTag).d("Stream URL validation result: ${if (isSuccessful) "Success" else "Failed"} (${response.code})")
                return isSuccessful
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(logTag).e(e, "Stream URL validation failed with exception")
            reportException(e)
        }
        return false
    }
    data class SignatureTimestampResult(
        val timestamp: Int?,
        val isAgeRestricted: Boolean
    )

    private fun getSignatureTimestampOrNull(videoId: String): SignatureTimestampResult {
        Timber.tag(logTag).d("Getting signature timestamp for videoId: $videoId")
        val result = NewPipeExtractor.getSignatureTimestamp(videoId)
        return result.fold(
            onSuccess = { timestamp ->
                Timber.tag(logTag).d("Signature timestamp obtained: $timestamp")
                SignatureTimestampResult(timestamp, isAgeRestricted = false)
            },
            onFailure = { error ->
                val isAgeRestricted = error.message?.contains("age-restricted", ignoreCase = true) == true ||
                    error.cause?.message?.contains("age-restricted", ignoreCase = true) == true
                if (isAgeRestricted) {
                    Timber.tag(logTag).d("Age-restricted content detected from NewPipe")
                    Timber.tag(TAG).i("Age-restricted detected early via NewPipe: videoId=$videoId")
                } else {
                    Timber.tag(logTag).e(error, "Failed to get signature timestamp")
                    reportException(error)
                }
                SignatureTimestampResult(null, isAgeRestricted)
            }
        )
    }

    private data class ResolvedUrl(
        val url: String,
        val nAlreadyTransformed: Boolean,
    )

    private suspend fun findUrlOrNull(
        format: PlayerResponse.StreamingData.Format,
        videoId: String,
        playerResponse: PlayerResponse,
        skipNewPipe: Boolean = false
    ): ResolvedUrl? {
        Timber.tag(logTag).d("Finding stream URL for format: ${format.mimeType}, videoId: $videoId, skipNewPipe: $skipNewPipe")

        // First check if format already has a URL
        if (!format.url.isNullOrEmpty()) {
            Timber.tag(logTag).d("Using URL from format directly")
            return ResolvedUrl(format.url!!, nAlreadyTransformed = false)
        }

        // Try custom cipher deobfuscation for signatureCipher formats
        val signatureCipher = format.signatureCipher ?: format.cipher
        if (!signatureCipher.isNullOrEmpty()) {
            Timber.tag(logTag).d("Format has signatureCipher, using custom deobfuscation")
            val customDeobfuscatedUrl = CipherDeobfuscator.deobfuscateStreamUrl(signatureCipher, videoId)
            if (customDeobfuscatedUrl != null) {
                Timber.tag(logTag).d("Stream URL obtained via custom cipher deobfuscation")
                return ResolvedUrl(customDeobfuscatedUrl, nAlreadyTransformed = false)
            }
            Timber.tag(logTag).d("Custom cipher deobfuscation failed")
        }

        // Skip NewPipe for age-restricted content
        if (skipNewPipe) {
            Timber.tag(logTag).d("Skipping NewPipe methods for age-restricted content")
            return null
        }

        // Try to get URL using NewPipeExtractor signature deobfuscation
        val deobfuscatedUrl = NewPipeExtractor.getStreamUrl(format, videoId)
        if (deobfuscatedUrl != null) {
            Timber.tag(logTag).d("Stream URL obtained via NewPipe deobfuscation")
            return ResolvedUrl(deobfuscatedUrl, nAlreadyTransformed = true)
        }

        // Fallback: try to get URL from StreamInfo
        Timber.tag(logTag).d("Trying StreamInfo fallback for URL")
        val streamUrls = YouTube.getNewPipeStreamUrls(videoId)
        if (streamUrls.isNotEmpty()) {
            val streamUrl = streamUrls.find { it.first == format.itag }?.second
            if (streamUrl != null) {
                Timber.tag(logTag).d("Stream URL obtained from StreamInfo")
                return ResolvedUrl(streamUrl, nAlreadyTransformed = true)
            }

            // If exact itag not found, try to find any audio stream
            val audioStream = streamUrls.find { urlPair ->
                playerResponse.streamingData?.adaptiveFormats?.any {
                    it.itag == urlPair.first && it.isAudio
                } == true
            }?.second

            if (audioStream != null) {
                Timber.tag(logTag).d("Audio stream URL obtained from StreamInfo (different itag)")
                return ResolvedUrl(audioStream, nAlreadyTransformed = true)
            }
        }

        Timber.tag(logTag).e("Failed to get stream URL")
        return null
    }

    suspend fun forceRefreshForVideoSuspend(videoId: String) {
        Timber.tag(logTag).d("Force refreshing (suspend) for videoId: $videoId")
        nonWebRemixLoginRequiredCount.set(0)
        preferWebRemixSession.set(false)
        runCatching { CipherDeobfuscator.invalidate(clearOta = false) }
        runCatching { poTokenGenerator.invalidate() }
    }

    fun forceRefreshForVideo(videoId: String) {
        Timber.tag(logTag).d("Force refreshing for videoId: $videoId")
        nonWebRemixLoginRequiredCount.set(0)
        preferWebRemixSession.set(false)
        refreshScope.launch {
            runCatching { CipherDeobfuscator.invalidate(clearOta = false) }
            runCatching { poTokenGenerator.invalidate() }
        }
    }
}
