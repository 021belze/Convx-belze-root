package com.music.lrclib.models

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class Track(
    val id: Int,
    val trackName: String,
    val artistName: String,
    val duration: Double,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val hasWordSync: Boolean = false,
    val lyricsfile: String? = null,
    val albumName: String? = null,
    val instrumental: Boolean = false,
)

/**
 * Returns the richest valid lyrics text for this track:
 * 1) Parsed word-synced [lyricsfile] in Rich-Sync LRC format (`[MM:SS.mmm]<MM:SS.mmm>word ...`)
 * 2) Standard line-synced [syncedLyrics]
 * 3) Plain text fallback [plainLyrics]
 */
fun Track.resolveLyrics(duration: Int): String? {
    val wordSynced = parseLyricsFileToRichLrc(lyricsfile)
        ?.takeIf { isValidLrcForDuration(it, duration) }
    if (wordSynced != null) return wordSynced

    val lineSynced = syncedLyrics?.takeIf { isValidLrcForDuration(it, duration) }
    if (lineSynced != null) return lineSynced

    return plainLyrics?.takeIf { it.isNotBlank() }
}

private data class YamlWordToken(
    val text: String,
    val startMs: Long,
    val hasTrailingSpace: Boolean,
)

/**
 * Lightweight parser for lrclib.net's YAML `lyricsfile` field (`lines:` / `words:` / `start_ms:`),
 * outputting Rich-Sync LRC `[MM:SS.mmm]<MM:SS.mmm>word ...` compatible with `LyricsUtils.parseLyrics`.
 */
