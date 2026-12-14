/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState

import kotlin.math.abs

/**
 * Pure snap target resolver for horizontal song grids:
 * - Strong negative velocity (|v| >= [velocityThresholdPx]) snaps backward to [lowerBound].
 * - Strong positive velocity (|v| >= [velocityThresholdPx]) snaps forward to [upperBound].
 * - Slow/gentle drag release (|v| < [velocityThresholdPx]) snaps cleanly to whichever column
 *   is nearer instead of misfiring on tiny finger-lift velocity tremor or stopping half-cut.
 */
internal fun resolveSnapTargetOffset(
    velocity: Float,
    lowerBound: Float,
    upperBound: Float,
    velocityThresholdPx: Float = 800f,
): Float {
    val hasLower = lowerBound.isFinite()
    val hasUpper = upperBound.isFinite()
    if (!hasLower && !hasUpper) return 0f
    if (!hasLower) return upperBound
    if (!hasUpper) return lowerBound
    return when {
        velocity <= -velocityThresholdPx -> lowerBound
        velocity >= velocityThresholdPx -> upperBound
        else -> if (abs(lowerBound) <= abs(upperBound)) lowerBound else upperBound
    }
}

@ExperimentalFoundationApi
fun SnapLayoutInfoProvider(
    lazyGridState: LazyGridState,
    velocityThresholdPx: Float = 800f,
    positionInLayout: (layoutSize: Float, itemSize: Float) -> Float = { _, _ -> 0f },
): SnapLayoutInfoProvider = object : SnapLayoutInfoProvider {
    private val layoutInfo: LazyGridLayoutInfo
        get() = lazyGridState.layoutInfo

    override fun calculateApproachOffset(velocity: Float, decayOffset: Float): Float = 0f

    override fun calculateSnapOffset(velocity: Float): Float {
        val bounds = calculateSnappingOffsetBounds()
        return resolveSnapTargetOffset(
            velocity = velocity,
            lowerBound = bounds.start,
            upperBound = bounds.endInclusive,
            velocityThresholdPx = velocityThresholdPx,
        )
    }

    fun calculateSnappingOffsetBounds(): ClosedFloatingPointRange<Float> {
        var lowerBoundOffset = Float.NEGATIVE_INFINITY
        var upperBoundOffset = Float.POSITIVE_INFINITY

        layoutInfo.visibleItemsInfo.forEach { item ->
            val offset = calculateDistanceToDesiredSnapPosition(layoutInfo, item, positionInLayout)

            if (offset <= 0 && offset > lowerBoundOffset) {
                lowerBoundOffset = offset
            }

            if (offset >= 0 && offset < upperBoundOffset) {
                upperBoundOffset = offset
            }
        }

        return lowerBoundOffset.rangeTo(upperBoundOffset)
    }
}

fun calculateDistanceToDesiredSnapPosition(
    layoutInfo: LazyGridLayoutInfo,
    item: LazyGridItemInfo,
    positionInLayout: (layoutSize: Float, itemSize: Float) -> Float,
): Float {
    val containerSize =
        layoutInfo.singleAxisViewportSize - layoutInfo.beforeContentPadding - layoutInfo.afterContentPadding

    val desiredDistance = positionInLayout(containerSize.toFloat(), item.size.width.toFloat())
    val itemCurrentPosition = item.offset.x.toFloat()

    return itemCurrentPosition - desiredDistance
}

private val LazyGridLayoutInfo.singleAxisViewportSize: Int
    get() = if (orientation == Orientation.Vertical) viewportSize.height else viewportSize.width
