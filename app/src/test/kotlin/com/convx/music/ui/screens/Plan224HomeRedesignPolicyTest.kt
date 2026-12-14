package com.convx.music.ui.screens

import androidx.compose.ui.graphics.Color
import com.convx.music.ui.component.GlassChipStylePolicy
import com.convx.music.ui.component.HomeCardStylePolicy
import com.convx.music.ui.utils.CleanRowPressPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan224HomeRedesignPolicyTest {

    @Test
    fun `GlassChipStylePolicy is translucent glass at idle and solid when selected or pressed`() {
        val darkIdle = GlassChipStylePolicy.resolve(isDarkSurface = true, isSelected = false, isPressed = false)
        assertFalse(darkIdle.isSolid)
        assertTrue(darkIdle.fillColor.alpha in 0.05f..0.25f)
        assertTrue(darkIdle.borderColor.alpha > 0f)

        val darkSelected = GlassChipStylePolicy.resolve(isDarkSurface = true, isSelected = true, isPressed = false)
        assertTrue(darkSelected.isSolid)
        assertEquals(Color.White, darkSelected.fillColor)
        assertEquals(Color.Transparent, darkSelected.borderColor)
        assertTrue(darkSelected.textColor.red < 0.2f)

        val lightPressed = GlassChipStylePolicy.resolve(isDarkSurface = false, isSelected = false, isPressed = true)
        assertTrue(lightPressed.isSolid)
        assertEquals(Color(0xFF1C1C1E), lightPressed.fillColor)
        assertEquals(Color.White, lightPressed.textColor)
    }

    @Test
    fun `GlassChipStylePolicy stays visible on Pure White preset and handles translucent custom selection`() {
        val pureWhiteIdle = GlassChipStylePolicy.resolve(
            isDarkSurface = false,
            isSelected = false,
            isPressed = false,
            isNearPureWhite = true,
        )
        assertFalse(pureWhiteIdle.isSolid)
        assertNotEquals("Idle chip on Pure White must not be pure white", Color.White.red to Color.White.green, pureWhiteIdle.fillColor.red to pureWhiteIdle.fillColor.green)
        assertTrue(pureWhiteIdle.borderColor.alpha >= 0.12f)

        // Low-alpha white customSelectedBg on dark hero must keep white text, not dark ink
        val darkTranslucentSelected = GlassChipStylePolicy.resolve(
            isDarkSurface = true,
            isSelected = true,
            isPressed = false,
            customSelectedBg = Color.White.copy(alpha = 0.2f),
        )
        assertEquals(Color.White, darkTranslucentSelected.textColor)
    }

    @Test
    fun `CleanRowPressPolicy has zero idle highlight and subtle non-zero press highlight`() {
        assertEquals(0f, CleanRowPressPolicy.targetHighlightAlpha(isPressed = false, isDarkSurface = true), 0.0001f)
        assertEquals(0f, CleanRowPressPolicy.targetHighlightAlpha(isPressed = false, isDarkSurface = false), 0.0001f)

        val darkPressed = CleanRowPressPolicy.targetHighlightAlpha(isPressed = true, isDarkSurface = true)
        val lightPressed = CleanRowPressPolicy.targetHighlightAlpha(isPressed = true, isDarkSurface = false)
        assertTrue(darkPressed in 0.06f..0.18f)
        assertTrue(lightPressed in 0.05f..0.15f)
    }

    @Test
    fun `HomeCardStylePolicy uses adaptive hairline rims for Light and Dark surfaces`() {
        val darkRim = HomeCardStylePolicy.rimColor(isDarkSurface = true)
        val lightRim = HomeCardStylePolicy.rimColor(isDarkSurface = false)
        assertEquals(1f, darkRim.red, 0.001f)
        assertEquals(0f, lightRim.red, 0.001f)
        assertTrue(darkRim.alpha in 0.08f..0.20f)
        assertTrue(lightRim.alpha in 0.05f..0.15f)
    }
}
