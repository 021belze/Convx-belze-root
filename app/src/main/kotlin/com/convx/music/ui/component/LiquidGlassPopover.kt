/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.convx.music.R
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.utils.FluidMotion
import kotlin.math.roundToInt

/** Anchor bounds in viewport pixel coordinates, captured on a trigger view before opening a popover. */
data class PopoverAnchorRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** Computed pixel placement and scale transform origin for a floating popover card. */
data class PopoverPlacement(
    val offsetX: Int,
    val offsetY: Int,
    val transformOriginX: Float,
    val transformOriginY: Float,
)

/**
 * Pure smart-anchoring calculation:
 * - Respects safe-drawing insets (status bar, notch/punch hole, nav bar, landscape cutouts).
 * - Anchors below upper-screen triggers (top 45%), above lower-screen triggers (bottom 35%),
 *   and picks whichever side fits cleanest in between.
 * - Aligns horizontally with the trigger's right/center edge and clamps strictly inside safe bounds.
 * - Computes normalized [TransformOrigin] coordinates pointing toward the trigger's center.
 */
internal fun calculatePopoverPlacement(
    anchor: PopoverAnchorRect,
    popupWidthPx: Int,
    popupHeightPx: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    marginPx: Int,
    gapPx: Int,
    insetLeftPx: Int = 0,
    insetTopPx: Int = 0,
    insetRightPx: Int = 0,
    insetBottomPx: Int = 0,
): PopoverPlacement {
    val safeW = popupWidthPx.coerceAtLeast(1)
    val safeH = popupHeightPx.coerceAtLeast(1)
    val safeLeft = insetLeftPx + marginPx
    val safeTop = insetTopPx + marginPx
    val safeRight = (viewportWidthPx - insetRightPx - marginPx).coerceAtLeast(safeLeft)
    val safeBottom = (viewportHeightPx - insetBottomPx - marginPx).coerceAtLeast(safeTop)
    val availW = safeRight - safeLeft
    val availH = safeBottom - safeTop

    val anchorCenterX = (anchor.left + anchor.right) / 2f
    val anchorCenterY = (anchor.top + anchor.bottom) / 2f
    val safeSpanY = (safeBottom - safeTop).coerceAtLeast(1)
    val relY = (anchorCenterY - safeTop) / safeSpanY.toFloat()

    val offsetX = if (safeW > availW) {
        val innerWidth = (viewportWidthPx - insetLeftPx - insetRightPx).coerceAtLeast(safeW)
        (insetLeftPx + (innerWidth - safeW) / 2).coerceAtLeast(0)
    } else {
        val maxX = safeRight - safeW
        val desiredX = if (anchorCenterX > viewportWidthPx * 0.55f) {
            anchor.right - safeW
        } else if (anchorCenterX < viewportWidthPx * 0.45f) {
            anchor.left
        } else {
            anchorCenterX - safeW / 2f
        }
        desiredX.roundToInt().coerceIn(safeLeft, maxX)
    }

    val spaceAbove = (anchor.top - gapPx - safeTop).coerceAtLeast(0f)
    val spaceBelow = (safeBottom - (anchor.bottom + gapPx)).coerceAtLeast(0f)

    val offsetY = if (safeH > availH) {
        safeTop
    } else {
        val maxY = safeBottom - safeH
        val preferBelow = when {
            relY <= 0.45f -> true
            relY >= 0.65f -> false
            spaceAbove >= safeH -> false
            spaceBelow >= safeH -> true
            else -> spaceBelow > spaceAbove
        }
        val desiredY = if (preferBelow) anchor.bottom + gapPx else anchor.top - gapPx - safeH
        desiredY.roundToInt().coerceIn(safeTop, maxY)
    }

    val originX = ((anchorCenterX - offsetX) / safeW.toFloat()).coerceIn(0.08f, 0.92f)
    val originY = ((anchorCenterY - offsetY) / safeH.toFloat()).coerceIn(0.08f, 0.92f)

    return PopoverPlacement(
        offsetX = offsetX,
        offsetY = offsetY,
        transformOriginX = originX,
        transformOriginY = originY,
    )
}

internal class PopoverPageEntry(
    val id: Int,
    val content: @Composable (dismiss: () -> Unit) -> Unit,
)

