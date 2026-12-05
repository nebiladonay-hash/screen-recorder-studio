package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.sqrt

class FloatingMenuGeometryTest {
    private val safeBounds = FloatingMenuGeometry.Bounds(0, 24, 400, 800)

    @Test
    fun rightDockedLauncherRemainsAtItsExactScreenAnchorWhenFanOpens() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 352, compactY = 400, compactSize = 48, launcherSize = 42,
            expandedWidth = 204, expandedHeight = 204, dockLeft = false, bounds = safeBounds
        )
        assertEquals(196, frame.x)
        assertEquals(376, frame.x + frame.width - 24)
        assertEquals(424, frame.y + 102 + frame.launcherOffsetY)
    }

    @Test
    fun leftDockedLauncherRemainsAtItsExactScreenAnchorWhenFanOpens() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0, compactY = 400, compactSize = 48, launcherSize = 42,
            expandedWidth = 204, expandedHeight = 204, dockLeft = true, bounds = safeBounds
        )
        assertEquals(0, frame.x)
        assertEquals(24, frame.x + 24)
        assertEquals(403, frame.y + 102 + frame.launcherOffsetY)
    }

    @Test
    fun verticalClampingChangesLocalAnchorOffsetInsteadOfMovingLauncher() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0, compactY = 30, compactSize = 48, launcherSize = 42,
            expandedWidth = 204, expandedHeight = 204, dockLeft = true, bounds = safeBounds
        )
        assertEquals(24, frame.y)
        assertEquals(54, frame.y + 102 + frame.launcherOffsetY)
    }

    @Test
    fun recordingPillUsesACompactHorizontalFrameAndKeepsEdgeAnchor() {
        val left = FloatingMenuGeometry.expandedFrame(
            compactX = 0, compactY = 400, compactSize = 48, launcherSize = 42,
            expandedWidth = 210, expandedHeight = 48, dockLeft = true, bounds = safeBounds
        )
        val right = FloatingMenuGeometry.expandedFrame(
            compactX = 352, compactY = 400, compactSize = 48, launcherSize = 42,
            expandedWidth = 210, expandedHeight = 48, dockLeft = false, bounds = safeBounds
        )
        assertEquals(0, left.x)
        assertEquals(190, right.x)
        assertEquals(210, left.width)
        assertEquals(48, left.height)
        assertEquals(400, left.y)
        assertEquals(376, right.x + right.width - 24)
    }

    @Test
    fun radialActionsHaveEqualRadiusAndAngularSpacingOnBothEdges() {
        for (dockLeft in listOf(false, true)) {
            val offsets = FloatingMenuGeometry.radialActionOffsets(72f, dockLeft)
            assertEquals(4, offsets.size)
            offsets.map { sqrt(it.x * it.x + it.y * it.y) }
                .forEach { assertEquals(72f, it, 0.001f) }
            val angles = offsets.map { Math.toDegrees(atan2(it.y.toDouble(), kotlin.math.abs(it.x.toDouble()))) }
            for (index in 0 until angles.lastIndex) {
                assertEquals(40.0, angles[index + 1] - angles[index], 0.001)
            }
            if (dockLeft) assertTrue(offsets.all { it.x > 0f })
            else assertTrue(offsets.all { it.x < 0f })
        }
    }
}
