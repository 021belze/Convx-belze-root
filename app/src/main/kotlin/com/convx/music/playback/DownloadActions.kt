/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.Song
import com.convx.music.models.MediaMetadata

/*
 * One place that decides which songs a bulk download action actually touches.
 *
 * Every screen used to inline `songs.forEach { sendAddDownload(...) }` and
 * `songs.forEach { sendRemoveDownload(...) }` over the whole list, with no regard for what
 * state each download was already in. Two user-visible bugs fell out of that, and because
 * the loop was copy-pasted into sixteen files both bugs existed sixteen times:
 *
 * - Tapping the "Downloading" row to cancel removed *every* download in the list,
 *   including the ones that had already finished, deleting files the user had waited for.
 * - Tapping download again after a network drop re-queued the whole list, because
 *   `DownloadManager.addDownload` moves even a COMPLETED download back to QUEUED, so the
 *   already-downloaded songs were fetched a second time.
 *
 * The filtering predicates below are pure and unit-tested; the send* wrappers are the thin
 * Android-facing shell around them.
 */

/** What a bulk download action needs to know about one song. */
data class DownloadTarget(
    val id: String,
    val title: String,
)

/**
 * Whether [state] means a download should be (re)queued.
 *
 * `null` is a song we have never downloaded. FAILED and STOPPED are the retry cases — a
 * network drop leaves downloads there, and re-queuing them is the entire point of tapping
 * download again. COMPLETED is skipped so a retry does not refetch finished songs;
 * QUEUED/DOWNLOADING/RESTARTING are skipped because the work is already scheduled.
 */
fun shouldQueueDownload(state: Int?): Boolean = when (state) {
    null, Download.STATE_FAILED, Download.STATE_STOPPED -> true
    else -> false
}

/**
 * Whether [state] means a *cancel* should remove this download.
 *
 * COMPLETED is deliberately excluded: cancelling in-flight work must never delete files
 * that already finished. Deleting a finished download is a separate, explicit action —
 * see [removeDownloads].
 */
fun shouldCancelDownload(state: Int?): Boolean = when (state) {
    Download.STATE_QUEUED,
    Download.STATE_DOWNLOADING,
    Download.STATE_FAILED,
    Download.STATE_STOPPED,
    Download.STATE_RESTARTING,
    -> true

    else -> false
}

/** Returns true if [songId] points to an on-device file URI or path rather than a remote stream ID. */
fun isLocalSongId(songId: String): Boolean =
    songId.startsWith("content://") || songId.startsWith("file://") || songId.startsWith("/")

/** Pure track identity for testing collection download aggregation without Room entities. */
data class DownloadTrackInfo(
    val id: String,
    val isLocal: Boolean = false,
)

/** Pure snapshot of a single download entry for aggregation tests. */
data class DownloadStateSnapshot(
    val state: Int,
    val bytesDownloaded: Long = 0L,
)

/** Aggregated download progress and capabilities across a playlist, album, or selection. */
data class DownloadCollectionSummary(
    val downloadableCount: Int,
    val completedCount: Int,
    val activeCount: Int,
    val failedCount: Int,
    val totalBytesDownloaded: Long,
    val aggregateState: Int,
) {
    val hasDownloadable: Boolean get() = downloadableCount > 0
    val hasCompleted: Boolean get() = completedCount > 0
    val isAllCompleted: Boolean get() = downloadableCount > 0 && completedCount == downloadableCount
    val hasActive: Boolean get() = activeCount > 0
    val hasFailed: Boolean get() = failedCount > 0
    val hasRemaining: Boolean get() = downloadableCount > completedCount + activeCount
}

/** Diff between Room `isDownloaded = 1` rows and Media3 `DownloadManager` states. */
data class DownloadDbReconciliation(
    val idsToClearInDb: List<String>,
    val idsToMarkDownloadedInDb: List<String>,
)

/** Global download banner statistics across all Media3 downloads (independent of Room `isDownloaded = 1`). */
data class GlobalDownloadBannerStats(
    val activeCount: Int,
    val failedCount: Int,
    val completedCount: Int,
) {
    val hasActivity: Boolean get() = activeCount > 0 || failedCount > 0
}

