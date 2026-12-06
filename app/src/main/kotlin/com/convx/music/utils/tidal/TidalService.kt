/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 *
 * Lossless (TIDAL) streaming via the open "hifi-api" family of public proxies.
 * Opt-in, off by default; the caller falls back to YouTube on ANY failure so
 * audio never breaks.
 *
 * Endpoints (all instances share this shape — responses are TIDAL's own JSON
 * wrapped under a top-level "data" key):
 *   - GET /search/?s={query}                    → data.items[] (or data.tracks.items[])
 *   - GET /track/?id={id}&quality={q}           → data.manifest (base64) + data.manifestMimeType
 *
 * For quality=LOSSLESS the manifest is base64 "application/vnd.tidal.bts" JSON:
 *   { "mimeType": "audio/flac", "urls": ["https://…tidal.com/…"] }
 * We return urls[0] — a direct FLAC URL ExoPlayer plays natively. Hi-res (DASH
 * MPD manifest) is not decoded here yet and returns null (caller falls back).
 */

package com.convx.music.utils.tidal
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import timber.log.Timber
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

// ─── Data models (lenient — instances vary) ──────────────────────────────────

@Serializable
data class TidalArtist(
    @SerialName("id")   val id: Long? = null,
    @SerialName("name") val name: String = "",
)

@Serializable
data class TidalAlbum(
    @SerialName("id")    val id: Long? = null,
    @SerialName("title") val title: String? = null,
)

@Serializable
data class TidalTrack(
    @SerialName("id")           val id: Long = 0,
    @SerialName("title")        val title: String = "",
    @SerialName("duration")     val duration: Int? = null,
    @SerialName("artist")       val artist: TidalArtist? = null,
    @SerialName("artists")      val artists: List<TidalArtist> = emptyList(),
    @SerialName("album")        val album: TidalAlbum? = null,
    @SerialName("audioQuality") val audioQuality: String? = null,
) {
    /** Real artist names, preferring the list, falling back to the single artist. */
    val artistNames: List<String>
        get() = when {
            artists.isNotEmpty() -> artists.map { it.name }.filter { it.isNotBlank() }
            artist != null       -> listOfNotNull(artist.name.takeIf { it.isNotBlank() })
            else                 -> emptyList()
        }
}

@Serializable
private data class TidalTracksWrapper(
    @SerialName("items") val items: List<TidalTrack> = emptyList(),
)

@Serializable
private data class TidalSearchData(
    @SerialName("items")  val items: List<TidalTrack> = emptyList(),
    @SerialName("tracks") val tracks: TidalTracksWrapper? = null,
)

@Serializable
private data class TidalSearchResponse(
    @SerialName("data") val data: TidalSearchData? = null,
)

@Serializable
private data class TidalTrackData(
    @SerialName("manifest")         val manifest: String? = null,
    @SerialName("manifestMimeType") val manifestMimeType: String? = null,
    @SerialName("sampleRate")       val sampleRate: Int? = null,
    @SerialName("bitDepth")         val bitDepth: Int? = null,
    @SerialName("audioQuality")     val audioQuality: String? = null,
)

@Serializable
private data class TidalTrackResponse(
    @SerialName("data") val data: TidalTrackData? = null,
)

/** Decoded "bts" manifest — the direct-URL case (LOSSLESS / CD). */
@Serializable
private data class BtsManifest(
    @SerialName("mimeType") val mimeType: String? = null,
    @SerialName("codecs")   val codecs: String? = null,
    @SerialName("urls")     val urls: List<String> = emptyList(),
)

// ─── Live-instance discovery (uptime worker) ─────────────────────────────────

@Serializable
private data class UptimeTarget(@SerialName("url") val url: String = "")

@Serializable
private data class UptimeResponse(
    @SerialName("api")       val api: List<UptimeTarget> = emptyList(),
    @SerialName("streaming") val streaming: List<UptimeTarget> = emptyList(),
)

// ─── Service ─────────────────────────────────────────────────────────────────

object TidalService {

    private const val TAG = "TidalService"

    /**
     * Last-resort fallback instances (hifi-api scheme). Public instances flap
     * constantly, so the live list is normally discovered at runtime from the
     * uptime workers below; these are only used if that discovery fails.
     */
    val BUNDLED_INSTANCES: List<String> = listOf(
        "https://api.monochrome.tf",
        "https://eu-central.monochrome.tf",
        "https://us-west.monochrome.tf",
        "https://monochrome-api.samidy.com",
    )

