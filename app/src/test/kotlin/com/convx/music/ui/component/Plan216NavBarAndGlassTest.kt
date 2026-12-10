/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.convx.music.constants.LiquidGlassAdaptiveContrastKey
import com.convx.music.constants.LiquidGlassBlurRadiusKey
import com.convx.music.constants.LiquidGlassPuckColorKey
import com.convx.music.constants.LiquidGlassSidePanelEnabledKey
import com.convx.music.constants.LiquidGlassStyleKey
import com.convx.music.constants.PresetKeys
import com.convx.music.constants.presetKeyTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan216NavBarAndGlassTest {

    // --- Track A (2.16-D2): TabletSidebarNavigationPolicy ---

    @Test
    fun `resolveActiveLocalPlaylistId extracts id only on local_playlist template route`() {
        assertEquals(
            "pl_123",
            TabletSidebarNavigationPolicy.resolveActiveLocalPlaylistId(
                effectiveRoute = "local_playlist/{playlistId}",
                argumentPlaylistId = "pl_123",
            )
        )
        assertNull(
            TabletSidebarNavigationPolicy.resolveActiveLocalPlaylistId(
                effectiveRoute = "local_playlist/{playlistId}",
                argumentPlaylistId = "   ",
            )
        )
        assertNull(
            TabletSidebarNavigationPolicy.resolveActiveLocalPlaylistId(
                effectiveRoute = "local_playlist/{playlistId}",
                argumentPlaylistId = null,
            )
        )
        assertNull(
            TabletSidebarNavigationPolicy.resolveActiveLocalPlaylistId(
                effectiveRoute = "library",
                argumentPlaylistId = "pl_123",
            )
        )
    }

    @Test
    fun `decideLibraryShortcutAction pops out of child library routes and navigates fresh from outside`() {
        assertEquals(
            LibraryShortcutAction.NONE,
            TabletSidebarNavigationPolicy.decideLibraryShortcutAction(
                currentRoute = "library",
                isInsideLibraryHierarchy = true,
            )
        )
        assertEquals(
            LibraryShortcutAction.POP_TO_LIBRARY,
            TabletSidebarNavigationPolicy.decideLibraryShortcutAction(
                currentRoute = "local_playlist/{playlistId}",
                isInsideLibraryHierarchy = true,
            )
        )
        assertEquals(
            LibraryShortcutAction.NAVIGATE_FRESH_LIBRARY,
            TabletSidebarNavigationPolicy.decideLibraryShortcutAction(
                currentRoute = "home",
                isInsideLibraryHierarchy = false,
            )
        )
    }

    @Test
    fun `computeTabletBottomInset reserves space for tablet mini player pill or search bar`() {
        assertEquals(
            TabletSidebarNavigationPolicy.TabletBottomPillInset,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = true,
                hasTabletMiniPlayerPill = true,
                inSearchScreen = false,
            )
        )
        assertEquals(
            TabletSidebarNavigationPolicy.TabletBottomPillInset,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = true,
                hasTabletMiniPlayerPill = false,
                inSearchScreen = true,
            )
        )
        assertEquals(
            0.dp,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = false,
                hasTabletMiniPlayerPill = true,
                inSearchScreen = true,
            )
        )
        assertEquals(
            0.dp,
            TabletSidebarNavigationPolicy.computeTabletBottomInset(
                showTabletSidebar = true,
                hasTabletMiniPlayerPill = false,
                inSearchScreen = false,
            )
        )
    }

    @Test
    fun `shouldReserveTopAppBarInset clears empty gap on tablet top-level screens including Songs`() {
        val topLevel = listOf("home", "library")
        assertFalse(
            TabletSidebarNavigationPolicy.shouldReserveTopAppBarInset(
                showRail = true,
                effectiveRoute = "home",
                topLevelScreens = topLevel,
            )
        )
        assertFalse(
            TabletSidebarNavigationPolicy.shouldReserveTopAppBarInset(
                showRail = true,
                effectiveRoute = "songs",
                topLevelScreens = topLevel,
            )
        )
        assertTrue(
            TabletSidebarNavigationPolicy.shouldReserveTopAppBarInset(
                showRail = true,
                effectiveRoute = "settings",
                topLevelScreens = topLevel,
            )
        )
        assertTrue(
            TabletSidebarNavigationPolicy.shouldReserveTopAppBarInset(
                showRail = true,
                effectiveRoute = "local_playlist/{playlistId}",
                topLevelScreens = topLevel,
            )
        )
        assertTrue(
            TabletSidebarNavigationPolicy.shouldReserveTopAppBarInset(
                showRail = false,
                effectiveRoute = "home",
                topLevelScreens = topLevel,
            )
        )
    }

    // --- Track A (2.16-D1): PresetKeys.GLASS Reset Completeness ---

    @Test
    fun `PresetKeys GLASS covers all 25 unique keys and matches presetKeyTypes`() {
        val glassKeys = PresetKeys.GLASS
        assertEquals(25, glassKeys.size)
        assertEquals(25, glassKeys.map { it.name }.toSet().size)
        assertTrue(LiquidGlassStyleKey in glassKeys)
        assertTrue(LiquidGlassPuckColorKey in glassKeys)
        assertTrue(LiquidGlassBlurRadiusKey in glassKeys)
        assertTrue(LiquidGlassSidePanelEnabledKey in glassKeys)
        assertTrue(LiquidGlassAdaptiveContrastKey in glassKeys)
        glassKeys.forEach { key ->
            assertTrue("Missing presetKeyTypes entry for ${key.name}", key.name in presetKeyTypes)
        }
    }

    // --- Track B (2.16-U1): NavBarMaterialTokens ---

    @Test
    fun `NavBarMaterialTokens separates Light Solid puck opacity from Glass puckOpacity`() {
        val lightSolid = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = false,
            solidSurfaceColor = Color.White,
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 1f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.Black,
            accentColor = Color(0xFF0055CC),
        )
        assertTrue(lightSolid.isLightSurface)
        assertEquals(Color.Black, lightSolid.puckFillColor)
        assertEquals(0.09f, lightSolid.puckRestAlpha, 0.001f)
        assertTrue(lightSolid.islandRimColor.alpha in 0.05f..0.12f)
        assertEquals(Color(0xFF0055CC), lightSolid.selectedContentColor)
    }

    @Test
    fun `NavBarMaterialTokens handles Dark Solid and Glass modes with readable contrast fallback`() {
        val darkSolid = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = false,
            solidSurfaceColor = Color(0xFF141416),
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 0.02f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.White,
            // Very dark accent on dark surface -> must fall back to baseContentColor (White).
            accentColor = Color(0xFF1E1E22),
        )
        assertFalse(darkSolid.isLightSurface)
        assertEquals(Color.White, darkSolid.puckFillColor)
        assertEquals(0.14f, darkSolid.puckRestAlpha, 0.001f)
        assertEquals(Color.White, darkSolid.selectedContentColor)

        val lightGlass = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = true,
            solidSurfaceColor = Color.Transparent,
            surfaceTintColor = Color.White,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 0.9f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.Black,
            accentColor = Color.White, // Low contrast on light surface -> fallback to Black
        )
        assertTrue(lightGlass.isLightSurface)
        assertEquals(Color.Black, lightGlass.puckFillColor)
        assertTrue(lightGlass.puckRestAlpha in 0.07f..0.12f)
        assertEquals(Color.Black, lightGlass.selectedContentColor)

        val darkGlass = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = true,
            solidSurfaceColor = Color.Transparent,
            surfaceTintColor = Color.Black,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 0.1f,
            customPuckColor = Color.Unspecified,
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.White,
            accentColor = Color(0xFF70C5FF),
        )
        assertFalse(darkGlass.isLightSurface)
        assertEquals(Color.White, darkGlass.puckFillColor)
        assertTrue(darkGlass.puckRestAlpha in 0.12f..0.20f)
        assertEquals(Color(0xFF70C5FF), darkGlass.selectedContentColor)
    }

    // --- Track B (2.16-U1): GlassSwitchTokens ---

    @Test
    fun `GlassSwitchTokens resolves Light Dark and Disabled track colors cleanly`() {
        val lightEnabled = GlassSwitchTokens.resolveTrackColors(isLightTheme = true, enabled = true)
        val lightDisabled = GlassSwitchTokens.resolveTrackColors(isLightTheme = true, enabled = false)
        val darkEnabled = GlassSwitchTokens.resolveTrackColors(isLightTheme = false, enabled = true)

        assertEquals(Color(0xFF34C759), lightEnabled.onColor)
        assertEquals(Color(0xFF30D158), darkEnabled.onColor)
        assertTrue(lightDisabled.onColor.alpha < lightEnabled.onColor.alpha)
        assertTrue(lightDisabled.offColor.alpha < lightEnabled.offColor.alpha)
    }

    @Test
    fun `GlassSwitchTokens thumb transform is identity at rest and translucent jello while dragged`() {
        val rest = GlassSwitchTokens.computeThumbTransform(pressProgress = 0f, velocityPxPerSec = 0f)
        assertEquals(1f, rest.scaleX, 0.001f)
        assertEquals(1f, rest.scaleY, 0.001f)
        assertEquals(1f, rest.fillAlpha, 0.001f)

        val pressed = GlassSwitchTokens.computeThumbTransform(pressProgress = 1f, velocityPxPerSec = 0f)
        assertTrue(pressed.scaleX > 1.20f)
        assertTrue(pressed.scaleY > 1.20f)
        assertTrue(pressed.fillAlpha < 0.35f)

        val fastDrag = GlassSwitchTokens.computeThumbTransform(pressProgress = 1f, velocityPxPerSec = 3000f)
        assertTrue(fastDrag.scaleX > pressed.scaleX)
        assertTrue(fastDrag.scaleY < pressed.scaleY)
        assertTrue(fastDrag.scaleX in 0.90f..1.48f)
        assertTrue(fastDrag.scaleY in 0.82f..1.42f)
    }

    // --- Track B (2.16-U2): Popover Placement ---

    @Test
    fun `calculatePopoverPlacement anchors below top trigger and above bottom trigger inside safe bounds`() {
        val topPlacement = calculatePopoverPlacement(
            anchor = PopoverAnchorRect(left = 900f, top = 120f, right = 1020f, bottom = 220f),
            popupWidthPx = 500,
            popupHeightPx = 400,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            marginPx = 30,
            gapPx = 20,
            insetTopPx = 80,
            insetBottomPx = 100,
        )
        assertTrue(topPlacement.offsetY >= 220)
        assertTrue(topPlacement.offsetX >= 30 && topPlacement.offsetX + 500 <= 1050)
        assertTrue(topPlacement.transformOriginY <= 0.25f)

        val bottomPlacement = calculatePopoverPlacement(
            anchor = PopoverAnchorRect(left = 900f, top = 2100f, right = 1020f, bottom = 2200f),
            popupWidthPx = 500,
            popupHeightPx = 400,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            marginPx = 30,
            gapPx = 20,
            insetTopPx = 80,
            insetBottomPx = 100,
        )
        assertTrue(bottomPlacement.offsetY + 400 <= 2100)
        assertTrue(bottomPlacement.transformOriginY >= 0.75f)
    }

    @Test
    fun `NavBarMaterialTokens clamps customPuckColor alpha safely in Solid vs Glass`() {
        val customSolid = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = false,
            solidSurfaceColor = Color.White,
            surfaceTintColor = Color.Unspecified,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 1f,
            customPuckColor = Color(0xFF007AFF),
            configuredPuckOpacity = 0.8f,
            baseContentColor = Color.Black,
            accentColor = Color.Unspecified,
        )
        assertEquals(Color(0xFF007AFF), customSolid.puckFillColor)
        assertTrue(customSolid.puckRestAlpha in 0.10f..0.22f)

        val customGlass = NavBarMaterialTokens.resolveNavBarSurfaceColors(
            useGlass = true,
            solidSurfaceColor = Color.Transparent,
            surfaceTintColor = Color.Black,
            surfaceOpacity = 0.5f,
            fallbackBackgroundLuminance = 0.1f,
            customPuckColor = Color(0xFF007AFF),
            configuredPuckOpacity = 0.65f,
            baseContentColor = Color.White,
            accentColor = Color.Unspecified,
        )
        assertEquals(Color(0xFF007AFF), customGlass.puckFillColor)
        assertEquals(0.65f, customGlass.puckRestAlpha, 0.001f)
    }

    @Test
    fun `GlassPopupSurfaceDefaults and ConvxBottomSheetDefaults keep consistent surface contracts`() {
        val base = GlassEffectConfig(surfaceTintColor = Color.White, surfaceOpacity = 0.15f)
        val dark = GlassPopupSurfaceDefaults.darkGlassConfig(base)
        assertEquals(GlassPopupSurfaceDefaults.DarkSurfaceTint, dark.surfaceTintColor)
        assertEquals(0.56f, dark.surfaceOpacity, 0.001f)

        val sheetShape = ConvxBottomSheetDefaults.Shape
        assertEquals(sheetShape.topStart, sheetShape.topEnd)
        assertEquals(sheetShape.bottomStart, sheetShape.bottomEnd)
    }
}
