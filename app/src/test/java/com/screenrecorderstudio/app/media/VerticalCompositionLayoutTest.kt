package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class VerticalCompositionLayoutTest {
    @Test
    fun landscapeContentFitsInsidePortraitCanvasWithoutCropping() {
        assertEquals(0.5625f, VerticalCompositionLayout.fitScale(1920, 1080, 1080, 1920), 0.0001f)
    }

    @Test
    fun portraitContentFitsCanvasAtNativeScale() {
        assertEquals(1f, VerticalCompositionLayout.fitScale(1080, 1920, 1080, 1920), 0.0001f)
    }

    @Test
    fun squareContentFitsWidthAndLeavesBackgroundAboveAndBelow() {
        assertEquals(1f, VerticalCompositionLayout.fitScale(1080, 1080, 1080, 1920), 0.0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSourceDimensions() {
        VerticalCompositionLayout.fitScale(0, 1080, 1080, 1920)
    }
}