    /**
     * Uptime workers that publish the currently-online instances as
     * { "api": [{url}], "streaming": [{url}] }. Fetched at runtime and cached so
     * the feature self-heals as instances go up/down.
     */
    private val UPTIME_WORKERS = listOf(
        "https://tidal-uptime.props-76styles.workers.dev/",
        "https://tidal-uptime.jiffy-puffs-1j.workers.dev/",
    )

    // Browser-ish identity so instances that block bots/datacenter UAs still answer.
    private const val UA = "Mozilla/5.0 (compatible; Convx/1.0)"

    @Volatile private var cachedLive: List<String> = emptyList()
    @Volatile private var cachedAt: Long = 0L
    @Volatile private var lastWorkingBaseUrl: String? = null
    private const val LIVE_TTL_MS = 10 * 60 * 1000L
    private const val LIVE_RETRY_BACKOFF_MS = 2 * 60 * 1000L
    private const val CIRCUIT_OPEN_MS = 5 * 60 * 1000L
    private const val CIRCUIT_FAILURE_THRESHOLD = 2

    private val consecutiveFailures = AtomicInteger(0)
    private val circuitOpenUntilMs = AtomicLong(0L)

    internal fun isCircuitOpen(): Boolean {
        val until = circuitOpenUntilMs.get()
        if (until == 0L) return false
        if (System.currentTimeMillis() < until) return true
        circuitOpenUntilMs.compareAndSet(until, 0L)
        return false
    }

    internal fun resetCircuitBreaker() {
        lastWorkingBaseUrl = null
        recordSuccess()
    }

    private fun recordFailure() {
        val count = consecutiveFailures.incrementAndGet()
        if (count >= CIRCUIT_FAILURE_THRESHOLD) {
            circuitOpenUntilMs.set(System.currentTimeMillis() + CIRCUIT_OPEN_MS)
            Timber.tag(TAG).w("Tidal circuit breaker opened for ${CIRCUIT_OPEN_MS / 1000}s after $count failures")
        }
    }

    private fun recordSuccess() {
        consecutiveFailures.set(0)
        circuitOpenUntilMs.set(0L)
    }

    data class TidalStreamInfo(
        val url: String,
        val mimeType: String? = null,
        val codecs: String? = null,
        val sampleRate: Int? = null,
        val bitDepth: Int? = null,
        val audioQuality: String? = null,
    )

    internal data class DecodedBtsManifest(
        val url: String,
        val mimeType: String? = null,
        val codecs: String? = null,
    )

    internal fun recordOutcome(hadHttpSuccessResponse: Boolean, hadTransportOrServerError: Boolean) {
        when {
            hadHttpSuccessResponse -> recordSuccess()
            hadTransportOrServerError -> recordFailure()
        }
    }

    fun recordTimeoutFailure() {
        recordFailure()
    }

    internal fun isCircuitBreakerOpenForTest(): Boolean = isCircuitOpen()

    internal fun resetCircuitBreakerForTest() {
        consecutiveFailures.set(0)
        circuitOpenUntilMs.set(0L)
    }

    private val json = Json {
        isLenient         = true
        ignoreUnknownKeys = true
        explicitNulls     = false
    }

