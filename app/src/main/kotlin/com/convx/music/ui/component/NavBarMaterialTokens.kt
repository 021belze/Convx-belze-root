/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.util.lerp
import kotlin.math.max
import kotlin.math.min

@Immutable
enum class NavBarPuckGlassMode {
    /** Translucent glass bar: puck refracts both `appBackdrop` and `tabsBackdrop`. */
    COMBINED_BACKDROP,
    /** Solid bar (toggle OFF or opacity >= 92%) with global glass ON: puck refracts ONLY solid `tabsBackdrop` (zero Home bleed). */
    LOCAL_SOLID_TABS_ONLY,
    /** Global glass OFF or unsupported/transparent style: flat non-refractive puck. */
    FLAT,
}

@Immutable
internal data class NavBarMaterialColors(
    val effectiveLuminance: Float,
    val isLightSurface: Boolean,
    val islandRimColor: Color,
    val puckFillColor: Color,
    val puckRestAlpha: Float,
    val puckRimColor: Color,
    val selectedContentColor: Color,
    val unselectedContentColor: Color,
)

internal object NavBarMaterialTokens {
    /**
     * Once a glass surface reaches >= 92% opacity it reads as a solid island:
     * keeping the puck on backdrop refraction would punch a transparent window
     * through the solid island (revealing artwork underneath on Home).
     */
    const val SOLID_GLASS_OPACITY_THRESHOLD = 0.92f

    fun resolveNavBarPuckGlassMode(
        globalGlassEnabled: Boolean,
        navBarGlassEnabled: Boolean,
        style: GlassStyle,
        renderEffectSupported: Boolean,
        surfaceOpacity: Float,
    ): NavBarPuckGlassMode {
        if (!globalGlassEnabled) return NavBarPuckGlassMode.FLAT
        if (shouldUseTranslucentGlassFallback(style, renderEffectSupported)) {
            return NavBarPuckGlassMode.FLAT
        }
        return if (navBarGlassEnabled && surfaceOpacity.coerceIn(0f, 1f) < SOLID_GLASS_OPACITY_THRESHOLD) {
            NavBarPuckGlassMode.COMBINED_BACKDROP
        } else {
            NavBarPuckGlassMode.LOCAL_SOLID_TABS_ONLY
        }
    }

    fun shouldPuckUseBackdropRefraction(
        useGlass: Boolean,
        style: GlassStyle,
        renderEffectSupported: Boolean,
        surfaceOpacity: Float,
    ): Boolean = resolveNavBarPuckGlassMode(
        globalGlassEnabled = useGlass,
        navBarGlassEnabled = useGlass,
        style = style,
        renderEffectSupported = renderEffectSupported,
        surfaceOpacity = surfaceOpacity,
    ) == NavBarPuckGlassMode.COMBINED_BACKDROP

    fun resolveEffectivePureBlack(
        pureBlackEnabled: Boolean,
        effectiveDark: Boolean,
    ): Boolean = pureBlackEnabled && effectiveDark

    fun resolveNavBarSurfaceColors(
        useGlass: Boolean,
        solidSurfaceColor: Color,
        surfaceTintColor: Color,
        surfaceOpacity: Float,
        fallbackBackgroundLuminance: Float,
        customPuckColor: Color,
        configuredPuckOpacity: Float,
        baseContentColor: Color,
        accentColor: Color,
    ): NavBarMaterialColors {
        val clampedSurfaceOpacity = surfaceOpacity.coerceIn(0f, 1f)
        val clampedFallbackLum = fallbackBackgroundLuminance.coerceIn(0f, 1f)
        val effectiveLuminance = if (!useGlass) {
            solidSurfaceColor.luminance()
        } else if (surfaceTintColor.isSpecified) {
            lerp(clampedFallbackLum, surfaceTintColor.luminance(), clampedSurfaceOpacity)
        } else {
            val defaultGlassTintLum = if (clampedFallbackLum > 0.5f) 0.96f else 0.07f
            lerp(clampedFallbackLum, defaultGlassTintLum, clampedSurfaceOpacity)
        }

        val isLightSurface = effectiveLuminance >= 0.55f

        val islandRimColor = if (isLightSurface) {
            Color.Black.copy(alpha = if (useGlass) 0.08f else 0.09f)
        } else {
            Color.White.copy(alpha = if (useGlass) 0.14f else 0.10f)
        }

        val puckFillColor: Color
        val puckRestAlpha: Float
        val puckRimColor: Color

        if (!useGlass) {
            if (customPuckColor.isSpecified) {
                puckFillColor = customPuckColor
                puckRestAlpha = (configuredPuckOpacity * 0.22f).coerceIn(0.10f, 0.22f)
            } else if (isLightSurface) {
                puckFillColor = Color.Black
                puckRestAlpha = 0.09f
            } else {
                puckFillColor = Color.White
                puckRestAlpha = 0.14f
            }
            puckRimColor = if (isLightSurface) {
                Color.Black.copy(alpha = 0.06f)
            } else {
                Color.White.copy(alpha = 0.12f)
            }
        } else {
            if (customPuckColor.isSpecified) {
                puckFillColor = customPuckColor
                puckRestAlpha = configuredPuckOpacity.coerceIn(0f, 1f)
                puckRimColor = if (isLightSurface) {
                    Color.White.copy(alpha = 0.45f)
                } else {
                    Color.White.copy(alpha = 0.18f)
                }
            } else if (isLightSurface) {
                puckFillColor = Color.Black
                puckRestAlpha = (configuredPuckOpacity * 0.12f).coerceIn(0.07f, 0.12f)
                puckRimColor = Color.White.copy(alpha = 0.55f)
            } else {
                puckFillColor = Color.White
                puckRestAlpha = (configuredPuckOpacity * 0.20f).coerceIn(0.12f, 0.20f)
                puckRimColor = Color.White.copy(alpha = 0.18f)
            }
        }

        val selectedContentColor = if (
            accentColor.isSpecified &&
            contrastRatio(accentColor.luminance(), effectiveLuminance) >= 2.5f
        ) {
            accentColor
        } else {
            baseContentColor
        }

        val unselectedContentColor = baseContentColor.copy(alpha = 0.66f)

        return NavBarMaterialColors(
            effectiveLuminance = effectiveLuminance,
            isLightSurface = isLightSurface,
            islandRimColor = islandRimColor,
            puckFillColor = puckFillColor,
            puckRestAlpha = puckRestAlpha,
            puckRimColor = puckRimColor,
            selectedContentColor = selectedContentColor,
            unselectedContentColor = unselectedContentColor,
        )
    }

    private fun contrastRatio(lumA: Float, lumB: Float): Float {
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
