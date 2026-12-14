/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.convx.music.ui.component.backdrop.backdrops.layerBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberBackdrop
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.component.backdrop.drawBackdrop
import com.convx.music.ui.component.backdrop.effects.blur
import com.convx.music.ui.component.backdrop.effects.lens
import com.convx.music.ui.component.backdrop.highlight.Highlight
import com.convx.music.ui.component.backdrop.isRenderEffectSupported
import com.convx.music.ui.component.backdrop.shadow.InnerShadow
import com.convx.music.ui.component.backdrop.shadow.Shadow
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * iOS 26/27-style elongated capsule toggle switch.
 *
 * Keeps zero [LayerBackdrop] / zero [RenderEffect] allocations at idle so settings screens
 * with many switches stay within the Galaxy M34 frame budget (~0.1ms/frame), while delivering
 * tap + horizontal drag with spring settlement, velocity-driven jello squash-and-stretch, and
 * a translucent liquid-glass pill treatment while pressed.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    // Nullable, and it has to stay that way down the whole chain: null means "this
    // switch is a read-out, the row around it owns the click". Wrapping a null in a
    // non-null lambda still installs a touch handler, which eats the touch and calls
    // nothing — the switch looks live and does nothing when tapped.
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val glassConfig = LocalGlassEffectConfig.current
    val useGlass = glassConfig.globalEnabled && isGlassAllowed()
    val isLightTheme = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val trackColors = GlassSwitchTokens.resolveTrackColors(
        isLightTheme = isLightTheme,
        enabled = enabled,
    )

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val maxTravelPx = with(density) { GlassSwitchTokens.MaxTravel.toPx() }
    val thumbPaddingPx = with(density) { GlassSwitchTokens.ThumbPadding.toPx() }

    val capsuleShape = RoundedCornerShape(percent = 50)
    val coroutineScope = rememberCoroutineScope()
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)

    val fractionAnim = remember { Animatable(if (checked) 1f else 0f) }
    val pressAnim = remember { Animatable(0f) }
    val jelloVelocityAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableFloatStateOf(0f) }
    var settleNonce by remember { mutableIntStateOf(0) }
    var lastReleaseWasDrag by remember { mutableStateOf(false) }
    var lastReleaseWasAborted by remember { mutableStateOf(false) }
    var hasComposedOnce by remember { mutableStateOf(false) }
    var activePressJob by remember { mutableStateOf<Job?>(null) }
    var activeDragSnapJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(checked, settleNonce, isDragging) {
        if (!hasComposedOnce) {
            hasComposedOnce = true
            fractionAnim.snapTo(if (checked) 1f else 0f)
            return@LaunchedEffect
        }
        if (isDragging != 0f) return@LaunchedEffect

        val target = if (checked) 1f else 0f
        val fromDrag = lastReleaseWasDrag
        val fromAbort = lastReleaseWasAborted
        lastReleaseWasDrag = false
        lastReleaseWasAborted = false
        activePressJob?.cancel()
        activePressJob = null
        activeDragSnapJob?.cancel()
        activeDragSnapJob = null

        if (fromAbort) {
            coroutineScope {
                launch {
                    fractionAnim.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
                    )
                }
                launch {
                    jelloVelocityAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                    )
                }
                launch {
                    pressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                    )
                }
            }
            return@LaunchedEffect
        }

        if (fromDrag) {
            // Drag release: let jello velocity decay naturally with underdamped spring
            // while thumb settles with a subtle liquid bounce, then gently deflate.
            coroutineScope {
                launch {
                    fractionAnim.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 440f),
                    )
                }
                launch {
                    jelloVelocityAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.48f, stiffness = 300f),
                    )
                }
                launch {
                    delay(55L)
                    pressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.58f, stiffness = 360f),
                    )
                }
            }
        } else if (abs(target - fractionAnim.value) > 0.01f) {
            // Tap (either directly on the switch OR on the enclosing Settings row):
            // lift into translucent liquid glass first, glide with underdamped bounce +
            // velocity jello stretch, hold the elevated window (~135ms like Convx 2.0.4
            // LiquidToggle / DampedDragAnimation), then settle softly back down.
            val direction = if (target > fractionAnim.value) 1f else -1f
            coroutineScope {
                val liftJob = launch {
                    pressAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 620f),
                    )
                }
                launch {
                    jelloVelocityAnim.snapTo(direction * 1150f)
                    jelloVelocityAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.46f, stiffness = 300f),
                    )
                }
                launch {
                    fractionAnim.animateTo(
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.52f, stiffness = 420f),
                    )
                }
                delay(135L)
                liftJob.cancel()
                pressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 360f),
                )
            }
        } else {
            // Always finish settling all three animatables (protects against async
            // DataStore re-emissions cancelling an in-flight drag velocity decay).
            coroutineScope {
                if (abs(target - fractionAnim.value) > 0.001f) {
                    launch {
                        fractionAnim.animateTo(
                            targetValue = target,
                            animationSpec = spring(dampingRatio = 0.60f, stiffness = 460f),
                        )
                    }
                }
                if (abs(jelloVelocityAnim.value) > 0.5f) {
                    launch {
                        jelloVelocityAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.52f, stiffness = 340f),
                        )
                    }
                }
                if (pressAnim.value > 0.001f) {
                    launch {
                        pressAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 380f),
                        )
                    }
                }
            }
        }
    }

    val specularRimBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f),
                Color.White.copy(alpha = 0.25f),
            )
        )
    }

    val interactionModifier = if (onCheckedChange != null && enabled) {
        Modifier
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                onClick {
                    currentOnCheckedChange?.invoke(!currentChecked)
                    true
                }
            }
            .pointerInput(enabled, isLtr, maxTravelPx) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    var totalDragX = 0f
                    var totalDragY = 0f
                    var didDrag = false
                    var aborted = false
                    var currentFraction = fractionAnim.value
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    isDragging = 1f
                    activePressJob?.cancel()
                    activePressJob = coroutineScope.launch {
                        pressAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.54f, stiffness = 640f),
                        )
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: run {
                                    aborted = true
                                    break
                                }

                            if (change.isConsumed) {
                                aborted = true
                                break
                            }

                            if (!change.pressed) {
                                if (!aborted) {
                                    change.consume()
                                }
                                break
                            }

                            val delta = change.positionChange()
                            if (delta.x != 0f || delta.y != 0f) {
                                totalDragX += delta.x
                                totalDragY += delta.y

                                if (!didDrag) {
                                    val absX = abs(totalDragX)
                                    val absY = abs(totalDragY)
                                    if (absY > touchSlop && absY > absX) {
                                        // Parent vertical list is scrolling — yield cleanly without toggling.
                                        aborted = true
                                        break
                                    }
                                    if (absX > touchSlop && absX >= absY) {
                                        didDrag = true
                                    }
                                }

                                if (didDrag && maxTravelPx > 0f) {
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    val velocityX = velocityTracker.calculateVelocity().x
                                    val signedDelta = if (isLtr) delta.x else -delta.x
                                    currentFraction = (currentFraction + signedDelta / maxTravelPx).coerceIn(0f, 1f)
                                    activeDragSnapJob?.cancel()
                                    activeDragSnapJob = coroutineScope.launch {
                                        jelloVelocityAnim.snapTo(velocityX)
                                        fractionAnim.snapTo(currentFraction)
                                    }
                                }
                            }
                        }
                    } finally {
                        activeDragSnapJob?.cancel()
                        activeDragSnapJob = null
                        isDragging = 0f
                        lastReleaseWasDrag = didDrag
                        lastReleaseWasAborted = aborted
                        settleNonce++
                    }

                    if (!aborted) {
                        val targetChecked = if (didDrag) {
                            currentFraction >= 0.5f
                        } else {
                            !currentChecked
                        }
                        if (targetChecked != currentChecked) {
                            currentOnCheckedChange?.invoke(targetChecked)
                        }
                    }
                }
            }
    } else if (onCheckedChange != null) {
        Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            disabled()
        }
    } else {
        Modifier
    }

    val pressProgress = pressAnim.value
    val thumbTransform = GlassSwitchTokens.computeThumbTransform(
        pressProgress = pressProgress,
        velocityPxPerSec = jelloVelocityAnim.value,
    )
    val canUseTrueGlass = useGlass &&
        isRenderEffectSupported() &&
        glassConfig.style != GlassStyle.TRANSPARENT
    val isPressedTrueGlass = pressProgress > 0.01f && canUseTrueGlass
    val trackBackdrop = if (isPressedTrueGlass) rememberLayerBackdrop() else null

    Box(
        modifier = modifier
            .width(GlassSwitchTokens.TrackWidth)
            .height(GlassSwitchTokens.TrackHeight)
            .then(interactionModifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track: records layerBackdrop ONLY while this single toggle is pressed (0 idle GPU cost
        // and 0 idle GraphicsLayer allocation).
        Box(
            modifier = Modifier
                .width(GlassSwitchTokens.TrackWidth)
                .height(GlassSwitchTokens.TrackHeight)
                .then(if (trackBackdrop != null) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .clip(capsuleShape)
                .drawBehind {
                    drawRect(
                        lerp(
                            trackColors.offColor,
                            trackColors.onColor,
                            fractionAnim.value.coerceIn(0f, 1f),
                        )
                    )
                }
                .then(
                    if (useGlass && checked && enabled) {
                        Modifier.border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.30f),
                            shape = capsuleShape,
                        )
                    } else {
                        Modifier
                    }
                )
        )

        // Elongated iOS 26/27 pill thumb — zero RenderEffect at rest (~0.1ms/frame),
        // press-only true Liquid Glass refraction sampling ONLY its sibling trackBackdrop
        // (never LocalAppBackdrop, which wraps the NavHost containing settings switches and
        // would form a native RenderNode self-reference cycle).
        val thumbSurfaceModifier = if (trackBackdrop != null) {
            val switchBackdrop = rememberBackdrop(trackBackdrop) { drawBackdropContent ->
                val p = pressAnim.value.coerceIn(0f, 1f)
                val sx = lerpFloat(2f / 3f, 0.78f, p)
                val sy = lerpFloat(0.5f, 0.78f, p)
                scale(sx, sy) {
                    drawBackdropContent()
                }
            }
            Modifier.drawBackdrop(
                backdrop = switchBackdrop,
                shape = { capsuleShape },
                effects = {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    val compactBlur = glassConfig.scaledCompactBlurDp(6f, minDp = 1.5f, maxDp = 14f)
                    blur(compactBlur.dp.toPx() * (1f - p))
                    if (glassConfig.style != GlassStyle.BLUR) {
                        val (lensH, lensA) = glassConfig.scaledLensDp(5f, 10f)
                        lens(
                            refractionHeight = lensH.dp.toPx() * p,
                            refractionAmount = lensA.dp.toPx() * p,
                            chromaticAberration = glassConfig.chromaticAberration,
                        )
                    }
                },
                highlight = {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    Highlight.Ambient.copy(
                        width = Highlight.Ambient.width / 1.5f,
                        blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                        alpha = p,
                    )
                },
                shadow = {
                    Shadow(
                        radius = 4.dp,
                        color = Color.Black.copy(alpha = 0.08f),
                    )
                },
                innerShadow = {
                    val p = pressAnim.value.coerceIn(0f, 1f)
                    InnerShadow(
                        radius = 4.dp * p,
                        alpha = p,
                    )
                },
                onDrawSurface = {
                    drawRect(Color.White.copy(alpha = thumbTransform.fillAlpha))
                },
            )
        } else if (pressProgress > 0.01f) {
            Modifier
                .shadow(
                    elevation = (3f + 2f * pressProgress).dp,
                    shape = capsuleShape,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.16f),
                )
                .clip(capsuleShape)
                .background(Color.White.copy(alpha = thumbTransform.fillAlpha), capsuleShape)
                .border(width = 0.9.dp, brush = specularRimBrush, shape = capsuleShape)
        } else {
            Modifier
                .shadow(
                    elevation = 3.dp,
                    shape = capsuleShape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.14f),
                )
                .clip(capsuleShape)
                .background(Color.White, capsuleShape)
                .border(
                    width = 0.75.dp,
                    color = Color.Black.copy(alpha = 0.10f),
                    shape = capsuleShape,
                )
        }

        Box(
            modifier = Modifier
                .graphicsLayer {
                    val f = GlassSwitchTokens.clampOvershootFraction(fractionAnim.value)
                    val offsetPx = thumbPaddingPx + maxTravelPx * f
                    translationX = if (isLtr) offsetPx else -offsetPx
                    scaleX = thumbTransform.scaleX
                    scaleY = thumbTransform.scaleY
                }
                .size(GlassSwitchTokens.ThumbWidth, GlassSwitchTokens.ThumbHeight)
                .then(thumbSurfaceModifier)
        )
    }
}

/**
 * Signature-compatible stand-in for Material3's `Switch`, so a screen can adopt
 * [GlassSwitch] by aliasing its import rather than rewriting every call site:
 *
 * ```
 * import com.convx.music.ui.component.GlassSwitchCompat as Switch
 * ```
 *
 * [thumbContent] and [colors] are accepted and deliberately ignored — the glass
 * switch draws its own thumb and takes its track from the glass config, so the
 * check/close icons and Material color roles the call sites pass have nothing to
 * apply to.
 */
@Composable
fun GlassSwitchCompat(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors? = null,
) {
    GlassSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
    )
}
