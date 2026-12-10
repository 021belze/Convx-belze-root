/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan219SolidNavHomeAndMotionTest {

    @Test
    fun `shouldPuckUseBackdropRefraction disables refraction when glass surface is solid`() {
        assertFalse(
            NavBarMaterialTokens.shouldPuckUseBackdropRefraction(
                useGlass = true,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 1.0f,
            )
        )
        assertFalse(
            NavBarMaterialTokens.shouldPuckUseBackdropRefraction(
                useGlass = true,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = NavBarMaterialTokens.SOLID_GLASS_OPACITY_THRESHOLD,
            )
        )
        assertFalse(
            NavBarMaterialTokens.shouldPuckUseBackdropRefraction(
                useGlass = false,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.35f,
            )
        )
        assertFalse(
            NavBarMaterialTokens.shouldPuckUseBackdropRefraction(
                useGlass = true,
                style = GlassStyle.TRANSPARENT,
                renderEffectSupported = true,
                surfaceOpacity = 0.35f,
            )
        )
        assertTrue(
            NavBarMaterialTokens.shouldPuckUseBackdropRefraction(
                useGlass = true,
                style = GlassStyle.LIQUID,
                renderEffectSupported = true,
                surfaceOpacity = 0.55f,
            )
        )
    }

    @Test
    fun `resolveEffectivePureBlack yields to light custom background`() {
        assertFalse(
            NavBarMaterialTokens.resolveEffectivePureBlack(
                pureBlackEnabled = true,
                effectiveDark = false,
            )
        )
        assertTrue(
            NavBarMaterialTokens.resolveEffectivePureBlack(
                pureBlackEnabled = true,
                effectiveDark = true,
            )
        )
        assertFalse(
            NavBarMaterialTokens.resolveEffectivePureBlack(
                pureBlackEnabled = false,
                effectiveDark = true,
            )
        )
    }

    @Test
    fun `GlassSwitchTokens preserves bounded overshoot and lively liquid lift scale`() {
        assertEquals(1.06f, GlassSwitchTokens.clampOvershootFraction(1.06f), 0.0001f)
        assertEquals(-0.06f, GlassSwitchTokens.clampOvershootFraction(-0.06f), 0.0001f)
        assertEquals(1.10f, GlassSwitchTokens.clampOvershootFraction(1.45f), 0.0001f)
        assertEquals(-0.10f, GlassSwitchTokens.clampOvershootFraction(-0.50f), 0.0001f)

        val rest = GlassSwitchTokens.computeThumbTransform(pressProgress = 0f, velocityPxPerSec = 0f)
        val tappedPeak = GlassSwitchTokens.computeThumbTransform(pressProgress = 1f, velocityPxPerSec = 1150f)

        assertEquals(1f, rest.scaleX, 0.0001f)
        assertEquals(1f, rest.scaleY, 0.0001f)
        assertTrue(tappedPeak.scaleX > 1.35f)
        assertTrue(tappedPeak.scaleY > 1.20f)
        assertTrue(tappedPeak.fillAlpha < 0.30f)
    }
}
