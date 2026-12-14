/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import android.annotation.SuppressLint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.convx.music.R
import com.convx.music.ui.screens.OptionStats
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle

internal data class GlassChipVisualColors(
    val fillColor: Color,
    val borderColor: Color,
    val textColor: Color,
    val isSolid: Boolean,
)

/**
 * Pure policy for Apple iOS 26/27 Glass-to-Solid filter pills (QueueModePill style):
 * translucent frosted pill with hairline rim at rest, transitioning smoothly to a crisp
 * solid pill whenever selected or pressed. Safe inside [appBackdrop] (zero self-cycle).
 */
internal object GlassChipStylePolicy {
    fun resolve(
        isDarkSurface: Boolean,
        isSelected: Boolean,
        isPressed: Boolean,
        isNearPureWhite: Boolean = false,
        customIdleBg: Color = Color.Unspecified,
        customSelectedBg: Color = Color.Unspecified,
        customIdleLabel: Color = Color.Unspecified,
        customSelectedLabel: Color = Color.Unspecified,
    ): GlassChipVisualColors {
        val isSolid = isSelected || isPressed
        if (isSolid) {
            val defaultFill = if (isDarkSurface) Color.White else Color(0xFF1C1C1E)
            val fill = if (customSelectedBg.isSpecified) customSelectedBg else defaultFill
            val defaultLabel = if (fill.alpha >= 0.5f) {
                if (fill.luminance() > 0.5f) Color(0xFF121214) else Color.White
            } else {
                if (isDarkSurface) Color.White else Color(0xFF1C1C1E)
            }
            val label = if (customSelectedLabel.isSpecified) customSelectedLabel else defaultLabel
            return GlassChipVisualColors(
                fillColor = fill,
                borderColor = Color.Transparent,
                textColor = label,
                isSolid = true,
            )
        }

        val idleFill = when {
            customIdleBg.isSpecified -> customIdleBg
            isDarkSurface -> Color.White.copy(alpha = 0.11f)
            isNearPureWhite -> Color(0xFFEFEFF4).copy(alpha = 0.78f)
            else -> Color.White.copy(alpha = 0.62f)
        }
        val idleBorder = when {
            isDarkSurface -> Color.White.copy(alpha = 0.20f)
            isNearPureWhite -> Color.Black.copy(alpha = 0.12f)
            else -> Color.Black.copy(alpha = 0.10f)
        }
        val idleLabel = when {
            customIdleLabel.isSpecified -> customIdleLabel
            isDarkSurface -> Color.White.copy(alpha = 0.92f)
            else -> Color(0xFF1C1C1E)
        }
        return GlassChipVisualColors(
            fillColor = idleFill,
            borderColor = idleBorder,
            textColor = idleLabel,
            isSolid = false,
        )
    }
}

private val GlassChipPillShape = ContinuousRoundedRectangle(percent = 50)

@Composable
private fun GlassFilterPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    selectedContainerColor: Color = Color.Unspecified,
    labelColor: Color = Color.Unspecified,
    selectedLabelColor: Color = Color.Unspecified,
) {
    val bgLum = MaterialTheme.colorScheme.background.luminance()
    val isDarkSurface = bgLum <= 0.5f
    val isNearPureWhite = bgLum > 0.96f
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetColors = GlassChipStylePolicy.resolve(
        isDarkSurface = isDarkSurface,
        isSelected = isSelected,
        isPressed = isPressed,
        isNearPureWhite = isNearPureWhite,
        customIdleBg = containerColor,
        customSelectedBg = selectedContainerColor,
        customIdleLabel = labelColor,
        customSelectedLabel = selectedLabelColor,
    )

    val animatedFill by animateColorAsState(
        targetValue = targetColors.fillColor,
        animationSpec = tween(durationMillis = 170),
        label = "glassChipFill",
    )
    val animatedBorder by animateColorAsState(
        targetValue = targetColors.borderColor,
        animationSpec = tween(durationMillis = 170),
        label = "glassChipBorder",
    )
    val animatedText by animateColorAsState(
        targetValue = targetColors.textColor,
        animationSpec = tween(durationMillis = 170),
        label = "glassChipText",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "glassChipScale",
    )

    // 44dp touch wrapper vertically centering the 34dp capsule pill for comfortable taps.
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(34.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(GlassChipPillShape)
                .background(animatedFill, GlassChipPillShape)
                .border(0.75.dp, animatedBorder, GlassChipPillShape)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = animatedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun <E> ChipsRow(
    chips: List<Pair<E, String>>,
    currentValue: E,
    onValueUpdate: (E) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    selectedContainerColor: Color = Color.Unspecified,
    labelColor: Color = Color.Unspecified,
    selectedLabelColor: Color = Color.Unspecified,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = AppleTokens.Gutter),
    ) {
        chips.forEach { (value, label) ->
            GlassFilterPill(
                label = label,
                isSelected = currentValue == value,
                onClick = { onValueUpdate(value) },
                containerColor = containerColor,
                selectedContainerColor = selectedContainerColor,
                labelColor = labelColor,
                selectedLabelColor = selectedLabelColor,
            )
        }
    }
}

