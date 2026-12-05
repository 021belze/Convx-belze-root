/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.utils

import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Rect
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared Fluid Motion system (piloted on NavBar + MiniPlayer, reusable across UI).
 *
 * Four core rules:
 * 1. **Centre never overshoots, only the body/extent does** — icons and labels travel on [Travel]
 *    while the pill silhouette breathes on [BodySoft] / [BodyMedium] / [WidthPop].
 * 2. **One end-time across concurrent clocks** — fixed-duration spring easings ([SpringEasing],
 *    [CriticalEasing]) keep container bounds, fades, and shared elements landing on the exact same frame.
 * 3. **Finger-up settles immediately** — release/deflate starts on the release frame in parallel
 *    with position glide ([SettleStiffness], [SettleDamping]), never queued behind velocity decay.
 * 4. **Read per-frame motion in the draw phase** (`graphicsLayer {}`), avoiding recomposition churn.
 */
object FluidMotion {

    /** Centre travel curve: critically damped, zero overshoot. */
    val Travel: Easing = CriticalEasing()

    /** Subtle body breathing (~4% overshoot) — e.g. collapsing pills and compact surfaces. */
    val BodySoft: Easing = SpringEasing(zeta = 0.72f)

    /** Balanced body breathing (~6% overshoot) — e.g. expanding pills and floating cards. */
    val BodyMedium: Easing = SpringEasing(zeta = 0.68f)

    /** Gentle surface height settle (~3% overshoot). */
    val SurfaceExpand: Easing = SpringEasing(zeta = 0.74f)

    /** Tight horizontal width settle on expand (<0.4% overshoot, prevents outer-edge bounce). */
    val SurfaceWidthPop: Easing = SpringEasing(zeta = 0.88f)

    /** Crisp horizontal width settle on collapse (~5% overshoot). */
    val WidthSettle: Easing = SpringEasing(zeta = 0.70f, omegaT = 8.4f)

    /** Controlled horizontal width pop on expand (~2% overshoot, <= 2dp per side). */
    val WidthPop: Easing = SpringEasing(zeta = 0.78f, omegaT = 8.4f)

    const val SettleDamping = 0.85f
    const val SettleStiffness = 420f

    /** Responsive deflate spring when releasing a pressed pill/selector back into its slot. */
    fun <T> settle(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SettleDamping,
        stiffness = SettleStiffness,
        visibilityThreshold = visibilityThreshold,
    )

    /** Builds a 2-axis staggered [Rect] spec where X and Y run on independent delays/curves. */
    fun stagger(x: AxisCurve, y: AxisCurve): AxisStaggerSpec = AxisStaggerSpec(x, y)

    /** Convenience builder for surfaces whose centre rides [Travel] while extent breathes. */
    fun surface(
        durationMs: Int,
        sizeSpring: Easing,
        widthSpring: Easing = sizeSpring,
    ): AxisStaggerSpec = AxisStaggerSpec(
        x = AxisCurve(0, durationMs, Travel, sizeEasing = widthSpring),
        y = AxisCurve(0, durationMs, Travel, sizeEasing = sizeSpring),
    )
}

/**
 * Underdamped spring step response mapped onto a fixed-duration [Easing] (`[0, 1] -> [0, 1]`).
 * Linearly removes the `< 0.6%` tail residual at `t = 1` so `transform(1f) == 1f` exactly.
 */
class SpringEasing(private val zeta: Float, private val omegaT: Float = 7.8f) : Easing {
    private val root = sqrt(1f - zeta * zeta)
    private val end = raw(1f)

    private fun raw(t: Float): Float {
        val wd = omegaT * root * t
        return 1f - exp(-zeta * omegaT * t) * (cos(wd) + zeta / root * sin(wd))
    }

    override fun transform(fraction: Float): Float =
        if (fraction >= 1f) 1f else raw(fraction) + (1f - end) * fraction
}

/**
 * Critically damped spring step response on the same fixed-duration frame as [SpringEasing]:
 * front-loaded launch, smooth asymptotic landing, zero overshoot.
 */
class CriticalEasing(private val omegaT: Float = 7.8f) : Easing {
    private val end = raw(1f)

    private fun raw(t: Float): Float {
        val wt = omegaT * t
        return 1f - (1f + wt) * exp(-wt)
    }

