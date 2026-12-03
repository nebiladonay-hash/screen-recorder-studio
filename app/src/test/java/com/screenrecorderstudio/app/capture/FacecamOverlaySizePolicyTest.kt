package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class FacecamOverlaySizePolicyTest {
    @Test
    fun pinchResizeClampsToMinimumAndMaximumUserSizes() {
        assertEquals(
            FacecamOverlaySizePolicy.MIN_WIDTH_DP * 2,
            FacecamOverlaySizePolicy.scaledWidthPx(180 * 2, 0.1f, 2f)
        )
        assertEquals(
            FacecamOverlaySizePolicy.MAX_WIDTH_DP * 2,
            FacecamOverlaySizePolicy.scaledWidthPx(180 * 2, 4f, 2f)
        )
    }

    @Test
    fun circleRemainsSquareAndRectangleRemainsFourByThree() {
        assertEquals(360, FacecamOverlaySizePolicy.heightPx(360, FacecamOptionsPolicy.CIRCLE))
        assertEquals(270, FacecamOverlaySizePolicy.heightPx(360, FacecamOptionsPolicy.RECTANGLE))
    }

    @Test
    fun resizeKeepsWindowCenterStable() {
        assertEquals(60, FacecamOverlaySizePolicy.centeredOffset(100, 180, 260))
        assertEquals(140, FacecamOverlaySizePolicy.centeredOffset(100, 180, 100))
    }

    @Test
    fun persistedSizeIsStoredInBoundedDp() {
        assertEquals(180, FacecamOverlaySizePolicy.widthDp(360, 2f))
        assertEquals(112, FacecamOverlaySizePolicy.widthDp(80, 2f))
        assertEquals(280, FacecamOverlaySizePolicy.widthDp(900, 2f))
    }
}
