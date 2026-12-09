package com.convx.music.ui.component

import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsScrollPolicyTest {

    @Test
    fun sideEffectScrollNeverPausesAutoScrollOrUpdatesPreviewTime() {
        assertFalse(LyricsScrollPolicy.shouldPauseAutoScroll(NestedScrollSource.SideEffect))
        assertFalse(
            LyricsScrollPolicy.shouldUpdatePreviewTime(
                source = NestedScrollSource.SideEffect,
                isSelectionModeActive = false,
            )
        )
    }

    @Test
    fun userInputPausesAutoScrollAndUpdatesPreviewTimeUnlessSelecting() {
        assertTrue(LyricsScrollPolicy.shouldPauseAutoScroll(NestedScrollSource.UserInput))
        assertTrue(
            LyricsScrollPolicy.shouldUpdatePreviewTime(
                source = NestedScrollSource.UserInput,
                isSelectionModeActive = false,
            )
        )
        assertFalse(
            LyricsScrollPolicy.shouldUpdatePreviewTime(
                source = NestedScrollSource.UserInput,
                isSelectionModeActive = true,
            )
        )
    }

    @Test
    fun dragBlocksAutoScrollAndSnapBackCentersSameLineAfterPreviewExpires() {
        // Active user drag must always suppress auto-scroll.
        assertEquals(
            LyricsScrollAction.NONE,
            LyricsScrollPolicy.decideAutoScrollAction(
                isSynced = true,
                isAutoScrollEnabled = true,
                isDragged = true,
                scrollLyrics = true,
                lastPreviewTime = 0L,
                currentLineIndex = 5,
                previousLineIndex = 4,
                initialScrollDone = true,
                shouldScrollToFirstLine = true,
                isSeeking = false,
                pendingSnapBack = true,
            )
        )

        // After preview timeout expires, snap back even when currentLineIndex == previousLineIndex.
        assertEquals(
            LyricsScrollAction.SNAP_BACK,
            LyricsScrollPolicy.decideAutoScrollAction(
                isSynced = true,
                isAutoScrollEnabled = true,
                isDragged = false,
                scrollLyrics = true,
                lastPreviewTime = 0L,
                currentLineIndex = 5,
                previousLineIndex = 5,
                initialScrollDone = true,
                shouldScrollToFirstLine = true,
                isSeeking = false,
                pendingSnapBack = true,
            )
        )
    }

    @Test
    fun initialSeekAndFollowTransitionsAreSelectedInPriorityOrder() {
        assertEquals(
            LyricsScrollAction.INITIAL,
            LyricsScrollPolicy.decideAutoScrollAction(
                isSynced = true,
                isAutoScrollEnabled = true,
                isDragged = false,
                scrollLyrics = true,
                lastPreviewTime = 0L,
                currentLineIndex = 0,
                previousLineIndex = -1,
                initialScrollDone = false,
                shouldScrollToFirstLine = true,
                isSeeking = false,
                pendingSnapBack = false,
            )
        )

        assertEquals(
            LyricsScrollAction.SEEK,
            LyricsScrollPolicy.decideAutoScrollAction(
                isSynced = true,
                isAutoScrollEnabled = true,
                isDragged = false,
                scrollLyrics = true,
                lastPreviewTime = 0L,
                currentLineIndex = 12,
                previousLineIndex = 12,
                initialScrollDone = true,
                shouldScrollToFirstLine = true,
                isSeeking = true,
                pendingSnapBack = false,
            )
        )

        assertEquals(
            LyricsScrollAction.FOLLOW,
            LyricsScrollPolicy.decideAutoScrollAction(
                isSynced = true,
                isAutoScrollEnabled = true,
                isDragged = false,
                scrollLyrics = true,
                lastPreviewTime = 0L,
                currentLineIndex = 8,
                previousLineIndex = 7,
                initialScrollDone = true,
                shouldScrollToFirstLine = true,
                isSeeking = false,
                pendingSnapBack = false,
            )
        )
    }
}
