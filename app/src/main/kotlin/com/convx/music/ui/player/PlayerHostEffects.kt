/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.player

import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.convx.music.ui.component.BottomSheetState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** Wires this sheet's drag and landing into the shared container morph; skipped for the DIY preview copy. */
@Composable
fun PlayerMorphHostEffects(state: BottomSheetState, isPreviewOnly: Boolean = false) {
    val landingScope = rememberCoroutineScope()
    val landingDensity = LocalDensity.current
    DisposableEffect(state, isPreviewOnly) {
        if (isPreviewOnly) return@DisposableEffect onDispose {}
        PlayerMorph.progressProvider = { state.progress }
        PlayerMorph.onDragStart = { fromMini -> state.onDragStart(fromMini) }
        PlayerMorph.onDragDelta = { state.dispatchRawDelta(it) }
        PlayerMorph.onDragEnd = { state.performFling(it, null) }
        PlayerMorph.onDragCancel = { state.performFling(0f, null) }
        state.onCollapseArmed = { armed ->
            if (armed && PlayerMorph.sharedLayersReady) {
                landingGeneration++
                PlayerMorph.landingActive = true
            } else if (!armed) {
                PlayerMorph.landingActive = false
            }
        }
        state.onCollapseLanded = { velocityDp ->
            landingScope.launch(start = CoroutineStart.UNDISPATCHED) {
                playPillLanding(velocityDp, state, landingDensity)
            }
        }
        onDispose {
            PlayerMorph.progressProvider = { 0f }
            PlayerMorph.onDragStart = {}
            PlayerMorph.onDragDelta = {}
            PlayerMorph.onDragEnd = {}
            PlayerMorph.onDragCancel = {}
            state.onCollapseLanded = null
            state.onCollapseArmed = null
            PlayerMorph.landingActive = false
        }
    }
}

internal suspend fun playPillLanding(
    sheetVelocityDp: Float,
    state: BottomSheetState,
    density: Density,
) {
    val generation = landingGeneration
    val pill = miniPlayerContainerRect
    val rangeDp = (state.expandedBound - state.collapsedBound).value
    val progressVelocity = if (rangeDp > 0f) sheetVelocityDp / rangeDp else 0f
    if (pill == null || !PlayerMorph.landingActive || progressVelocity >= 0f) {
        if (landingGeneration == generation) PlayerMorph.landingActive = false
        return
    }
    val fullHeightPx = with(density) { state.expandedBound.toPx() }
    PlayerMorph.landingTravelPx = pill.center.y - fullHeightPx / 2f
    PlayerMorph.landingMaxDipPx = with(density) { LANDING_MAX_DIP.toPx() }
    try {
        PlayerMorph.landing.snapTo(0f)
        PlayerMorph.landing.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = LANDING_DAMPING,
                stiffness = LANDING_STIFFNESS,
            ),
            initialVelocity = progressVelocity,
        )
    } finally {
        if (landingGeneration == generation) PlayerMorph.landingActive = false
    }
}

internal var landingGeneration = 0

private const val LANDING_DAMPING = 0.72f
private const val LANDING_STIFFNESS = 260f
private val LANDING_MAX_DIP = 10.dp
