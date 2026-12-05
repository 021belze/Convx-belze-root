/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.player

/**
 * Resolves whether bottom playback controls should stay visible while browsing
 * the Continue Playing queue:
 * - Non-scrollable short queues always keep controls visible.
 * - Reaching the absolute top of the queue restores controls.
 * - Scrolling down hides controls, and scrolling up in the middle keeps them
 *   hidden until the list reaches the top again.
 */
internal fun resolveQueueControlsVisible(
    currentlyVisible: Boolean,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    userScrollDeltaY: Float,
): Boolean {
    if (!canScrollForward && !canScrollBackward) return true
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) return true
    if (userScrollDeltaY < -1f) return false
    return currentlyVisible
}
