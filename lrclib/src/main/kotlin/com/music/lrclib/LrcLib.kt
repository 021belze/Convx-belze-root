package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.VariantKind
import com.music.lrclib.models.albumMatchScore
import com.music.lrclib.models.artistMatchScore
import com.music.lrclib.models.bestMatchingResolvedFor
import com.music.lrclib.models.computeTempoScaleRatio
import com.music.lrclib.models.countSyncedVocalLines
import com.music.lrclib.models.evaluateVariantCompatibility
import com.music.lrclib.models.extractVocalLines
import com.music.lrclib.models.firstVocalStartSeconds
import com.music.lrclib.models.formatVariantTag
import com.music.lrclib.models.isCompatibleForAutoMatch
import com.music.lrclib.models.isValidLrcForDuration
import com.music.lrclib.models.parseArtists
import com.music.lrclib.models.parseLyricsFileToRichLrc
import com.music.lrclib.models.parseTrackTitle
import com.music.lrclib.models.rescaleLrcTimestamps
import com.music.lrclib.models.titleMatchScore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

object LrcLib {
    private const val TOTAL_WAVE_BUDGET_MS = 7_200L
    private const val MANUAL_CANDIDATE_CAP = 18
    private val LRC_TIME_TAG_REGEX = Regex("""\[\d{1,3}:\d{2}(?:\.\d{1,3})?\]""")
    private val LRC_WORD_TAG_REGEX = Regex("""<\d{1,3}:\d{2}(?:\.\d{1,3})?>""")

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private data class ExactResponse(
        val track: Track?,
        val rateLimited: Boolean = false,
        val hadNetworkError: Boolean = false,
    )

    private data class SearchResponse(
        val tracks: List<Track>,
        val rateLimited: Boolean = false,
        val hadNetworkError: Boolean = false,
    )

    internal fun parseTrackLenient(bodyText: String): Track? =
        runCatching { json.decodeFromString<Track>(bodyText) }.getOrNull()

