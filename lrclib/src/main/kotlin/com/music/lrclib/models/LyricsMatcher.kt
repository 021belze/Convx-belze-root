package com.music.lrclib.models

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class VariantKind {
    SLOWED,
    SPED_UP,
    REMIX,
    LIVE,
    ACOUSTIC,
    INSTRUMENTAL,
    EXTENDED_OR_RADIO,
    DEMO_OR_COVER,
}

data class ParsedTitle(
    val rawTitle: String,
    val baseTitle: String,
    val queryTitleWithVariant: String,
    val normalizedBase: String,
    val variants: Set<VariantKind>,
    val remixers: Set<String>,
)

data class ParsedArtists(
    val rawArtist: String,
    val fullQuery: String,
    val primaryQuery: String,
    val normalizedFull: String,
    val normalizedTokens: List<String>,
)

data class VariantCheck(
    val compatible: Boolean,
    val scoreAdjustment: Double,
)

private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val MULTI_SPACE_REGEX = Regex("\\s+")
private val NON_ALNUM_SPACE_REGEX = Regex("[^\\p{L}\\p{N}\\p{M}\\s]")
private val N_CONJUNCTION_REGEX = Regex("""(?<=\p{L})'n'(?=\p{L})|(?<=\s)'?n'?(?=\s)""")
private val PART_ABBREV_REGEX = Regex("\\bpt\\.?\\b", RegexOption.IGNORE_CASE)
private val NOISE_FEATURE_PREFIX_REGEX = Regex(
    """^(?:feat\.?|ft\.?|featuring|with)\s+""",
    RegexOption.IGNORE_CASE,
)
private val EXPLICIT_LIVE_ALBUM_REGEX = Regex(
    """\b(?:live\s+(?:at|from|in|on|session|performance|version)|unplugged|tiny\s+desk|in\s+concert)\b""",
    RegexOption.IGNORE_CASE,
)

private val BRACKETED_QUALIFIER_REGEX = Regex("""\s*(?:\(([^()]*)\)|\[([^\[\]]*)\]|【([^【】]*)】)""")
private val TRAILING_PIPE_REGEX = Regex("""\s*\|.*$""")
private val TRAILING_DASH_QUALIFIER_REGEX = Regex("""\s+-\s+(.+)$""")
private val TRAILING_UNBRACKETED_VARIANT_REGEX = Regex(
    """^(.+?)\s+(slowed\s*(?:[+&]\s*reverb|down|version)?|sped\s*up(?:\s+version)?|speed\s*up(?:\s+version)?|nightcore|remix|instrumental|off\s+vocal)$""",
    RegexOption.IGNORE_CASE,
)
private val FEAT_TAIL_REGEX = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)

private val YOUTUBE_CHANNEL_SUFFIX_REGEX = Regex(
    """\s*(?:-\s*topic|official\s+artist\s+channel|official)$""",
    RegexOption.IGNORE_CASE,
)
private val VEVO_SUFFIX_REGEX = Regex("""(?<=[\p{Ll}\d])VEVO$""")
private val COMMA_THE_PLACEHOLDER = "__COMMA_ARTICLE__"
private val COMMA_ARTICLE_REGEX = Regex(""",\s+(the|a|an)\b""", RegexOption.IGNORE_CASE)
private val PROTECTED_ARTIST_PATTERNS = listOf(
    Regex("""\bAC/DC\b""", RegexOption.IGNORE_CASE),
    Regex("""\bK/DA\b""", RegexOption.IGNORE_CASE),
    Regex("""\bLil\s+Nas\s+X\b""", RegexOption.IGNORE_CASE),
    Regex("""\bX\s+Ambassadors\b""", RegexOption.IGNORE_CASE),
)
private val COLLAB_SPLIT_REGEX = Regex(
    """(?:\s*(?:,|&|\band\b|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b|×|;)\s*|\s+/\s+|(?<=[\p{L}\p{N}]{3})/(?=[\p{L}\p{N}]{3})|(?<=\S)\s+x\s+(?!&|,|;|\band\b|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)(?=\S))""",
    RegexOption.IGNORE_CASE,
)

