package com.convx.music.ui.component

import androidx.compose.ui.graphics.TransformOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan222PopupMotionAndSwipeTest {

    @Test
    fun resolveMenuTransformOriginFallsBackWhenTouchMissingOrPanelZero() {
        val noTouch = resolveMenuTransformOrigin(
            touchX = 900f,
            touchY = 1800f,
            hasTouch = false,
            panelLeft = 40f,
            panelTop = 1200f,
            panelWidth = 1000f,
            panelHeight = 900f,
            fallbackX = 0.5f,
            fallbackY = 0.94f,
        )
        assertEquals(TransformOrigin(0.5f, 0.94f), noTouch)

        val zeroSize = resolveMenuTransformOrigin(
            touchX = 900f,
            touchY = 1800f,
            hasTouch = true,
            panelLeft = 40f,
            panelTop = 1200f,
            panelWidth = 0f,
            panelHeight = 900f,
            fallbackX = 0.5f,
            fallbackY = 0.5f,
        )
        assertEquals(TransformOrigin(0.5f, 0.5f), zeroSize)
    }

    @Test
    fun resolveMenuTransformOriginBiasesHorizontallyWithinSafeBoundsAndLocksY() {
        val farRight = resolveMenuTransformOrigin(
            touchX = 1200f,
            touchY = 300f,
            hasTouch = true,
            panelLeft = 40f,
            panelTop = 1200f,
            panelWidth = 1000f,
            panelHeight = 900f,
            fallbackX = 0.5f,
            fallbackY = 0.94f,
            horizontalBias = 0.45f,
        )
        assertTrue(farRight.pivotFractionX in 0.5f..0.78f)
        assertEquals(0.725f, farRight.pivotFractionX, 0.001f)
        assertEquals(0.94f, farRight.pivotFractionY, 0.001f)

        val farLeft = resolveMenuTransformOrigin(
            touchX = 0f,
            touchY = 100f,
            hasTouch = true,
            panelLeft = 100f,
            panelTop = 1200f,
            panelWidth = 1000f,
            panelHeight = 900f,
            fallbackX = 0.5f,
            fallbackY = 0.94f,
            horizontalBias = 0.45f,
        )
        assertTrue(farLeft.pivotFractionX in 0.22f..0.5f)
        assertEquals(0.275f, farLeft.pivotFractionX, 0.001f)
        assertEquals(0.94f, farLeft.pivotFractionY, 0.001f)
    }

    @Test
    fun shouldDismissPopupBySwipeRespectsDistanceAndVelocityThresholds() {
        // Panel height 800px -> 25% = 200px, maxThreshold = 350px -> threshold = 200px
        assertFalse(shouldDismissPopupBySwipe(0f, 3000f, 800f, 350f, 2200f))
        assertFalse(shouldDismissPopupBySwipe(-10f, 3000f, 800f, 350f, 2200f))
        assertFalse(shouldDismissPopupBySwipe(120f, 400f, 800f, 350f, 2200f))
        assertTrue(shouldDismissPopupBySwipe(200f, 0f, 800f, 350f, 2200f))

        // Tall panel 2000px -> 25% = 500px capped at maxThreshold = 350px
        assertTrue(shouldDismissPopupBySwipe(350f, 0f, 2000f, 350f, 2200f))

        // Fast downward flick dismisses even with short drag
        assertTrue(shouldDismissPopupBySwipe(40f, 2400f, 800f, 350f, 2200f))

        // Strong upward flick cancels dismiss even past distance threshold
        assertFalse(shouldDismissPopupBySwipe(260f, -2400f, 800f, 350f, 2200f))
    }

    @Test
    fun computeSwipeDismissScrimMultiplierDecreasesMonotonicallyAndHandlesZeroHeight() {
        assertEquals(1f, computeSwipeDismissScrimMultiplier(0f, 800f), 0.001f)
        assertEquals(1f, computeSwipeDismissScrimMultiplier(100f, 0f), 0.001f)

        val mid = computeSwipeDismissScrimMultiplier(400f, 800f)
        val full = computeSwipeDismissScrimMultiplier(800f, 800f)
        val over = computeSwipeDismissScrimMultiplier(1200f, 800f)

        assertTrue(mid < 1f && mid > 0.35f)
        assertEquals(0.35f, full, 0.001f)
        assertEquals(0.35f, over, 0.001f)
    }
}
