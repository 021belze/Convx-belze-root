package com.convx.music.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioral invariant tests for Plan 2.20:
 * - 1-toggle Solid NavBar keeping Real Liquid Glass Puck (`LOCAL_SOLID_TABS_ONLY`)
 * - Unified Liquid Glass config helpers (`forPlayerSurface`, `forPopupSurface`, `scaledLensDp`, `scaledCompactBlurDp`)
 * - Main Player center-balanced popover placement (`preferCenterBalance = true`) vs anchored (`false`)
 * - Search morph pill height parity with `GlassCircleButton` (`44.dp`)
 */
class Plan220SolidPillPopoverAndLookaheadTest {

    @Test
    fun `resolveNavBarPuckGlassMode keeps real glass puck on solid navbar and disables only when global glass is off`() {
        assertEquals(
            NavBarPuckGlassMode.LOCAL_SOLID_TABS_ONLY,
            NavBarMaterialTokens.resolveNavBarPuckGlassMode(
                globalGlassEnabled = true,
                navBarGlassEnabled = false,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.5f,
            ),
        )
        assertEquals(
            NavBarPuckGlassMode.LOCAL_SOLID_TABS_ONLY,
            NavBarMaterialTokens.resolveNavBarPuckGlassMode(
                globalGlassEnabled = true,
                navBarGlassEnabled = true,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.95f,
            ),
        )
        assertEquals(
            NavBarPuckGlassMode.COMBINED_BACKDROP,
            NavBarMaterialTokens.resolveNavBarPuckGlassMode(
                globalGlassEnabled = true,
                navBarGlassEnabled = true,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.45f,
            ),
        )
        assertEquals(
            NavBarPuckGlassMode.FLAT,
            NavBarMaterialTokens.resolveNavBarPuckGlassMode(
                globalGlassEnabled = false,
                navBarGlassEnabled = false,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.5f,
            ),
        )
        assertEquals(
            NavBarPuckGlassMode.FLAT,
            NavBarMaterialTokens.resolveNavBarPuckGlassMode(
                globalGlassEnabled = true,
                navBarGlassEnabled = true,
                style = GlassStyle.TRANSPARENT,
                renderEffectSupported = true,
                surfaceOpacity = 0.5f,
            ),
        )
    }

    @Test
    fun `forPlayerSurface never renders white glass over dark player artwork`() {
        val lightThemeBase = GlassEffectConfig(
            blurRadius = 6f,
            vibrancy = 1.4f,
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.85f,
            textColor = Color.Black,
        )

        val darkPlayer = lightThemeBase.forPlayerSurface(darkBackdrop = true)
        assertTrue(darkPlayer.surfaceTintColor.luminance() < 0.05f)
        assertEquals(Color.White, darkPlayer.textColor)
        assertTrue(darkPlayer.surfaceOpacity in 0.22f..0.38f)
        assertEquals(6f, darkPlayer.blurRadius, 0.001f)
        assertEquals(1.4f, darkPlayer.vibrancy, 0.001f)

        val lightPlayer = lightThemeBase.forPlayerSurface(darkBackdrop = false)
        assertTrue(lightPlayer.surfaceTintColor.luminance() > 0.85f)
        assertTrue(lightPlayer.textColor.luminance() < 0.05f)
        assertTrue(lightPlayer.surfaceOpacity in 0.35f..0.52f)
    }