private val SLOWED_REGEX = Regex("""\b(?:slowed(?:\s*(?:[+&]|and)?\s*reverb|\s+down)?|chopped|screwed)\b""", RegexOption.IGNORE_CASE)
private val SPED_UP_REGEX = Regex("""\b(?:sped\s*up|speed\s*up|nightcore|fast\s+version)\b""", RegexOption.IGNORE_CASE)
private val REMIX_REGEX = Regex("""\b(?:remix|club\s+mix|vip\s+mix|rework|flip|bootleg|mashup)\b""", RegexOption.IGNORE_CASE)
private val LIVE_REGEX = Regex("""\b(?:live(?:\s+(?:at|from|in|version|session|performance))?|unplugged|concert|tiny\s+desk)\b""", RegexOption.IGNORE_CASE)
private val ACOUSTIC_REGEX = Regex("""\b(?:acoustic|stripped|piano\s+version|orchestral)\b""", RegexOption.IGNORE_CASE)
private val INSTRUMENTAL_REGEX = Regex("""\b(?:instrumental|karaoke|off\s+vocal|minus\s+one|no\s+vocals?)\b""", RegexOption.IGNORE_CASE)
private val EXTENDED_RADIO_REGEX = Regex("""\b(?:extended(?:\s+mix|\s+version)?|radio\s+edit|tv\s+size|short\s+version)\b""", RegexOption.IGNORE_CASE)
private val DEMO_COVER_REGEX = Regex("""\b(?:demo|cover|tribute|lo-?fi|8-bit)\b""", RegexOption.IGNORE_CASE)

private val NOISE_ONLY_REGEX = Regex(
    """\b(?:official(?:\s+(?:audio|video|music\s+video|lyric\s+video|visualizer))?|lyrics?|lyric\s+video|visualizer|hd|hq|4k|mv|m/v|remaster(?:ed)?(?:\s+\d{4})?|clean|explicit|audio|video|feat\.?|ft\.?|featuring|ost|from\s+["“].*["”]|deluxe|expanded\s+edition)\b""",
    RegexOption.IGNORE_CASE,
)

private val REMIX_GENERIC_WORDS = setOf(
    "remix", "club", "mix", "vip", "rework", "flip", "bootleg", "mashup",
    "official", "audio", "video", "edit", "version", "the", "by", "feat", "ft",
)

private val STRICT_VARIANTS = setOf(
    VariantKind.SLOWED,
    VariantKind.SPED_UP,
    VariantKind.REMIX,
    VariantKind.LIVE,
    VariantKind.DEMO_OR_COVER,
)

fun normalizeMatchText(raw: String): String {
    if (raw.isBlank()) return ""
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
    val stripped = COMBINING_MARKS_REGEX.replace(decomposed, "")
    val recomposed = Normalizer.normalize(stripped, Normalizer.Form.NFC)
    val unified = recomposed
        .lowercase(Locale.ROOT)
        .replace('’', '\'')
        .replace('‘', '\'')
        .replace('`', '\'')
        .let { N_CONJUNCTION_REGEX.replace(it, " and ") }
        .replace("'", "")
        .replace("&", " and ")
        .let { PART_ABBREV_REGEX.replace(it, "part") }
    return NON_ALNUM_SPACE_REGEX.replace(unified, " ")
        .let { MULTI_SPACE_REGEX.replace(it, " ") }
        .trim()
}

