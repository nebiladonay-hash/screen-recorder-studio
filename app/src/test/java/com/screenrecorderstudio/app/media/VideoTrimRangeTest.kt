package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoTrimRangeTest {
    @Test
    fun zeroEndMeansFullDuration() {
        assertEquals(ResolvedTrimRange(0L, 12_000L), VideoTrimRange.resolve(0L, 0L, 12_000L))
    }

    @Test
    fun clampsTrimEndToSourceDuration() {
        assertEquals(ResolvedTrimRange(2_000L, 12_000L), VideoTrimRange.resolve(2_000L, 20_000L, 12_000L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyTrimRange() {
        VideoTrimRange.resolve(5_000L, 5_000L, 12_000L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroDuration() {
        VideoTrimRange.resolve(0L, 0L, 0L)
    }
}