    override fun transform(fraction: Float): Float =
        if (fraction >= 1f) 1f else raw(fraction) + (1f - end) * fraction
}

/**
 * Single axis of a staggered bounds animation: [easing] drives the centre, [sizeEasing] drives the extent.
 */
class AxisCurve(
    val delayMs: Int,
    val durationMs: Int,
    val easing: Easing,
    val sizeEasing: Easing = easing,
) {
    val endMs: Int get() = delayMs + durationMs

    private fun fraction(playMs: Float) = ((playMs - delayMs) / durationMs).coerceIn(0f, 1f)

    fun progress(playMs: Float): Float = easing.transform(fraction(playMs))

    fun sizeProgress(playMs: Float): Float = sizeEasing.transform(fraction(playMs))

    fun edges(playMs: Float, fromStart: Float, fromEnd: Float, toStart: Float, toEnd: Float): Pair<Float, Float> {
        val p = progress(playMs)
        val sp = sizeProgress(playMs)
        val fromSize = fromEnd - fromStart
        val size = fromSize + ((toEnd - toStart) - fromSize) * sp
        val startAnchored = kotlin.math.abs(fromStart - toStart) <= 1.5f
        val endAnchored = kotlin.math.abs(fromEnd - toEnd) <= 1.5f
        return when {
            startAnchored && !endAnchored -> {
                val start = fromStart + (toStart - fromStart) * p
                start to (start + size)
            }
            endAnchored && !startAnchored -> {
                val end = fromEnd + (toEnd - fromEnd) * p
                (end - size) to end
            }
            else -> {
                val fromCenter = (fromStart + fromEnd) / 2f
                val center = fromCenter + ((toStart + toEnd) / 2f - fromCenter) * p
                val half = size / 2f
                (center - half) to (center + half)
            }
        }
    }
}

/**
 * Two-axis [Rect] animation specification whose horizontal and vertical edges run on independent
 * delays, durations, and curves.
 */
class AxisStaggerSpec(
    private val x: AxisCurve,
    private val y: AxisCurve,
) : FiniteAnimationSpec<Rect> {

    override fun <V : AnimationVector> vectorize(
        converter: TwoWayConverter<Rect, V>,
    ): VectorizedFiniteAnimationSpec<V> = Vectorized(x, y)

    val durationMs: Int get() = maxOf(x.endMs, y.endMs)

    fun rectAt(playMs: Float, from: Rect, to: Rect): Rect {
        val (l, r) = x.edges(playMs, from.left, from.right, to.left, to.right)
        val (t, b) = y.edges(playMs, from.top, from.bottom, to.top, to.bottom)
        return Rect(l, t, r, b)
    }

    @Suppress("UNCHECKED_CAST")
    private class Vectorized<V : AnimationVector>(
        private val x: AxisCurve,
        private val y: AxisCurve,
    ) : VectorizedFiniteAnimationSpec<V> {

        override fun getValueFromNanos(
            playTimeNanos: Long,
            initialValue: V,
            targetValue: V,
            initialVelocity: V,
        ): V {
            val from = initialValue as AnimationVector4D
            val to = targetValue as AnimationVector4D
            val ms = playTimeNanos / 1_000_000f
            val (l, r) = x.edges(ms, from.v1, from.v3, to.v1, to.v3)
            val (t, b) = y.edges(ms, from.v2, from.v4, to.v2, to.v4)
            return AnimationVector4D(l, t, r, b) as V
        }

        override fun getVelocityFromNanos(
            playTimeNanos: Long,
            initialValue: V,
            targetValue: V,
            initialVelocity: V,
        ): V {
            val window = 2_000_000L
            val before = getValueFromNanos((playTimeNanos - window).coerceAtLeast(0L), initialValue, targetValue, initialVelocity) as AnimationVector4D
            val after = getValueFromNanos(playTimeNanos + window, initialValue, targetValue, initialVelocity) as AnimationVector4D
            val perSecond = 1_000_000_000f / (playTimeNanos + window - (playTimeNanos - window).coerceAtLeast(0L))
            return AnimationVector4D(
                (after.v1 - before.v1) * perSecond,
                (after.v2 - before.v2) * perSecond,
                (after.v3 - before.v3) * perSecond,
                (after.v4 - before.v4) * perSecond,
            ) as V
        }

        override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
            maxOf(x.endMs, y.endMs) * 1_000_000L
    }
}
