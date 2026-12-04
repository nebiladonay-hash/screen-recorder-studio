package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingMenuMotionPolicyTest {
    @Test
    fun closingActionsMoveIntoLauncherShrinkAndFade() {
        val open = FloatingMenuMotionPolicy.actionVisuals(1f)
        assertEquals(1f, open.offsetFraction, 0f)
        assertEquals(1f, open.scale, 0f)
        assertEquals(1f, open.alpha, 0f)

        val halfway = FloatingMenuMotionPolicy.actionVisuals(0.5f)
        assertEquals(0.5f, halfway.offsetFraction, 0f)
        assertEquals(0.775f, halfway.scale, 0.001f)
        assertTrue(halfway.alpha < 0.5f)

        val closed = FloatingMenuMotionPolicy.actionVisuals(0f)
        assertEquals(0f, closed.offsetFraction, 0f)
        assertEquals(0.55f, closed.scale, 0f)
        assertEquals(0f, closed.alpha, 0f)
    }

    @Test
    fun actionMotionClampsProgressOutsideAnimationRange() {
        assertEquals(
            FloatingMenuMotionPolicy.actionVisuals(0f),
            FloatingMenuMotionPolicy.actionVisuals(-1f)
        )
        assertEquals(
            FloatingMenuMotionPolicy.actionVisuals(1f),
            FloatingMenuMotionPolicy.actionVisuals(2f)
        )
    }
}
