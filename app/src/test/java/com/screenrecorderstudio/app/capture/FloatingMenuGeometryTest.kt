package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertEquals(326, frame.y)
        assertEquals(0, frame.launcherOffsetY)
        assertEquals(320, frame.x + frame.width - 40)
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
}
