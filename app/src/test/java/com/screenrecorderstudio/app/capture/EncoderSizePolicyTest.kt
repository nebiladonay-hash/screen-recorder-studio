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
    fun enumeratesSmallerAspectPreservingFallbackSizesWhenExactAlignmentIsUnavailable() {
        val candidates = EncoderSizePolicy.fallbackSizes(720, 1600, 16, 16)
        assertTrue(candidates.isNotEmpty())
        assertEquals(720 to 1584, candidates.first())
        assertTrue(candidates.any { it.first < 720 && it.second < 1584 })
        assertTrue(candidates.all {
            EncoderSizePolicy.preservesAspectRatio(720, 1600, it.first, it.second, 0.02)
        })
        assertTrue(candidates.zipWithNext().all { (a, b) ->
            a.first.toLong() * a.second >= b.first.toLong() * b.second
        })
    }

    @Test
    fun fallsBackToSupportedFrameRatesWithoutPreferringLowerFps() {
        assertEquals(listOf(60, 30, 24), EncoderSizePolicy.fallbackFrameRates(60))
        assertEquals(listOf(30, 24), EncoderSizePolicy.fallbackFrameRates(30))
        assertEquals(listOf(24), EncoderSizePolicy.fallbackFrameRates(24))
    }

    @Test
    fun rejectsCandidatesThatCannotFitEncoderAlignment() {
        assertTrue(EncoderSizePolicy.fallbackSizes(720, 1600, 1024, 1024).isEmpty())
    }

    @Test
    fun preservesLandscapeAspectRatio() {
        assertTrue(EncoderSizePolicy.preservesAspectRatio(1600, 900, 1280, 720))
    }
}
