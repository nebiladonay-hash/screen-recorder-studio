package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropWindowPolicyTest {
    @Test fun landscapeVideoProducesCenteredVerticalCrop() {
        val crop = CropWindowPolicy.calculate(1920, 1080)
        assertEquals(-0.31640625f, crop.left, 0.001f)
        assertEquals(0.31640625f, crop.right, 0.001f)
        assertEquals(-1f, crop.bottom, 0.001f)
        assertEquals(1f, crop.top, 0.001f)
    }

    @Test fun horizontalPositionMovesCropAcrossLandscapeFrame() {
        val left = CropWindowPolicy.calculate(1920, 1080, horizontalPosition = 0f)
        val right = CropWindowPolicy.calculate(1920, 1080, horizontalPosition = 1f)
        assertEquals(-1f, left.left, 0.001f)
        assertEquals(1f, right.right, 0.001f)
        assertTrue(left.right < right.left)
    }

    @Test fun tallPortraitVideoCanBeFramedVertically() {
        val top = CropWindowPolicy.calculate(720, 1600, verticalPosition = 0f)
        val bottom = CropWindowPolicy.calculate(720, 1600, verticalPosition = 1f)
        assertEquals(1f, top.top, 0.001f)
        assertEquals(-1f, bottom.bottom, 0.001f)
        assertTrue(top.bottom < bottom.top)
    }

    @Test fun verticalFramingStaysInsideTheSourceFrame() {
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach { position ->
            val crop = CropWindowPolicy.calculate(720, 1600, verticalPosition = position)
            assertTrue(crop.left >= -1f && crop.right <= 1f)
            assertTrue(crop.bottom >= -1f && crop.top <= 1f)
            assertTrue(crop.bottom < crop.top)
        }
    }

    @Test fun verticalVideoNeedsNoCrop() {
        val crop = CropWindowPolicy.calculate(1080, 1920, 0f, 1f)
        assertEquals(-1f, crop.left, 0.001f)
        assertEquals(1f, crop.right, 0.001f)
        assertEquals(-1f, crop.bottom, 0.001f)
        assertEquals(1f, crop.top, 0.001f)
    }

    @Test fun positionsAreClampedToFrameBounds() {
        val crop = CropWindowPolicy.calculate(1920, 1080, -3f, 5f)
        assertEquals(-1f, crop.left, 0.001f)
        assertEquals(1f, crop.top, 0.001f)
    }
}