/** Pure global download counter for the Downloaded screen status pill and JVM unit tests. */
fun summarizeGlobalDownloadStates(downloadStates: Collection<Int>): GlobalDownloadBannerStats {
    var active = 0
    var failed = 0
    var completed = 0
    for (state in downloadStates) {
        when (state) {
            Download.STATE_QUEUED,
            Download.STATE_DOWNLOADING,
            Download.STATE_RESTARTING,
            -> active++
            Download.STATE_FAILED -> failed++
            Download.STATE_COMPLETED -> completed++
        }
    }
    return GlobalDownloadBannerStats(
        activeCount = active,
        failedCount = failed,
        completedCount = completed,
    )
}

/** Media3-facing overload of [summarizeGlobalDownloadStates]. */
@UnstableApi
fun summarizeGlobalDownloads(downloads: Collection<Download>): GlobalDownloadBannerStats =
    summarizeGlobalDownloadStates(downloads.map { it.state })

internal fun computeAggregateDownloadState(
    downloadableCount: Int,
    completedCount: Int,
    activeCount: Int,
    failedCount: Int,
): Int = when {
    downloadableCount <= 0 -> Download.STATE_STOPPED
    completedCount == downloadableCount -> Download.STATE_COMPLETED
    activeCount > 0 -> Download.STATE_DOWNLOADING
    failedCount > 0 -> Download.STATE_FAILED
    else -> Download.STATE_STOPPED
}

/** Pure aggregation over [tracks] and [downloadStates], ignoring local tracks. */
fun summarizeCollectionDownloadStates(
    tracks: List<DownloadTrackInfo>,
    downloadStates: Map<String, DownloadStateSnapshot>,
): DownloadCollectionSummary {
    var downloadableCount = 0
    var completedCount = 0
    var activeCount = 0
    var failedCount = 0
    var totalBytes = 0L
    for (track in tracks) {
        if (track.isLocal || isLocalSongId(track.id)) continue
        downloadableCount++
        val dl = downloadStates[track.id] ?: continue
        when (dl.state) {
            Download.STATE_COMPLETED -> {
                completedCount++
                totalBytes += dl.bytesDownloaded.coerceAtLeast(0L)
            }
            Download.STATE_QUEUED,
            Download.STATE_DOWNLOADING,
            Download.STATE_RESTARTING,
            -> activeCount++
            Download.STATE_FAILED -> failedCount++
        }
    }
    return DownloadCollectionSummary(
        downloadableCount = downloadableCount,
        completedCount = completedCount,
        activeCount = activeCount,
        failedCount = failedCount,
        totalBytesDownloaded = totalBytes,
        aggregateState = computeAggregateDownloadState(
            downloadableCount = downloadableCount,
            completedCount = completedCount,
            activeCount = activeCount,
            failedCount = failedCount,
        ),
    )
}

/** Computes startup DB reconciliation while protecting active queued/downloading tracks. */
fun computeDownloadDbReconciliation(
    roomDownloadedIds: Set<String>,
    downloadStates: Map<String, Int>,
): DownloadDbReconciliation {
    val completedInManager = HashSet<String>()
    val protectedInManager = HashSet<String>()
    downloadStates.forEach { (id, state) ->
        when (state) {
            Download.STATE_COMPLETED -> {
                completedInManager.add(id)
                protectedInManager.add(id)
            }
            Download.STATE_QUEUED,
            Download.STATE_DOWNLOADING,
            Download.STATE_RESTARTING,
            -> protectedInManager.add(id)
        }
    }
    return DownloadDbReconciliation(
        idsToClearInDb = (roomDownloadedIds - protectedInManager).sorted(),
        idsToMarkDownloadedInDb = (completedInManager - roomDownloadedIds).sorted(),
    )
}