fun parseLyricsFileToRichLrc(lyricsfile: String?): String? {
    if (lyricsfile.isNullOrBlank()) return null

    var inLines = false
    var inWords = false
    var lineItemIndent: Int? = null
    var wordsKeyIndent: Int = -1
    var wordItemIndent: Int? = null

    var curLineText: String? = null
    var curLineStartMs: Long? = null
    val curWords = mutableListOf<YamlWordToken>()

    var pendingWordText: String? = null
    var pendingWordTrailingSpace = true
    var pendingWordStartMs: Long? = null

    val outputLines = mutableListOf<String>()

    fun flushPendingWord() {
        val rawText = pendingWordText ?: return
        val ms = pendingWordStartMs ?: curLineStartMs ?: 0L
        val clean = rawText.trim().replace("<", "‹")
        if (clean.isNotEmpty()) {
            val prev = curWords.lastOrNull()
            if (prev != null && !prev.hasTrailingSpace) {
                curWords[curWords.lastIndex] = YamlWordToken(
                    text = prev.text + clean,
                    startMs = prev.startMs,
                    hasTrailingSpace = pendingWordTrailingSpace,
                )
            } else {
                curWords.add(YamlWordToken(clean, ms, pendingWordTrailingSpace))
            }
        }
        pendingWordText = null
        pendingWordTrailingSpace = true
        pendingWordStartMs = null
    }

    fun flushLine() {
        flushPendingWord()
        val lineMs = curLineStartMs ?: curWords.firstOrNull()?.startMs
        if (lineMs != null) {
            if (curWords.isNotEmpty()) {
                val sb = StringBuilder()
                sb.append('[').append(formatLrcMs(lineMs)).append(']')
                curWords.forEachIndexed { idx, w ->
                    if (idx > 0) sb.append(' ')
                    sb.append('<').append(formatLrcMs(w.startMs)).append('>').append(w.text)
                }
                outputLines.add(sb.toString())
            } else {
                val lineText = curLineText?.trim()
                if (!lineText.isNullOrEmpty()) {
                    outputLines.add("[${formatLrcMs(lineMs)}] $lineText")
                }
            }
        }
        curLineText = null
        curLineStartMs = null
        curWords.clear()
        inWords = false
        wordsKeyIndent = -1
        wordItemIndent = null
    }

    for (rawLine in lyricsfile.lineSequence()) {
        if (rawLine.isBlank()) continue
        val indent = rawLine.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
        val trimmed = rawLine.trim()

        if (indent == 0 && !trimmed.startsWith("-")) {
            if (trimmed == "lines:") {
                inLines = true
                lineItemIndent = null
                continue
            } else if (inLines) {
                // Reached another top-level YAML key (e.g. `plain:`) — stop parsing lines.
                flushLine()
                break
            }
            continue
        }

        if (!inLines) continue

        val isNewLineItem = trimmed.startsWith("- ") && (
            !inWords ||
                (lineItemIndent != null && indent <= lineItemIndent!!) ||
                (wordsKeyIndent >= 0 && indent < wordsKeyIndent)
            )

        when {
            isNewLineItem -> {
                flushLine()
                if (lineItemIndent == null) {
                    lineItemIndent = indent
                }
                val rest = trimmed.removePrefix("- ").trimStart()
                when {
                    rest.startsWith("text:") -> {
                        curLineText = unescapeYamlScalar(rest.removePrefix("text:"))
                    }
                    rest.startsWith("start_ms:") -> {
                        curLineStartMs = rest.removePrefix("start_ms:").trim().toLongOrNull()
                    }
                }
            }
            trimmed == "words:" -> {
                inWords = true
                wordsKeyIndent = indent
                wordItemIndent = null
            }
            inWords && trimmed.startsWith("- ") -> {
                flushPendingWord()
                if (wordItemIndent == null) {
                    wordItemIndent = indent
                }
                val rest = trimmed.removePrefix("- ").trimStart()
                when {
                    rest.startsWith("text:") -> {
                        val unquoted = unescapeYamlScalar(rest.removePrefix("text:"))
                        pendingWordText = unquoted
                        pendingWordTrailingSpace = unquoted.lastOrNull()?.isWhitespace() == true
                    }
                    rest.startsWith("start_ms:") -> {
                        pendingWordStartMs = rest.removePrefix("start_ms:").trim().toLongOrNull()
                    }
                }
            }
            inWords && indent > (wordItemIndent ?: wordsKeyIndent) -> {
                when {
                    trimmed.startsWith("text:") -> {
                        val unquoted = unescapeYamlScalar(trimmed.removePrefix("text:"))
                        pendingWordText = unquoted
                        pendingWordTrailingSpace = unquoted.lastOrNull()?.isWhitespace() == true
                    }
                    trimmed.startsWith("start_ms:") -> {
                        pendingWordStartMs = trimmed.removePrefix("start_ms:").trim().toLongOrNull()
                    }
                }
            }
            else -> {
                if (trimmed.startsWith("text:")) {
                    curLineText = unescapeYamlScalar(trimmed.removePrefix("text:"))
                } else if (trimmed.startsWith("start_ms:")) {
                    curLineStartMs = trimmed.removePrefix("start_ms:").trim().toLongOrNull()
                }
            }
        }
    }
    flushLine()

    val hasAnyWordTag = outputLines.any { it.contains("<") }
    return if (hasAnyWordTag) outputLines.joinToString("\n") else null
}

private fun unescapeYamlScalar(raw: String): String {
    val s = raw.trim()
    return when {
        s.length >= 2 && s.startsWith("'") && s.endsWith("'") ->
            s.substring(1, s.length - 1).replace("''", "'")
        s.length >= 2 && s.startsWith("\"") && s.endsWith("\"") -> {
            val inner = s.substring(1, s.length - 1)
            val sb = StringBuilder(inner.length)
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '\\' && i + 1 < inner.length) {
                    when (val next = inner[i + 1]) {
                        '\\' -> { sb.append('\\'); i += 2 }
                        '"' -> { sb.append('"'); i += 2 }
                        'n' -> { sb.append('\n'); i += 2 }
                        't' -> { sb.append('\t'); i += 2 }
                        else -> { sb.append(next); i += 2 }
                    }
                } else {
                    sb.append(c)
                    i++
                }
            }
            sb.toString()
        }
        else -> s
    }
}

private fun formatLrcMs(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = (clamped / 60_000L).coerceAtMost(99L)
    val seconds = (clamped % 60_000L) / 1000L
    val millis = clamped % 1000L
    return String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
}

