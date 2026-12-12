/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.convx.music.ui.theme.resolveAdaptiveCustomTextColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import com.convx.music.R
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppTextColorKey
import com.convx.music.constants.PureBlackKey
import com.convx.music.ui.component.backdrop.catalog.utils.InteractiveHighlight
import com.convx.music.ui.component.floatingtabbar.clipWhilePressed
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.utils.FluidMotion
import com.convx.music.ui.utils.bounceClick
import com.convx.music.utils.rememberPreference
import kotlinx.coroutines.delay

internal object GlassMorphSearchDefaults {
    val PillHeight: Dp = 44.dp
    val CollapsedSize: Dp = 44.dp
    val PillShape = ContinuousRoundedRectangle(percent = 50)
    const val FocusDelayMs: Long = 160L

    fun resolveSearchPillProgress(expanded: Boolean): Float = if (expanded) 1f else 0f
}

/**
 * Overlay top bar pairing normal header chrome (back button, title, trailing actions)
 * underneath a right-aligned [GlassMorphSearchPill]. Expanding/collapsing search morphs the
 * capsule smoothly across the bar width using [FluidMotion.SurfaceWidthPop] / [FluidMotion.Travel]
 * while the underlying chrome softly fades & scales (`1f -> 0.92f`) without unmounting on frame 0.
 */
@Composable
fun GlassMorphSearchTopBar(
    isSearching: Boolean,
    modifier: Modifier = Modifier,
    reserveTrailingSearchSpace: Boolean = true,
    searchPill: @Composable BoxScope.() -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val contentAlpha by animateFloatAsState(
        targetValue = if (isSearching) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (isSearching) 160 else 240,
            easing = FluidMotion.Travel,
        ),
        label = "searchTopBarContentAlpha",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (isSearching) 0.92f else 1f,
        animationSpec = tween(
            durationMillis = if (isSearching) 200 else 260,
            easing = FluidMotion.Travel,
        ),
        label = "searchTopBarContentScale",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = GlassMorphSearchDefaults.PillHeight),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isSearching) Modifier.clearAndSetSemantics {} else Modifier)
                .graphicsLayer {
                    alpha = contentAlpha
                    scaleX = contentScale
                    scaleY = contentScale
                },
        ) {
            content()
            if (reserveTrailingSearchSpace) {
                Spacer(Modifier.width(GlassMorphSearchDefaults.CollapsedSize))
            }
        }
        // Absorb stray taps over the faded header chrome while search is open/morphing so
        // invisible Back/Refresh/Sort buttons underneath cannot be triggered accidentally.
        if (isSearching) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
            )
        }
        searchPill()
    }
}

/**
 * Reusable parent search pill for sub-pages (AutoPlaylist, CachePlaylist, LocalPlaylist,
 * OnlinePlaylist, TopPlaylist, LocalMusic) using the exact same Liquid Glass / Solid adaptive
 * engine, 48.dp capsule height, [BasicTextField], and spring morph grammar as [NavBarSearchInputBar].
 */
