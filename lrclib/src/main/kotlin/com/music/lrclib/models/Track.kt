package com.music.lrclib.models

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class Track(
    val id: Int = 0,
    val trackName: String = "",
    val artistName: String = "",
    val duration: Double = 0.0,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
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

    val lineSynced = syncedLyrics?.takeIf { it.isNotBlank() && isValidLrcForDuration(it, duration) }
    if (lineSynced != null) return lineSynced

    return plainLyrics?.takeIf { it.isNotBlank() }
}

private data class YamlWordToken(
    val text: String,
    val startMs: Long,
    val hasTrailingSpace: Boolean,
)

private data class ParsedRichLine(
    val text: String,
    val startMs: Long,
    val endMs: Long?,
)

private const val INSTRUMENTAL_BREAK_GAP_MS = 5_000L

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
    var curLineEndMs: Long? = null
    val curWords = mutableListOf<YamlWordToken>()

    var pendingWordText: String? = null
    var pendingWordTrailingSpace = true
    var pendingWordStartMs: Long? = null

    val parsedLines = mutableListOf<ParsedRichLine>()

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
                parsedLines.add(ParsedRichLine(sb.toString(), lineMs, curLineEndMs))
            } else {
                val lineText = curLineText?.trim()
                if (!lineText.isNullOrEmpty()) {
                    parsedLines.add(ParsedRichLine("[${formatLrcMs(lineMs)}] $lineText", lineMs, curLineEndMs))
                }
            }
        }
        curLineText = null
        curLineStartMs = null
        curLineEndMs = null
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
                    rest.startsWith("end_ms:") -> {
                        curLineEndMs = rest.removePrefix("end_ms:").trim().toLongOrNull()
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
                val isLineLevel = !inWords || (wordsKeyIndent >= 0 && indent <= wordsKeyIndent)
                if (isLineLevel) {
                    if (trimmed.startsWith("text:")) {
                        curLineText = unescapeYamlScalar(trimmed.removePrefix("text:"))
                    } else if (trimmed.startsWith("start_ms:")) {
                        curLineStartMs = trimmed.removePrefix("start_ms:").trim().toLongOrNull()
                    } else if (trimmed.startsWith("end_ms:")) {
                        curLineEndMs = trimmed.removePrefix("end_ms:").trim().toLongOrNull()
                    }
                }
            }
        }
    }
    flushLine()

    val hasAnyWordTag = parsedLines.any { it.text.contains("<") }
    if (!hasAnyWordTag) return null

    val outputLines = ArrayList<String>(parsedLines.size + 4)
    for (i in parsedLines.indices) {
        val cur = parsedLines[i]
        outputLines.add(cur.text)
        val next = parsedLines.getOrNull(i + 1)
        val endMs = cur.endMs
        if (next != null && endMs != null && endMs > cur.startMs && next.startMs - endMs >= INSTRUMENTAL_BREAK_GAP_MS) {
            outputLines.add("[${formatLrcMs(endMs)}]")
        }
    }
    return outputLines.joinToString("\n")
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
): Track? = bestMatchingResolvedFor(duration, trackName, artistName, albumName)?.first

internal fun List<Track>.bestMatchingResolvedFor(
    duration: Int,
    trackName: String? = null,
    artistName: String? = null,
    albumName: String? = null,
): Pair<Track, String>? {
    if (isEmpty()) return null

    if (trackName != null && artistName != null) {
        return findBestMatchResolved(trackName, artistName, duration, albumName)
    }

    if (duration == -1) {
        val track = firstOrNull { it.syncedLyrics != null } ?: firstOrNull() ?: return null
        val text = track.resolveLyrics(duration) ?: return null
        return track to text
    }

    return null
}

