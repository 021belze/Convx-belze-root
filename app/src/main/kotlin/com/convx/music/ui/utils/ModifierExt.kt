package com.convx.music.ui.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.convx.music.ui.theme.AppleTokens
import kotlinx.coroutines.launch

/**
 * Springy "wobble" on press for an existing [interactionSource]: the target scales down
 * while held and overshoots back on release (low damping = bouncy). Use on components that
 * already own an interaction source — nav bar items, glass buttons/pills — where
 * [bounceClick] can't wrap the click. Icon/label only; doesn't affect layout.
 */
fun Modifier.pressWobble(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.86f,
) = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.38f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressWobble",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/*
 * The two click modifiers below used to add a spring scale-down on press. That is
 * gone. It was built on `composed {}`, which the Compose compiler cannot skip and
 * which defeats modifier reuse, and each instance additionally allocated a
 * MutableInteractionSource, started a collectIsPressedAsState flow collector,
 * started an animateFloatAsState, and added a graphicsLayer — per item, rebuilt
 * every time a row recycled. With ~200 call sites, nearly all of them inside lazy
 * lists, that was the app's largest per-frame scroll cost. The reference app this
 * one is compared against uses plain combinedClickable and has no `composed {}`
 * anywhere.
 *
 * These stay as named wrappers rather than being deleted so the ~200 call sites,
 * and the option of reintroducing the press feedback, both stay in one place. To
 * bring the bounce back, implement it as a Modifier.Node — not with `composed`.
 */


/** Clickable with ripple feedback by default. */
@Composable
fun Modifier.bounceClick(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = ripple(),
    onClick: () -> Unit
): Modifier = clickable(
    interactionSource = interactionSource ?: remember { MutableInteractionSource() },
    indication = indication,
    enabled = enabled,
    onClick = onClick
)

/** [combinedClickable] with ripple feedback by default. */
@Composable
fun Modifier.combinedBounceClick(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = ripple(),
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = combinedClickable(
    interactionSource = interactionSource ?: remember { MutableInteractionSource() },
    indication = indication,
    enabled = enabled,
    onLongClick = onLongClick,
    onDoubleClick = onDoubleClick,
    onClick = onClick
)

/**
 * Pure policy for clean iOS-style row press highlights (Plan 2.24-B3):
 * 0 border / 0 box at idle; uniform subtle rounded fill only while finger is pressed;
 * smoothly vanishes on release or scroll cancel.
 */
internal object CleanRowPressPolicy {
    const val IdleAlpha: Float = 0f
    const val PressedAlphaDark: Float = 0.11f
    const val PressedAlphaLight: Float = 0.08f
    val CornerRadius: Dp = 12.dp

    fun targetHighlightAlpha(isPressed: Boolean, isDarkSurface: Boolean): Float {
        if (!isPressed) return IdleAlpha
        return if (isDarkSurface) PressedAlphaDark else PressedAlphaLight
    }
}

private data class CleanRowPressIndication(
    val color: Color,
    val pressedAlpha: Float,
    val horizontalInset: Dp,
    val verticalInset: Dp,
    val cornerRadius: Dp,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        CleanRowPressNode(interactionSource, color, pressedAlpha, horizontalInset, verticalInset, cornerRadius)
}

private class CleanRowPressNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
    private val pressedAlpha: Float,
    private val horizontalInset: Dp,
    private val verticalInset: Dp,
    private val cornerRadius: Dp,
) : Modifier.Node(), DrawModifierNode {
    private var alphaAnim = Animatable(0f)

    override fun onAttach() {
        alphaAnim = Animatable(0f)
        coroutineScope.launch {
            var activePressCount = 0
            var animJob: kotlinx.coroutines.Job? = null
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        activePressCount++
                        animJob?.cancel()
                        animJob = launch {
                            alphaAnim.animateTo(
                                targetValue = pressedAlpha,
                                animationSpec = tween(durationMillis = 60),
                                block = { invalidateDraw() },
                            )
                        }
                    }
                    is PressInteraction.Release -> {
                        activePressCount = (activePressCount - 1).coerceAtLeast(0)
                        if (activePressCount == 0) {
                            // Let a quick tap (<TapIndicationDelay) finish its brief fade-in
                            // before fading back to 0f so quick taps always show crisp feedback.
                            val pendingFadeIn = animJob
                            animJob = launch {
                                pendingFadeIn?.join()
                                alphaAnim.animateTo(
                                    targetValue = CleanRowPressPolicy.IdleAlpha,
                                    animationSpec = tween(durationMillis = 150),
                                    block = { invalidateDraw() },
                                )
                            }
                        }
                    }
                    is PressInteraction.Cancel -> {
                        activePressCount = (activePressCount - 1).coerceAtLeast(0)
                        if (activePressCount == 0) {
                            animJob?.cancel()
                            animJob = launch {
                                alphaAnim.animateTo(
                                    targetValue = CleanRowPressPolicy.IdleAlpha,
                                    animationSpec = tween(durationMillis = 90),
                                    block = { invalidateDraw() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDetach() {
        alphaAnim = Animatable(0f)
    }

    override fun onReset() {
        alphaAnim = Animatable(0f)
    }

    override fun ContentDrawScope.draw() {
        val alpha = alphaAnim.value
        if (alpha > 0.001f) {
            val hInset = horizontalInset.toPx()
            val vInset = verticalInset.toPx()
            val radius = cornerRadius.toPx()
            val w = (size.width - hInset * 2f).coerceAtLeast(0f)
            val h = (size.height - vInset * 2f).coerceAtLeast(0f)
            if (w > 0f && h > 0f) {
                drawRoundRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(hInset, vInset),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
        drawContent()
    }
}

/**
 * Remembers a Modifier.Node-backed [Indication] that replaces Material 3's inconsistent
 * rectangular/rounded ripple on Home song rows with a clean, uniform rounded press highlight
 * that appears only while pressed and vanishes on release.
 */
@Composable
fun rememberCleanRowPressIndication(
    horizontalInset: Dp = AppleTokens.Gutter,
    verticalInset: Dp = 2.dp,
    cornerRadius: Dp = CleanRowPressPolicy.CornerRadius,
): Indication {
    val isDark = MaterialTheme.colorScheme.background.luminance() <= 0.5f
    val onSurface = LocalContentColor.current
    val pressedAlpha = CleanRowPressPolicy.targetHighlightAlpha(isPressed = true, isDarkSurface = isDark)
    return remember(onSurface, pressedAlpha, horizontalInset, verticalInset, cornerRadius) {
        CleanRowPressIndication(
            color = onSurface,
            pressedAlpha = pressedAlpha,
            horizontalInset = horizontalInset,
            verticalInset = verticalInset,
            cornerRadius = cornerRadius,
        )
    }
}