@Stable
class PlayerPopoverHostState {
    var isVisible by mutableStateOf(false)
        private set
    internal var anchor by mutableStateOf(PopoverAnchorRect(0f, 0f, 0f, 0f))
        private set
    private val pages = mutableStateListOf<PopoverPageEntry>()
    private var nextPageId = 0
    internal var pageIndex by mutableIntStateOf(0)
        private set
    internal var navDirection by mutableIntStateOf(1)
        private set

    val canGoBack: Boolean
        get() = pages.size > 1

    internal val currentPageEntry: PopoverPageEntry?
        get() = pages.lastOrNull()

    internal val currentPage: (@Composable (dismiss: () -> Unit) -> Unit)?
        get() = pages.lastOrNull()?.content

    fun show(
        anchor: PopoverAnchorRect,
        content: @Composable (dismiss: () -> Unit) -> Unit,
    ) {
        this.anchor = anchor
        pages.clear()
        pages.add(PopoverPageEntry(++nextPageId, content))
        navDirection = 1
        pageIndex = 0
        isVisible = true
    }

    fun pushPage(content: @Composable (dismiss: () -> Unit) -> Unit) {
        navDirection = 1
        pages.add(PopoverPageEntry(++nextPageId, content))
        pageIndex = pages.lastIndex
    }

    fun updateContent(content: @Composable (dismiss: () -> Unit) -> Unit) {
        pushPage(content)
    }

    fun popPage(): Boolean {
        if (pages.size <= 1) return false
        navDirection = -1
        pages.removeAt(pages.lastIndex)
        pageIndex = pages.lastIndex
        return true
    }

    fun dismiss() {
        isVisible = false
    }

    internal fun clearIfHidden() {
        if (!isVisible) {
            pages.clear()
            pageIndex = 0
        }
    }
}

val LocalPlayerPopoverHost = staticCompositionLocalOf<PlayerPopoverHostState?> { null }
val LocalAppPopoverHost = staticCompositionLocalOf<PlayerPopoverHostState?> { null }

/**
 * Captures the element's bounds in root/window coordinates so a trigger click can pass its
 * exact anchor rect to [PlayerPopoverHostState.show].
 */
fun Modifier.captureAnchorBounds(onBounds: (PopoverAnchorRect) -> Unit): Modifier =
    onGloballyPositioned { coords ->
        if (coords.isAttached) {
            val rect = coords.boundsInRoot()
            onBounds(
                PopoverAnchorRect(
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                )
            )
        }
    }

private val PopoverCardShape = ContinuousRoundedRectangle(24.dp)

internal object GlassPopupSurfaceDefaults {
    val DarkSurfaceTint = Color(0xFF18181A)
    val SolidFallbackSurface = Color(0xFF1C1C1E)
    val RimBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.10f),
        )
    )

    fun darkGlassConfig(base: GlassEffectConfig): GlassEffectConfig =
        base.copy(
            surfaceTintColor = DarkSurfaceTint,
            surfaceOpacity = 0.56f,
        )
}

/**
 * Shared liquid-glass surface recipe used by both Mini Glass Popups ([PlayerPopoverOverlay])
 * and Large Glass Popups ([OverlayMenu]) so both popup tiers share identical material DNA.
 */
@Composable
internal fun Modifier.glassPopupSurface(
    shape: CornerBasedShape,
    useGlass: Boolean,
    glassConfig: GlassEffectConfig,
): Modifier {
    val darkConfig = remember(glassConfig) { GlassPopupSurfaceDefaults.darkGlassConfig(glassConfig) }
    val surface = if (useGlass) {
        this
            .clip(shape)
            .liquidGlass(
                config = darkConfig,
                shape = shape,
                highlightAlpha = 0.34f,
                backdropScale = 0.75f,
            )
            .background(GlassPopupSurfaceDefaults.DarkSurfaceTint.copy(alpha = 0.54f), shape)
    } else {
        this
            .shadow(elevation = 16.dp, shape = shape, clip = false)
            .clip(shape)
            .background(GlassPopupSurfaceDefaults.SolidFallbackSurface.copy(alpha = 0.94f), shape)
    }
    return surface.border(width = 0.75.dp, brush = GlassPopupSurfaceDefaults.RimBrush, shape = shape)
}

/**
 * Floating Liquid Glass popover overlay powered by [FluidMotion] spring curves and supporting
 * an in-card navigation stack for sub-pages ("Opsi lainnya", Sleep Timer, Audio Devices).
 */