private fun classifyQualifier(text: String): Set<VariantKind> {
    val found = LinkedHashSet<VariantKind>()
    if (SLOWED_REGEX.containsMatchIn(text)) found += VariantKind.SLOWED
    if (SPED_UP_REGEX.containsMatchIn(text)) found += VariantKind.SPED_UP
    if (REMIX_REGEX.containsMatchIn(text)) found += VariantKind.REMIX
    if (LIVE_REGEX.containsMatchIn(text)) found += VariantKind.LIVE
    if (ACOUSTIC_REGEX.containsMatchIn(text)) found += VariantKind.ACOUSTIC
    if (INSTRUMENTAL_REGEX.containsMatchIn(text)) found += VariantKind.INSTRUMENTAL
    if (EXTENDED_RADIO_REGEX.containsMatchIn(text)) found += VariantKind.EXTENDED_OR_RADIO
    if (DEMO_COVER_REGEX.containsMatchIn(text)) found += VariantKind.DEMO_OR_COVER
    return found
}

private fun extractRemixers(qualifier: String): Set<String> {
    return normalizeMatchText(qualifier)
        .split(' ')
        .map { it.trim() }
        .filter { it.length >= 2 && it !in REMIX_GENERIC_WORDS }
        .toSet()
}

private fun isPureNoiseQualifier(text: String): Boolean {
    if (classifyQualifier(text).isNotEmpty()) return false
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return true
    if (NOISE_FEATURE_PREFIX_REGEX.containsMatchIn(trimmed)) {
        return true
    }
    val remaining = NOISE_ONLY_REGEX.replace(trimmed, "")
        .replace(Regex("[\\s\\d\\-/.,:;+&|]+"), "")
    return remaining.isEmpty()
}

fun isLiveAlbum(albumName: String?): Boolean {
    if (albumName.isNullOrBlank()) return false
    if (VariantKind.LIVE in parseTrackTitle(albumName).variants) return true
    return EXPLICIT_LIVE_ALBUM_REGEX.containsMatchIn(albumName)
}

fun parseTrackTitle(rawTitle: String): ParsedTitle {
    val trimmed = TRAILING_PIPE_REGEX.replace(rawTitle.trim(), "").trim()
    val variants = LinkedHashSet<VariantKind>()
    val remixers = LinkedHashSet<String>()
    val keptQualifiers = mutableListOf<String>()

    var working = trimmed
    val bracketMatches = BRACKETED_QUALIFIER_REGEX.findAll(working).toList()
    if (bracketMatches.isNotEmpty()) {
        val sb = StringBuilder()
        var lastIdx = 0
        for (match in bracketMatches) {
            sb.append(working, lastIdx, match.range.first)
            val inner = (match.groupValues[1].ifEmpty { match.groupValues[2].ifEmpty { match.groupValues[3] } }).trim()
            val qVariants = classifyQualifier(inner)
            if (qVariants.isNotEmpty()) {
                variants.addAll(qVariants)
                if (VariantKind.REMIX in qVariants) {
                    remixers.addAll(extractRemixers(inner))
                }
                keptQualifiers += match.value.trim()
            } else if (!isPureNoiseQualifier(inner)) {
                // Keep non-noise subtitle in baseTitle so e.g. "Part II" or "(Taylor's Version)" isn't lost
                sb.append(' ').append(match.value.trim())
            }
            lastIdx = match.range.last + 1
        }
        sb.append(working, lastIdx, working.length)
        working = sb.toString().trim()
    }

    working = FEAT_TAIL_REGEX.replace(working, "").trim()

    val dashMatch = TRAILING_DASH_QUALIFIER_REGEX.find(working)
    if (dashMatch != null) {
        val tail = dashMatch.groupValues[1].trim()
        val tailVariants = classifyQualifier(tail)
        if (tailVariants.isNotEmpty()) {
            variants.addAll(tailVariants)
            if (VariantKind.REMIX in tailVariants) {
                remixers.addAll(extractRemixers(tail))
            }
            keptQualifiers += "($tail)"
            working = working.substring(0, dashMatch.range.first).trim()
        } else if (isPureNoiseQualifier(tail)) {
            working = working.substring(0, dashMatch.range.first).trim()
        }
    }

    val unbracketedMatch = TRAILING_UNBRACKETED_VARIANT_REGEX.matchEntire(working)
    if (unbracketedMatch != null) {
        val head = unbracketedMatch.groupValues[1].trim()
        val tail = unbracketedMatch.groupValues[2].trim()
        val tailVariants = classifyQualifier(tail)
        if (head.isNotEmpty() && tailVariants.isNotEmpty()) {
            variants.addAll(tailVariants)
            if (VariantKind.REMIX in tailVariants) {
                remixers.addAll(extractRemixers(tail))
            }
            keptQualifiers += "($tail)"
            working = head
        }
    }

    val baseTitle = MULTI_SPACE_REGEX.replace(working, " ").trim().ifEmpty { trimmed }
    val queryTitleWithVariant = if (variants.isNotEmpty() && keptQualifiers.isNotEmpty()) {
        "$baseTitle ${keptQualifiers.joinToString(" ")}".trim()
    } else {
        baseTitle
    }

    return ParsedTitle(
        rawTitle = rawTitle,
        baseTitle = baseTitle,
        queryTitleWithVariant = queryTitleWithVariant,
        normalizedBase = normalizeMatchText(baseTitle),
        variants = variants,
        remixers = remixers,
    )
}

