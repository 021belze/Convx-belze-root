/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.convx.music.R
import com.convx.music.constants.AppTextColorKey
import com.convx.music.constants.PlaylistSongSortType
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.theme.resolveAdaptiveCustomTextColor
import com.convx.music.ui.utils.pressWobble
import com.convx.music.utils.rememberPreference

private val SortPillShape = ContinuousRoundedRectangle(percent = 50)

private class AnchorRectHolder(var rect: PopoverAnchorRect = PopoverAnchorRect(0f, 0f, 0f, 0f))

/**
 * Unified Loopin / iOS 26 Liquid Glass sort capsule (`GlassSortPill`).
 *
 * Replaces the legacy Material 3 `SplitButtonLayout` + `DropdownMenu` across every
 * Library and Playlist screen while preserving the exact `SortHeader` call signature.
 */
@Composable
inline fun <reified T : Enum<T>> SortHeader(
    sortType: T,
    sortDescending: Boolean,
    crossinline onSortTypeChange: (T) -> Unit,
    crossinline onSortDescendingChange: (Boolean) -> Unit,
    crossinline sortTypeText: (T) -> Int,
    modifier: Modifier = Modifier,
    showDescending: Boolean? = true,
) {
    val entries = remember { enumValues<T>() }
    val currentLabel = stringResource(sortTypeText(sortType))
    val optionLabels = entries.map { stringResource(sortTypeText(it)) }
    val selectedIndex = entries.indexOf(sortType).coerceAtLeast(0)
    val displayDescending = showDescending == true && sortType != PlaylistSongSortType.CUSTOM

    GlassSortPill(
        currentLabel = currentLabel,
        optionLabels = optionLabels,
        selectedIndex = selectedIndex,
        sortDescending = sortDescending,
        displayDescending = displayDescending,
        onSelectIndex = { idx ->
            entries.getOrNull(idx)?.let { onSortTypeChange(it) }
        },
        onToggleDescending = { onSortDescendingChange(!sortDescending) },
        modifier = modifier,
    )
}

