package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.sqrt

class FloatingMenuGeometryTest {
    private val safeBounds = FloatingMenuGeometry.Bounds(0, 24, 400, 800)

    @Test
    fun rightDockedLauncherStaysAtItsCollapsedScreenCoordinate() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 312,
            compactY = 400,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 180,
            expandedHeight = 196,
            dockLeft = false,
            bounds = safeBounds
        )

        assertEquals(180, frame.x)
        assertEquals(320, frame.x + frame.width - 40)
        assertEquals(340, frame.x + frame.width - 20)
        assertEquals(326, frame.y)
        assertEquals(0, frame.launcherOffsetY)
        assertEquals(404, frame.y + (196 - 40) / 2 + frame.launcherOffsetY)
    }

    @Test
    fun leftDockedLauncherKeepsItsHorizontalOrigin() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0,
            compactY = 400,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 180,
            expandedHeight = 196,
            dockLeft = true,
            bounds = safeBounds
        )

        assertEquals(0, frame.x)
        assertEquals(20, frame.x + 20)
        assertEquals(404, frame.y + (196 - 40) / 2 + frame.launcherOffsetY)
    }

    @Test
    fun topClampingDoesNotMoveTheLauncher() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0,
            compactY = 30,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 180,
            expandedHeight = 196,
            dockLeft = true,
            bounds = safeBounds
        )

        assertEquals(24, frame.y)
        assertEquals(34, frame.y + (196 - 40) / 2 + frame.launcherOffsetY)
    }

    @Test
    fun rightDockedRecordingToolbarKeepsTheLauncherAnchorAndHorizontalFrame() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 352,
            compactY = 400,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 224,
            expandedHeight = 64,
            dockLeft = false,
            bounds = safeBounds
        )

        assertEquals(176, frame.x)
        assertEquals(360, frame.x + frame.width - 40)
        assertEquals(224, frame.width)
        assertEquals(64, frame.height)
        assertEquals(380, frame.x + frame.width - 20)
    }

    @Test
    fun leftDockedRecordingToolbarKeepsTheLauncherAnchorAndHorizontalFrame() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0,
            compactY = 400,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 224,
            expandedHeight = 64,
            dockLeft = true,
            bounds = safeBounds
        )

        assertEquals(0, frame.x)
        assertEquals(20, frame.x + 20)
        assertEquals(224, frame.width)
        assertEquals(64, frame.height)
    }

    @Test
    fun bottomClampingDoesNotMoveTheLauncher() {
        val frame = FloatingMenuGeometry.expandedFrame(
            compactX = 0,
            compactY = 760,
            compactSize = 48,
            launcherSize = 40,
            expandedWidth = 180,
            expandedHeight = 196,
            dockLeft = true,
            bounds = safeBounds
        )

        assertEquals(604, frame.y)
        assertEquals(764, frame.y + (196 - 40) / 2 + frame.launcherOffsetY)
        assertTrue(frame.y + frame.height <= safeBounds.bottom)
    }

    @Test
    fun collapseKeepsTheExpandedFrameEdgeAndLauncherCenter() {
        val right = FloatingMenuGeometry.collapsedOrigin(
            expandedX = 176,
            expandedY = 392,
            expandedWidth = 224,
            expandedHeight = 64,
            compactSize = 48,
            dockLeft = false,
            launcherOffsetY = 0
        )
        assertEquals(352, right.first)
        assertEquals(400, right.second)

        val left = FloatingMenuGeometry.collapsedOrigin(
            expandedX = 0,
            expandedY = 300,
            expandedWidth = 224,
            expandedHeight = 64,
            compactSize = 48,
            dockLeft = true,
            launcherOffsetY = 12
        )
        assertEquals(0, left.first)
        assertEquals(320, left.second)
    }

    @Test
    fun radialActionsHaveEqualRadiusAndAngularSpacingOnBothEdges() {
        for (dockLeft in listOf(false, true)) {
            val offsets = FloatingMenuGeometry.radialActionOffsets(88f, dockLeft)
            assertEquals(4, offsets.size)
            val radii = offsets.map { sqrt(it.x * it.x + it.y * it.y) }
            radii.forEach { assertEquals(88f, it, 0.001f) }

            val angles = offsets.map { Math.toDegrees(atan2(it.y.toDouble(), kotlin.math.abs(it.x.toDouble()))) }
            for (index in 0 until angles.lastIndex) {
                assertEquals(40.0, angles[index + 1] - angles[index], 0.001)
            }
            if (dockLeft) {
                assertTrue(offsets.all { it.x > 0f })
            } else {
                assertTrue(offsets.all { it.x < 0f })
            }
        }
    }
}