fun parseArtists(rawArtist: String): ParsedArtists {
    var cleaned = rawArtist.trim()
    cleaned = YOUTUBE_CHANNEL_SUFFIX_REGEX.replace(cleaned, "").trim()
    cleaned = VEVO_SUFFIX_REGEX.replace(cleaned, "").trim()

    val restores = mutableListOf<Pair<String, String>>()
    var protected = COMMA_ARTICLE_REGEX.replace(cleaned) { mr ->
        "$COMMA_THE_PLACEHOLDER ${mr.groupValues[1]}"
    }
    PROTECTED_ARTIST_PATTERNS.forEachIndexed { idx, regex ->
        protected = regex.replace(protected) { mr ->
            val token = "__PROTECTED_ARTIST_${idx}_${restores.size}__"
            restores += token to mr.value
            token
        }
    }
    val rawParts = protected.split(COLLAB_SPLIT_REGEX)
        .map { part ->
            var restored = part.replace(COMMA_THE_PLACEHOLDER, ",")
            for ((token, original) in restores) {
                restored = restored.replace(token, original)
            }
            restored.trim()
        }
        .map { YOUTUBE_CHANNEL_SUFFIX_REGEX.replace(it, "").trim() }
        .map { VEVO_SUFFIX_REGEX.replace(it, "").trim() }
        .filter { it.isNotEmpty() }

    val primary = rawParts.firstOrNull() ?: cleaned
    val fullQuery = rawParts.joinToString(", ").ifEmpty { cleaned }
    val normalizedFull = normalizeMatchText(fullQuery)
    val normalizedTokens = rawParts.map(::normalizeMatchText).filter { it.isNotEmpty() }.distinct()

    return ParsedArtists(
        rawArtist = rawArtist,
        fullQuery = fullQuery,
        primaryQuery = primary,
        normalizedFull = normalizedFull,
        normalizedTokens = normalizedTokens,
    )
}

fun normalizedEditSimilarity(a: String, b: String): Double {
    if (a == b) return 1.0
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val maxLen = maxOf(a.length, b.length)
    val dist = levenshtein(a, b)
    return 1.0 - (dist.toDouble() / maxLen)
}

private fun levenshtein(a: String, b: String): Int {
    val lenA = a.length
    val lenB = b.length
    val dp = IntArray(lenB + 1) { it }
    for (i in 1..lenA) {
        var prev = dp[0]
        dp[0] = i
        for (j in 1..lenB) {
            val temp = dp[j]
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
            prev = temp
        }
    }
    return dp[lenB]
}

