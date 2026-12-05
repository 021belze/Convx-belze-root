package com.convx.music.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassPopoverPlacementTest {

    private val viewportW = 1080
    private val viewportH = 2400
    private val margin = 36
    private val gap = 24
    private val popupW = 720
    private val popupH = 900

    @Test
    fun topRightAnchorPlacesPopupBelowAndPointsOriginTopRight() {
        val anchor = PopoverAnchorRect(left = 940f, top = 160f, right = 1040f, bottom = 260f)
        val placement = calculatePopoverPlacement(anchor, popupW, popupH, viewportW, viewportH, margin, gap)

        assertTrue(placement.offsetY >= anchor.bottom.toInt())
        assertTrue(placement.offsetX + popupW <= viewportW - margin)
        assertTrue(placement.transformOriginX > 0.7f)
        assertTrue(placement.transformOriginY < 0.25f)
    }

    @Test
    fun midRightAnchorPlacesPopupOnRightWithoutClipping() {
        val anchor = PopoverAnchorRect(left = 920f, top = 1350f, right = 1020f, bottom = 1450f)
        val placement = calculatePopoverPlacement(anchor, popupW, popupH, viewportW, viewportH, margin, gap)

        assertTrue(placement.offsetX >= margin)
        assertTrue(placement.offsetX + popupW <= viewportW - margin)
        assertTrue(placement.offsetY >= margin)
        assertTrue(placement.offsetY + popupH <= viewportH - margin)
    }

    @Test
    fun bottomCenterAnchorPlacesPopupAboveAndPointsOriginBottomCenter() {
        val anchor = PopoverAnchorRect(left = 490f, top = 2120f, right = 590f, bottom = 2220f)
        val placement = calculatePopoverPlacement(anchor, popupW, popupH, viewportW, viewportH, margin, gap)

        assertTrue(placement.offsetY + popupH <= anchor.top.toInt())
        assertEquals(0.5f, placement.transformOriginX, 0.12f)
        assertTrue(placement.transformOriginY > 0.75f)
    }

    @Test
    fun narrowScreenClampsWithinSafeMargins() {
        val narrowW = 760
        val narrowPopupW = 640
        val anchor = PopoverAnchorRect(left = 10f, top = 10f, right = 90f, bottom = 90f)
        val placement = calculatePopoverPlacement(anchor, narrowPopupW, 600, narrowW, 1200, margin, gap)

        assertTrue(placement.offsetX >= margin)
        assertTrue(placement.offsetX + narrowPopupW <= narrowW - margin)
        assertTrue(placement.transformOriginX in 0.08f..0.92f)
        assertTrue(placement.transformOriginY in 0.08f..0.92f)
    }

    @Test
    fun widePopupOnUltraNarrowViewportCentersCleanly() {
        val narrowW = 760
        val widePopupW = 700
        val anchor = PopoverAnchorRect(left = 10f, top = 10f, right = 90f, bottom = 90f)
        val placement = calculatePopoverPlacement(anchor, widePopupW, 600, narrowW, 1200, margin, gap)

        assertEquals(30, placement.offsetX)
        assertTrue(placement.offsetX + widePopupW <= narrowW)
    }

    @Test
    fun midScreenAnchorRespectsLargeTopNotchInset() {
        val anchor = PopoverAnchorRect(left = 920f, top = 1320f, right = 1020f, bottom = 1420f)
        val notchInsetTop = 140
        val tallPopupH = 1280
        val placement = calculatePopoverPlacement(
            anchor = anchor,
            popupWidthPx = popupW,
            popupHeightPx = tallPopupH,
            viewportWidthPx = viewportW,
            viewportHeightPx = viewportH,
            marginPx = margin,
            gapPx = gap,
            insetTopPx = notchInsetTop,
        )

        assertTrue(placement.offsetY >= notchInsetTop + margin)
        assertTrue(placement.offsetY + tallPopupH <= viewportH - margin)
    }

    @Test
    fun landscapeAnchorRespectsSideDisplayCutoutInsets() {
        val landscapeW = 2400
        val landscapeH = 1080
        val sideInset = 120
        val smallPopupH = 720
        val anchor = PopoverAnchorRect(left = 20f, top = 80f, right = 110f, bottom = 160f)
        val placement = calculatePopoverPlacement(
            anchor = anchor,
            popupWidthPx = popupW,
            popupHeightPx = smallPopupH,
            viewportWidthPx = landscapeW,
            viewportHeightPx = landscapeH,
            marginPx = margin,
            gapPx = gap,
            insetLeftPx = sideInset,
            insetRightPx = sideInset,
        )

        assertTrue(placement.offsetX >= sideInset + margin)
        assertTrue(placement.offsetX + popupW <= landscapeW - sideInset - margin)
    }
}
