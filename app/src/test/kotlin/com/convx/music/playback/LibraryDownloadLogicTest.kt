package com.convx.music.playback

import androidx.media3.exoplayer.offline.Download
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDownloadLogicTest {

    @Test
    fun `empty collection returns STOPPED with zero counts`() {
        val summary = summarizeCollectionDownloadStates(
            tracks = emptyList(),
            downloadStates = emptyMap(),
        )
        assertEquals(0, summary.downloadableCount)
        assertEquals(0, summary.completedCount)
        assertEquals(0L, summary.totalBytesDownloaded)
        assertEquals(Download.STATE_STOPPED, summary.aggregateState)
        assertFalse(summary.hasDownloadable)
        assertFalse(summary.hasCompleted)
    }

    @Test
    fun `local-only collection ignores all tracks and hides download capability`() {
        val tracks = listOf(
            DownloadTrackInfo(id = "local_flagged", isLocal = true),
            DownloadTrackInfo(id = "content://media/external/audio/media/42", isLocal = false),
            DownloadTrackInfo(id = "file:///storage/emulated/0/Music/a.flac", isLocal = false),
            DownloadTrackInfo(id = "/sdcard/Music/b.mp3", isLocal = false),
        )
        val summary = summarizeCollectionDownloadStates(
            tracks = tracks,
            downloadStates = mapOf("local_flagged" to DownloadStateSnapshot(Download.STATE_FAILED)),
        )
        assertEquals(0, summary.downloadableCount)
        assertFalse(summary.hasDownloadable)
        assertEquals(Download.STATE_STOPPED, summary.aggregateState)
    }

    @Test
    fun `mixed local and completed online tracks reaches COMPLETED and sums bytes`() {
        val tracks = listOf(
            DownloadTrackInfo(id = "content://media/external/audio/media/7", isLocal = true),
            DownloadTrackInfo(id = "yt_1", isLocal = false),
            DownloadTrackInfo(id = "yt_2", isLocal = false),
        )
        val states = mapOf(
            "yt_1" to DownloadStateSnapshot(Download.STATE_COMPLETED, bytesDownloaded = 3_500_000L),
            "yt_2" to DownloadStateSnapshot(Download.STATE_COMPLETED, bytesDownloaded = 4_250_000L),
        )
        val summary = summarizeCollectionDownloadStates(tracks, states)

        assertEquals(2, summary.downloadableCount)
        assertEquals(2, summary.completedCount)
        assertEquals(7_750_000L, summary.totalBytesDownloaded)
        assertEquals(Download.STATE_COMPLETED, summary.aggregateState)
        assertTrue(summary.isAllCompleted)
        assertTrue(summary.hasCompleted)
        assertFalse(summary.hasRemaining)
    }

    @Test
    fun `partial download exposes both remaining and completed flags`() {
        val tracks = listOf(
            DownloadTrackInfo(id = "yt_1"),
            DownloadTrackInfo(id = "yt_2"),
            DownloadTrackInfo(id = "yt_3"),
        )
        val states = mapOf(
            "yt_1" to DownloadStateSnapshot(Download.STATE_COMPLETED, bytesDownloaded = 2_000_000L),
        )
        val summary = summarizeCollectionDownloadStates(tracks, states)

        assertEquals(Download.STATE_STOPPED, summary.aggregateState)
        assertTrue(summary.hasCompleted)
        assertTrue(summary.hasRemaining)
        assertFalse(summary.isAllCompleted)
        assertEquals(2_000_000L, summary.totalBytesDownloaded)
    }

    @Test
    fun `partial active download alongside completed and failed stays DOWNLOADING`() {
        val tracks = listOf(
            DownloadTrackInfo(id = "yt_1"),
            DownloadTrackInfo(id = "yt_2"),
            DownloadTrackInfo(id = "yt_3"),
        )
        val states = mapOf(
            "yt_1" to DownloadStateSnapshot(Download.STATE_COMPLETED, bytesDownloaded = 1_000L),
            "yt_2" to DownloadStateSnapshot(Download.STATE_DOWNLOADING),
            "yt_3" to DownloadStateSnapshot(Download.STATE_FAILED),
        )
        val summary = summarizeCollectionDownloadStates(tracks, states)

        assertEquals(Download.STATE_DOWNLOADING, summary.aggregateState)
        assertTrue(summary.hasCompleted)
        assertTrue(summary.hasActive)
        assertTrue(summary.hasFailed)
        assertTrue(summary.hasRemaining)
    }

    @Test
    fun `restarting download counts as active`() {
        val summary = summarizeCollectionDownloadStates(
            tracks = listOf(DownloadTrackInfo("yt_1")),
            downloadStates = mapOf("yt_1" to DownloadStateSnapshot(Download.STATE_RESTARTING)),
        )
        assertEquals(Download.STATE_DOWNLOADING, summary.aggregateState)
        assertTrue(summary.hasActive)
    }

    @Test
    fun `failed track without active downloads aggregates to STATE_FAILED`() {
        val summary = summarizeCollectionDownloadStates(
            tracks = listOf(DownloadTrackInfo("yt_1"), DownloadTrackInfo("yt_2")),
            downloadStates = mapOf(
                "yt_1" to DownloadStateSnapshot(Download.STATE_COMPLETED, bytesDownloaded = 500L),
                "yt_2" to DownloadStateSnapshot(Download.STATE_FAILED),
            ),
        )
        assertEquals(Download.STATE_FAILED, summary.aggregateState)
        assertTrue(summary.hasCompleted)
        assertTrue(summary.hasFailed)
        assertTrue(summary.hasRemaining)
    }

    @Test
    fun `startup DB reconciliation cleans orphans, restores completed, and protects active downloads`() {
        val reconciliation = computeDownloadDbReconciliation(
            roomDownloadedIds = setOf("ghost_removed", "failed_track", "in_flight_queued", "already_synced"),
            downloadStates = mapOf(
                "failed_track" to Download.STATE_FAILED,
                "in_flight_queued" to Download.STATE_QUEUED,
                "in_flight_active" to Download.STATE_DOWNLOADING,
                "already_synced" to Download.STATE_COMPLETED,
                "missing_from_room" to Download.STATE_COMPLETED,
            ),
        )

        assertEquals(listOf("failed_track", "ghost_removed"), reconciliation.idsToClearInDb)
        assertEquals(listOf("missing_from_room"), reconciliation.idsToMarkDownloadedInDb)
    }

    @Test
    fun `isLocalSongId detects device URIs and paths accurately`() {
        assertTrue(isLocalSongId("content://media/external/audio/media/1"))
        assertTrue(isLocalSongId("file:///storage/emulated/0/song.mp3"))
        assertTrue(isLocalSongId("/storage/emulated/0/song.mp3"))
        assertFalse(isLocalSongId("dQw4w9WgXcQ"))
    }

    @Test
    fun `summarizeGlobalDownloadStates counts active and failed even with zero completed`() {
        val empty = summarizeGlobalDownloadStates(emptyList())
        assertEquals(0, empty.activeCount)
        assertEquals(0, empty.failedCount)
        assertEquals(0, empty.completedCount)
        assertFalse(empty.hasActivity)

        val activeOnly = summarizeGlobalDownloadStates(
            listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)
        )
        assertEquals(3, activeOnly.activeCount)
        assertEquals(0, activeOnly.failedCount)
        assertEquals(0, activeOnly.completedCount)
        assertTrue(activeOnly.hasActivity)

        val mixed = summarizeGlobalDownloadStates(
            listOf(Download.STATE_COMPLETED, Download.STATE_FAILED, Download.STATE_DOWNLOADING)
        )
        assertEquals(1, mixed.activeCount)
        assertEquals(1, mixed.failedCount)
        assertEquals(1, mixed.completedCount)
        assertTrue(mixed.hasActivity)
    }

    @Test
    fun `filterRemovableCacheIds protects active and crossfade tracks and counts skipped`() {
        val (removable, skipped) = com.convx.music.viewmodels.filterRemovableCacheIds(
            candidateIds = listOf("song_active", "song_crossfade", "song_idle_1", "song_idle_2"),
            protectedMediaIds = setOf("song_crossfade"),
            activeMediaId = "song_active",
        )
        assertEquals(listOf("song_idle_1", "song_idle_2"), removable)
        assertEquals(2, skipped)
    }
}