fun titleMatchScore(target: ParsedTitle, candidate: ParsedTitle): Double {
    val t = target.normalizedBase
    val c = candidate.normalizedBase
    if (t.isEmpty() || c.isEmpty()) return 0.0
    if (t == c) return 1.0

    val tWords = t.split(' ').filter { it.isNotEmpty() }
    val cWords = c.split(' ').filter { it.isNotEmpty() }
    if (tWords.size == 1 && t.length <= 5) {
        return 0.0
    }

    val editSim = normalizedEditSimilarity(t, c)
    if (tWords.size == 1 && cWords.size == 1) {
        return if (editSim >= 0.85) editSim else 0.0
    }

    val tSet = tWords.toSet()
    val cSet = cWords.toSet()
    val inter = tSet.intersect(cSet).size
    val union = tSet.union(cSet).size
    val jaccard = if (union > 0) inter.toDouble() / union else 0.0
    val minCoverage = inter.toDouble() / minOf(tSet.size, cSet.size).coerceAtLeast(1)

    return if (jaccard >= 0.72 || (editSim >= 0.82 && minCoverage >= 0.66)) {
        maxOf(jaccard, editSim)
    } else {
        0.0
    }
}

private fun isWholeWordContained(shorter: String, longer: String): Boolean {
    if (shorter.length < 4 && !shorter.contains(' ')) return false
    return (" $longer ").contains(" $shorter ")
}

private fun singleArtistTokenScore(req: String, res: String): Double {
    if (req == res) return 0.95
    if (isWholeWordContained(req, res) || isWholeWordContained(res, req)) return 0.88
    if (req.length >= 5 && res.length >= 5) {
        val sim = normalizedEditSimilarity(req, res)
        if (sim >= 0.85) return sim
    }
    return 0.0
}

fun countUnmatchedCandidateArtists(target: ParsedArtists, candidate: ParsedArtists): Int {
    if (target.normalizedTokens.isEmpty() || candidate.normalizedTokens.isEmpty()) return 0
    return candidate.normalizedTokens.count { cand ->
        target.normalizedTokens.none { req -> singleArtistTokenScore(req, cand) > 0.0 }
    }
}

fun artistMatchScore(target: ParsedArtists, candidate: ParsedArtists): Double {
    if (target.normalizedFull.isEmpty()) return 1.0
    if (candidate.normalizedFull.isEmpty()) return 0.0
    if (target.normalizedFull == candidate.normalizedFull) return 1.0

    val fullSim = normalizedEditSimilarity(target.normalizedFull, candidate.normalizedFull)
    var best = if (fullSim >= 0.72) fullSim else 0.0

    if (target.normalizedTokens.isNotEmpty() && candidate.normalizedTokens.isNotEmpty()) {
        var matchedReq = 0
        var maxTokenScore = 0.0
        for (req in target.normalizedTokens) {
            val bestForReq = candidate.normalizedTokens.maxOfOrNull { res -> singleArtistTokenScore(req, res) } ?: 0.0
            if (bestForReq > 0.0) {
                matchedReq++
                if (bestForReq > maxTokenScore) maxTokenScore = bestForReq
            }
        }
        if (matchedReq > 0) {
            val coverageBonus = if (matchedReq > 1) 0.04 else 0.0
            val extraCand = countUnmatchedCandidateArtists(target, candidate)
            val extraPenalty = minOf(extraCand * 0.08, 0.16)
            best = maxOf(best, (maxTokenScore + coverageBonus - extraPenalty).coerceIn(0.0, 0.99))
        }
    }
    return best
}

fun albumMatchScore(targetAlbum: String?, candidateAlbum: String?): Double {
    if (targetAlbum.isNullOrBlank() || candidateAlbum.isNullOrBlank()) return 0.0
    val t = parseTrackTitle(targetAlbum).normalizedBase
    val c = parseTrackTitle(candidateAlbum).normalizedBase
    if (t.isEmpty() || c.isEmpty()) return 0.0
    if (t == c) return 1.0

    val tWords = t.split(' ').filter { it.isNotEmpty() }.toSet()
    val cWords = c.split(' ').filter { it.isNotEmpty() }.toSet()
    val inter = tWords.intersect(cWords).size
    val union = tWords.union(cWords).size
    val jaccard = if (union > 0) inter.toDouble() / union else 0.0
    val editSim = normalizedEditSimilarity(t, c)
    val best = maxOf(jaccard, editSim)
    return if (best >= 0.75) best else 0.0
}

