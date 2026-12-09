/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.ui.input.nestedscroll.NestedScrollSource

internal enum class LyricsScrollAction {
    NONE,
    INITIAL,
    SEEK,
    FOLLOW,
    SNAP_BACK,
}

internal object LyricsScrollPolicy {
    fun shouldPauseAutoScroll(source: NestedScrollSource): Boolean =
        source == NestedScrollSource.UserInput

    fun shouldUpdatePreviewTime(
        source: NestedScrollSource,
        isSelectionModeActive: Boolean,
    ): Boolean = source == NestedScrollSource.UserInput && !isSelectionModeActive

    fun decideAutoScrollAction(
        isSynced: Boolean,
        isAutoScrollEnabled: Boolean,
        isDragged: Boolean,
        scrollLyrics: Boolean,
        lastPreviewTime: Long,
        currentLineIndex: Int,
        previousLineIndex: Int,
        initialScrollDone: Boolean,
        shouldScrollToFirstLine: Boolean,
        isSeeking: Boolean,
        pendingSnapBack: Boolean,
    ): LyricsScrollAction {
        if (!isSynced || !isAutoScrollEnabled || isDragged) return LyricsScrollAction.NONE
        if ((currentLineIndex == 0 && shouldScrollToFirstLine) || !initialScrollDone) {
            return LyricsScrollAction.INITIAL
        }
        if (currentLineIndex == -1) return LyricsScrollAction.NONE
        if (isSeeking) return LyricsScrollAction.SEEK
        if (pendingSnapBack && scrollLyrics && lastPreviewTime == 0L) {
            return LyricsScrollAction.SNAP_BACK
        }
        if (scrollLyrics && currentLineIndex != previousLineIndex) {
            return LyricsScrollAction.FOLLOW
        }
        return LyricsScrollAction.NONE
    }
}
