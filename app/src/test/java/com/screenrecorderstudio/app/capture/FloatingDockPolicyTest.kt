package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingDockPolicyTest {
    @Test
    fun docksToNearestVerticalEdgeAndPreservesReleaseHeight() {
        val left = FloatingDockPolicy.target(
            currentX = 120, currentY = 430, width = 48, height = 48,
            boundsLeft = 0, boundsTop = 24, boundsRight = 1080, boundsBottom = 2280
        )
        val right = FloatingDockPolicy.target(
            currentX = 820, currentY = 610, width = 48, height = 48,
            boundsLeft = 0, boundsTop = 24, boundsRight = 1080, boundsBottom = 2280
        )
        assertTrue(left.dockLeft)
        assertEquals(0, left.x)
        assertEquals(430, left.y)
        assertFalse(right.dockLeft)
        assertEquals(1032, right.x)
        assertEquals(610, right.y)
    }

    @Test
    fun keepsBubbleInsideVerticalInsetsWhenReleasedNearScreenEdge() {
        val top = FloatingDockPolicy.target(
            currentX = 10, currentY = -30, width = 48, height = 48,
            boundsLeft = 8, boundsTop = 24, boundsRight = 1072, boundsBottom = 2280
        )
        val bottom = FloatingDockPolicy.target(
            currentX = 10, currentY = 2300, width = 48, height = 48,
            boundsLeft = 8, boundsTop = 24, boundsRight = 1072, boundsBottom = 2280
        )
        assertEquals(24, top.y)
        assertEquals(2232, bottom.y)
    }

    @Test
    fun centerTieDocksToRightInsteadOfOscillating() {
        val result = FloatingDockPolicy.target(
            currentX = 516, currentY = 500, width = 48, height = 48,
            boundsLeft = 0, boundsTop = 0, boundsRight = 1080, boundsBottom = 2280
        )
        assertFalse(result.dockLeft)
        assertEquals(1032, result.x)
    }
}