private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?\]""")
private val LRC_OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
private val LEADING_LRC_TAGS_REGEX = Regex("""^(?:\[\d{1,3}:\d{2}(?:\.\d{1,3})?\]\s*)+""")

/**
 * Fast sanity check for synced lyrics against target duration.
 * Validates bounds, [offset:], compressed-LRC, and tail-crushed anomalies.
 */
fun isValidLrcForDuration(syncedLyrics: String?, duration: Int): Boolean {
    if (syncedLyrics.isNullOrBlank() || duration <= 0) return true

    val offsetMs = LRC_OFFSET_REGEX.find(syncedLyrics)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val offsetSec = offsetMs / 1000.0
    val timestamps = mutableListOf<Double>()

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
            val rawSec = mins * 60.0 + secs + frac
            val effectiveSec = (rawSec - offsetSec).coerceAtLeast(0.0)
            timestamps.add(effectiveSec)
        }
    }

    if (timestamps.isEmpty()) return true
    timestamps.sort()

    val firstTime = timestamps.first()
    val lastTime = timestamps.last()

    // 1. Last timestamp cannot exceed song duration by more than 8 seconds
    // (Prevents extended club mix 290s lyrics matching a 165s radio edit)
    if (lastTime > (duration + 8.0)) {
        return false
    }

    // 2. Allow songs with long instrumental intros (up to 75% of duration)
    if (firstTime > (duration * 0.75)) {
        return false
    }

    val lineCount = timestamps.size
    val span = lastTime - firstTime

    // 3. Composite compressed-LRC gate (blocks compressed uploads without rejecting EDM/long-outro songs)
    if (duration >= 90 && lineCount >= 12) {
        val avgLineGap = span / (lineCount - 1)
        if (span < duration * 0.40 && lastTime < duration * 0.50 && avgLineGap < 2.8) {
            return false
        }
    }

    // 4. Tail-crushed LRC gate (blocks uploads where the final >=25% of lines are jammed into <=3.5s)
    if (lineCount >= 12) {
        val tailCount = maxOf(4, lineCount / 4)
        val tailSpan = lastTime - timestamps[lineCount - tailCount]
        val gaps = DoubleArray(lineCount - 1) { i -> timestamps[i + 1] - timestamps[i] }
        gaps.sort()
        val medianGap = gaps[gaps.size / 2]
        if (tailSpan <= 3.5 && medianGap >= 1.0) {
            return false
        }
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
    val leadingMatch = LEADING_LRC_TAGS_REGEX.find(rawLine) ?: return null
    val body = rawLine.substring(leadingMatch.range.last + 1)
    val content = RICH_WORD_TAG_REGEX.replace(body, "").trim()
    if (content.isBlank()) return null
    if (CREDIT_LINE_PREFIX_REGEX.containsMatchIn(content)) return null
    if (content.all { !it.isLetterOrDigit() }) return null
    // Skip common "Artist - Title" intro header lines placed at 0..2s
    if (timeSec < 2.5 && content.contains(" - ") && content.length <= 60) return null
    return content
}

internal fun extractVocalLines(syncedLyrics: String?): List<Pair<Double, String>> {
    if (syncedLyrics.isNullOrBlank()) return emptyList()
    val result = mutableListOf<Pair<Double, String>>()
    for (line in syncedLyrics.lineSequence()) {
        val trimmed = line.trim()
        if (!trimmed.startsWith("[")) continue
        val parsedTime = parseLrcTimestampSeconds(trimmed) ?: continue
        val cleanVocal = stripWordTagsAndCheckLyric(trimmed, parsedTime) ?: continue
        result.add(parsedTime to cleanVocal)
    }
    return result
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
    if (durationDiff != null && durationDiff > 12) {
        return false
    }

    if (duration > 0) {
        val parsedWord = parseLyricsFileToRichLrc(lyricsfile)
        val hasAnySynced = parsedWord != null || !syncedLyrics.isNullOrBlank()
        if (hasAnySynced) {
            val wordValid = parsedWord != null && isValidLrcForDuration(parsedWord, duration)
            val lineValid = !syncedLyrics.isNullOrBlank() && isValidLrcForDuration(syncedLyrics, duration)
            if (!wordValid && !lineValid) {
                return false
            }
        }
    }

    val rawTargetTitle = parseTrackTitle(targetTrackName)
    val rawCandTitle = parseTrackTitle(trackName)
    val targetTitle = if (isLiveAlbum(targetAlbumName)) {
        rawTargetTitle.copy(variants = rawTargetTitle.variants + VariantKind.LIVE)
    } else {
        rawTargetTitle
    }
    val candTitle = if (isLiveAlbum(this.albumName)) {
        rawCandTitle.copy(variants = rawCandTitle.variants + VariantKind.LIVE)
    } else {
        rawCandTitle
    }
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

private fun List<Track>.findBestMatchResolved(
    trackName: String,
    artistName: String,
    duration: Int = -1,
    albumName: String? = null,
): Pair<Track, String>? {
    val rawTargetTitle = parseTrackTitle(trackName)
    val targetTitle = if (isLiveAlbum(albumName)) {
        rawTargetTitle.copy(variants = rawTargetTitle.variants + VariantKind.LIVE)
    } else {
        rawTargetTitle
    }
    val targetArtists = parseArtists(artistName)

    val candidates = filter { it.isCompatibleForAutoMatch(trackName, artistName, duration, albumName) }
    if (candidates.isEmpty()) return null

    val wordSyncMap = HashMap<Int, String?>(candidates.size)
    val lineSyncMap = HashMap<Int, String?>(candidates.size)
    for (track in candidates) {
        val ws = if (track.hasWordSync || !track.lyricsfile.isNullOrBlank()) {
            parseLyricsFileToRichLrc(track.lyricsfile)?.takeIf { isValidLrcForDuration(it, duration) }
        } else null
        wordSyncMap[track.id] = ws
        lineSyncMap[track.id] = track.syncedLyrics?.takeIf { it.isNotBlank() && isValidLrcForDuration(it, duration) }
    }

    val clusters = LinkedHashMap<String, MutableList<Pair<Track, String>>>()
    for (track in candidates) {
        val lineSync = lineSyncMap[track.id]
        val wordSync = wordSyncMap[track.id]
        val lineFp = lineSync?.let(::timingFingerprint).orEmpty()
        val wordFp = wordSync?.let(::timingFingerprint).orEmpty()
        if (lineFp.isNotEmpty() && lineSync != null) {
            clusters.getOrPut(lineFp) { mutableListOf() }.add(track to lineSync)
        }
        if (wordFp.isNotEmpty() && wordSync != null && wordFp != lineFp) {
            clusters.getOrPut(wordFp) { mutableListOf() }.add(track to wordSync)
        }
    }

    val closeConsensusStarts = clusters.values
        .map { group ->
            group.filter { (t, _) -> duration <= 0 || t.duration <= 0.0 || abs(t.duration.roundToInt() - duration) <= 3 }
        }
        .filter { it.size >= 2 }
        .maxByOrNull { it.size }
        ?.mapNotNull { (_, syncText) -> firstVocalStartSeconds(syncText) }
        ?.sorted()
    val dominantVocalStartSec = closeConsensusStarts?.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }

    var bestPair: Pair<Track, String>? = null
    var bestScore = Double.NEGATIVE_INFINITY

    for (track in candidates) {
        val rawCandTitle = parseTrackTitle(track.trackName)
        val candTitle = if (isLiveAlbum(track.albumName)) {
            rawCandTitle.copy(variants = rawCandTitle.variants + VariantKind.LIVE)
        } else {
            rawCandTitle
        }
        val candArtists = parseArtists(track.artistName)
        val titleScore = titleMatchScore(targetTitle, candTitle)
        val artistScore = artistMatchScore(targetArtists, candArtists)

        var score = (titleScore * 2.0 + artistScore) / 3.0

        val extraGuests = countUnmatchedCandidateArtists(targetArtists, candArtists)
        if (extraGuests > 0) {
            score -= minOf(extraGuests * 1.4, 2.8)
        }

        val durationDiff = if (duration > 0 && track.duration > 0.0) abs(track.duration.roundToInt() - duration) else null
        score += evaluateVariantCompatibility(targetTitle, candTitle, track.instrumental, durationDiff).scoreAdjustment

        if (albumMatchScore(albumName, track.albumName) >= 0.75) {
            score += 1.5
        }

        val candidateWordSync = wordSyncMap[track.id]
        val candidateLineSync = lineSyncMap[track.id]

        val wordStart = candidateWordSync?.let(::firstVocalStartSeconds)
        val lineStart = candidateLineSync?.let(::firstVocalStartSeconds)
        val wordDisagreesWithConsensus = dominantVocalStartSec != null &&
            wordStart != null &&
            abs(wordStart - dominantVocalStartSec) > 2.5
        val lineAgreesWithConsensus = dominantVocalStartSec != null &&
            lineStart != null &&
            abs(lineStart - dominantVocalStartSec) <= 2.0

        val useWordSync = candidateWordSync != null && !(wordDisagreesWithConsensus && lineAgreesWithConsensus)
        val chosenSync = if (useWordSync) candidateWordSync else (candidateLineSync ?: candidateWordSync)
        val chosenText = chosenSync ?: track.plainLyrics?.takeIf { it.isNotBlank() } ?: continue

        if (chosenSync != null) {
            score += 3.5

            val lineCount = chosenSync.lineSequence().count { it.startsWith("[") }
            if (lineCount >= 10) score += 0.5
            if (lineCount >= 20) score += 0.5

            val fp = timingFingerprint(chosenSync)
            val clusterSize = if (fp.isNotEmpty()) clusters[fp]?.size ?: 1 else 1
            if (clusterSize > 1) {
                score += minOf((clusterSize - 1) * 0.5, 1.5)
            }

            val vocalStart = firstVocalStartSeconds(chosenSync)
            val agreesWithConsensus = dominantVocalStartSec == null ||
                vocalStart == null ||
                abs(vocalStart - dominantVocalStartSec) <= 2.0
            if (dominantVocalStartSec != null && vocalStart != null && abs(vocalStart - dominantVocalStartSec) > 2.5) {
                score -= 1.5
            }

            if (useWordSync) {
                val closeDur = durationDiff == null || durationDiff <= 2
                if (closeDur && titleScore >= 0.80 && artistScore >= 0.72 && agreesWithConsensus) {
                    score += 3.0
                }
            }
        } else {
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

        if (score > bestScore) {
            bestScore = score
            bestPair = track to chosenText
        }
    }

    return bestPair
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
