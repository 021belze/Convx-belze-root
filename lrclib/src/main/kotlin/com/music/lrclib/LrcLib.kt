package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.VariantKind
import com.music.lrclib.models.albumMatchScore
import com.music.lrclib.models.artistMatchScore
import com.music.lrclib.models.bestMatchingFor
import com.music.lrclib.models.computeTempoScaleRatio
import com.music.lrclib.models.countSyncedVocalLines
import com.music.lrclib.models.evaluateVariantCompatibility
import com.music.lrclib.models.firstVocalStartSeconds
import com.music.lrclib.models.formatVariantTag
import com.music.lrclib.models.isCompatibleForAutoMatch
import com.music.lrclib.models.isValidLrcForDuration
import com.music.lrclib.models.parseArtists
import com.music.lrclib.models.parseTrackTitle
import com.music.lrclib.models.rescaleLrcTimestamps
import com.music.lrclib.models.resolveLyrics
import com.music.lrclib.models.timingFingerprint
import com.music.lrclib.models.titleMatchScore
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToInt

object LrcLib {
    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 8_000
            }

            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                    },
                )
            }

            defaultRequest {
                url("https://lrclib.net")
                header("User-Agent", "Convx/1.5.3 (https://github.com/021belze/Convx-belze-root)")
            }

            expectSuccess = false
        }
    }

    private suspend fun queryExactLyrics(
        trackName: String,
        artistName: String,
        duration: Int,
        albumName: String? = null,
    ): Track? = runCatching {
        val response = client.get("/api/get") {
            parameter("track_name", trackName)
            parameter("artist_name", artistName)
            if (duration > 0) parameter("duration", duration)
            if (!albumName.isNullOrBlank()) parameter("album_name", albumName)
        }
        if (response.status == HttpStatusCode.OK) {
            response.body<Track>()
        } else {
            null
        }
    }.getOrNull()

    private suspend fun queryLyricsWithParams(
        trackName: String? = null,
        artistName: String? = null,
        albumName: String? = null,
        query: String? = null,
    ): List<Track> = runCatching {
        val response = client.get("/api/search") {
            if (query != null) parameter("q", query)
            if (trackName != null) parameter("track_name", trackName)
            if (artistName != null) parameter("artist_name", artistName)
            if (albumName != null) parameter("album_name", albumName)
        }
        if (response.status == HttpStatusCode.OK) {
            response.body<List<Track>>()
        } else {
            emptyList()
        }
    }.getOrDefault(emptyList())

    private fun Track.hasAnyLyrics(): Boolean =
        hasWordSync || lyricsfile != null || syncedLyrics != null || plainLyrics != null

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
    ) = runCatching {
        val parsedTitle = parseTrackTitle(title)
        if (VariantKind.INSTRUMENTAL in parsedTitle.variants) {
            throw IllegalStateException("Instrumental track")
        }
        val parsedArtists = parseArtists(artist)
        val queryTitle = parsedTitle.queryTitleWithVariant
        val fullArtist = parsedArtists.fullQuery
        val primaryArtist = parsedArtists.primaryQuery

        val exactPrimary = if (fullArtist.isNotBlank()) {
            (queryExactLyrics(queryTitle, fullArtist, duration, album)
                ?: if (!album.isNullOrBlank()) queryExactLyrics(queryTitle, fullArtist, duration, null) else null
                ?: if (primaryArtist != fullArtist) queryExactLyrics(queryTitle, primaryArtist, duration, album) else null)
                ?.takeIf { it.isCompatibleForAutoMatch(title, artist, duration, album) }
        } else {
            null
        }
        val exactWordSynced = exactPrimary?.takeIf { it.hasWordSync }?.resolveLyrics(duration)
        val exactAlbumMatches = album.isNullOrBlank() || albumMatchScore(album, exactPrimary?.albumName) >= 0.75
        val exactDurationDiff = if (duration > 0 && (exactPrimary?.duration ?: 0.0) > 0.0) {
            abs(exactPrimary!!.duration.roundToInt() - duration)
        } else {
            99
        }
        if (exactWordSynced != null && exactWordSynced.contains("<") && exactDurationDiff <= 1 && exactAlbumMatches) {
            return@runCatching exactWordSynced
        }

        val exactRaw = if (exactPrimary == null && fullArtist.isNotBlank() &&
            (queryTitle != title.trim() || fullArtist != artist.trim())
        ) {
            queryExactLyrics(title.trim(), artist.trim(), duration, null)
                ?.takeIf { it.isCompatibleForAutoMatch(title, artist, duration, album) }
        } else {
            null
        }

        val exactTracks = listOfNotNull(exactPrimary, exactRaw)
        val searchTracks = queryLyrics(artist, title, album, duration)

        val candidatePool = (exactTracks + searchTracks).distinctBy { it.id }

        val res = candidatePool.bestMatchingFor(duration, title, artist, album)
            ?.resolveLyrics(duration)
            ?.let(LrcLib::Lyrics)

        if (res != null) {
            return@runCatching res.text
        }

        val isTempoVariant = VariantKind.SLOWED in parsedTitle.variants || VariantKind.SPED_UP in parsedTitle.variants
        if (duration > 0 && isTempoVariant && parsedTitle.baseTitle.isNotBlank()) {
            val autoTempo = buildAutoTempoCandidate(candidatePool, title, artist, duration, album)
                ?: run {
                    val originalPool = queryLyricsWithParams(
                        trackName = parsedTitle.baseTitle,
                        artistName = primaryArtist.takeIf { it.isNotBlank() },
                    ).filter { it.hasAnyLyrics() }
                    buildAutoTempoCandidate(originalPool, title, artist, duration, album)
                }
            if (autoTempo != null) {
                return@runCatching autoTempo.lyrics
            }
        }

        throw IllegalStateException("Lyrics unavailable")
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
            val rawSynced = track.syncedLyrics?.takeIf { it.isNotBlank() && countSyncedVocalLines(it) >= 8 }
                ?: return@mapNotNull null
            val rescaled = rescaleLrcTimestamps(rawSynced, ratio)
            val albumBonus = if (albumMatchScore(album, track.albumName) >= 0.75) 2.0 else 0.0
            val wordBonus = if (rescaled.contains('<')) 1.0 else 0.0
            Triple(track, rescaled, albumBonus + wordBonus)
        }.maxByOrNull { it.third } ?: return null

        val (sourceTrack, rescaled, _) = eligible
        return LrcLibCandidate(
            lyrics = rescaled,
            trackName = sourceTrack.trackName,
            artistName = sourceTrack.artistName,
            albumName = sourceTrack.albumName,
            durationSeconds = duration,
            isWordSynced = rescaled.contains('<'),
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

        val exactTrack = if (parsedArtists.fullQuery.isNotBlank()) {
            queryExactLyrics(queryTitle, parsedArtists.fullQuery, duration, album)
                ?: (if (!album.isNullOrBlank()) queryExactLyrics(queryTitle, parsedArtists.fullQuery, duration, null) else null)
                ?: (if (queryTitle != rawTitle || parsedArtists.fullQuery != artist.trim()) {
                    queryExactLyrics(rawTitle, artist.trim(), duration, null)
                } else null)
        } else {
            null
        }
        val tracks = queryLyrics(artist, title, album, duration)
        val rawExtraTracks = if (rawTitle.isNotEmpty() && rawTitle != queryTitle) {
            queryLyricsWithParams(query = "$queryArtist $rawTitle".trim()).filter { it.hasAnyLyrics() }
        } else {
            emptyList()
        }
        val baseTempoTracks = if (isTempoVariant && parsedTitle.baseTitle.isNotBlank() && parsedTitle.baseTitle != queryTitle) {
            queryLyricsWithParams(
                trackName = parsedTitle.baseTitle,
                artistName = queryArtist.takeIf { it.isNotBlank() },
            ).filter { it.hasAnyLyrics() }
        } else {
            emptyList()
        }
        val candidatePool = (listOfNotNull(exactTrack) + tracks + rawExtraTracks + baseTempoTracks).distinctBy { it.id }

        val validCandidates = candidatePool.filter { track ->
            val candTitle = parseTrackTitle(track.trackName)
            val titleScore = titleMatchScore(parsedTitle, candTitle)
            val fallbackSim = calculateStringSimilarity(parsedTitle.baseTitle, candTitle.baseTitle)
            if (maxOf(titleScore, fallbackSim) < 0.45) return@filter false

            if (duration > 0 && track.duration > 0.0) {
                val diff = abs(track.duration.roundToInt() - duration)
                if (diff > 90) return@filter false
            }

            if (track.syncedLyrics != null && !isValidLrcForDuration(track.syncedLyrics, duration)) {
                return@filter false
            }

            track.hasAnyLyrics()
        }

        val sortedTracks = validCandidates.sortedByDescending { track ->
            var score = 0.0
            val resolved = track.resolveLyrics(duration)
            if (resolved?.contains("<") == true) {
                score += 18.0
            } else if (track.syncedLyrics != null && isValidLrcForDuration(track.syncedLyrics, duration)) {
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
                score += maxOf(0.0, (90 - diff) * 0.12)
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

        for (track in sortedTracks) {
            currentCoroutineContext().ensureActive()
            if (count >= 12) break

            val lyricsText = track.resolveLyrics(duration)
            if (lyricsText.isNullOrBlank()) continue

            val signature = if (lyricsText.startsWith("[")) {
                val startBucket = ((firstVocalStartSeconds(lyricsText) ?: 0.0) / 0.4).toInt()
                val firstAlpha = lyricsText.substringAfter(']').filter { it.isLetterOrDigit() }.lowercase().take(16)
                "sync:${lyricsText.contains('<')}:${track.duration.roundToInt()}:$startBucket:$firstAlpha"
            } else {
                "plain:" + lyricsText.take(60).filter { it.isLetterOrDigit() }.lowercase()
            }
            if (seenLyrics.add(signature)) {
                count++
                val candTitle = parseTrackTitle(track.trackName)
                val isSynced = lyricsText.startsWith("[")
                if (isSynced && isTempoVariant && parsedTitle.variants.any { it in candTitle.variants }) {
                    hasMatchingTempoSynced = true
                }
                callback(
                    LrcLibCandidate(
                        lyrics = lyricsText,
                        trackName = track.trackName,
                        artistName = track.artistName,
                        albumName = track.albumName,
                        durationSeconds = track.duration.roundToInt().takeIf { it > 0 },
                        isWordSynced = lyricsText.contains("<"),
                        isSynced = isSynced,
                        firstVocalSeconds = if (isSynced) firstVocalStartSeconds(lyricsText) else null,
                        variantTag = formatVariantTag(candTitle.variants),
                        isAutoTempo = false,
                    )
                )
            }
        }

        if (isTempoVariant && !hasMatchingTempoSynced && duration > 0 && count < 12) {
            buildAutoTempoCandidate(candidatePool, title, artist, duration, album)?.let { callback(it) }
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
    ) = runCatching {
        queryLyrics(artist = artist, title = title, album = null)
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
