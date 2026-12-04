package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingOverlayAnchorPolicyTest {
    @Test
    fun leftDockKeepsLauncherPositionDuringExpansion() {
        val expanded = FloatingOverlayAnchorPolicy.resizedOrigin(
            currentX = 0, currentY = 200, oldWidth = 48, oldHeight = 48,
            newWidth = 180, newHeight = 156, dockLeft = true
        )
        assertEquals(0, expanded.x)
        assertEquals(146, expanded.y)
        assertEquals(24, expanded.x + 24)
        assertEquals(224, expanded.y + 78)
    }

    @Test
    fun rightDockKeepsLauncherPositionDuringExpansion() {
        val expanded = FloatingOverlayAnchorPolicy.resizedOrigin(
            currentX = 360, currentY = 200, oldWidth = 48, oldHeight = 48,
            newWidth = 180, newHeight = 156, dockLeft = false
        )
        assertEquals(228, expanded.x)
        assertEquals(146, expanded.y)
        assertEquals(384, expanded.x + 180 - 24)
        assertEquals(224, expanded.y + 78)
    }

    @Test
    fun collapseRestoresExactRestingOrigin() {
        val collapsed = FloatingOverlayAnchorPolicy.resizedOrigin(
            currentX = 228, currentY = 146, oldWidth = 180, oldHeight = 156,
            newWidth = 48, newHeight = 48, dockLeft = false
        )
        assertEquals(360, collapsed.x)
        assertEquals(200, collapsed.y)
    }
}
