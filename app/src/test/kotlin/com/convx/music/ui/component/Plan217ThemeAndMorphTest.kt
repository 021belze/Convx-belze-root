/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.convx.music.ui.theme.appleLightSurfaces
import com.convx.music.ui.theme.flatText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan217ThemeAndMorphTest {

    // --- Track A (2.17-D1): PureBlackHeroBackground gating in Light vs Dark ---

    @Test
    fun `resolveEffectiveHeroTint never forces black in Light Mode even when pureBlackHero is true`() {
        val lightTint = Color(0xFFF2F2F7)
        assertEquals(
            lightTint,
            resolveEffectiveHeroTint(
                tint = lightTint,
                pureBlackHero = true,
                isDarkTheme = false,
            )
        )
        assertEquals(
            Color.Black,
            resolveEffectiveHeroTint(
                tint = Color(0xFF1A2230),
                pureBlackHero = true,
                isDarkTheme = true,
            )
        )
        assertEquals(
            Color(0xFF1A2230),
            resolveEffectiveHeroTint(
                tint = Color(0xFF1A2230),
                pureBlackHero = false,
                isDarkTheme = true,
            )
        )
    }

    // --- Track A (2.17-D1): Apple Light Mode Surfaces & flatText Hierarchy ---

    @Test
    fun `appleLightSurfaces provides soft grouped light canvas with elevated white cards`() {
        val scheme = lightColorScheme().appleLightSurfaces()
        assertEquals(Color(0xFFF2F2F7), scheme.background)
        assertEquals(Color(0xFFF2F2F7), scheme.surface)
        assertEquals(Color.White, scheme.surfaceContainer)
        assertEquals(Color.White, scheme.surfaceContainerHigh)
        assertTrue(scheme.surfaceContainerHigh.luminance() > scheme.background.luminance())
        assertTrue(scheme.surfaceContainerHighest.luminance() < scheme.surfaceContainerHigh.luminance())
    }

    @Test
    fun `flatText preserves readable secondary hierarchy instead of flattening all roles identically`() {
        val customText = Color(0xFF1C1C1E)
        val flattened = darkColorScheme().flatText(customText)
        assertEquals(customText, flattened.onSurface)
        assertEquals(customText, flattened.onBackground)
        assertEquals(customText, flattened.primary)
        assertTrue(flattened.onSurfaceVariant.alpha < flattened.onSurface.alpha)
        assertTrue(flattened.secondary.alpha < flattened.onSurface.alpha)
        assertEquals(Color.White, flattened.onPrimary)
    }

    // --- Track B (2.17-U1): Adaptive Light Frosted vs Dark Smoked Glass Popup ---

    @Test
    fun `GlassPopupSurfaceDefaults palette adapts cleanly between Light Frosted and Dark Smoked`() {
        val light = GlassPopupSurfaceDefaults.palette(isLight = true)
        val dark = GlassPopupSurfaceDefaults.palette(isLight = false)

        assertTrue(light.isLight)
        assertTrue(light.surfaceTint.luminance() > 0.8f)
        assertTrue(light.contentColor.luminance() < 0.1f)
        assertEquals(Color(0xFFD32F2F), light.errorColor)

        assertFalse(dark.isLight)
        assertTrue(dark.surfaceTint.luminance() < 0.1f)
        assertEquals(Color.White, dark.contentColor)
        assertEquals(Color(0xFFFF6961), dark.errorColor)
    }

    @Test
    fun `NavBarMaterialTokens aligns default untinted glass luminance across light and dark`() {
        val lightGlass = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = true,
            solidSurfaceColor = Color.Transparent,
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.45f,
            fallbackBackgroundLuminance = 0.65f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.Black,
            accentColor = Color.Unspecified,
        )
        assertTrue(lightGlass.isLightSurface)
        assertTrue(lightGlass.effectiveLuminance > 0.65f)

        val darkGlass = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = true,
            solidSurfaceColor = Color.Transparent,
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.45f,
            fallbackBackgroundLuminance = 0.25f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.White,
            accentColor = Color.Unspecified,
        )
        assertFalse(darkGlass.isLightSurface)
        assertTrue(darkGlass.effectiveLuminance < 0.25f)
    }

    // --- Track B (2.17-U2): GlassMorphSearchDefaults ---

    @Test
    fun `GlassMorphSearchDefaults keeps consistent 44dp capsule morph dimensions matching GlassCircleButton`() {
        assertEquals(44.dp, GlassMorphSearchDefaults.PillHeight)
        assertEquals(44.dp, GlassMorphSearchDefaults.CollapsedSize)
        assertEquals(0f, GlassMorphSearchDefaults.resolveSearchPillProgress(false), 0.001f)
        assertEquals(1f, GlassMorphSearchDefaults.resolveSearchPillProgress(true), 0.001f)
    }
}
