/*
 * Copyright 2026, compose-miuix-ui contributors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Ported from the reference app's DampedDragAnimation with Convx extensions:
 * - snapValue() for external pager sync.
 * - settleToValue() + immediate parallel deflate on finger release so the pill
 *   never stalls or double-presses when landing on another tab.
 */
package com.convx.music.ui.component.backdrop.catalog.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import com.convx.music.ui.utils.FluidMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.TimeSource

/**
 * Keeps the logical tab position, pressed morphology, and normalized drag velocity in sync.
 * Callers translate the dimensionless [value] into pixels for their own layout.
 */
class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val canDrag: (Offset) -> Boolean = { true },
    val velocityDampingRatio: Float = 0.5f,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(velocityDampingRatio, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val pressScaleXSpec = spring(0.6f, 250f, 0.001f)
    private val pressScaleYSpec = spring(0.7f, 250f, 0.001f)
    private val deflateScaleSpec = FluidMotion.settle(0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private var pressJob: Job? = null
    private var releaseJob: Job? = null
    private var settleJob: Job? = null
    private val velocityTracker = VelocityTracker()
    private val startMark = TimeSource.Monotonic.markNow()

    private fun nowMillis(): Long = startMark.elapsedNow().inWholeMilliseconds

    val value: Float get() = valueAnimation.value
    val progress: Float
        get() = (value - valueRange.start) /
            (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { change, dragAmount ->
            val isInside = canDrag(change.position)
            val wasInside = canDrag(change.previousPosition)
            if (isInside && wasInside) {
                onDrag(size, dragAmount)
            }
        }
    }

    fun press() {
        releaseJob?.cancel()
        pressJob?.cancel()
        velocityTracker.resetTracking()
        pressJob = animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, pressScaleXSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, pressScaleYSpec) }
        }
    }

    /**
     * Immediately deflates the pressed morphology and velocity in parallel (FluidMotion Rule 3:
     * finger-up settles right away without waiting 400ms for position convergence).
     */
    fun release() {
        releaseJob?.cancel()
        pressJob?.cancel()
        releaseJob = animationScope.launch {
            launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, deflateScaleSpec) }
            launch { scaleYAnimation.animateTo(initialScale, deflateScaleSpec) }
        }
    }

    /**
     * Drag path: the finger owns the position, so the event snaps state synchronously.
     */
    fun updateValue(value: Float) {
        val coerced = if (value.isFinite()) value.coerceIn(valueRange) else valueAnimation.value
        animationScope.launch {
            valueAnimation.snapTo(coerced)
            snapVelocity()
        }
    }

    /**
     * Drag-release path: glides smoothly to [value] while deflating in parallel, without
     * calling [press] a second time.
     */
    fun settleToValue(value: Float) {
        settleJob?.cancel()
        val coerced = if (value.isFinite()) value.coerceIn(valueRange) else valueAnimation.value
        settleJob = animationScope.launch {
            valueAnimation.animateTo(coerced, valueAnimationSpec)
        }
        release()
    }

    /**
     * Tap path: single-flight. Velocity decay runs in parallel instead of blocking [release],
     * and deflate starts as soon as the puck approaches the target slot so tap and drag-release
     * feel equally crisp.
     */
    fun animateToValue(value: Float) {
        settleJob?.cancel()
        settleJob = animationScope.launch {
            mutatorMutex.mutate {
                var released = false
                try {
                    press()
                    val target = if (value.isFinite()) value.coerceIn(valueRange) else valueAnimation.value
                    val moveJob = launch {
                        valueAnimation.animateTo(target, valueAnimationSpec)
                    }
                    if (velocityAnimation.value != 0f) {
                        launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                    }
                    withTimeoutOrNull(140) {
                        snapshotFlow { valueAnimation.value }
                            .first { abs(it - target) < 0.08f }
                    }
                    release()
                    released = true
                    moveJob.join()
                } finally {
                    if (!released &&
                        (pressProgressAnimation.value != 0f ||
                            scaleXAnimation.value != initialScale ||
                            scaleYAnimation.value != initialScale)
                    ) {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { scaleXAnimation.animateTo(initialScale, deflateScaleSpec) }
                        launch { scaleYAnimation.animateTo(initialScale, deflateScaleSpec) }
                    }
                }
            }
        }
    }

    /** Convx pager extension; pointer drag behavior remains identical to the reference app. */
    suspend fun snapValue(value: Float) {
        valueAnimation.snapTo(if (value.isFinite()) value.coerceIn(valueRange) else valueAnimation.value)
    }

    private suspend fun snapVelocity() {
        velocityTracker.addPosition(nowMillis(), Offset(valueAnimation.value, 0f))
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-6f)
        val raw = velocityTracker.calculateVelocity().x / span
        velocityAnimation.snapTo(if (raw.isFinite()) raw else 0f)
    }
}
