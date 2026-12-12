/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.convx.music.constants.LibraryFilter
import com.convx.music.ui.theme.argbToHsl
import com.convx.music.ui.theme.colorContrastRatio
import com.convx.music.ui.theme.flatText
import com.convx.music.ui.theme.resolveAdaptiveCustomTextColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class Plan218TrackADebuggingTest {

    // --- 2.18-D1: Tablet sidebar navigation recovery ---

    @Test
    fun `tapping Library from global secondary routes pops or navigates fresh instead of sticking`() {
        val secondaryRoutes = listOf("stats", "history", "listen_together_from_topbar", "settings", "settings/appearance")
        for (route in secondaryRoutes) {
            assertTrue("Expected $route to be recognized as secondary", TabletSidebarNavigationPolicy.isGlobalSecondaryRoute(route))
            val action = TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = route,
                targetRoute = "library",
                isTargetSelected = false,
                currentLibraryFilter = LibraryFilter.LIBRARY,
                wasSearchOverlayOpen = false,
            )
            assertEquals(
                "Tapping Library from $route must recover cleanly",
                RailTabNavigationAction.POP_TO_DESTINATION_OR_NAVIGATE_FRESH,
                action,
            )
        }
    }

    @Test
    fun `tapping Library from library subpages including local_folder pops cleanly`() {
        val subpages = listOf(
            "auto_playlist/cached",
            "local_playlist/42",
            "cache_playlist/all",
            "top_playlist/50",
            "local_music",
            "local_folder/music",
        )
        for (route in subpages) {
            val action = TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = route,
                targetRoute = "library",
                isTargetSelected = false,
                currentLibraryFilter = LibraryFilter.LIBRARY,
            )
            assertEquals(
                "Tapping Library from $route should pop back to Library",
                RailTabNavigationAction.POP_TO_DESTINATION_OR_NAVIGATE_FRESH,
                action,
            )
        }
    }

    @Test
    fun `tapping active tab while dismissing search overlay returns NONE instead of scrolling or resetting`() {
        assertEquals(
            RailTabNavigationAction.NONE,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "library",
                targetRoute = "library",
                isTargetSelected = true,
                currentLibraryFilter = LibraryFilter.SONGS,
                wasSearchOverlayOpen = true,
            ),
        )
        assertEquals(
            RailTabNavigationAction.NONE,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "home",
                targetRoute = "home",
                isTargetSelected = true,
                currentLibraryFilter = LibraryFilter.LIBRARY,
                wasSearchOverlayOpen = true,
            ),
        )
    }

    @Test
    fun `tapping Library while already on Library resets filter first then scrolls to top`() {
        assertEquals(
            RailTabNavigationAction.RESET_LIBRARY_FILTER,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "library",
                targetRoute = "library",
                isTargetSelected = true,
                currentLibraryFilter = LibraryFilter.ALBUMS,
                wasSearchOverlayOpen = false,
            ),
        )
        assertEquals(
            RailTabNavigationAction.SCROLL_TO_TOP,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "library",
                targetRoute = "library",
                isTargetSelected = true,
                currentLibraryFilter = LibraryFilter.LIBRARY,
                wasSearchOverlayOpen = false,
            ),
        )
    }

    @Test
    fun `switching between primary tabs uses NAVIGATE_WITH_RESTORE`() {
        assertEquals(
            RailTabNavigationAction.NAVIGATE_WITH_RESTORE,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "home",
                targetRoute = "library",
                isTargetSelected = false,
                currentLibraryFilter = LibraryFilter.LIBRARY,
            ),
        )
        assertEquals(
            RailTabNavigationAction.NAVIGATE_WITH_RESTORE,
            TabletSidebarNavigationPolicy.decideRailTabNavigation(
                liveRoute = "library",
                targetRoute = "home",
                isTargetSelected = false,
                currentLibraryFilter = LibraryFilter.LIBRARY,
            ),
        )
    }

    // --- 2.18-D1: Light Mode Hero Tint richness + monochrome neutrality ---

    @Test
    fun `asDeepTint preserves achromatic neutrality so monochrome covers never turn salmon in Light Mode`() {
        val neutralGrey = Color(0xFF7A7A7A)
        val deep = neutralGrey.asDeepTint()
        val soft = deep.asSoftLightTint()
        val deepHsl = FloatArray(3).also { argbToHsl(deep.toArgb(), it) }
        val softHsl = FloatArray(3).also { argbToHsl(soft.toArgb(), it) }

        assertEquals(0f, deepHsl[1], 0.01f)
        assertEquals(0f, softHsl[1], 0.01f)
        assertTrue("Neutral soft light tint must stay bright for dark text", soft.luminance() >= 0.56f)
    }

    @Test
    fun `asSoftLightTint keeps rich chromatic saturation and guarantees bright luminance across hues`() {
        val deepSamples = listOf(
            Color(0xFF5D5E33), // olive (cached playlist cover)
            Color(0xFF1F3B73), // deep blue
            Color(0xFF7A1E2B), // crimson
            Color(0xFF6B4C18), // warm amber
            Color(0xFF1F6644), // forest green
        )
        for (sample in deepSamples) {
            val soft = sample.asDeepTint().asSoftLightTint()
            val hsl = FloatArray(3).also { argbToHsl(soft.toArgb(), it) }
            assertTrue("Expected chromatic saturation >= 0.30 for $sample, got ${hsl[1]}", hsl[1] >= 0.30f)
            assertTrue("Expected luminance >= 0.56 for $sample, got ${soft.luminance()}", soft.luminance() >= 0.56f)
        }
    }

    // --- 2.18-D2: Custom Theme Adaptive Text Color & Material3 Token Sync ---

    @Test
    fun `resolveAdaptiveCustomTextColor preserves blue hue on green background instead of falling back to pink`() {
        val blueText = 0xFF1E88E5.toInt()
        val greenBgs = listOf(
            0xFF1B5E20.toInt(), // dark forest green
            0xFF4CAF50.toInt(), // mid material green
            0xFFC8E6C9.toInt(), // light pastel green
        )
        val baseBlueHsl = FloatArray(3).also { argbToHsl(blueText, it) }

        for (bg in greenBgs) {
            val resolved = resolveAdaptiveCustomTextColor(blueText, bg)
            val resolvedArgb = resolved.toArgb()
            val contrast = colorContrastRatio(resolvedArgb, bg)
            val resolvedHsl = FloatArray(3).also { argbToHsl(resolvedArgb, it) }
            val hueDelta = minOf(
                abs(resolvedHsl[0] - baseBlueHsl[0]),
                360f - abs(resolvedHsl[0] - baseBlueHsl[0]),
            )

            assertTrue("Contrast on green bg ${bg.toString(16)} must be >= 4.5, got $contrast", contrast >= 4.5)
            assertTrue("Hue must stay blue (delta <= 15 deg), got ${resolvedHsl[0]} (delta $hueDelta)", hueDelta <= 15f)
            // Must never be Loopin accent pink (~350 deg)
            assertFalse("Must not snap to pink hue", resolvedHsl[0] > 320f || resolvedHsl[0] < 20f)
        }
    }

    @Test
    fun `resolveAdaptiveCustomTextColor prevents black-on-black and white-on-white lockout`() {
        val onBlack = resolveAdaptiveCustomTextColor(0xFF000000.toInt(), 0xFF0A0A0A.toInt())
        assertTrue(colorContrastRatio(onBlack.toArgb(), 0xFF0A0A0A.toInt()) >= 4.5)

        val onWhite = resolveAdaptiveCustomTextColor(0xFFFFFFFF.toInt(), 0xFFF5F5F5.toInt())
        assertTrue(colorContrastRatio(onWhite.toArgb(), 0xFFF5F5F5.toInt()) >= 4.5)
    }

    @Test
    fun `flatText adapts all Material3 container, outline, and inverse tokens to custom text color`() {
        val customBlue = Color(0xFF1E88E5)
        val scheme = darkColorScheme().flatText(customBlue)

        assertEquals(customBlue, scheme.primary)
        assertEquals(customBlue, scheme.onSurface)
        assertEquals(customBlue, scheme.inversePrimary)
        assertEquals(customBlue, scheme.surfaceTint)
        assertEquals(customBlue.copy(alpha = 0.78f), scheme.onSurfaceVariant)
        assertEquals(customBlue.copy(alpha = 0.34f), scheme.outline)
        assertEquals(customBlue.copy(alpha = 0.16f), scheme.outlineVariant)
        assertTrue(scheme.primaryContainer != darkColorScheme().primaryContainer)
        assertTrue(scheme.secondaryContainer != darkColorScheme().secondaryContainer)
        assertTrue(scheme.tertiaryContainer != darkColorScheme().tertiaryContainer)
    }

    @Test
    fun `HeroBackground wash and bottom gradient respect rich subpage tint without leaking global pink`() {
        val richOliveTint = Color(0xFF5D5E33)
        val lightPastelTint = Color(0xFFF2F2F7)

        assertFalse("Rich artwork tint must NOT be bleached by light wash", shouldApplyLightHeroWash(richOliveTint))
        assertTrue("Light pastel tint may use light wash", shouldApplyLightHeroWash(lightPastelTint))

        // Bottom gradient on dark/empty downloads page must derive from effectiveTint (neutral/olive),
        // never leaking Loopin accent pink (~350 deg hue).
        val darkBlackBottom = resolveHeroBottomGradientColor(Color.Black)
        val blackHsl = FloatArray(3).also { argbToHsl(darkBlackBottom.toArgb(), it) }
        assertEquals(0f, blackHsl[1], 0.01f)

        val oliveBottom = resolveHeroBottomGradientColor(richOliveTint)
        val oliveHsl = FloatArray(3).also { argbToHsl(oliveBottom.toArgb(), it) }
        assertTrue("Olive bottom gradient must keep olive hue (~60 deg), got ${oliveHsl[0]}", oliveHsl[0] in 45f..75f)
        assertTrue("Olive bottom gradient must be darker than tint", oliveBottom.luminance() < richOliveTint.luminance())
    }
}
