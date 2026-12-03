package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderSizePolicyTest {
    @Test
    fun alignsCandidateDimensionsToEncoderRequirements() {
        assertEquals(704, EncoderSizePolicy.alignDown(719, 16))
        assertEquals(1584, EncoderSizePolicy.alignDown(1599, 16))
    }

    @Test
    fun preservesPortraitAspectRatioWithinEncoderAlignmentTolerance() {
        assertTrue(EncoderSizePolicy.preservesAspectRatio(720, 1600, 672, 1488))
        assertFalse(EncoderSizePolicy.preservesAspectRatio(720, 1600, 720, 1280))
    }

    @Test
    fun alignedRequestedSizeDoesNotScaleDownToAnotherQualityTier() {
        assertEquals(1072 to 2400, EncoderSizePolicy.alignedRequestedSize(1080, 2400, 16, 16))
        assertEquals(720 to 1600, EncoderSizePolicy.alignedRequestedSize(720, 1600, 2, 2))
    }

    @Test
    fun rejectsInvalidAlignmentInsteadOfFallingBackToLowerResolution() {
        assertEquals(null, EncoderSizePolicy.alignedRequestedSize(720, 1600, 1024, 1024))
    }

    @Test
    fun preservesLandscapeAspectRatio() {
        assertTrue(EncoderSizePolicy.preservesAspectRatio(1600, 900, 1280, 720))
    }
}