internal fun List<Track>.bestMatchingFor(duration: Int): Track? {
    if (isEmpty()) return null

    if (duration == -1) {
        return firstOrNull { it.syncedLyrics != null } ?: firstOrNull()
    }

    return minByOrNull { abs(it.duration.toInt() - duration) }
        ?.takeIf { abs(it.duration.toInt() - duration) <= 2 }
}

internal fun List<Track>.bestMatchingFor(
    duration: Int,
    trackName: String? = null,
    artistName: String? = null,
    albumName: String? = null,
): Track? {
    if (isEmpty()) return null

    if (trackName != null && artistName != null) {
        return findBestMatch(trackName, artistName, duration, albumName)
    }

    if (duration == -1) {
        return firstOrNull { it.syncedLyrics != null } ?: firstOrNull()
    }

    return null
}

private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\]""")

/**
 * Fast sanity check for synced lyrics against target duration.
 * Validates that timestamps fit within song bounds without heavy parsing.
 */
fun isValidLrcForDuration(syncedLyrics: String?, duration: Int): Boolean {
    if (syncedLyrics.isNullOrBlank() || duration <= 0) return true

    var minTime: Double? = null
    var maxTime: Double? = null

    for (line in syncedLyrics.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("[")) continue
        for (match in LRC_TAG_REGEX.findAll(trimmed)) {
            val mins = match.groupValues[1].toIntOrNull() ?: continue
            val secs = match.groupValues[2].toIntOrNull() ?: continue
            val fracStr = match.groupValues[3]
            val frac = when (fracStr.length) {
                1 -> (fracStr.toIntOrNull() ?: 0) / 10.0
                2 -> (fracStr.toIntOrNull() ?: 0) / 100.0
                3 -> (fracStr.toIntOrNull() ?: 0) / 1000.0
                else -> 0.0
            }
            val parsed = mins * 60.0 + secs + frac
            if (minTime == null || parsed < minTime) minTime = parsed
            if (maxTime == null || parsed > maxTime) maxTime = parsed
        }
    }

    val firstTime = minTime ?: return true
    val lastTime = maxTime ?: return true

    // 1. Last timestamp cannot exceed song duration by more than 8 seconds
    // (Prevents extended club mix 290s lyrics matching a 165s radio edit)
    if (lastTime > (duration + 8.0)) {
        return false
    }

    // 2. Allow songs with long instrumental intros (up to 75% of duration)
    if (firstTime > (duration * 0.75)) {
        return false
    }

    return true
}

private fun parseLrcTimestampSeconds(line: String): Double? {
    val closeBracket = line.indexOf(']')
    if (closeBracket <= 1 || !line.startsWith("[")) return null
    val colon = line.indexOf(':')
    if (colon <= 1 || colon >= closeBracket) return null

    val minStr = line.substring(1, colon)
    val secStr = line.substring(colon + 1, closeBracket)

    val mins = minStr.toIntOrNull() ?: return null
    val secs = secStr.toDoubleOrNull() ?: return null

    return mins * 60.0 + secs
}

private val RICH_WORD_TAG_REGEX = Regex("""<\d{1,3}:\d{2}(?:\.\d{1,3})?>\s*""")
private val CREDIT_LINE_PREFIX_REGEX = Regex(
    """^(?:(?:ti|ar|al|by|offset|re|ve|length|作[词曲編]|編曲|词|曲)\s*[:：]|(?:lyrics|synced|timed|translated|composed|produced)\s+by\b)""",
    RegexOption.IGNORE_CASE,
)

private fun stripWordTagsAndCheckLyric(rawLine: String, timeSec: Double): String? {
    val closeBracket = rawLine.lastIndexOf(']')
    if (closeBracket < 0 || closeBracket >= rawLine.length - 1) return null
    val content = RICH_WORD_TAG_REGEX.replace(rawLine.substring(closeBracket + 1), "").trim()
    if (content.isBlank()) return null
    if (CREDIT_LINE_PREFIX_REGEX.containsMatchIn(content)) return null
    if (content.all { !it.isLetterOrDigit() }) return null
    // Skip common "Artist - Title" intro header lines placed at 0..2s
    if (timeSec < 2.5 && content.contains(" - ") && content.length <= 60) return null
    return content
}

fun firstVocalStartSeconds(syncedLyrics: String?): Double? {
    if (syncedLyrics.isNullOrBlank()) return null
    for (line in syncedLyrics.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("[")) continue
        val parsedTime = parseLrcTimestampSeconds(trimmed) ?: continue
        if (stripWordTagsAndCheckLyric(trimmed, parsedTime) != null) {
            return parsedTime
        }
    }
    return null
}

/**
 * Simple timing fingerprint from the first 3 real vocal lines of synced lyrics.
 * Strips word-sync tags and credit lines so word-synced and line-synced uploads
 * that agree on vocal timing cluster together.
 */
fun timingFingerprint(syncedLyrics: String?): String {
    if (syncedLyrics.isNullOrBlank()) return ""
    val parts = mutableListOf<String>()
    for (line in syncedLyrics.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("[")) continue
        val parsedTime = parseLrcTimestampSeconds(trimmed) ?: continue
        val cleanVocal = stripWordTagsAndCheckLyric(trimmed, parsedTime) ?: continue

        // 1.5s time bucket to tolerate slight sub-second differences between tools (e.g. 14.36s vs 14.68s)
        val bucket = (parsedTime / 1.5).toInt()
        val cleanText = cleanVocal.filter { it.isLetterOrDigit() }.lowercase().take(10)
        if (cleanText.isEmpty()) continue
        parts.add("$bucket:$cleanText")
        if (parts.size >= 3) break
    }
    return parts.joinToString("|")
}

internal fun Track.isCompatibleForAutoMatch(
    targetTrackName: String,
    targetArtistName: String,
    duration: Int = -1,
    targetAlbumName: String? = null,
): Boolean {
    if (this.instrumental) return false

    val durationDiff = if (duration > 0 && this.duration > 0.0) {
        abs(this.duration.roundToInt() - duration)
    } else {
        null
    }
    if (durationDiff != null && durationDiff > 20) {
        return false
    }

    if (duration > 0) {
        val synced = parseLyricsFileToRichLrc(lyricsfile) ?: syncedLyrics
        if (synced != null && !isValidLrcForDuration(synced, duration)) {
            return false
        }
    }

    val targetTitle = parseTrackTitle(targetTrackName)
    val candTitle = parseTrackTitle(trackName)
    val variantCheck = evaluateVariantCompatibility(targetTitle, candTitle, this.instrumental, durationDiff)
    if (!variantCheck.compatible) return false

    val titleScore = titleMatchScore(targetTitle, candTitle)
    val targetArtists = parseArtists(targetArtistName)
    if (targetArtists.normalizedFull.isBlank()) {
        return titleScore >= 0.85
    }
    if (titleScore < 0.72) return false

    val candArtists = parseArtists(artistName)
    val artistScore = artistMatchScore(targetArtists, candArtists)
    return artistScore >= 0.72
}

private fun List<Track>.findBestMatch(
    trackName: String,
    artistName: String,
    duration: Int = -1,
    albumName: String? = null,
): Track? {
    val targetTitle = parseTrackTitle(trackName)
    val targetArtists = parseArtists(artistName)

    val compatible = filter { it.isCompatibleForAutoMatch(trackName, artistName, duration, albumName) }
    if (compatible.isEmpty()) return null

    // Prefer tracks within 12s first when available, falling back only up to the hard 20s compatibility bound.
    val candidates = if (duration > 0) {
        val closeTracks = compatible.filter { it.duration <= 0.0 || abs(it.duration.roundToInt() - duration) <= 12 }
        if (closeTracks.isNotEmpty()) closeTracks else compatible
    } else {
        compatible
    }

    val resolvedSyncMap = HashMap<Int, String?>(candidates.size)
    val wordSyncMap = HashMap<Int, String?>(candidates.size)
    for (track in candidates) {
        val ws = if (track.hasWordSync || !track.lyricsfile.isNullOrBlank()) {
            parseLyricsFileToRichLrc(track.lyricsfile)?.takeIf { isValidLrcForDuration(it, duration) }
        } else null
        wordSyncMap[track.id] = ws
        resolvedSyncMap[track.id] = ws ?: track.syncedLyrics?.takeIf { isValidLrcForDuration(it, duration) }
    }

    val clusters = candidates
        .mapNotNull { track ->
            val sync = resolvedSyncMap[track.id] ?: return@mapNotNull null
            val fp = timingFingerprint(sync)
            if (fp.isEmpty()) null else fp to track
        }
        .groupBy({ it.first }, { it.second })

    val closeConsensusStarts = clusters.values
        .map { group ->
            group.filter { duration <= 0 || it.duration <= 0.0 || abs(it.duration.roundToInt() - duration) <= 3 }
        }
        .filter { it.size >= 2 }
        .maxByOrNull { it.size }
        ?.mapNotNull { firstVocalStartSeconds(resolvedSyncMap[it.id]) }
        ?.sorted()
    val dominantVocalStartSec = closeConsensusStarts?.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }

    return candidates.maxByOrNull { track ->
        val candTitle = parseTrackTitle(track.trackName)
        val candArtists = parseArtists(track.artistName)
        val titleScore = titleMatchScore(targetTitle, candTitle)
        val artistScore = artistMatchScore(targetArtists, candArtists)

        var score = (titleScore * 2.0 + artistScore) / 3.0

        val durationDiff = if (duration > 0 && track.duration > 0.0) abs(track.duration.roundToInt() - duration) else null
        score += evaluateVariantCompatibility(targetTitle, candTitle, track.instrumental, durationDiff).scoreAdjustment

        if (albumMatchScore(albumName, track.albumName) >= 0.75) {
            score += 1.5
        }

        val resolvedWordSynced = wordSyncMap[track.id]
        val syncText = resolvedSyncMap[track.id]
        if (syncText != null) {
            score += 3.5

            val lineCount = syncText.lineSequence().count { it.startsWith("[") }
            if (lineCount >= 10) score += 0.5
            if (lineCount >= 20) score += 0.5

            val fp = timingFingerprint(syncText)
            val clusterSize = if (fp.isNotEmpty()) clusters[fp]?.size ?: 1 else 1
            if (clusterSize > 1) {
                score += minOf((clusterSize - 1) * 0.5, 1.5)
            }

            val vocalStart = firstVocalStartSeconds(syncText)
            val agreesWithConsensus = dominantVocalStartSec == null ||
                vocalStart == null ||
                abs(vocalStart - dominantVocalStartSec) <= 2.0
            if (dominantVocalStartSec != null && vocalStart != null && abs(vocalStart - dominantVocalStartSec) > 2.5) {
                score -= 1.5
            }

            if (resolvedWordSynced != null) {
                val closeDur = durationDiff == null || durationDiff <= 2
                if (closeDur && titleScore >= 0.80 && artistScore >= 0.72 && agreesWithConsensus) {
                    score += 3.0
                }
            }
        } else if (track.plainLyrics != null) {
            score += 0.3
        }

        if (durationDiff != null) {
            score += when {
                durationDiff <= 1 -> 2.5
                durationDiff == 2 -> 1.8
                durationDiff == 3 -> 1.0
                durationDiff <= 5 -> 0.2
                durationDiff <= 8 -> -0.8
                else -> -2.0 - (durationDiff - 8) * 0.25
            }
        }

        score
    }
}

internal fun calculateSimilarity(str1: String, str2: String): Double {
    if (str1 == str2) return 1.0
    if (str1.isEmpty() || str2.isEmpty()) return 0.0

    val minLen = minOf(str1.length, str2.length)
    val maxLength = maxOf(str1.length, str2.length)
    val containsScore = when {
        minLen >= 4 && minLen.toDouble() / maxLength >= 0.45 && (str1.contains(str2) || str2.contains(str1)) -> 0.8
        else -> 0.0
    }

    val distance = levenshteinDistance(str1, str2)
    val distanceScore = 1.0 - (distance.toDouble() / maxLength)

    return maxOf(containsScore, distanceScore)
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
