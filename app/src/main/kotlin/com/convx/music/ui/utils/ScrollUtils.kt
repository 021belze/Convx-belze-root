/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import kotlin.math.abs

internal const val ScrollDirectionHysteresisPx = 28

/**
 * Determines whether a lazy list/grid is scrolling up while filtering out micro-jitter
 * smaller than [hysteresisPx] within the same item index, preventing `HideOnScrollFAB`
 * and similar chrome from flickering mid-scroll.
 */
internal fun computeIsScrollingUpWithHysteresis(
    previousIndex: Int,
    previousOffset: Int,
    currentIndex: Int,
    currentOffset: Int,
    lastScrollingUp: Boolean,
    hysteresisPx: Int = ScrollDirectionHysteresisPx,
): Boolean = when {
    currentIndex != previousIndex -> previousIndex > currentIndex
    abs(currentOffset - previousOffset) >= hysteresisPx -> previousOffset > currentOffset
    else -> lastScrollingUp
}

@Composable
fun LazyListState.isScrollingUp(): Boolean {
    return remember(this) {
        var previousIndex = firstVisibleItemIndex
        var previousScrollOffset = firstVisibleItemScrollOffset
        var lastScrollingUp = true
        derivedStateOf {
            val idx = firstVisibleItemIndex
            val off = firstVisibleItemScrollOffset
            val updated = computeIsScrollingUpWithHysteresis(
                previousIndex = previousIndex,
                previousOffset = previousScrollOffset,
                currentIndex = idx,
                currentOffset = off,
                lastScrollingUp = lastScrollingUp,
            )
            if (idx != previousIndex || abs(off - previousScrollOffset) >= ScrollDirectionHysteresisPx) {
                previousIndex = idx
                previousScrollOffset = off
                lastScrollingUp = updated
            }
            lastScrollingUp
        }
    }.value
}

@Composable
fun LazyGridState.isScrollingUp(): Boolean {
    return remember(this) {
        var previousIndex = firstVisibleItemIndex
        var previousScrollOffset = firstVisibleItemScrollOffset
        var lastScrollingUp = true
        derivedStateOf {
            val idx = firstVisibleItemIndex
            val off = firstVisibleItemScrollOffset
            val updated = computeIsScrollingUpWithHysteresis(
                previousIndex = previousIndex,
                previousOffset = previousScrollOffset,
                currentIndex = idx,
                currentOffset = off,
                lastScrollingUp = lastScrollingUp,
            )
            if (idx != previousIndex || abs(off - previousScrollOffset) >= ScrollDirectionHysteresisPx) {
                previousIndex = idx
                previousScrollOffset = off
                lastScrollingUp = updated
            }
            lastScrollingUp
        }
    }.value
}

@Composable
fun ScrollState.isScrollingUp(): Boolean {
    return remember(this) {
        var previousScrollOffset = value
        var lastScrollingUp = true
        derivedStateOf {
            val off = value
            if (abs(off - previousScrollOffset) >= ScrollDirectionHysteresisPx) {
                lastScrollingUp = previousScrollOffset > off
                previousScrollOffset = off
            }
            lastScrollingUp
        }
    }.value
}