@Composable
fun GlassMorphSearchPill(
    expanded: Boolean,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.search),
    focusRequester: FocusRequester = remember { FocusRequester() },
    useBackdropGlass: Boolean = true,
    contentColorOverride: Color = Color.Unspecified,
    onBackClick: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    val closeSearch: () -> Unit = {
        onQueryChange(TextFieldValue())
        focusManager.clearFocus()
        onExpandedChange(false)
        onBackClick?.invoke()
    }

    BackHandler(enabled = expanded, onBack = closeSearch)

    LaunchedEffect(expanded) {
        if (expanded) {
            delay(GlassMorphSearchDefaults.FocusDelayMs)
            runCatching { focusRequester.requestFocus() }
        }
    }

    GlassMorphSearchShell(
        expanded = expanded,
        isQueryNonEmpty = query.text.isNotEmpty(),
        useBackdropGlass = useBackdropGlass,
        contentColorOverride = contentColorOverride,
        onExpand = { onExpandedChange(true) },
        onClose = closeSearch,
        onClear = { onQueryChange(TextFieldValue()) },
        modifier = modifier,
    ) { contentColor ->
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.weight(1f),
        ) {
            if (query.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = TextStyle(
                        color = contentColor.copy(alpha = 0.58f),
                        fontSize = 15.sp,
                    ),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = contentColor,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(contentColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
    }
}

/**
 * [String]-backed overload of [GlassMorphSearchPill] for screens holding plain `String` queries
 * (such as `LocalMusicScreen`).
 */
@Composable
fun GlassMorphSearchPill(
    expanded: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.search),
    focusRequester: FocusRequester = remember { FocusRequester() },
    useBackdropGlass: Boolean = true,
    contentColorOverride: Color = Color.Unspecified,
    onBackClick: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    val closeSearch: () -> Unit = {
        onQueryChange("")
        focusManager.clearFocus()
        onExpandedChange(false)
        onBackClick?.invoke()
    }

    BackHandler(enabled = expanded, onBack = closeSearch)

    LaunchedEffect(expanded) {
        if (expanded) {
            delay(GlassMorphSearchDefaults.FocusDelayMs)
            runCatching { focusRequester.requestFocus() }
        }
    }

    GlassMorphSearchShell(
        expanded = expanded,
        isQueryNonEmpty = query.isNotEmpty(),
        useBackdropGlass = useBackdropGlass,
        contentColorOverride = contentColorOverride,
        onExpand = { onExpandedChange(true) },
        onClose = closeSearch,
        onClear = { onQueryChange("") },
        modifier = modifier,
    ) { contentColor ->
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.weight(1f),
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = TextStyle(
                        color = contentColor.copy(alpha = 0.58f),
                        fontSize = 15.sp,
                    ),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = contentColor,
                    fontSize = 15.sp,
                ),
                cursorBrush = SolidColor(contentColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
    }
}