@SuppressLint("UnusedContentLambdaTargetStateParameter")
@Composable
fun <Int> ChoiceChipsRow(
    chips: List<Pair<Int, String>>,
    options: List<Pair<OptionStats, String>>,
    selectedOption: OptionStats,
    onSelectionChange: (OptionStats) -> Unit,
    currentValue: Int,
    onValueUpdate: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
) {
    val popoverHost = LocalAppPopoverHost.current
    var menuExpanded by remember { mutableStateOf(false) }
    var chipAnchor by remember { mutableStateOf(PopoverAnchorRect(0f, 0f, 0f, 0f)) }

    LaunchedEffect(popoverHost?.isVisible) {
        if (popoverHost != null && !popoverHost.isVisible) {
            menuExpanded = false
        }
    }

    val rotationAnimation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "rotation",
    )

    val bgLum = MaterialTheme.colorScheme.background.luminance()
    val isDarkSurface = bgLum <= 0.5f
    val isNearPureWhite = bgLum > 0.96f
    val triggerInteraction = remember { MutableInteractionSource() }
    val triggerPressed by triggerInteraction.collectIsPressedAsState()
    val triggerColors = GlassChipStylePolicy.resolve(
        isDarkSurface = isDarkSurface,
        isSelected = menuExpanded,
        isPressed = triggerPressed,
        isNearPureWhite = isNearPureWhite,
        customIdleBg = containerColor,
    )
    val triggerBg by animateColorAsState(
        targetValue = triggerColors.fillColor,
        animationSpec = tween(170),
        label = "choiceTriggerBg",
    )
    val triggerBorder by animateColorAsState(
        targetValue = triggerColors.borderColor,
        animationSpec = tween(170),
        label = "choiceTriggerBorder",
    )
    val triggerContent by animateColorAsState(
        targetValue = triggerColors.textColor,
        animationSpec = tween(170),
        label = "choiceTriggerContent",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = AppleTokens.Gutter),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .captureAnchorBounds { chipAnchor = it }
                        .clickable(
                            interactionSource = triggerInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                if (popoverHost != null) {
                                    menuExpanded = true
                                    popoverHost.show(chipAnchor) { dismiss ->
                                        options.forEachIndexed { idx, option ->
                                            val isCurrent = option.first == selectedOption
                                            PopoverMenuItem(
                                                title = option.second,
                                                accentColor = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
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
                                                    onSelectionChange(option.first)
                                                    dismiss()
                                                },
                                            )
                                            if (idx < options.lastIndex) {
                                                PopoverDivider()
                                            }
                                        }
                                    }
                                } else {
                                    menuExpanded = !menuExpanded
                                }
                            },
                        ),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .height(34.dp)
                            .clip(GlassChipPillShape)
                            .background(triggerBg, GlassChipPillShape)
                            .border(0.75.dp, triggerBorder, GlassChipPillShape)
                            .padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = triggerContent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = when (selectedOption) {
                                OptionStats.WEEKS -> stringResource(id = R.string.weeks)
                                OptionStats.MONTHS -> stringResource(id = R.string.months)
                                OptionStats.YEARS -> stringResource(id = R.string.years)
                                OptionStats.CONTINUOUS -> stringResource(id = R.string.continuous)
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = triggerContent,
                            maxLines = 1,
                        )
                        Icon(
                            painter = painterResource(R.drawable.expand_more),
                            contentDescription = null,
                            tint = triggerContent,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer(rotationZ = rotationAnimation),
                        )
                    }
                }

                if (popoverHost == null) {
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = {
                            menuExpanded = false
                        },
                    ) {
                        options.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(text = option.second) },
                                onClick = {
                                    onSelectionChange(option.first)
                                    menuExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Box(
                Modifier
                    .height(22.dp)
                    .padding(horizontal = 2.dp)
                    .align(Alignment.CenterVertically)
            ) {
                VerticalDivider()
            }

            chips.forEach { (value, label) ->
                GlassFilterPill(
                    label = label,
                    isSelected = currentValue == value,
                    onClick = { onValueUpdate(value) },
                    containerColor = containerColor,
                )
            }

            Spacer(Modifier.width(4.dp))
        }
    }
}
