/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import android.content.res.Configuration
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalConfiguration
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.utils.FluidMotion

/**
 * The long-press actions, as an overlay rather than a bottom sheet.
 *
 * Same [MenuState] and therefore the same call sites: every `menuState.show { … }` in the
 * app goes through here or through [BottomSheetMenu] depending on one preference, and
 * neither the menus themselves nor the ~30 places that open them know which is in use.
 *
 * A dim rather than a blur behind it. Blurring the whole window every frame a menu is
 * open is real GPU cost for a surface that is about to be covered anyway, and sampling
 * the app backdrop from a root-level overlay is exactly the RenderNode cycle the glass
 * chrome has to avoid elsewhere. The dim reads the same and costs nothing.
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
    val expandOrigin = TransformOrigin(0.5f, if (isLandscape) 0.5f else 0.92f)

    fun dismiss() {
        focusManager.clearFocus()
        state.isVisible = false
    }

    AnimatedVisibility(
        visible = state.isVisible,
        enter = fadeIn(tween(durationMillis = 180, easing = FluidMotion.Travel)),
        exit = fadeOut(tween(durationMillis = 160, easing = FastOutLinearInEasing)),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isLightPopup) Color.Black.copy(alpha = 0.30f) else ScrimColor)
                // No ripple and no indication: the scrim is a dismiss target, not a
                // button, and a ripple spreading across the whole window on every
                // outside tap looks like a bug.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = ::dismiss,
                ),
            contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
        ) {
            BackHandler(onBack = ::dismiss)

            // The scrim fades (above); the Large Glass Popup expands with Apple-style fluid motion
            // via animateEnterExit on the outer AnimatedVisibility scope (avoids nested AnimatedVisibility
            // killing the opening scaleIn animation).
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
                            .padding(horizontal = if (isLandscape) 16.dp else 12.dp, vertical = if (isLandscape) 6.dp else 12.dp)
                            .animateEnterExit(
                                enter = scaleIn(
                                    initialScale = 0.86f,
                                    transformOrigin = expandOrigin,
                                    animationSpec = spring(dampingRatio = 0.70f, stiffness = 520f),
                                ) + slideInVertically(
                                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 520f),
                                    initialOffsetY = { if (isLandscape) it / 14 else it / 8 },
                                ) + fadeIn(tween(durationMillis = 160, easing = FluidMotion.Travel)),
                                exit = scaleOut(
                                    targetScale = 0.90f,
                                    transformOrigin = expandOrigin,
                                    animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing),
                                ) + fadeOut(tween(durationMillis = 140, easing = FastOutLinearInEasing)),
                            )
                            .widthIn(max = maxWidth)
                            .heightIn(max = maxHeight)
                            .fillMaxWidth()
                            .glassPopupSurface(
                                shape = cardShape,
                                useGlass = useGlass,
                                glassConfig = glassConfig,
                                isLight = isLightPopup,
                            )
                            // Swallows taps so a press on the menu itself does not reach the
                            // scrim's dismiss handler underneath.
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            // Deliberately NOT verticalScroll: the menus put a LazyColumn inside
                            // this Column, and a lazy list measured inside a scrolling parent gets
                            // an infinite height constraint and throws. The menus scroll
                            // themselves; this Column only has to stay bounded, which the
                            // fillMaxSize parent and heightIn guarantee.
                            .padding(horizontal = if (isLandscape) 14.dp else 16.dp, vertical = if (isLandscape) 8.dp else 12.dp),
                        content = { state.content(this) },
                    )
                }
            }
        }
    }
}

/** Heavy enough that the list behind reads as dismissed, light enough to keep context. */
private val ScrimColor = Color.Black.copy(alpha = 0.55f)

/** Beyond this the action rows stretch into a very wide, hard-to-scan line on a tablet. */
private val MenuMaxWidth = 560.dp