@Composable
fun PlayerPopoverOverlay(
    state: PlayerPopoverHostState,
    modifier: Modifier = Modifier,
    glassComponent: GlassComponent = GlassComponent.PLAYER,
    backdropCaptureAllowed: Boolean = true,
) {
    if (state.currentPage == null) return
    val expandAnim = remember { Animatable(0f) }
    val contentAlphaAnim = remember { Animatable(0f) }

    BackHandler(enabled = state.isVisible) {
        if (!state.popPage()) {
            state.dismiss()
        }
    }

    LaunchedEffect(state.isVisible) {
        if (state.isVisible) {
            expandAnim.snapTo(0f)
            contentAlphaAnim.snapTo(0f)
            coroutineScope {
                launch {
                    expandAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 340, easing = FluidMotion.SurfaceExpand),
                    )
                }
                launch {
                    contentAlphaAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 210,
                            delayMillis = 30,
                            easing = FluidMotion.Travel,
                        ),
                    )
                }
            }
        } else {
            coroutineScope {
                launch {
                    expandAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 200, easing = FluidMotion.BodySoft),
                    )
                }
                launch {
                    contentAlphaAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 130, easing = FluidMotion.Travel),
                    )
                }
            }
            state.clearIfHidden()
        }
    }

    if (!state.isVisible && expandAnim.value <= 0.01f) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safeInsets = WindowInsets.safeDrawing
    val insetLeftPx = safeInsets.getLeft(density, layoutDirection)
    val insetTopPx = safeInsets.getTop(density)
    val insetRightPx = safeInsets.getRight(density, layoutDirection)
    val insetBottomPx = safeInsets.getBottom(density)
    val marginPx = with(density) { 14.dp.roundToPx() }
    val gapPx = with(density) { 10.dp.roundToPx() }
    val glassConfig = LocalGlassEffectConfig.current
    val useGlass = isGlassAllowed() &&
        backdropCaptureAllowed &&
        glassConfig.style != GlassStyle.TRANSPARENT &&
        glassConfig.isEnabledFor(glassComponent)
    var overlayOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val pos = coords.positionInRoot()
                    if (pos != overlayOrigin) overlayOrigin = pos
                }
            },
    ) {
        val viewportWidthPx = constraints.maxWidth
        val viewportHeightPx = constraints.maxHeight
        val localInsetLeftPx = (insetLeftPx - overlayOrigin.x.toInt()).coerceAtLeast(0)
        val localInsetTopPx = (insetTopPx - overlayOrigin.y.toInt()).coerceAtLeast(0)
        val safeWidthDp = with(density) {
            (viewportWidthPx - localInsetLeftPx - insetRightPx - marginPx * 2).coerceAtLeast(0).toDp()
        }.coerceAtLeast(160.dp)
        val safeHeightDp = with(density) {
            (viewportHeightPx - localInsetTopPx - insetBottomPx - marginPx * 2).coerceAtLeast(0).toDp()
        }.coerceAtLeast(120.dp)
        val popupWidthDp: Dp = 264.dp.coerceAtMost(safeWidthDp)
        val minPopupHeightDp: Dp = minOf(180.dp, safeHeightDp)
        val maxPopupHeightDp: Dp = (safeHeightDp * 0.56f).coerceIn(minPopupHeightDp, safeHeightDp)

        var measuredSize by remember(state.anchor) { mutableStateOf(IntSize.Zero) }
        val fallbackWidthPx = with(density) { popupWidthDp.roundToPx() }
        val fallbackHeightPx = with(density) { 300.dp.roundToPx() }
        val effectiveW = if (measuredSize.width > 0) measuredSize.width else fallbackWidthPx
        val effectiveH = if (measuredSize.height > 0) measuredSize.height else fallbackHeightPx

        val localAnchor = remember(state.anchor, overlayOrigin) {
            PopoverAnchorRect(
                left = state.anchor.left - overlayOrigin.x,
                top = state.anchor.top - overlayOrigin.y,
                right = state.anchor.right - overlayOrigin.x,
                bottom = state.anchor.bottom - overlayOrigin.y,
            )
        }
        val placement = remember(
            localAnchor,
            effectiveW,
            effectiveH,
            viewportWidthPx,
            viewportHeightPx,
            localInsetLeftPx,
            localInsetTopPx,
            insetRightPx,
            insetBottomPx,
        ) {
            calculatePopoverPlacement(
                anchor = localAnchor,
                popupWidthPx = effectiveW,
                popupHeightPx = effectiveH,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                marginPx = marginPx,
                gapPx = gapPx,
                insetLeftPx = localInsetLeftPx,
                insetTopPx = localInsetTopPx,
                insetRightPx = insetRightPx,
                insetBottomPx = insetBottomPx,
            )
        }

        // Tap-outside light scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f * contentAlphaAnim.value.coerceIn(0f, 1f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = state::dismiss,
                )
        )

        val hasValidAnchor = state.anchor.right > state.anchor.left && state.anchor.bottom > state.anchor.top

        Box(
            modifier = Modifier
                .offset { IntOffset(placement.offsetX, placement.offsetY) }
                .onSizeChanged { measuredSize = it }
                .graphicsLayer {
                    val p = expandAnim.value
                    if (hasValidAnchor) {
                        // Apple Liquid Glass anisotropic expand from the trigger's center.
                        scaleX = lerp(0.46f, 1f, p)
                        scaleY = lerp(0.38f, 1f, p)
                        val travelPx = 20.dp.toPx()
                        translationX = lerp((placement.transformOriginX - 0.5f) * travelPx * 2f, 0f, p)
                        translationY = lerp((placement.transformOriginY - 0.5f) * travelPx * 2f, 0f, p)
                        transformOrigin = TransformOrigin(
                            placement.transformOriginX,
                            placement.transformOriginY,
                        )
                    } else {
                        scaleX = lerp(0.84f, 1f, p)
                        scaleY = lerp(0.82f, 1f, p)
                        transformOrigin = TransformOrigin(0.15f, 0.15f)
                    }
                    alpha = (p * 1.6f).coerceIn(0f, 1f)
                }
                .width(popupWidthDp)
                .heightIn(max = maxPopupHeightDp)
                .glassPopupSurface(
                    shape = PopoverCardShape,
                    useGlass = useGlass,
                    glassConfig = glassConfig,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            ProvideDarkGlassDialogTheme(darkGlass = true) {
                CompositionLocalProvider(
                    LocalGlassPopupSurface provides true,
                    LocalDialogDarkGlass provides true,
                    LocalContentColor provides Color.White,
                ) {
                    AnimatedContent(
                        targetState = state.currentPageEntry,
                        contentKey = { it?.id },
                        transitionSpec = {
                            val forward = state.navDirection >= 0
                            (slideInHorizontally(animationSpec = tween(220, easing = FluidMotion.Travel)) { width ->
                                if (forward) width / 3 else -width / 3
                            } + fadeIn(tween(200, easing = FluidMotion.Travel))) togetherWith
                                (slideOutHorizontally(animationSpec = tween(180, easing = FluidMotion.Travel)) { width ->
                                    if (forward) -width / 3 else width / 3
                                } + fadeOut(tween(150, easing = FluidMotion.Travel)))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = contentAlphaAnim.value.coerceIn(0f, 1f) }
                            .animateContentSize(animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)),
                        label = "PopoverSubpage",
                    ) { pageEntry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                        ) {
                            pageEntry?.content?.invoke(state::dismiss)
                        }
                    }
                }
            }
        }
    }
}

/** Root header bar matching [PopoverSubpageHeader] height and typography. */
@Composable
fun PopoverHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        PopoverDivider()
    }
}

/** Back-navigation header bar for nested popover sub-pages ("Opsi lainnya", etc.). */
@Composable
fun PopoverSubpageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBack)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.arrow_back),
                contentDescription = stringResource(R.string.popover_back),
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        PopoverDivider()
    }
}

/** Single quick-action column inside a popover top grid (icon + compact label). */
@Composable
fun PopoverQuickAction(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        icon()
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Subtle separator inside a floating popover card. */
@Composable
fun PopoverDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.12f),
        thickness = 0.6.dp,
        modifier = Modifier.padding(vertical = 4.dp, horizontal = 14.dp),
    )
}

/** Standard menu row inside a floating popover card. */
@Composable
fun PopoverMenuItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    accentColor: Color = Color.White,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (leadingIcon != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(22.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides accentColor) {
                    leadingIcon()
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}
