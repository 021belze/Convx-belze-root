/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Tracks the last window-space touch-down coordinate from [com.convx.music.MainActivity]
 * so popups and [OverlayMenu] can bias their opening origin toward the triggering finger
 * without modifying ~30+ call sites.
 */
object MenuAnchor {
    @Volatile
    var lastDown: Offset = Offset.Unspecified
}

/**
 * Computes a touch-biased [TransformOrigin] for [OverlayMenu] that leans gently toward the
 * triggering finger on the X axis while locking Y to [fallbackY] so a wide bottom-anchored
 * glass sheet never distorts off-edge.
 */
internal fun resolveMenuTransformOrigin(
    touchX: Float,
    touchY: Float,
    hasTouch: Boolean,
    panelLeft: Float,
    panelTop: Float,
    panelWidth: Float,
    panelHeight: Float,
    fallbackX: Float,
    fallbackY: Float,
    horizontalBias: Float = 0.45f,
): TransformOrigin {
    if (!hasTouch || panelWidth <= 0f || panelHeight <= 0f) {
        return TransformOrigin(fallbackX, fallbackY)
    }
    val rawX = ((touchX - panelLeft) / panelWidth).coerceIn(0f, 1f)
    val biasedX = (fallbackX + (rawX - fallbackX) * horizontalBias).coerceIn(0.22f, 0.78f)
    return TransformOrigin(biasedX, fallbackY)
}

/**
 * Pure swipe-down dismiss rule for [OverlayMenu], matching BottomSheet feel:
 * dismisses once dragged past min(25% panel height, [maxThresholdPx]) OR flicked
 * downward at >= [minFlingVelocityPx] while dragged > 0px.
 */
internal fun shouldDismissPopupBySwipe(
    dragOffsetPx: Float,
    velocityYPx: Float,
    panelHeightPx: Float,
    maxThresholdPx: Float,
    minFlingVelocityPx: Float,
): Boolean {
    if (dragOffsetPx <= 0f) return false
    if (velocityYPx <= -minFlingVelocityPx) return false
    val distThreshold = if (panelHeightPx > 0f) {
        minOf(panelHeightPx * 0.25f, maxThresholdPx)
    } else {
        maxThresholdPx
    }
    return dragOffsetPx >= distThreshold || velocityYPx >= minFlingVelocityPx
}

/**
 * Progressive backdrop scrim multiplier while [OverlayMenu] is dragged downward.
 */
internal fun computeSwipeDismissScrimMultiplier(
    dragOffsetPx: Float,
    panelHeightPx: Float,
): Float {
    if (dragOffsetPx <= 0f || panelHeightPx <= 0f) return 1f
    val progress = (dragOffsetPx / panelHeightPx).coerceIn(0f, 1f)
    return (1f - progress * 0.65f).coerceIn(0.35f, 1f)
}