    internal fun parseTrackListLenient(bodyText: String): List<Track> {
        val element = runCatching { json.parseToJsonElement(bodyText) }.getOrNull() ?: return emptyList()
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            runCatching { json.decodeFromJsonElement<Track>(item) }.getOrNull()
        }
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 3_000
                socketTimeoutMillis = 3_500
                requestTimeoutMillis = 4_000
            }

            install(ContentNegotiation) {
                json(json)
            }

            defaultRequest {
                url("https://lrclib.net")
                header("User-Agent", "Convx/1.5.3 (https://github.com/021belze/Convx-belze-root)")
            }

            expectSuccess = false
        }
    }

    private suspend fun queryExactLyricsWithStatus(
        trackName: String,
        artistName: String,
        duration: Int,
        albumName: String? = null,
    ): ExactResponse = try {
        val response = client.get("/api/get") {
            parameter("track_name", trackName)
            parameter("artist_name", artistName)
            if (duration > 0) parameter("duration", duration)
            if (!albumName.isNullOrBlank()) parameter("album_name", albumName)
        }
        when {
            response.status == HttpStatusCode.OK ->
                ExactResponse(track = parseTrackLenient(response.bodyAsText()))
            response.status == HttpStatusCode.TooManyRequests ->
                ExactResponse(track = null, rateLimited = true, hadNetworkError = true)
            response.status.value >= 500 ->
                ExactResponse(track = null, hadNetworkError = true)
            else ->
                ExactResponse(track = null)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ExactResponse(track = null, hadNetworkError = true)
    }

    private suspend fun queryLyricsWithParamsWithStatus(
        trackName: String? = null,
        artistName: String? = null,
        albumName: String? = null,
        query: String? = null,
    ): SearchResponse = try {
        val response = client.get("/api/search") {
            if (query != null) parameter("q", query)
            if (trackName != null) parameter("track_name", trackName)
            if (artistName != null) parameter("artist_name", artistName)
            if (albumName != null) parameter("album_name", albumName)
        }
        when {
            response.status == HttpStatusCode.OK ->
                SearchResponse(tracks = parseTrackListLenient(response.bodyAsText()))
            response.status == HttpStatusCode.TooManyRequests ->
                SearchResponse(tracks = emptyList(), rateLimited = true, hadNetworkError = true)
            response.status.value >= 500 ->
                SearchResponse(tracks = emptyList(), hadNetworkError = true)
            else ->
                SearchResponse(tracks = emptyList())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SearchResponse(tracks = emptyList(), hadNetworkError = true)
    }

    private suspend fun queryLyricsWithParams(
        trackName: String? = null,
        artistName: String? = null,
        albumName: String? = null,
        query: String? = null,
    ): List<Track> = queryLyricsWithParamsWithStatus(trackName, artistName, albumName, query).tracks

    private fun Track.hasAnyLyrics(): Boolean =
        hasWordSync || !lyricsfile.isNullOrBlank() || !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

    private suspend fun queryLyrics(
        artist: String,
        title: String,
        album: String? = null,
        duration: Int = -1,
    ): List<Track> {
        val parsedTitle = parseTrackTitle(title)
        val parsedArtists = parseArtists(artist)
        val queryTitle = parsedTitle.queryTitleWithVariant
        val queryArtist = parsedArtists.primaryQuery

        // Fast Strategy 1: Targeted track + artist (+ album) search preserving official variant tags
        val primaryResults = queryLyricsWithParams(
            trackName = queryTitle,
            artistName = queryArtist,
            albumName = album
        ).filter { it.hasAnyLyrics() }

        // Retry targeted search once without albumName if album-scoped search missed synced/word-sync hits
        val hasValidPrimarySync = duration <= 0 || primaryResults.any {
            (it.syncedLyrics != null && isValidLrcForDuration(it.syncedLyrics, duration)) || it.hasWordSync
        }
        val targetResults = if (!album.isNullOrBlank() && (primaryResults.isEmpty() || !hasValidPrimarySync)) {
            val withoutAlbum = queryLyricsWithParams(
                trackName = queryTitle,
                artistName = queryArtist,
                albumName = null
            ).filter { it.hasAnyLyrics() }
            (primaryResults + withoutAlbum).distinctBy { it.id }
        } else {
            primaryResults
        }

        // Strategy 2: If track has an official variant and targeted query had no compatible synced hit,
        // query both combined variant query and baseTitle fallback.
        val hasCompatibleTarget = targetResults.any {
            it.isCompatibleForAutoMatch(title, artist, duration, album)
        }
        val variantExpanded = if (!hasCompatibleTarget && queryTitle != parsedTitle.baseTitle) {
            val baseOnly = queryLyricsWithParams(
                trackName = parsedTitle.baseTitle,
                artistName = queryArtist,
                albumName = null
            ).filter { it.hasAnyLyrics() }
            (targetResults + baseOnly).distinctBy { it.id }
        } else {
            targetResults
        }

        val hasCompatibleAfterBase = variantExpanded.any {
            it.isCompatibleForAutoMatch(title, artist, duration, album)
        }
        val combinedResults = if (!hasCompatibleAfterBase) {
            queryLyricsWithParams(
                query = "$queryArtist $queryTitle".trim()
            ).filter { it.hasAnyLyrics() }
        } else {
            emptyList()
        }

        return (variantExpanded + combinedResults).distinctBy { it.id }
    }

    suspend fun getLyrics(
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ): Result<String> = try {
        val parsedTitle = parseTrackTitle(title)
        if (VariantKind.INSTRUMENTAL in parsedTitle.variants) {
            Result.failure(IllegalStateException("Instrumental track"))
        } else {
            val startNs = System.nanoTime()
            val parsedArtists = parseArtists(artist)
            val queryTitle = parsedTitle.queryTitleWithVariant
            val fullArtist = parsedArtists.fullQuery
            val primaryArtist = parsedArtists.primaryQuery
            val rawTitle = title.trim()
            val rawArtist = artist.trim()

            // Wave 1 (2 parallel requests, 1 RTT): /api/get + /api/search(albumName = null)
            // Always gathers search consensus alongside exact match so /api/get never bypasses consensus.
            val (exact1, search1) = coroutineScope {
                val exactDef = async {
                    if (fullArtist.isNotBlank()) {
                        queryExactLyricsWithStatus(queryTitle, fullArtist, duration, album)
                    } else {
                        ExactResponse(null)
                    }
                }
                val searchDef = async {
                    queryLyricsWithParamsWithStatus(
                        trackName = queryTitle,
                        artistName = primaryArtist.takeIf { it.isNotBlank() },
                        albumName = null,
                    )
                }
                exactDef.await() to searchDef.await()
            }

            var rateLimited = exact1.rateLimited || search1.rateLimited
            var hadNetworkError = exact1.hadNetworkError || search1.hadNetworkError
            val wave1Pool = (listOfNotNull(exact1.track) + search1.tracks.filter { it.hasAnyLyrics() })
                .distinctBy { it.id }

            val wave1Winner = wave1Pool.bestMatchingResolvedFor(duration, title, artist, album)
            if (wave1Winner != null && LRC_TIME_TAG_REGEX.containsMatchIn(wave1Winner.second)) {
                Result.success(wave1Winner.second)
            } else {
                var candidatePool = wave1Pool
                var queriedBaseTitle = parsedTitle.baseTitle == queryTitle

                // Wave 2 (conditional, max 3 deduplicated requests within remaining <= 7.2s budget, skipped on HTTP 429)
                val remainingMs = TOTAL_WAVE_BUDGET_MS - (System.nanoTime() - startNs) / 1_000_000L
                if (!rateLimited && remainingMs >= 800L) {
                    val wave2Tasks = mutableListOf<suspend () -> SearchResponse>()
                    if (parsedTitle.baseTitle.isNotBlank() && parsedTitle.baseTitle != queryTitle) {
                        queriedBaseTitle = true
                        wave2Tasks += {
                            queryLyricsWithParamsWithStatus(
                                trackName = parsedTitle.baseTitle,
                                artistName = primaryArtist.takeIf { it.isNotBlank() },
                                albumName = null,
                            )
                        }
                    }
                    val combinedQuery = "$primaryArtist $queryTitle".trim()
                    if (combinedQuery.isNotBlank()) {
                        wave2Tasks += { queryLyricsWithParamsWithStatus(query = combinedQuery) }
                    }
                    if (fullArtist.isNotBlank() && (queryTitle != rawTitle || fullArtist != rawArtist)) {
                        wave2Tasks += {
                            val r = queryExactLyricsWithStatus(rawTitle, rawArtist, duration, null)
                            SearchResponse(listOfNotNull(r.track), r.rateLimited, r.hadNetworkError)
                        }
                    } else if (!album.isNullOrBlank()) {
                        wave2Tasks += {
                            queryLyricsWithParamsWithStatus(
                                trackName = queryTitle,
                                artistName = primaryArtist.takeIf { it.isNotBlank() },
                                albumName = album,
                            )
                        }
                    }

                    val limitedTasks = wave2Tasks.take(3)
                    if (limitedTasks.isNotEmpty()) {
                        val wave2Responses = withTimeoutOrNull(remainingMs) {
                            coroutineScope {
                                limitedTasks.map { task -> async { task() } }.awaitAll()
                            }
                        }
                        if (wave2Responses == null) {
                            hadNetworkError = true
                        } else {
                            if (wave2Responses.any { it.rateLimited }) rateLimited = true
                            if (wave2Responses.any { it.hadNetworkError }) hadNetworkError = true
                            val extraTracks = wave2Responses.flatMap { it.tracks }.filter { it.hasAnyLyrics() }
                            if (extraTracks.isNotEmpty()) {
                                candidatePool = (candidatePool + extraTracks).distinctBy { it.id }
                            }
                        }
                    }
                }

                val winner = candidatePool.bestMatchingResolvedFor(duration, title, artist, album)
                if (winner != null) {
                    Result.success(winner.second)
                } else {
                    val isTempoVariant = VariantKind.SLOWED in parsedTitle.variants || VariantKind.SPED_UP in parsedTitle.variants
                    val autoTempo = if (duration > 0 && isTempoVariant && parsedTitle.baseTitle.isNotBlank()) {
                        buildAutoTempoCandidate(candidatePool, title, artist, duration, album)
                            ?: run {
                                val rem = TOTAL_WAVE_BUDGET_MS - (System.nanoTime() - startNs) / 1_000_000L
                                if (!queriedBaseTitle && !rateLimited && rem >= 800L) {
                                    val resp = withTimeoutOrNull(rem) {
                                        queryLyricsWithParamsWithStatus(
                                            trackName = parsedTitle.baseTitle,
                                            artistName = primaryArtist.takeIf { it.isNotBlank() },
                                        )
                                    }
                                    if (resp == null || resp.hadNetworkError) hadNetworkError = true
                                    if (resp?.rateLimited == true) rateLimited = true
                                    resp?.tracks?.filter { it.hasAnyLyrics() }?.let { origPool ->
                                        buildAutoTempoCandidate(origPool, title, artist, duration, album)
                                    }
                                } else {
                                    null
                                }
                            }
                    } else {
                        null
                    }

                    when {
                        autoTempo != null -> Result.success(autoTempo.lyrics)
                        rateLimited -> Result.failure(IOException("LrcLib rate limited (HTTP 429)"))
                        hadNetworkError -> Result.failure(IOException("LrcLib transient network error"))
                        else -> Result.failure(IllegalStateException("Lyrics unavailable"))
                    }
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    data class LrcLibCandidate(
        val lyrics: String,
        val trackName: String,
        val artistName: String,
        val albumName: String?,
        val durationSeconds: Int?,
        val isWordSynced: Boolean,
        val isSynced: Boolean,
        val firstVocalSeconds: Double?,
        val variantTag: String?,
        val isAutoTempo: Boolean = false,
    )

    internal fun buildAutoTempoCandidate(
        candidatePool: List<Track>,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): LrcLibCandidate? {
        if (duration <= 0) return null
        val parsedTitle = parseTrackTitle(title)
        val isTempoVariant = VariantKind.SLOWED in parsedTitle.variants || VariantKind.SPED_UP in parsedTitle.variants
        if (!isTempoVariant) return null
        val parsedArtists = parseArtists(artist)

        val eligible = candidatePool.mapNotNull { track ->
            if (track.instrumental) return@mapNotNull null
            val candTitle = parseTrackTitle(track.trackName)
            if (candTitle.variants.isNotEmpty()) return@mapNotNull null
            if (titleMatchScore(parsedTitle, candTitle) < 0.95) return@mapNotNull null
            val candArtists = parseArtists(track.artistName)
            if (parsedArtists.normalizedFull.isNotBlank() && artistMatchScore(parsedArtists, candArtists) < 0.85) {
                return@mapNotNull null
            }
            val origDuration = track.duration.roundToInt()
            val ratio = computeTempoScaleRatio(parsedTitle.variants, duration, origDuration) ?: return@mapNotNull null
            val rawSynced = (
                parseLyricsFileToRichLrc(track.lyricsfile)?.takeIf {
                    countSyncedVocalLines(it) >= 8 && isValidLrcForDuration(it, origDuration)
                } ?: track.syncedLyrics?.takeIf {
                    it.isNotBlank() && countSyncedVocalLines(it) >= 8 && isValidLrcForDuration(it, origDuration)
                }
                ) ?: return@mapNotNull null
            val rescaled = rescaleLrcTimestamps(rawSynced, ratio)
            if (!isValidLrcForDuration(rescaled, duration)) return@mapNotNull null
            val albumBonus = if (albumMatchScore(album, track.albumName) >= 0.75) 2.0 else 0.0
            val wordBonus = if (LRC_WORD_TAG_REGEX.containsMatchIn(rescaled)) 1.0 else 0.0
            Triple(track, rescaled, albumBonus + wordBonus)
        }.maxByOrNull { it.third } ?: return null

        val (sourceTrack, rescaled, _) = eligible
        return LrcLibCandidate(
            lyrics = rescaled,
            trackName = sourceTrack.trackName,
            artistName = sourceTrack.artistName,
            albumName = sourceTrack.albumName,
            durationSeconds = duration,
            isWordSynced = LRC_WORD_TAG_REGEX.containsMatchIn(rescaled),
            isSynced = true,
            firstVocalSeconds = firstVocalStartSeconds(rescaled),
            variantTag = formatVariantTag(parsedTitle.variants),
            isAutoTempo = true,
        )
    }

    suspend fun getAllLyrics(
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
        callback: (String) -> Unit,
    ) {
        getAllLyricsCandidates(title, artist, duration, album) { candidate ->
            callback(candidate.lyrics)
        }
    }

    internal fun buildCandidateSignature(
        lyricsText: String,
        trackDurationSec: Int,
        isWordSynced: Boolean,
    ): String {
        val isSynced = LRC_TIME_TAG_REGEX.containsMatchIn(lyricsText)
        if (!isSynced) {
            return "plain:" + lyricsText.take(60).filter { it.isLetterOrDigit() }.lowercase()
        }
        val vocalLines = extractVocalLines(lyricsText)
        val startBucket = ((vocalLines.firstOrNull()?.first ?: 0.0) / 0.4).toInt()
        val midBucket = ((vocalLines.getOrNull(vocalLines.size / 2)?.first ?: 0.0) / 0.5).toInt()
        val endBucket = ((vocalLines.lastOrNull()?.first ?: 0.0) / 0.5).toInt()
        val firstAlpha = (vocalLines.firstOrNull()?.second ?: "")
            .filter { it.isLetterOrDigit() }
            .lowercase()
            .take(16)
        return "sync:$isWordSynced:$trackDurationSec:$startBucket:$midBucket:$endBucket:$firstAlpha"
    }

    suspend fun getAllLyricsCandidates(
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
        callback: (LrcLibCandidate) -> Unit,
    ) {
        val parsedTitle = parseTrackTitle(title)
        val parsedArtists = parseArtists(artist)
        val rawTitle = title.trim()
        val queryTitle = parsedTitle.queryTitleWithVariant
        val queryArtist = parsedArtists.primaryQuery
        val isTempoVariant = VariantKind.SLOWED in parsedTitle.variants || VariantKind.SPED_UP in parsedTitle.variants

        // Bounded parallel deduplicated queries without albumName short-circuiting
        val initialTasks = mutableListOf<suspend () -> SearchResponse>()
        if (parsedArtists.fullQuery.isNotBlank()) {
            initialTasks += {
                val r = queryExactLyricsWithStatus(queryTitle, parsedArtists.fullQuery, duration, null)
                SearchResponse(listOfNotNull(r.track), r.rateLimited, r.hadNetworkError)
            }
        }
        initialTasks += {
            queryLyricsWithParamsWithStatus(
                trackName = queryTitle,
                artistName = queryArtist.takeIf { it.isNotBlank() },
                albumName = null,
            )
        }
        if (parsedTitle.baseTitle.isNotBlank() && parsedTitle.baseTitle != queryTitle) {
            initialTasks += {
                queryLyricsWithParamsWithStatus(
                    trackName = parsedTitle.baseTitle,
                    artistName = queryArtist.takeIf { it.isNotBlank() },
                    albumName = null,
                )
            }
        }
        if (rawTitle.isNotEmpty() && rawTitle != queryTitle) {
            initialTasks += {
                queryLyricsWithParamsWithStatus(query = "$queryArtist $rawTitle".trim())
            }
        }

        val initialResponses = coroutineScope {
            initialTasks.map { task -> async { task() } }.awaitAll()
        }
        var rateLimited = initialResponses.any { it.rateLimited }
        var hadNetworkError = initialResponses.any { it.hadNetworkError }
        val initialPool = initialResponses.flatMap { it.tracks }.filter { it.hasAnyLyrics() }.distinctBy { it.id }

        val extraCombined = if (!rateLimited && initialPool.size < 4) {
            val combinedQuery = "$queryArtist $queryTitle".trim()
            if (combinedQuery.isNotBlank()) {
                val extraResp = queryLyricsWithParamsWithStatus(query = combinedQuery)
                if (extraResp.rateLimited) rateLimited = true
                if (extraResp.hadNetworkError) hadNetworkError = true
                extraResp.tracks.filter { it.hasAnyLyrics() }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        val candidatePool = (initialPool + extraCombined).distinctBy { it.id }

        data class ResolvedForm(
            val lyrics: String,
            val isWordSynced: Boolean,
            val isSynced: Boolean,
        )

        fun resolveManualForms(track: Track): List<ResolvedForm> {
            val trackDur = track.duration.roundToInt()
            val forms = mutableListOf<ResolvedForm>()
            val wordSynced = parseLyricsFileToRichLrc(track.lyricsfile)
                ?.takeIf { isValidLrcForDuration(it, trackDur) }
            if (wordSynced != null) {
                forms += ResolvedForm(wordSynced, isWordSynced = true, isSynced = true)
            }
            val lineSynced = track.syncedLyrics
                ?.takeIf { it.isNotBlank() && isValidLrcForDuration(it, trackDur) }
            if (lineSynced != null) {
                forms += ResolvedForm(
                    lyrics = lineSynced,
                    isWordSynced = LRC_WORD_TAG_REGEX.containsMatchIn(lineSynced),
                    isSynced = LRC_TIME_TAG_REGEX.containsMatchIn(lineSynced),
                )
            }
            if (forms.isEmpty()) {
                val plain = track.plainLyrics?.takeIf { it.isNotBlank() }
                if (plain != null) {
                    forms += ResolvedForm(plain, isWordSynced = false, isSynced = false)
                }
            }
            return forms
        }

        val validCandidates = candidatePool.mapNotNull { track ->
            val candTitle = parseTrackTitle(track.trackName)
            val titleScore = titleMatchScore(parsedTitle, candTitle)
            val fallbackSim = calculateStringSimilarity(parsedTitle.baseTitle, candTitle.baseTitle)
            if (maxOf(titleScore, fallbackSim) < 0.45) return@mapNotNull null

            val forms = resolveManualForms(track)
            if (forms.isEmpty()) return@mapNotNull null
            track to forms
        }

        val sortedTracks = validCandidates.sortedByDescending { (track, forms) ->
            var score = 0.0
            if (forms.any { it.isWordSynced }) {
                score += 18.0
            } else if (forms.any { it.isSynced }) {
                score += 14.0
            }

            val candTitle = parseTrackTitle(track.trackName)
            val candArtists = parseArtists(track.artistName)
            val diff = if (duration > 0 && track.duration > 0.0) abs(track.duration.roundToInt() - duration) else null
            score += evaluateVariantCompatibility(parsedTitle, candTitle, track.instrumental, diff).scoreAdjustment
            if (albumMatchScore(album, track.albumName) >= 0.75) {
                score += 2.0
            }
            if (diff != null) {
                score += if (diff > 90) -12.0 else maxOf(0.0, (90 - diff) * 0.12)
            }

            val titleSim = maxOf(
                titleMatchScore(parsedTitle, candTitle),
                calculateStringSimilarity(parsedTitle.baseTitle, candTitle.baseTitle),
            )
            val artistSim = if (parsedArtists.normalizedFull.isBlank()) 1.0 else maxOf(
                artistMatchScore(parsedArtists, candArtists),
                calculateStringSimilarity(parsedArtists.primaryQuery, candArtists.primaryQuery),
            )
            score += (titleSim * 6.0 + artistSim * 4.0)
            score
        }

        val seenLyrics = HashSet<String>()
        var count = 0
        var hasMatchingTempoSynced = false

        outer@ for ((track, forms) in sortedTracks) {
            for (form in forms) {
                currentCoroutineContext().ensureActive()
                if (count >= MANUAL_CANDIDATE_CAP) break@outer

                val trackDur = track.duration.roundToInt()
                val signature = buildCandidateSignature(form.lyrics, trackDur, form.isWordSynced)
                if (seenLyrics.add(signature)) {
                    count++
                    val candTitle = parseTrackTitle(track.trackName)
                    if (form.isSynced && isTempoVariant && parsedTitle.variants.any { it in candTitle.variants }) {
                        hasMatchingTempoSynced = true
                    }
                    callback(
                        LrcLibCandidate(
                            lyrics = form.lyrics,
                            trackName = track.trackName,
                            artistName = track.artistName,
                            albumName = track.albumName,
                            durationSeconds = trackDur.takeIf { it > 0 },
                            isWordSynced = form.isWordSynced,
                            isSynced = form.isSynced,
                            firstVocalSeconds = if (form.isSynced) firstVocalStartSeconds(form.lyrics) else null,
                            variantTag = formatVariantTag(candTitle.variants),
                            isAutoTempo = false,
                        )
                    )
                }
            }
        }

        if (isTempoVariant && !hasMatchingTempoSynced && duration > 0) {
            buildAutoTempoCandidate(candidatePool, title, artist, duration, album)?.let { callback(it) }
        }

        if (rateLimited) {
            throw IOException("LrcLib rate limited (HTTP 429)")
        }
        if (hadNetworkError) {
            throw IOException("LrcLib transient network error")
        }
    }

    private fun calculateStringSimilarity(str1: String, str2: String): Double {
        val s1 = str1.trim().lowercase()
        val s2 = str2.trim().lowercase()

        if (s1 == s2) return 1.0
        if (s1.isEmpty() || s2.isEmpty()) return 0.0

        val minLen = minOf(s1.length, s2.length)
        val maxLength = maxOf(s1.length, s2.length)
        return when {
            minLen >= 4 && minLen.toDouble() / maxLength >= 0.45 && (s1.contains(s2) || s2.contains(s1)) -> 0.8
            else -> {
                val distance = levenshteinDistance(s1, s2)
                1.0 - (distance.toDouble() / maxLength)
            }
        }
    }

    private fun levenshteinDistance(str1: String, str2: String): Int {
        val len1 = str1.length
        val len2 = str2.length
        val matrix = Array(len1 + 1) { IntArray(len2 + 1) }

        for (i in 0..len1) matrix[i][0] = i
        for (j in 0..len2) matrix[0][j] = j

        for (i in 1..len1) {
            for (j in 1..len2) {
                val cost = if (str1[i - 1] == str2[j - 1]) 0 else 1
                matrix[i][j] = minOf(
                    matrix[i - 1][j] + 1,
                    matrix[i][j - 1] + 1,
                    matrix[i - 1][j - 1] + cost
                )
            }
        }

        return matrix[len1][len2]
    }

    suspend fun lyrics(
        artist: String,
        title: String,
    ): Result<List<Track>> = try {
        Result.success(queryLyrics(artist = artist, title = title, album = null))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    @JvmInline
    value class Lyrics(
        val text: String,
    ) {
        val sentences
            get() =
                runCatching {
                    buildMap {
                        put(0L, "")
                        text.trim().lines().filter { it.length >= 10 }.forEach {
                            put(
                                it[8].digitToInt() * 10L +
                                    it[7].digitToInt() * 100 +
                                    it[5].digitToInt() * 1000 +
                                    it[4].digitToInt() * 10000 +
                                    it[2].digitToInt() * 60 * 1000 +
                                    it[1].digitToInt() * 600 * 1000,
                                it.substring(10),
                            )
                        }
                    }
                }.getOrNull()
    }
}