@Composable
fun GlassSortPill(
    currentLabel: String,
    optionLabels: List<String>,
    selectedIndex: Int,
    sortDescending: Boolean,
    displayDescending: Boolean,
    onSelectIndex: (Int) -> Unit,
    onToggleDescending: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val popoverHost = LocalAppPopoverHost.current
    var fallbackMenuExpanded by remember { mutableStateOf(false) }
    var popoverExpanded by remember { mutableStateOf(false) }
    // Plain mutable holder avoids per-frame Compose snapshot writes while scrolling LazyLists.
    val pillAnchorHolder = remember { AnchorRectHolder() }

    LaunchedEffect(popoverHost?.isVisible) {
        if (popoverHost != null && !popoverHost.isVisible) {
            popoverExpanded = false
        }
    }

    val isMenuOpen = popoverExpanded || fallbackMenuExpanded
    val rawGlassConfig = LocalGlassEffectConfig.current
    val dialogDarkGlass = LocalDialogDarkGlass.current
    val glassConfig = remember(rawGlassConfig, dialogDarkGlass) {
        if (dialogDarkGlass) rawGlassConfig.forPlayerSurface(darkBackdrop = true) else rawGlassConfig
    }
    val useGlass = glassConfig.isEnabledFor(GlassComponent.NAV_BAR) && isGlassAllowed()
    val (appTextColorInt) = rememberPreference(AppTextColorKey, 0)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val solidSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val effectiveRefBg = if (useGlass) {
        val resolvedGlassTint = if (glassConfig.surfaceTintColor.isSpecified) {
            glassConfig.surfaceTintColor
        } else if (surfaceColor.luminance() > 0.5f) {
            Color(0xFFF5F5F7)
        } else {
            Color(0xFF4A4A4E)
        }
        lerp(surfaceColor, resolvedGlassTint, glassConfig.surfaceOpacity.coerceIn(0f, 1f))
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        dialogDarkGlass -> Color.White
        appTextColorInt != 0 -> resolveAdaptiveCustomTextColor(appTextColorInt, effectiveRefBg.toArgb())
        useGlass -> glassConfig.textColor
        else -> MaterialTheme.colorScheme.onSurface
    }

    // In-list glass pills live INSIDE MainActivity's `layerBackdrop(appBackdrop)`.
    // Providing an unattached backdrop BEFORE evaluating `Modifier.liquidGlass(...)`
    // prevents native RenderNode self-reference cycles on Android 12+ while keeping
    // the translucent glass tint + specular rim consistent.
    val safeBackdrop = rememberLayerBackdrop()

    val chevronRotation by animateFloatAsState(
        targetValue = if (isMenuOpen) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "sort_pill_chevron",
    )
    val directionRotation by animateFloatAsState(
        targetValue = if (sortDescending) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "sort_pill_direction",
    )

    val labelInteraction = remember { MutableInteractionSource() }
    val directionInteraction = remember { MutableInteractionSource() }

    CompositionLocalProvider(LocalAppBackdrop provides safeBackdrop) {
        val surfaceModifier = if (useGlass) {
            Modifier.liquidGlass(
                config = glassConfig,
                shape = SortPillShape,
                highlightAlpha = 0.3f,
            )
        } else {
            Modifier
                .clip(SortPillShape)
                .background(solidSurface)
                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), SortPillShape)
        }

        Box(modifier = modifier.padding(vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(40.dp)
                    .captureAnchorBounds { pillAnchorHolder.rect = it }
                    .then(surfaceModifier)
                    .clip(SortPillShape),
            ) {
                CompositionLocalProvider(LocalContentColor provides contentColor) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .height(40.dp)
                            .pressWobble(labelInteraction)
                            .clickable(
                                interactionSource = labelInteraction,
                                indication = ripple(bounded = true),
                                role = Role.DropdownList,
                                onClick = {
                                    if (popoverHost != null) {
                                        popoverExpanded = true
                                        popoverHost.show(pillAnchorHolder.rect) { dismiss ->
                                            optionLabels.forEachIndexed { idx, label ->
                                                val isCurrent = idx == selectedIndex
                                                PopoverMenuItem(
                                                    title = label,
                                                    accentColor = if (isCurrent) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        Color.Unspecified
                                                    },
                                                    trailing = if (isCurrent) {
                                                        {
                                                            Icon(
                                                                painter = painterResource(R.drawable.done),
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                                modifier = Modifier.size(18.dp),
                                                            )
                                                        }
                                                    } else {
                                                        null
                                                    },
                                                    onClick = {
                                                        onSelectIndex(idx)
                                                        dismiss()
                                                    },
                                                )
                                                if (idx < optionLabels.lastIndex) {
                                                    PopoverDivider()
                                                }
                                            }
                                        }
                                    } else {
                                        fallbackMenuExpanded = !fallbackMenuExpanded
                                    }
                                },
                            )
                            .padding(
                                start = 14.dp,
                                end = if (displayDescending) 10.dp else 12.dp,
                            )
                            .widthIn(min = 64.dp),
                    ) {
                        Text(
                            text = currentLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            painter = painterResource(R.drawable.expand_more),
                            contentDescription = null,
                            tint = contentColor.copy(alpha = 0.8f),
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }

                    if (displayDescending) {
                        Box(
                            modifier = Modifier
                                .width(0.75.dp)
                                .height(18.dp)
                                .background(contentColor.copy(alpha = 0.22f))
                        )
                        val toggleDesc = stringResource(R.string.toggle_sort_order)
                        val orderState = if (sortDescending) {
                            stringResource(R.string.sort_descending)
                        } else {
                            stringResource(R.string.sort_ascending)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 38.dp, height = 40.dp)
                                .pressWobble(directionInteraction)
                                .clickable(
                                    interactionSource = directionInteraction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClick = onToggleDescending,
                                )
                                .semantics {
                                    stateDescription = orderState
                                    contentDescription = toggleDesc
                                },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.arrow_upward),
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(17.dp)
                                    .graphicsLayer { rotationZ = directionRotation },
                            )
                        }
                    }
                }
            }

            if (popoverHost == null) {
                DropdownMenu(
                    expanded = fallbackMenuExpanded,
                    onDismissRequest = { fallbackMenuExpanded = false },
                    modifier = Modifier.widthIn(min = 172.dp),
                ) {
                    optionLabels.forEachIndexed { idx, label ->
                        val isCurrent = idx == selectedIndex
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontSize = 15.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            trailingIcon = if (isCurrent) {
                                {
                                    Icon(
                                        painter = painterResource(R.drawable.done),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else null,
                            onClick = {
                                onSelectIndex(idx)
                                fallbackMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }
    }
}
