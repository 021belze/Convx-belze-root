/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component.floatingtabbar

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.convx.music.ui.component.shapes.shadowShape
import com.convx.music.ui.player.PlayerMorph
import com.convx.music.ui.utils.FluidMotion

internal typealias SpringEasing = com.convx.music.ui.utils.SpringEasing
internal typealias CriticalEasing = com.convx.music.ui.utils.CriticalEasing
internal typealias AxisCurve = com.convx.music.ui.utils.AxisCurve
internal typealias AxisStaggerSpec = com.convx.music.ui.utils.AxisStaggerSpec

/**
 * NavBar & MiniPlayer motion profile, delegated to [FluidMotion] as the app's pilot consumer.
 */
internal object BarMotion {
    const val CollapseYDelayMs = 67

    val CollapseSpring: Easing = FluidMotion.BodySoft
    val ExpandSpring: Easing = FluidMotion.BodyMedium

    val BarSurfaceCollapseSpring: Easing = FluidMotion.Travel
    val BarSurfaceExpandSpring: Easing = FluidMotion.SurfaceExpand
    val BarSurfaceExpandWidthSpring: Easing = FluidMotion.SurfaceWidthPop

    val AccessoryCollapseXSpring: Easing = FluidMotion.WidthSettle
    val AccessoryExpandXSpring: Easing = FluidMotion.WidthPop

    val Travel: Easing = FluidMotion.Travel

    val CollapseAccessory = FluidMotion.stagger(
        x = AxisCurve(0, 560, Travel, sizeEasing = AccessoryCollapseXSpring),
        y = AxisCurve(CollapseYDelayMs, 560, Travel, sizeEasing = CollapseSpring),
    )

    val ExpandAccessory = FluidMotion.stagger(
        y = AxisCurve(0, 470, Travel, sizeEasing = ExpandSpring),
        x = AxisCurve(33, 450, Travel, sizeEasing = AccessoryExpandXSpring),
    )

    fun surface(durationMs: Int, sizeSpring: Easing, widthSpring: Easing = sizeSpring): AxisStaggerSpec =
        FluidMotion.surface(durationMs, sizeSpring, widthSpring)
}

internal const val CollapseMorphMs = 560
internal const val ExpandMorphMs = 470

@OptIn(ExperimentalSharedTransitionApi::class)
internal data class BarBoundsTransforms(
    val bar: BoundsTransform,
    val item: BoundsTransform,
) {
    companion object {
        val Collapse = BarBoundsTransforms(
            bar = BoundsTransform { _, _ ->
                FluidMotion.stagger(
                    x = AxisCurve(0, CollapseMorphMs, BarMotion.Travel, sizeEasing = BarMotion.BarSurfaceCollapseSpring),
                    y = AxisCurve(BarMotion.CollapseYDelayMs, CollapseMorphMs, BarMotion.Travel, sizeEasing = BarMotion.BarSurfaceCollapseSpring),
                )
            },
            item = BoundsTransform { _, _ ->
                FluidMotion.stagger(
                    x = AxisCurve(0, CollapseMorphMs, BarMotion.Travel),
                    y = AxisCurve(BarMotion.CollapseYDelayMs, CollapseMorphMs, BarMotion.Travel),
                )
            },
        )
        val Expand = BarBoundsTransforms(
            bar = BoundsTransform { _, _ ->
                BarMotion.surface(ExpandMorphMs, BarMotion.BarSurfaceExpandSpring, BarMotion.BarSurfaceExpandWidthSpring)
            },
            item = BoundsTransform { _, _ ->
                tween(ExpandMorphMs, easing = BarMotion.Travel)
            },
        )
    }
}

internal val LocalBarBoundsTransforms = staticCompositionLocalOf { BarBoundsTransforms.Collapse }

internal const val LandingEchoShare = 0.55f

internal fun Modifier.landingEcho(): Modifier = this.graphicsLayer {
    translationY = PlayerMorph.landingDipPx() * LandingEchoShare
}

internal fun Modifier.pillShadow(
    shape: Shape,
    elevation: Dp,
): Modifier = this.graphicsLayer {
    shadowElevation = elevation.toPx() * PlayerMorph.pillShadow.value
    this.shape = shape.shadowShape
    clip = false
}

internal fun Modifier.clipWhilePressed(
    glow: InteractiveHighlight,
    shape: Shape,
): Modifier = this.graphicsLayer {
    this.shape = shape
    clip = glow.pressProgress > 0f
}