    private val okHttpClientLazy = lazy {
        OkHttpClient.Builder()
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
                override fun select(uri: URI?): List<Proxy> = listOf(YouTube.proxy ?: Proxy.NO_PROXY)
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
            })
            .proxyAuthenticator { _, response ->
                val auth = YouTube.proxyAuth ?: return@proxyAuthenticator null
                if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                response.request.newBuilder().header("Proxy-Authorization", auth).build()
            }
            .build()
    }

    private val okHttpClient: OkHttpClient
        get() = okHttpClientLazy.value

    fun evictConnectionPool() {
        if (okHttpClientLazy.isInitialized()) {
            runCatching { okHttpClientLazy.value.connectionPool.evictAll() }
        }
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            engine {
                preconfigured = okHttpClient
            }
            install(ContentNegotiation) { json(json) }
            install(HttpTimeout) {
                // Strictly shorter than YTPlayerUtils's 6s outer budget so instance 2 can still run.
                requestTimeoutMillis = 2_200
                connectTimeoutMillis = 1_500
                socketTimeoutMillis  = 2_200
            }
            expectSuccess = false
        }
    }

    /** Currently-online instances from the uptime workers, cached for [LIVE_TTL_MS]. */
    private suspend fun liveInstances(): List<String> {
        val now = System.currentTimeMillis()
        if (now - cachedAt < LIVE_TTL_MS && cachedLive.isNotEmpty()) return cachedLive
        if (now - cachedAt < LIVE_RETRY_BACKOFF_MS && cachedLive.isEmpty()) return emptyList()
        for (worker in UPTIME_WORKERS) {
            val hosts = try {
                kotlinx.coroutines.withTimeoutOrNull(1_500L) {
                    val resp = client.get(worker) {
                        headers.append(HttpHeaders.Accept, "application/json")
                        headers.append(HttpHeaders.UserAgent, UA)
                    }
                    if (resp.status != HttpStatusCode.OK) {
                        emptyList()
                    } else {
                        val body = resp.body<UptimeResponse>()
                        (body.api + body.streaming).map { it.url.trimEnd('/') }.filter { it.startsWith("http") }
                    }
                } ?: emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).d("uptime worker $worker failed: ${e.message}")
                emptyList()
            }
            if (hosts.isNotEmpty()) {
                Timber.tag(TAG).d("live instances (${hosts.size}) via $worker")
                cachedLive = hosts
                cachedAt = now
                return hosts
            }
        }
        // Negative-cache miss briefly so dead/blocked uptime workers don't stall every song.
        cachedAt = now
        return emptyList()
    }

    /** Priority hosts that require zero uptime-worker lookup (custom URL + last working host). */
    private fun priorityInstances(customBaseUrl: String?): List<String> {
        val custom = customBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http") }
        val working = lastWorkingBaseUrl?.takeIf { it.startsWith("http") }
        return listOfNotNull(custom, working).distinct()
    }

    /** Remaining fallback hosts (live-discovered + bundled), excluding already-tried [tried]. */
    private suspend fun fallbackInstances(tried: Set<String>, limit: Int): List<String> {
        if (limit <= 0) return emptyList()
        return (liveInstances() + BUNDLED_INSTANCES)
            .distinct()
            .filterNot { it in tried }
            .take(limit)
    }

    /**
     * Search across instances (first that returns candidates wins). Returns [] on
     * total failure — never throws.
     */
    suspend fun search(query: String, customBaseUrl: String? = null): List<TidalTrack> {
        if (query.isBlank() || isCircuitOpen()) return emptyList()
        var hadHttpSuccessResponse = false
        var hadTransportOrServerError = false
        val tried = LinkedHashSet<String>()

        suspend fun tryBase(base: String): List<TidalTrack> {
            tried.add(base)
            return try {
                val resp = client.get("$base/search/") {
                    parameter("s", query)
                    headers.append(HttpHeaders.Accept, "application/json")
                    headers.append(HttpHeaders.UserAgent, UA)
                    headers.append(HttpHeaders.AcceptEncoding, "identity")
                }
                if (resp.status != HttpStatusCode.OK) {
                    if (resp.status.value >= 500 || resp.status.value == 429) {
                        hadTransportOrServerError = true
                        if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                    }
                    emptyList()
                } else {
                    val body = resp.body<TidalSearchResponse>()
                    val data = body.data
                    if (data == null) {
                        hadTransportOrServerError = true
                        if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                        emptyList()
                    } else {
                        hadHttpSuccessResponse = true
                        lastWorkingBaseUrl = base
                        data.items.ifEmpty { data.tracks?.items ?: emptyList() }
                            .filter { it.id != 0L && it.title.isNotBlank() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                hadTransportOrServerError = true
                if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                Timber.tag(TAG).d("search failed on $base: ${e.message}")
                emptyList()
            }
        }

        // Try custom URL / last working host first without waiting on workers.dev.
        for (base in priorityInstances(customBaseUrl).take(3)) {
            val hits = tryBase(base)
            if (hits.isNotEmpty()) {
                Timber.tag(TAG).d("search \"$query\" -> ${hits.size} hits via $base")
                recordSuccess()
                return hits
            }
        }
        for (base in fallbackInstances(tried, 3 - tried.size)) {
            val hits = tryBase(base)
            if (hits.isNotEmpty()) {
                Timber.tag(TAG).d("search \"$query\" -> ${hits.size} hits via $base")
                recordSuccess()
                return hits
            }
        }
        recordOutcome(hadHttpSuccessResponse, hadTransportOrServerError)
        return emptyList()
    }

    /**
     * Resolve a direct FLAC stream URL for [trackId] at [quality] (e.g. "LOSSLESS").
     * Only the base64 "bts" (direct-URL) manifest is supported; hi-res DASH → null.
     * Returns null on any failure. Tries the same instance order as [search].
     */
    suspend fun streamUrl(
        trackId: Long,
        quality: String,
        customBaseUrl: String? = null,
    ): String? = streamInfo(trackId, quality, customBaseUrl)?.url

    suspend fun streamInfo(
        trackId: Long,
        quality: String,
        customBaseUrl: String? = null,
    ): TidalStreamInfo? {
        if (isCircuitOpen()) return null
        var hadHttpSuccessResponse = false
        var hadTransportOrServerError = false
        val tried = LinkedHashSet<String>()

        suspend fun tryBase(base: String): TidalStreamInfo? {
            tried.add(base)
            return try {
                val resp = client.get("$base/track/") {
                    parameter("id", trackId)
                    parameter("quality", quality)
                    headers.append(HttpHeaders.Accept, "application/json")
                    headers.append(HttpHeaders.UserAgent, UA)
                    headers.append(HttpHeaders.AcceptEncoding, "identity")
                }
                if (resp.status != HttpStatusCode.OK) {
                    if (resp.status.value >= 500 || resp.status.value == 429) {
                        hadTransportOrServerError = true
                        if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                    }
                    Timber.tag(TAG).d("track HTTP ${resp.status.value} on $base id=$trackId body=${resp.bodyAsText().take(200)}")
                    null
                } else {
                    val data = resp.body<TidalTrackResponse>().data
                    if (data == null) {
                        hadTransportOrServerError = true
                        if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                        Timber.tag(TAG).d("track empty data on $base id=$trackId")
                        null
                    } else if (data.manifest == null) {
                        hadHttpSuccessResponse = true
                        lastWorkingBaseUrl = base
                        Timber.tag(TAG).d("track no manifest on $base id=$trackId mime=${data.manifestMimeType}")
                        null
                    } else {
                        hadHttpSuccessResponse = true
                        lastWorkingBaseUrl = base
                        decodeManifestInfo(data.manifest, data.manifestMimeType)?.let { decoded ->
                            TidalStreamInfo(
                                url = decoded.url,
                                mimeType = decoded.mimeType,
                                codecs = decoded.codecs,
                                sampleRate = data.sampleRate,
                                bitDepth = data.bitDepth,
                                audioQuality = data.audioQuality ?: quality,
                            )
                        }.also {
                            if (it == null) Timber.tag(TAG).d("track manifest not decodable on $base mime=${data.manifestMimeType} head=${data.manifest.take(24)}")
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                hadTransportOrServerError = true
                if (lastWorkingBaseUrl == base) lastWorkingBaseUrl = null
                Timber.tag(TAG).d("streamUrl failed on $base: ${e.message}")
                null
            }
        }

        for (base in priorityInstances(customBaseUrl).take(3)) {
            val info = tryBase(base)
            if (info != null && info.url.isNotBlank()) {
                Timber.tag(TAG).d("streamUrl track=$trackId quality=$quality resolved via $base")
                recordSuccess()
                return info
            }
        }
        for (base in fallbackInstances(tried, 3 - tried.size)) {
            val info = tryBase(base)
            if (info != null && info.url.isNotBlank()) {
                Timber.tag(TAG).d("streamUrl track=$trackId quality=$quality resolved via $base")
                recordSuccess()
                return info
            }
        }
        recordOutcome(hadHttpSuccessResponse, hadTransportOrServerError)
        return null
    }

    /**
     * base64 manifest -> (first direct URL, mimeType) only for the "bts" (non-DASH) case.
     * Returns null for hi-res DASH/MPD manifests (not decoded yet).
     */
    internal fun decodeManifestInfo(manifest: String?, mimeType: String?): DecodedBtsManifest? {
        if (manifest.isNullOrBlank()) return null
        if (mimeType?.contains("dash", ignoreCase = true) == true) return null
        val decoded = runCatching {
            String(java.util.Base64.getDecoder().decode(manifest), Charsets.UTF_8)
        }.getOrNull() ?: return null
        if (decoded.trimStart().startsWith("<")) return null
        return runCatching {
            val parsed = json.decodeFromString<BtsManifest>(decoded)
            val url = parsed.urls.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@runCatching null
            DecodedBtsManifest(
                url = url,
                mimeType = parsed.mimeType?.takeIf { it.isNotBlank() },
                codecs = parsed.codecs?.takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }

    /**
     * base64 manifest → first direct URL, only for the "bts" (non-DASH) case.
     * Returns null for hi-res DASH/MPD manifests (not decoded yet). `internal` so
     * the unit self-check can exercise it without a live server.
     */
    internal fun decodeManifestUrl(manifest: String?, mimeType: String?): String? =
        decodeManifestInfo(manifest, mimeType)?.url
}