fun evaluateVariantCompatibility(
    target: ParsedTitle,
    candidate: ParsedTitle,
    candidateInstrumental: Boolean,
    durationDiffSec: Int?,
): VariantCheck {
    if (candidateInstrumental ||
        VariantKind.INSTRUMENTAL in target.variants ||
        VariantKind.INSTRUMENTAL in candidate.variants
    ) {
        return VariantCheck(compatible = false, scoreAdjustment = -10.0)
    }

    if (target.variants.isEmpty()) {
        if (candidate.variants.any { it in STRICT_VARIANTS }) {
            return VariantCheck(compatible = false, scoreAdjustment = -10.0)
        }
        if (candidate.variants.isNotEmpty()) {
            val closeEnough = durationDiffSec == null || durationDiffSec <= 3
            return VariantCheck(compatible = closeEnough, scoreAdjustment = -3.0)
        }
        return VariantCheck(compatible = true, scoreAdjustment = 0.5)
    }

    if (candidate.variants.any { it in STRICT_VARIANTS && it !in target.variants }) {
        return VariantCheck(compatible = false, scoreAdjustment = -10.0)
    }

    if (VariantKind.REMIX in target.variants &&
        VariantKind.REMIX in candidate.variants &&
        target.remixers.isNotEmpty() &&
        candidate.remixers.isNotEmpty() &&
        target.remixers.intersect(candidate.remixers).isEmpty()
    ) {
        return VariantCheck(compatible = false, scoreAdjustment = -10.0)
    }

    val shared = target.variants.intersect(candidate.variants)
    return if (shared.isNotEmpty()) {
        val remixerBonus = if (VariantKind.REMIX in shared &&
            target.remixers.intersect(candidate.remixers).isNotEmpty()
        ) 1.0 else 0.0
        VariantCheck(compatible = true, scoreAdjustment = 3.0 + remixerBonus)
    } else if (VariantKind.SLOWED in target.variants || VariantKind.SPED_UP in target.variants) {
        VariantCheck(compatible = false, scoreAdjustment = -10.0)
    } else {
        VariantCheck(compatible = true, scoreAdjustment = 0.0)
    }
}

private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
private val WORD_TAG_REGEX = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
private val LRC_OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
private val SYNCED_LINE_PREFIX_REGEX = Regex("""^\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?]\s*(.*)$""")
private val PURE_SYMBOL_LYRIC_REGEX = Regex("""^[♪♫•.\-\s…*~]+$""")
private val CREDIT_HEADER_REGEX = Regex(
    """^(?:lyrics|synced|timed|translated|composed|produced|작사|작곡|편곡|作词|作曲|编曲)\s*(?:by|:)\b""",
    RegexOption.IGNORE_CASE,
)

fun computeTempoScaleRatio(
    targetVariants: Set<VariantKind>,
    targetDurationSec: Int,
    originalDurationSec: Int,
): Double? {
    if (targetDurationSec <= 0 || originalDurationSec <= 0) return null
    val ratio = targetDurationSec.toDouble() / originalDurationSec.toDouble()
    return when {
        VariantKind.SLOWED in targetVariants && VariantKind.SPED_UP !in targetVariants ->
            if (ratio in 1.08..1.45) ratio else null
        VariantKind.SPED_UP in targetVariants && VariantKind.SLOWED !in targetVariants ->
            if (ratio in 0.65..0.92) ratio else null
        else -> null
    }
}