@UnstableApi
private inline fun <T> summarizeDownloads(
    items: List<T>,
    downloads: Map<String, Download>,
    idOf: (T) -> String,
    isLocalOf: (T) -> Boolean,
): DownloadCollectionSummary {
    var downloadableCount = 0
    var completedCount = 0
    var activeCount = 0
    var failedCount = 0
    var totalBytes = 0L
    for (item in items) {
        val id = idOf(item)
        if (isLocalOf(item) || isLocalSongId(id)) continue
        downloadableCount++
        val dl = downloads[id] ?: continue
        when (dl.state) {
            Download.STATE_COMPLETED -> {
                completedCount++
                totalBytes += dl.bytesDownloaded.coerceAtLeast(0L)
            }
            Download.STATE_QUEUED,
            Download.STATE_DOWNLOADING,
            Download.STATE_RESTARTING,
            -> activeCount++
            Download.STATE_FAILED -> failedCount++
        }
    }
    return DownloadCollectionSummary(
        downloadableCount = downloadableCount,
        completedCount = completedCount,
        activeCount = activeCount,
        failedCount = failedCount,
        totalBytesDownloaded = totalBytes,
        aggregateState = computeAggregateDownloadState(
            downloadableCount = downloadableCount,
            completedCount = completedCount,
            activeCount = activeCount,
            failedCount = failedCount,
        ),
    )
}

/** Computes a [DownloadCollectionSummary] directly from Room [Song] rows and Media3 [Download] map. */
@UnstableApi
fun summarizeCollectionDownloads(
    songs: List<Song>,
    downloads: Map<String, Download>,
): DownloadCollectionSummary = summarizeDownloads(
    items = songs,
    downloads = downloads,
    idOf = { it.id },
    isLocalOf = { it.song.isLocal },
)

/** Computes a [DownloadCollectionSummary] from queue/search [MediaMetadata] rows and Media3 [Download] map. */
@JvmName("summarizeMediaMetadataDownloads")
@UnstableApi
fun summarizeCollectionDownloads(
    tracks: List<MediaMetadata>,
    downloads: Map<String, Download>,
): DownloadCollectionSummary = summarizeDownloads(
    items = tracks,
    downloads = downloads,
    idOf = { it.id },
    isLocalOf = { false },
)

/** Shorthand returning the unified aggregate download state for [songs]. */
@UnstableApi
fun computeCollectionDownloadState(
    songs: List<Song>,
    downloads: Map<String, Download>,
): Int = summarizeCollectionDownloads(songs, downloads).aggregateState

/** Queue [songs] for download, skipping any that are already downloaded or in flight. */
@UnstableApi
fun downloadSongs(
    context: Context,
    songs: List<DownloadTarget>,
    downloads: Map<String, Download>,
) {
    songs.forEach { song ->
        if (isLocalSongId(song.id)) return@forEach
        if (!shouldQueueDownload(downloads[song.id]?.state)) return@forEach
        DownloadService.sendAddDownload(
            context,
            ExoDownloadService::class.java,
            DownloadRequest
                .Builder(song.id, song.id.toUri())
                .setCustomCacheKey(song.id)
                .setData(song.title.toByteArray())
                .build(),
            false,
        )
    }
}

/** Queue a single song, skipping it if it is already downloaded or in flight. */
@UnstableApi
fun downloadSong(
    context: Context,
    id: String,
    title: String,
    downloads: Map<String, Download>,
) = downloadSongs(context, listOf(DownloadTarget(id, title)), downloads)

/**
 * Stop pending and in-flight downloads for [ids]. Songs that already finished downloading
 * are left on disk.
 */
@UnstableApi
fun cancelDownloads(
    context: Context,
    ids: List<String>,
    downloads: Map<String, Download>,
) {
    ids.forEach { id ->
        if (!shouldCancelDownload(downloads[id]?.state)) return@forEach
        DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, id, false)
    }
}

/**
 * Delete downloads for [ids] whatever state they are in.
 *
 * This is the explicit "remove download" action, reached from a confirmation dialog. Do
 * not call it to cancel an in-progress download — use [cancelDownloads].
 */
@UnstableApi
fun removeDownloads(
    context: Context,
    ids: List<String>,
) {
    ids.forEach { id ->
        DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, id, false)
    }
}

/**
 * Removes downloads from ExoPlayer's [DownloadService] and immediately clears stale
 * `isDownloaded` / `dateDownload` flags in [database] (protecting against orphaned Room rows).
 */
@UnstableApi
fun removeDownloadsAndClearDb(
    context: Context,
    ids: List<String>,
    database: MusicDatabase,
) {
    if (ids.isEmpty()) return
    removeDownloads(context, ids)
    database.query {
        clearDownloadedInfo(ids)
    }
}
