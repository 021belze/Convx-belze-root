/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.utils.FluidMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The long-press actions, as an overlay rather than a bottom sheet.
 *
 * Same [MenuState] and therefore the same call sites: every `menuState.show { … }` in the
 * app goes through here or through [BottomSheetMenu] depending on one preference, and
 * neither the menus themselves nor the ~30 places that open them know which is in use.
 *
 * Uses Loopin's calibrated two-spring width-leads-height liquid bloom on open/close,
 * touch-biased horizontal origin via [MenuAnchor], subtle iOS 27 [InteractiveHighlight],
 * and natural top-handle / top-of-list swipe-down-to-dismiss like [BottomSheetPage].
 */
@Composable
fun OverlayMenu(
    state: MenuState,
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    backdropCaptureAllowed: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val maxHeight = (configuration.screenHeightDp - if (isLandscape) 16 else 32).dp
    val maxWidth = if (isLandscape) 740.dp else MenuMaxWidth
    val glassConfig = LocalGlassEffectConfig.current
    val useGlass = isGlassAllowed() &&
        backdropCaptureAllowed &&
        glassConfig.style != GlassStyle.TRANSPARENT &&
        glassConfig.isEnabledFor(GlassComponent.NAV_BAR)
    val isLightPopup = if (useGlass && glassConfig.surfaceTintColor.isSpecified) {
        glassConfig.surfaceTintColor.luminance() > 0.5f
    } else {
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    }
    val popupPalette = GlassPopupSurfaceDefaults.palette(isLightPopup)
    val cardShape = ContinuousRoundedRectangle(if (isLandscape) 24.dp else 28.dp)
    val fallbackOriginY = if (isLandscape) 0.5f else 0.94f

    val liftStartPx = with(density) { 28.dp.toPx() }
    val dropExtraPx = with(density) { 48.dp.toPx() }
    val maxSwipeThresholdPx = with(density) { 140.dp.toPx() }
    val minFlingVelocityPx = with(density) { 900.dp.toPx() }

    val scaleXAnim = remember { Animatable(0.78f) }
    val scaleYAnim = remember { Animatable(0.62f) }
    val liftYAnim = remember { Animatable(liftStartPx) }
    val alphaAnim = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    var shown by remember { mutableStateOf(false) }
    var dismissedBySwipe by remember { mutableStateOf(false) }
    var dragTargetY by remember { mutableFloatStateOf(0f) }
    var preFlingHandled by remember { mutableStateOf(false) }
    var touchAnchor by remember { mutableStateOf(Offset.Unspecified) }
    var panelOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }

    val highlight = remember(scope) {
        InteractiveHighlight(
            animationScope = scope,
            radiusScale = 0.6f,
            sheenAlpha = 0.05f,
            spotAlpha = 0.16f,
            releasePulse = false,
        )
    }

    fun dismiss() {
        focusManager.clearFocus()
        state.isVisible = false
    }

    fun updateDragOffset(nextY: Float) {
        val clamped = nextY.coerceAtLeast(0f)
        dragTargetY = clamped
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            dragOffsetY.snapTo(clamped)
        }
    }

    fun finishSwipe(velocityYPx: Float) {
        if (!state.isVisible) return
        val currentDrag = maxOf(dragTargetY, dragOffsetY.value)
        val shouldDismiss = shouldDismissPopupBySwipe(
            dragOffsetPx = currentDrag,
            velocityYPx = velocityYPx,
            panelHeightPx = panelSize.height.toFloat(),
            maxThresholdPx = maxSwipeThresholdPx,
            minFlingVelocityPx = minFlingVelocityPx,
        )
        if (shouldDismiss) {
            dismissedBySwipe = true
            dismiss()
        } else if (currentDrag > 0f) {
            dragTargetY = 0f
            scope.launch {
                dragOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
                )
            }
        }
    }

    LaunchedEffect(state.isVisible) {
        if (state.isVisible) {
            val wasHidden = !shown
            dismissedBySwipe = false
            preFlingHandled = false
            dragTargetY = 0f
            touchAnchor = MenuAnchor.lastDown
            shown = true
            if (wasHidden) {
                scaleXAnim.snapTo(0.78f)
                scaleYAnim.snapTo(0.62f)
                liftYAnim.snapTo(liftStartPx)
                alphaAnim.snapTo(0f)
                dragOffsetY.snapTo(0f)
            }
            coroutineScope {
                launch {
                    alphaAnim.animateTo(1f, tween(durationMillis = 100))
                }
                launch {
                    scaleXAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 580f),
                    )
                }
                launch {
                    scaleYAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                    )
                }
                launch {
                    liftYAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                    )
                }
                if (!wasHidden) {
                    launch {
                        dragOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
                        )
                    }
                }
            }
        } else if (shown) {
            val swipeExit = dismissedBySwipe
            coroutineScope {
                if (swipeExit) {
                    val targetDropPx = panelSize.height.toFloat().coerceAtLeast(300f) + dropExtraPx
                    launch {
                        dragOffsetY.animateTo(
                            targetValue = targetDropPx,
                            animationSpec = tween(durationMillis = 180, easing = FluidMotion.Travel),
                        )
                    }
                    launch {
                        alphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 160),
                        )
                    }
                } else {
                    launch {
                        scaleXAnim.animateTo(
                            targetValue = 0.78f,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 820f),
                        )
                    }
                    launch {
                        scaleYAnim.animateTo(
                            targetValue = 0.62f,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 820f),
                        )
                    }
                    launch {
                        liftYAnim.animateTo(
                            targetValue = liftStartPx,
                            animationSpec = spring(dampingRatio = 1f, stiffness = 820f),
                        )
                    }
                    launch {
                        alphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 130, delayMillis = 20),
                        )
                    }
                }
            }
            dragTargetY = 0f
            dragOffsetY.snapTo(0f)
            dismissedBySwipe = false
            preFlingHandled = false
            shown = false
        }
    }

    if (!shown && !state.isVisible) return

    val swipeNestedScroll = remember(state, scope, maxSwipeThresholdPx, minFlingVelocityPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val current = dragTargetY
                if (current > 0f && available.y < 0f) {
                    val next = (current + available.y).coerceAtLeast(0f)
                    val consumedY = next - current
                    updateDragOffset(next)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    preFlingHandled = false
                    updateDragOffset(dragTargetY + available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragTargetY > 0f) {
                    preFlingHandled = true
                    finishSwipe(available.y)
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!preFlingHandled && dragTargetY > 0f && state.isVisible && !dismissedBySwipe) {
                    finishSwipe(0f)
                }
                preFlingHandled = false
                return Velocity.Zero
            }
        }
    }

    val scrimBaseAlpha = if (isLightPopup) 0.30f else ScrimAlpha

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val mult = computeSwipeDismissScrimMultiplier(
                    dragOffsetPx = dragOffsetY.value,
                    panelHeightPx = panelSize.height.toFloat(),
                )
                drawRect(
                    Color.Black.copy(
                        alpha = scrimBaseAlpha * alphaAnim.value.coerceIn(0f, 1f) * mult,
                    )
                )
            }
            // No ripple and no indication: the scrim is a dismiss target, not a
            // button, and a ripple spreading across the whole window on every
            // outside tap looks like a bug.
            .then(
                if (state.isVisible) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = ::dismiss,
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
    ) {
        if (state.isVisible) {
            BackHandler(onBack = ::dismiss)
        }

        ProvideGlassPopupTheme(isLight = isLightPopup) {
            CompositionLocalProvider(
                LocalGlassPopupSurface provides true,
                LocalGlassPopupIsLight provides isLightPopup,
                LocalDialogDarkGlass provides !isLightPopup,
                LocalContentColor provides popupPalette.contentColor,
            ) {
                Column(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .imePadding()
                        .padding(
                            horizontal = if (isLandscape) 16.dp else 12.dp,
                            vertical = if (isLandscape) 6.dp else 12.dp,
                        )
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                panelOriginInWindow = coords.positionInWindow()
                            }
                        }
                        .onSizeChanged { panelSize = it }
                        .graphicsLayer {
                            transformOrigin = resolveMenuTransformOrigin(
                                touchX = touchAnchor.x,
                                touchY = touchAnchor.y,
                                hasTouch = touchAnchor.isSpecified,
                                panelLeft = panelOriginInWindow.x,
                                panelTop = panelOriginInWindow.y,
                                panelWidth = panelSize.width.toFloat(),
                                panelHeight = panelSize.height.toFloat(),
                                fallbackX = 0.5f,
                                fallbackY = fallbackOriginY,
                                horizontalBias = 0.45f,
                            )
                            scaleX = scaleXAnim.value.coerceAtLeast(0.01f)
                            scaleY = scaleYAnim.value.coerceAtLeast(0.01f)
                            translationY = liftYAnim.value + dragOffsetY.value
                            alpha = alphaAnim.value.coerceIn(0f, 1f)
                        }
                        .widthIn(max = maxWidth)
                        .heightIn(max = maxHeight)
                        .fillMaxWidth()
                        .glassPopupSurface(
                            shape = cardShape,
                            useGlass = useGlass,
                            glassConfig = glassConfig,
                            isLight = isLightPopup,
                        )
                        .then(if (!isLightPopup) highlight.modifier else Modifier)
                        .then(if (!isLightPopup) highlight.gestureModifier else Modifier)
                        .nestedScroll(swipeNestedScroll)
                        // Non-tap-stealing vertical drag on non-scrollable header / top areas:
                        // lets the user pull down directly on the song header while preserving
                        // all taps (Like/Share buttons) and inner LazyColumn scrolling.
                        .pointerInput(state, maxSwipeThresholdPx, minFlingVelocityPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val velocityTracker = VelocityTracker()
                                var totalX = 0f
                                var totalY = 0f
                                var dragging = false
                                velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (change.changedToUpIgnoreConsumed()) {
                                            break
                                        }
                                        if (change.isConsumed && !dragging) {
                                            break
                                        }
                                        val delta = change.positionChange()
                                        totalX += delta.x
                                        totalY += delta.y
                                        if (!dragging) {
                                            if (totalY > viewConfiguration.touchSlop && totalY > abs(totalX)) {
                                                dragging = true
                                            } else if (abs(totalX) > viewConfiguration.touchSlop) {
                                                break
                                            }
                                        }
                                        if (dragging) {
                                            change.consume()
                                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, totalY))
                                            updateDragOffset(dragTargetY + delta.y)
                                        }
                                    }
                                } finally {
                                    if (dragging) {
                                        val velocityY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                                        finishSwipe(velocityY)
                                    }
                                }
                            }
                        }
                        // Swallows taps so a press on the menu itself does not reach the
                        // scrim's dismiss handler underneath.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    // Slim capsule drag handle matching ConvxBottomSheetDefaults (Rincian Lagu)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(state, maxSwipeThresholdPx, minFlingVelocityPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val velocityTracker = VelocityTracker()
                                    var totalY = 0f
                                    var dragging = false
                                    velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.changedToUpIgnoreConsumed()) break
                                            val delta = change.positionChange()
                                            totalY += delta.y
                                            if (!dragging && totalY > viewConfiguration.touchSlop * 0.5f) {
                                                dragging = true
                                            }
                                            if (dragging) {
                                                change.consume()
                                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, totalY))
                                                updateDragOffset(dragTargetY + delta.y)
                                            }
                                        }
                                    } finally {
                                        if (dragging) {
                                            val velocityY = runCatching { velocityTracker.calculateVelocity().y }.getOrDefault(0f)
                                            finishSwipe(velocityY)
                                        }
                                    }
                                }
                            }
                            .padding(top = 8.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(popupPalette.contentColor.copy(alpha = 0.28f)),
                        )
                    }

                    // Deliberately NOT verticalScroll: the menus put a LazyColumn inside this
                    // Column, and a lazy list measured inside a scrolling parent gets an
                    // infinite height constraint and throws.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (isLandscape) 14.dp else 16.dp,
                                end = if (isLandscape) 14.dp else 16.dp,
                                top = if (isLandscape) 2.dp else 4.dp,
                                bottom = if (isLandscape) 8.dp else 12.dp,
                            ),
                        content = { state.content(this) },
                    )
                }
            }
        }
    }
}

/** Heavy enough that the list behind reads as dismissed, light enough to keep context. */
private const val ScrimAlpha = 0.55f

/** Beyond this the action rows stretch into a very wide, hard-to-scan line on a tablet. */
private val MenuMaxWidth = 560.dp
