package com.convx.music

import com.convx.music.ui.component.FULL_QUALITY_BLUR_DP
import com.convx.music.ui.component.GlassEffectConfig
import com.convx.music.ui.component.GlassStyle
import com.convx.music.ui.component.MIN_GLASS_RESOLUTION_SCALE
import com.convx.music.ui.component.backdrop.GlassPoolScale
import com.convx.music.ui.component.glassResolutionScale
import com.convx.music.ui.component.hasActiveAppBackdropConsumer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan27PerfAndSafetyTest {

    @Test
    fun `GlassStyle TRANSPARENT disables backdrop capture and consumer`() {
        val config = GlassEffectConfig(
            globalEnabled = true,
            style = GlassStyle.TRANSPARENT,
            navBarEnabled = true,
            miniPlayerEnabled = true,
            sidePanelEnabled = true,
            playerEnabled = true,
        )
        assertFalse(config.requiresBackdropCapture)
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = true,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = true,
            )
        )
    }

    @Test
    fun `GlassStyle LIQUID and BLUR require backdrop capture only when globalEnabled`() {
        assertTrue(GlassEffectConfig(globalEnabled = true, style = GlassStyle.LIQUID).requiresBackdropCapture)
        assertTrue(GlassEffectConfig(globalEnabled = true, style = GlassStyle.BLUR).requiresBackdropCapture)
        assertFalse(GlassEffectConfig(globalEnabled = false, style = GlassStyle.LIQUID).requiresBackdropCapture)
        assertFalse(GlassEffectConfig(globalEnabled = false, style = GlassStyle.BLUR).requiresBackdropCapture)
    }

    @Test
    fun `orphan playerEnabled does not force root backdrop capture on Home`() {
        val config = GlassEffectConfig(
            globalEnabled = true,
            style = GlassStyle.LIQUID,
            playerEnabled = true,
            navBarEnabled = false,
            miniPlayerEnabled = false,
            sidePanelEnabled = false,
        )
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
            )
        )
    }

    @Test
    fun `settings subscreen without chrome does not trigger root backdrop capture`() {
        val config = GlassEffectConfig()
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
            )
        )
    }

    @Test
    fun `phone nav bar activates root backdrop consumer when enabled`() {
        val config = GlassEffectConfig(navBarEnabled = true, miniPlayerEnabled = false, sidePanelEnabled = false)
        assertTrue(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
            )
        )
    }

    @Test
    fun `tablet sidebar activates root backdrop consumer when enabled`() {
        val config = GlassEffectConfig(navBarEnabled = false, miniPlayerEnabled = false, sidePanelEnabled = true)
        assertTrue(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = true,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
            )
        )
    }

    @Test
    fun `tablet mini player pill activates root backdrop consumer when mini player glass enabled`() {
        val config = GlassEffectConfig(navBarEnabled = false, miniPlayerEnabled = true, sidePanelEnabled = false)
        assertTrue(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = true,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = true,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
            )
        )
    }

    @Test
    fun `full player DEFAULT background activates root backdrop consumer when expanded`() {
        val config = GlassEffectConfig(navBarEnabled = false, miniPlayerEnabled = false, sidePanelEnabled = false)
        assertTrue(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = true,
            )
        )
    }

    @Test
    fun `WebView route or disallowed glass suppresses root backdrop consumer`() {
        val config = GlassEffectConfig()
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = true,
                inWebViewRoute = true,
                showPhoneNavBar = true,
                showTabletSidebar = true,
                hasStandaloneMiniPlayer = true,
                hasTabletMiniPlayerPill = true,
                isTabletSearchOpen = true,
                hasPlayerDefaultGlass = true,
            )
        )
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = config,
                glassAllowed = false,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = true,
                hasStandaloneMiniPlayer = true,
                hasTabletMiniPlayerPill = true,
                isTabletSearchOpen = true,
                hasPlayerDefaultGlass = true,
            )
        )
    }

    @Test
    fun `glassResolutionScale uses tuned ramp constants safely`() {
        assertEquals(8f, FULL_QUALITY_BLUR_DP, 0.001f)
        assertEquals(0.30f, MIN_GLASS_RESOLUTION_SCALE, 0.001f)
        assertEquals(0.5f, GlassPoolScale, 0.001f)
        assertEquals(1f, glassResolutionScale(0f), 0.001f)
        assertEquals(0.825f, glassResolutionScale(2f), 0.001f)
        assertEquals(0.30f, glassResolutionScale(8f), 0.001f)
        assertEquals(0.30f, glassResolutionScale(100f), 0.001f)
    }

    @Test
    fun `hasActiveGlassMenu activates root backdrop only when navBarEnabled and not TRANSPARENT or WebView`() {
        val liquidNavOn = GlassEffectConfig(
            globalEnabled = true,
            style = GlassStyle.LIQUID,
            navBarEnabled = true,
            miniPlayerEnabled = false,
            sidePanelEnabled = false,
            playerEnabled = false,
        )
        assertTrue(
            hasActiveAppBackdropConsumer(
                config = liquidNavOn,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasActiveGlassMenu = true,
            )
        )
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = liquidNavOn,
                glassAllowed = true,
                inWebViewRoute = true,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasActiveGlassMenu = true,
            )
        )
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = liquidNavOn.copy(navBarEnabled = false),
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasActiveGlassMenu = true,
            )
        )
        assertFalse(
            hasActiveAppBackdropConsumer(
                config = liquidNavOn.copy(style = GlassStyle.TRANSPARENT),
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasActiveGlassMenu = true,
            )
        )
    }
}
