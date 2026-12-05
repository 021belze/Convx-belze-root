package com.convx.music.ui.component.floatingtabbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingTabBarScrollConnectionTest {

    private fun newTopOnlyConnection(initialIsInline: Boolean = false) = FloatingTabBarScrollConnection(
        initialIsInline = initialIsInline,
        scrollThresholdPx = 100f,
        expandThresholdPx = 50f,
        inlineBehavior = FloatingTabBarInlineBehavior.ExpandedAtTopOnly,
    )

    @Test
    fun `ExpandedAtTopOnly collapses when scrolling away from top`() {
        val conn = newTopOnlyConnection(initialIsInline = false)
        conn.onPreScroll(Offset(0f, -20f), NestedScrollSource.UserInput)
        conn.onPostScroll(consumed = Offset(0f, -20f), available = Offset.Zero, source = NestedScrollSource.UserInput)
        assertTrue("should collapse once content consumes scroll", conn.isInline)
    }

    @Test
    fun `ExpandedAtTopOnly stays inline while scrolling up mid-list`() {
        val conn = newTopOnlyConnection(initialIsInline = true)
        conn.onPreScroll(Offset(0f, 120f), NestedScrollSource.UserInput)
        conn.onPostScroll(consumed = Offset(0f, 120f), available = Offset.Zero, source = NestedScrollSource.UserInput)
        assertTrue("must remain inline until list reaches top", conn.isInline)
    }

    @Test
    fun `ExpandedAtTopOnly expands only when unconsumed upward scroll hits top`() {
        val conn = newTopOnlyConnection(initialIsInline = true)
        conn.onPreScroll(Offset(0f, 30f), NestedScrollSource.UserInput)
        conn.onPostScroll(consumed = Offset(0f, 20f), available = Offset(0f, 10f), source = NestedScrollSource.UserInput)
        assertFalse("should expand when upward scroll is unconsumed at top", conn.isInline)
    }

    @Test
    fun `ExpandedAtTopOnly also expands when fling hits top`() {
        val conn = newTopOnlyConnection(initialIsInline = true)
        conn.onPostScroll(consumed = Offset.Zero, available = Offset(0f, 4f), source = NestedScrollSource.SideEffect)
        assertFalse("fling reaching top should expand bar", conn.isInline)
    }

    @Test
    fun `ExpandedAtTopOnly ignores sub-pixel noise`() {
        val conn = newTopOnlyConnection(initialIsInline = true)
        conn.onPostScroll(consumed = Offset.Zero, available = Offset(0f, 0.2f), source = NestedScrollSource.UserInput)
        assertTrue("noise below AtTopSlopPx must not expand", conn.isInline)
    }

    @Test
    fun `manual expand resists residual fling during grace window then yields to finger drag`() {
        var fakeTimeNs = 1_000_000_000L
        val conn = newTopOnlyConnection(initialIsInline = true).also { it.clockNs = { fakeTimeNs } }

        conn.expand()
        assertFalse("manual expand opens bar in place", conn.isInline)

        // Residual fling 50ms later must NOT re-collapse the manually expanded bar.
        fakeTimeNs += 50_000_000L
        conn.onPostScroll(consumed = Offset(0f, -18f), available = Offset.Zero, source = NestedScrollSource.SideEffect)
        assertFalse("residual fling inside grace window must not collapse", conn.isInline)

        // Deliberate finger drag immediately collapses even inside the grace window.
        conn.onPostScroll(consumed = Offset(0f, -18f), available = Offset.Zero, source = NestedScrollSource.UserInput)
        assertTrue("deliberate UserInput scroll collapses immediately", conn.isInline)
    }
}