@Composable
private fun GlassMorphSearchShell(
    expanded: Boolean,
    isQueryNonEmpty: Boolean,
    useBackdropGlass: Boolean,
    contentColorOverride: Color,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    inputField: @Composable androidx.compose.foundation.layout.RowScope.(contentColor: Color) -> Unit,
) {
    val glassConfig = LocalGlassEffectConfig.current
    val glassAllowed = isGlassAllowed()
    val useGlass = useBackdropGlass && glassConfig.isEnabledFor(GlassComponent.NAV_BAR) && glassAllowed
    val useCustomSolidTint = glassConfig.globalEnabled && glassAllowed && !useGlass && glassConfig.surfaceTintColor.isSpecified
    val (appBackgroundColorInt) = rememberPreference(AppBackgroundColorKey, 0)
    val (appTextColorInt) = rememberPreference(AppTextColorKey, 0)
    val (pureBlackPref) = rememberPreference(PureBlackKey, false)
    val isDark = MaterialTheme.colorScheme.background.luminance() <= 0.5f
    val pureBlack = pureBlackPref && isDark

    val solidBg = when {
        useCustomSolidTint -> glassConfig.surfaceTintColor.copy(alpha = 1f)
        pureBlack -> Color.Black
        appBackgroundColorInt != 0 -> {
            val bg = Color(appBackgroundColorInt)
            if (bg.luminance() > 0.5f) {
                if (bg.luminance() > 0.96f) Color.White else lerp(bg, Color.White, 0.65f)
            } else {
                lerp(bg, Color.White, 0.08f)
            }
        }
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val refBg = if (useGlass) MaterialTheme.colorScheme.surface else solidBg
    val baseContentColor = when {
        contentColorOverride.isSpecified && useGlass -> contentColorOverride
        appTextColorInt != 0 -> resolveAdaptiveCustomTextColor(appTextColorInt, refBg.toArgb())
        useGlass -> glassConfig.textColor
        useCustomSolidTint -> if (solidBg.luminance() > 0.30f) Color.Black else Color.White
        pureBlack -> Color.White
        appBackgroundColorInt != 0 -> if (refBg.luminance() > 0.30f) Color.Black else Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val fallbackBgLum = when {
        pureBlack -> 0f
        appBackgroundColorInt != 0 -> Color(appBackgroundColorInt).luminance()
        else -> MaterialTheme.colorScheme.surface.luminance()
    }
    val material = NavBarMaterialTokens.resolveNavBarSurfaceColors(
        useGlass = useGlass,
        solidSurfaceColor = solidBg,
        surfaceTintColor = glassConfig.surfaceTintColor,
        surfaceOpacity = glassConfig.surfaceOpacity,
        fallbackBackgroundLuminance = fallbackBgLum,
        customPuckColor = glassConfig.puckColor,
        configuredPuckOpacity = glassConfig.puckOpacity,
        baseContentColor = baseContentColor,
        accentColor = Color.Unspecified,
    )

    val pillShape = GlassMorphSearchDefaults.PillShape
    val coroutineScope = rememberCoroutineScope()
    val pillGlow = remember(coroutineScope) { InteractiveHighlight(animationScope = coroutineScope) }

    val surfaceModifier = if (useGlass) {
        Modifier.liquidGlass(
            config = glassConfig,
            shape = pillShape,
            highlightAlpha = 0.3f,
            frozen = { isQueryNonEmpty },
        )
    } else {
        Modifier
            .shadow(elevation = 6.dp, shape = pillShape, clip = false)
            .clip(pillShape)
            .background(solidBg, pillShape)
            .border(0.75.dp, material.islandRimColor, pillShape)
    }

    val expandFraction by animateFloatAsState(
        targetValue = GlassMorphSearchDefaults.resolveSearchPillProgress(expanded),
        animationSpec = if (expanded) {
            tween(durationMillis = 380, easing = FluidMotion.SurfaceWidthPop)
        } else {
            tween(durationMillis = 320, easing = FluidMotion.Travel)
        },
        label = "GlassMorphSearchWidth",
    )

    // Outer container receives caller layout weight/alignment while the inner capsule
    // physically morphs from CollapsedSize (44.dp circle) to full available width.
    BoxWithConstraints(
        modifier = modifier.height(GlassMorphSearchDefaults.PillHeight),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val collapsedWidth = GlassMorphSearchDefaults.CollapsedSize
        val targetWidth = if (expanded || expandFraction > 0.01f) {
            val fullWidth = maxWidth.coerceAtLeast(collapsedWidth)
            lerpDp(collapsedWidth, fullWidth, expandFraction.coerceIn(0f, 1f))
        } else {
            collapsedWidth
        }

        Box(
            modifier = Modifier
                .width(targetWidth)
                .height(GlassMorphSearchDefaults.PillHeight)
                .then(surfaceModifier)
                .then(pillGlow.gestureModifier)
                .clipWhilePressed(pillGlow, pillShape)
                .then(pillGlow.modifier),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = expanded,
                contentAlignment = Alignment.Center,
                transitionSpec = {
                    ((fadeIn(tween(150, easing = FluidMotion.Travel)) + scaleIn(
                        initialScale = 0.92f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
                    )) togetherWith (fadeOut(tween(100, easing = FluidMotion.Travel)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110),
                    ))).using(null)
                },
                label = "GlassMorphSearchPill",
            ) { isExpanded ->
                if (!isExpanded) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(GlassMorphSearchDefaults.CollapsedSize)
                            .bounceClick(onClick = onExpand),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = stringResource(R.string.search),
                            tint = baseContentColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(GlassMorphSearchDefaults.PillHeight)
                            .padding(horizontal = 4.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .bounceClick(onClick = onClose),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.arrow_back),
                                contentDescription = stringResource(R.string.dismiss),
                                tint = baseContentColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        inputField(baseContentColor)
                        if (isQueryNonEmpty) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .bounceClick(onClick = onClear),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.clear),
                                    tint = baseContentColor.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            Box(modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }
        }
    }
}
