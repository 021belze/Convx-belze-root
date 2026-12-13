/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import com.convx.music.constants.IosOverscrollKey
import com.convx.music.utils.rememberPreference
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Exponential decay friction tuned to glide longer and more smoothly than Android's
 * default `SplineBasedDecay` while handing leftover edge velocity cleanly to
 * `IosOverscrollEffect` / `heroPullZoom`.
 */
internal const val SmoothIosFlingFrictionMultiplier = 0.72f
internal const val SmoothIosFlingVelocityThresholdPxPerSec = 30f

internal fun resolveSmoothFlingFriction(iosOverscrollEnabled: Boolean): Float =
    if (iosOverscrollEnabled) SmoothIosFlingFrictionMultiplier else 1.0f

/**
 * Matches Compose's `DefaultScrollMotionDurationScale` so system Developer Options /
 * Accessibility animator duration scale (`0.5x` or `0x`) never distorts scroll fling physics.
 */
private object SmoothScrollMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

private class SmoothDecayFlingBehavior(
    private val flingDecay: DecayAnimationSpec<Float>,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) <= 1f) return initialVelocity
        return withContext(SmoothScrollMotionDurationScale) {
            var velocityLeft = initialVelocity
            var lastValue = 0f
            AnimationState(
                initialValue = 0f,
                initialVelocity = initialVelocity,
            ).animateDecay(flingDecay) {
                val delta = value - lastValue
                val consumed = scrollBy(delta)
                lastValue = value
                velocityLeft = this.velocity
                // Stop immediately upon reaching an edge so the remaining velocity
                // flows seamlessly into the overscroll / hero bounce spring.
                if (abs(delta - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
            velocityLeft
        }
    }
}

/**
 * Returns an iOS-matched exponential-decay [FlingBehavior] when [IosOverscrollKey] is
 * enabled, or falls back to Compose's standard [ScrollableDefaults.flingBehavior] when off.
 */
@Composable
fun rememberSmoothFlingBehavior(): FlingBehavior {
    val (iosOverscroll) = rememberPreference(IosOverscrollKey, defaultValue = true)
    return if (iosOverscroll) {
        remember {
            SmoothDecayFlingBehavior(
                flingDecay = exponentialDecay(
                    frictionMultiplier = SmoothIosFlingFrictionMultiplier,
                    absVelocityThreshold = SmoothIosFlingVelocityThresholdPxPerSec,
                ),
            )
        }
    } else {
        ScrollableDefaults.flingBehavior()
    }
}
