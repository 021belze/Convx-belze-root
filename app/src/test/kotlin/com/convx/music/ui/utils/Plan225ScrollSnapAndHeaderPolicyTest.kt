package com.convx.music.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan225ScrollSnapAndHeaderPolicyTest {

    @Test
    fun `shouldCancelSmoothFling ignores sub-pixel rounding while catching real edge impact`() {
        // Sub-pixel rounding or minor nested-scroll delta must NEVER falsely brake mid-glide
        assertFalse(shouldCancelSmoothFling(delta = 2.0f, consumed = 1.4f))
        assertFalse(shouldCancelSmoothFling(delta = 10.0f, consumed = 9.2f))
        assertFalse(shouldCancelSmoothFling(delta = 0.4f, consumed = 0f))

        // Full edge stop (0 consumed) cancels immediately
        assertTrue(shouldCancelSmoothFling(delta = 12.0f, consumed = 0f))
        assertTrue(shouldCancelSmoothFling(delta = -12.0f, consumed = 0f))

        // Partial-consumption edge hit (e.g. 5px remaining of 20px delta) cancels on the same frame
        assertTrue(shouldCancelSmoothFling(delta = 20.0f, consumed = 5.0f))
        assertTrue(shouldCancelSmoothFling(delta = -20.0f, consumed = -4.0f))
    }

    @Test
    fun `resolveSnapTargetOffset snaps directionally on real flick and to nearest column on gentle release`() {
        val lower = -120f
        val upper = 300f

        // Real forward flick (positive velocity) -> next column
        assertEquals(upper, resolveSnapTargetOffset(velocity = 1400f, lowerBound = lower, upperBound = upper), 0.001f)
        // Real backward flick (negative velocity) -> previous column
        assertEquals(lower, resolveSnapTargetOffset(velocity = -1400f, lowerBound = lower, upperBound = upper), 0.001f)

        // Gentle drag release (0 velocity or small finger-lift tremor within deadzone) -> nearest column (-120f)
        assertEquals(lower, resolveSnapTargetOffset(velocity = 0f, lowerBound = lower, upperBound = upper), 0.001f)
        assertEquals(lower, resolveSnapTargetOffset(velocity = 85f, lowerBound = lower, upperBound = upper), 0.001f)
        assertEquals(lower, resolveSnapTargetOffset(velocity = -85f, lowerBound = lower, upperBound = upper), 0.001f)

        // Dragged past midpoint -> nearest column is upper (+90f vs -330f)
        assertEquals(90f, resolveSnapTargetOffset(velocity = -40f, lowerBound = -330f, upperBound = 90f), 0.001f)
    }

    @Test
    fun `resolveSnapTargetOffset handles infinite edge bounds safely`() {
        assertEquals(0f, resolveSnapTargetOffset(0f, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(180f, resolveSnapTargetOffset(-1000f, Float.NEGATIVE_INFINITY, 180f), 0.001f)
        assertEquals(-180f, resolveSnapTargetOffset(1000f, -180f, Float.POSITIVE_INFINITY), 0.001f)
    }
}
