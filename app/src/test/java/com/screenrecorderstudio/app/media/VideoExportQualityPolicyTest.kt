package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoExportQualityPolicyTest {
    @Test
    fun only720pIsIncludedAndHigherExportQualitiesRequireOneReward() {
        assertFalse(VideoExportQualityPolicy.requiresReward(VideoExportQualityPolicy.P720))
        assertTrue(VideoExportQualityPolicy.requiresReward(VideoExportQualityPolicy.P1080))
        assertTrue(VideoExportQualityPolicy.requiresReward(VideoExportQualityPolicy.P2K))
        assertTrue(VideoExportQualityPolicy.requiresReward(VideoExportQualityPolicy.P4K))
    }

    @Test
    fun preservesPortraitAspectRatioAndEvenDimensions() {
        val output = VideoExportQualityPolicy.output(720, 1600, VideoExportQualityPolicy.P1080)
        assertEquals(1080, output.width)
        assertEquals(2400, output.height)
        assertEquals(0, output.width % 2)
        assertEquals(0, output.height % 2)
    }

    @Test
    fun preservesLandscapeAspectRatio() {
        val output = VideoExportQualityPolicy.output(1920, 1080, VideoExportQualityPolicy.P2K)
        assertEquals(2560, output.width)
        assertEquals(1440, output.height)
    }

    @Test
    fun eachPresetHasDistinctIncreasingResolutionAndBitrate() {
        val outputs = listOf("720", "1080", "2k", "4k").map {
            VideoExportQualityPolicy.output(720, 1600, it)
        }
        assertTrue(VideoExportQualityPolicy.isStrictlyIncreasing(outputs))
        assertEquals(listOf(8_000_000, 12_000_000, 24_000_000, 40_000_000), outputs.map { it.bitrate })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownPreset() {
        VideoExportQualityPolicy.output(720, 1600, "auto")
    }
}