private fun formatScaledTimestamp(
    minStr: String,
    secStr: String,
    fracStr: String?,
    ratio: Double,
    openChar: Char,
    closeChar: Char,
): String {
    val minutes = minStr.toLongOrNull() ?: return "$openChar$minStr:$secStr${if (fracStr != null) ".$fracStr" else ""}$closeChar"
    val seconds = secStr.toLongOrNull() ?: return "$openChar$minStr:$secStr${if (fracStr != null) ".$fracStr" else ""}$closeChar"
    val fracMs = when {
        fracStr == null -> 0L
        fracStr.length == 1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
        fracStr.length == 2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
        else -> fracStr.take(3).toLongOrNull() ?: 0L
    }
    val totalMs = minutes * 60_000L + seconds * 1_000L + fracMs
    val scaledMs = (totalMs * ratio).roundToLong().coerceAtLeast(0L)
    val newMin = scaledMs / 60_000L
    val newSec = (scaledMs % 60_000L) / 1_000L
    val remMs = scaledMs % 1_000L
    val minFormatted = newMin.toString().padStart(2, '0')
    val secFormatted = newSec.toString().padStart(2, '0')
    val fracFormatted = when (fracStr?.length) {
        null -> ""
        1 -> ".${(remMs / 100L).coerceIn(0L, 9L)}"
        2 -> ".${((remMs + 5L) / 10L).coerceIn(0L, 99L).toString().padStart(2, '0')}"
        else -> ".${remMs.toString().padStart(3, '0')}"
    }
    return "$openChar$minFormatted:$secFormatted$fracFormatted$closeChar"
}

fun rescaleLrcTimestamps(lrc: String, ratio: Double): String {
    if (!ratio.isFinite() || ratio <= 0.0 || lrc.isBlank()) return lrc
    val afterOffset = LRC_OFFSET_TAG_REGEX.replace(lrc) { match ->
        val rawOffset = match.groupValues[1].toLongOrNull() ?: return@replace match.value
        val scaledOffset = (rawOffset * ratio).roundToLong()
        val sign = if (scaledOffset >= 0 && match.groupValues[1].startsWith("+")) "+" else ""
        "[offset:$sign$scaledOffset]"
    }
    val afterLines = LRC_TAG_REGEX.replace(afterOffset) { match ->
        formatScaledTimestamp(
            minStr = match.groupValues[1],
            secStr = match.groupValues[2],
            fracStr = match.groups[3]?.value,
            ratio = ratio,
            openChar = '[',
            closeChar = ']',
        )
    }
    return WORD_TAG_REGEX.replace(afterLines) { match ->
        formatScaledTimestamp(
            minStr = match.groupValues[1],
            secStr = match.groupValues[2],
            fracStr = match.groups[3]?.value,
            ratio = ratio,
            openChar = '<',
            closeChar = '>',
        )
    }
}

fun countSyncedVocalLines(lrc: String): Int {
    if (lrc.isBlank()) return 0
    return lrc.lineSequence().count { rawLine ->
        val match = SYNCED_LINE_PREFIX_REGEX.matchEntire(rawLine.trim()) ?: return@count false
        val body = WORD_TAG_REGEX.replace(match.groupValues[1], "").trim()
        body.isNotEmpty() && !PURE_SYMBOL_LYRIC_REGEX.matches(body) && !CREDIT_HEADER_REGEX.containsMatchIn(body)
    }
}

fun formatVariantTag(variants: Set<VariantKind>): String? = when {
    VariantKind.SLOWED in variants -> "Slowed"
    VariantKind.SPED_UP in variants -> "Sped Up"
    VariantKind.REMIX in variants -> "Remix"
    VariantKind.LIVE in variants -> "Live"
    VariantKind.ACOUSTIC in variants -> "Acoustic"
    VariantKind.EXTENDED_OR_RADIO in variants -> "Extended"
    VariantKind.DEMO_OR_COVER in variants -> "Cover"
    VariantKind.INSTRUMENTAL in variants -> "Instrumental"
    else -> null
}
