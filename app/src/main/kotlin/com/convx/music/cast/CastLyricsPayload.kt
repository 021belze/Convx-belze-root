/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.cast

import com.convx.music.db.entities.LyricsEntity
import com.convx.music.lyrics.LyricsEntry
import com.convx.music.lyrics.LyricsUtils
import kotlin.math.roundToLong

const val CAST_LYRICS_NAMESPACE = "urn:x-cast:com.convx.music.lyrics"
const val MAX_CAST_LYRICS_JSON_BYTES = 30_000

/**
 * Resolves the Cast Receiver App ID: uses [configuredId] when non-blank, otherwise
 * falls back safely to [defaultReceiverId] (Google's Default Media Receiver).
 */
fun resolveReceiverAppId(configuredId: String?, defaultReceiverId: String): String {
    val trimmed = configuredId?.trim().orEmpty()
    return trimmed.ifEmpty { defaultReceiverId }
}

/**
 * True only when a non-blank custom Cast Receiver App ID distinct from [defaultReceiverId]
 * is configured. Custom Cast message channels (lyrics sync) are only sent when true.
 */
fun isCustomCastReceiverConfigured(configuredId: String?, defaultReceiverId: String): Boolean {
    val trimmed = configuredId?.trim().orEmpty()
    return trimmed.isNotEmpty() && trimmed != defaultReceiverId
}

/**
 * Serializes lyrics for the Loopin Cast TV Web Receiver using a pure-Kotlin JSON builder
 * (safe on plain JVM unit tests without Android org.json stubs).
 *
 * Synced-only rule:
 * - Missing, blank, `LYRICS_NOT_FOUND`, or **plain unsynced** lyrics (no `[mm:ss]` tags)
 *   always return `{"mediaId":...,"synced":false,"lines":[]}` so TV hides the lyrics panel
 *   cleanly and renders balanced Cover + Info mode.
 * - Synced LRC / Rich Sync lyrics return `{"mediaId":...,"synced":true,"lines":[...]}`
 *   strictly bounded to [maxBytes] UTF-8 bytes so Cast transport limits (~64 KB) are never hit.
 */
fun buildCastLyricsPayloadJson(
    mediaId: String,
    rawLyrics: String?,
    maxBytes: Int = MAX_CAST_LYRICS_JSON_BYTES,
): String {
    val trimmed = rawLyrics?.trim().orEmpty()
    if (trimmed.isEmpty() ||
        trimmed == LyricsEntity.LYRICS_NOT_FOUND ||
        !LyricsUtils.TIME_REGEX.containsMatchIn(trimmed)
    ) {
        return buildEmptyLyricsJson(mediaId)
    }

    val entries = runCatching { LyricsUtils.parseLyrics(trimmed) }
        .getOrDefault(emptyList())
        .filter { it.text.isNotBlank() }

    if (entries.isEmpty()) {
        return buildEmptyLyricsJson(mediaId)
    }

    val fullJson = serializeSyncedEntries(mediaId, entries, includeWords = true)
    if (fullJson.toByteArray(Charsets.UTF_8).size <= maxBytes) {
        return fullJson
    }

    // First size fallback: drop optional per-word karaoke timings while keeping all synced lines.
    val linesOnlyJson = serializeSyncedEntries(mediaId, entries, includeWords = false)
    if (linesOnlyJson.toByteArray(Charsets.UTF_8).size <= maxBytes) {
        return linesOnlyJson
    }

    // Second size fallback: truncate trailing lines cleanly until within UTF-8 byte budget.
    val prefix = buildString {
        append("{\"mediaId\":\"")
        append(escapeJsonString(mediaId))
        append("\",\"synced\":true,\"lines\":[")
    }
    val suffix = "]}"
    val budget = (maxBytes - prefix.toByteArray(Charsets.UTF_8).size - suffix.toByteArray(Charsets.UTF_8).size)
        .coerceAtLeast(0)

    val sb = StringBuilder(minOf(maxBytes, 4096))
    sb.append(prefix)
    var usedBytes = 0
    var count = 0
    for (entry in entries) {
        val itemJson = serializeLine(entry, includeWords = false)
        val sep = if (count > 0) "," else ""
        val chunk = sep + itemJson
        val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size
        if (usedBytes + chunkBytes > budget) break
        sb.append(chunk)
        usedBytes += chunkBytes
        count++
    }
    sb.append(suffix)
    return if (count == 0) buildEmptyLyricsJson(mediaId) else sb.toString()
}

private fun buildEmptyLyricsJson(mediaId: String): String =
    "{\"mediaId\":\"${escapeJsonString(mediaId)}\",\"synced\":false,\"lines\":[]}"

private fun serializeSyncedEntries(
    mediaId: String,
    entries: List<LyricsEntry>,
    includeWords: Boolean,
): String = buildString(entries.size * 48 + 64) {
    append("{\"mediaId\":\"")
    append(escapeJsonString(mediaId))
    append("\",\"synced\":true,\"lines\":[")
    entries.forEachIndexed { idx, entry ->
        if (idx > 0) append(',')
        append(serializeLine(entry, includeWords))
    }
    append("]}")
}

private fun serializeLine(entry: LyricsEntry, includeWords: Boolean): String = buildString(64) {
    append("{\"t\":")
    append(entry.time.coerceAtLeast(0L))
    append(",\"text\":\"")
    append(escapeJsonString(entry.text))
    append('"')
    val words = entry.words
    if (includeWords && !words.isNullOrEmpty()) {
        append(",\"words\":[")
        words.forEachIndexed { idx, word ->
            if (idx > 0) append(',')
            append("{\"t\":")
            append((word.startTime * 1000.0).roundToLong().coerceAtLeast(0L))
            append(",\"e\":")
            append((word.endTime * 1000.0).roundToLong().coerceAtLeast(0L))
            append(",\"w\":\"")
            append(escapeJsonString(word.text))
            append("\"}")
        }
        append(']')
    }
    append('}')
}

internal fun escapeJsonString(raw: String): String = buildString(raw.length + 8) {
    for (ch in raw) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) {
                append("\\u")
                append(ch.code.toString(16).padStart(4, '0'))
            } else {
                append(ch)
            }
        }
    }
}
