/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback.queues

import androidx.media3.common.MediaItem
import com.convx.music.extensions.metadata
import com.convx.music.models.MediaMetadata

interface Queue {
    val preloadItem: MediaMetadata?

    suspend fun getInitialStatus(): Status

    fun hasNextPage(): Boolean

    suspend fun nextPage(): List<MediaItem>

    data class Status(
        val title: String?,
        val items: List<MediaItem>,
        val mediaItemIndex: Int,
        val position: Long = 0L,
    ) {
        fun filterExplicit(enabled: Boolean = true): Status {
            if (!enabled) return this
            val (kept, adjustedIndex) = filterPreservingIndex(items, mediaItemIndex) {
                it.metadata?.explicit == true
            }
            return copy(items = kept, mediaItemIndex = adjustedIndex)
        }

        fun filterVideoSongs(disableVideos: Boolean = false): Status {
            if (!disableVideos) return this
            val (kept, adjustedIndex) = filterPreservingIndex(items, mediaItemIndex) {
                it.metadata?.isVideoSong == true
            }
            return copy(items = kept, mediaItemIndex = adjustedIndex)
        }
    }
}

internal fun <T> filterPreservingIndex(
    items: List<T>,
    currentIndex: Int,
    shouldRemove: (T) -> Boolean,
): Pair<List<T>, Int> {
    val kept = ArrayList<T>(items.size)
    var adjustedIndex = currentIndex
    items.forEachIndexed { idx, item ->
        if (shouldRemove(item)) {
            if (idx < currentIndex) adjustedIndex--
        } else {
            kept.add(item)
        }
    }
    val clampedIndex = if (kept.isEmpty()) 0 else adjustedIndex.coerceIn(0, kept.lastIndex)
    return kept to clampedIndex
}

fun List<MediaItem>.filterExplicit(enabled: Boolean = true) =
    if (enabled) {
        filterNot {
            it.metadata?.explicit == true
        }
    } else {
        this
    }

fun List<MediaItem>.filterVideoSongs(disableVideos: Boolean = false) =
    if (disableVideos) {
        filterNot { it.metadata?.isVideoSong == true }
    } else {
        this
    }