    @Test
    fun `forPopupSurface preserves user blur lens tint and clamps opacity into readable range`() {
        val customPink = Color(0xFFFFD6E8)
        val base = GlassEffectConfig(
            blurRadius = 12f,
            vibrancy = 1.6f,
            lensHeight = 0.8f,
            lensAmount = 0.9f,
            chromaticAberration = true,
            surfaceTintColor = customPink,
            surfaceOpacity = 0.0f,
        )
        val popupMin = base.forPopupSurface(isLight = false)
        assertEquals(12f, popupMin.blurRadius, 0.001f)
        assertEquals(1.6f, popupMin.vibrancy, 0.001f)
        assertEquals(0.8f, popupMin.lensHeight, 0.001f)
        assertEquals(0.9f, popupMin.lensAmount, 0.001f)
        assertTrue(popupMin.chromaticAberration)
        assertEquals(customPink, popupMin.surfaceTintColor)
        assertEquals(0.28f, popupMin.surfaceOpacity, 0.001f)

        val popupMax = base.copy(surfaceTintColor = Color.Unspecified, surfaceOpacity = 1.0f)
            .forPopupSurface(isLight = true)
        assertTrue(popupMax.surfaceTintColor.luminance() > 0.85f)
        assertEquals(0.68f, popupMax.surfaceOpacity, 0.001f)
    }

    @Test
    fun `scaledLensDp and scaledCompactBlurDp scale with sliders within safe bounds`() {
        val low = GlassEffectConfig(blurRadius = 0f, lensHeight = 0.05f, lensAmount = 0.05f)
        val (lowH, lowA) = low.scaledLensDp(10f, 14f)
        assertEquals(4.5f, lowH, 0.01f)
        assertEquals(6.3f, lowA, 0.01f)
        assertEquals(1.5f, low.scaledCompactBlurDp(6f, minDp = 1.5f, maxDp = 14f), 0.01f)

        val high = GlassEffectConfig(blurRadius = 30f, lensHeight = 1.0f, lensAmount = 1.0f)
        val (highH, highA) = high.scaledLensDp(10f, 14f)
        assertEquals(16.5f, highH, 0.01f)
        assertEquals(23.1f, highA, 0.01f)
        assertEquals(14f, high.scaledCompactBlurDp(6f, minDp = 1.5f, maxDp = 14f), 0.01f)
    }

    @Test
    fun `calculatePopoverPlacement center balances tall main player popup without slamming into status bar`() {
        val viewportW = 1080
        val viewportH = 2250
        val insetTop = 90
        val insetBottom = 120
        val margin = 42
        val gap = 30
        val popupW = 828
        val popupH = 1545 // ~515dp at 3x density
        // Main Player right-side ⋯ trigger around 62% screen height
        val anchor = PopoverAnchorRect(left = 918f, top = 1360f, right = 1038f, bottom = 1480f)

        val centered = calculatePopoverPlacement(
            anchor = anchor,
            popupWidthPx = popupW,
            popupHeightPx = popupH,
            viewportWidthPx = viewportW,
            viewportHeightPx = viewportH,
            marginPx = margin,
            gapPx = gap,
            insetLeftPx = 0,
            insetTopPx = insetTop,
            insetRightPx = 0,
            insetBottomPx = insetBottom,
            preferCenterBalance = true,
        )
        val anchored = calculatePopoverPlacement(
            anchor = anchor,
            popupWidthPx = popupW,
            popupHeightPx = popupH,
            viewportWidthPx = viewportW,
            viewportHeightPx = viewportH,
            marginPx = margin,
            gapPx = gap,
            insetLeftPx = 0,
            insetTopPx = insetTop,
            insetRightPx = 0,
            insetBottomPx = insetBottom,
            preferCenterBalance = false,
        )

        val safeTop = insetTop + margin
        // Center-balanced Main Player popup leaves breathing room below status bar and pulls inward horizontally
        assertTrue(centered.offsetY > safeTop + 100)
        assertTrue(centered.offsetX < anchored.offsetX)
        // Non-center-balanced anchored placement stays right-aligned near trigger
        assertEquals(1038 - popupW, anchored.offsetX)
    }

    @Test
    fun `GlassMorphSearchDefaults uses 44dp matching GlassCircleButton and 160ms focus delay`() {
        assertEquals(44.dp, GlassMorphSearchDefaults.PillHeight)
        assertEquals(44.dp, GlassMorphSearchDefaults.CollapsedSize)
        assertEquals(160L, GlassMorphSearchDefaults.FocusDelayMs)
    }
}
