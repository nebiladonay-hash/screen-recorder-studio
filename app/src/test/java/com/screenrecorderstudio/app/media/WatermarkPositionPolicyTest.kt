package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class WatermarkPositionPolicyTest {
    @Test
    fun watermarkUsesFourStableCornersInSixSecondIntervals() {
        assertEquals(0, WatermarkPositionPolicy.cornerIndex(0L))
        assertEquals(0, WatermarkPositionPolicy.cornerIndex(5_999_999L))
        assertEquals(1, WatermarkPositionPolicy.cornerIndex(6_000_000L))
        assertEquals(2, WatermarkPositionPolicy.cornerIndex(12_000_000L))
        assertEquals(3, WatermarkPositionPolicy.cornerIndex(18_000_000L))
        assertEquals(0, WatermarkPositionPolicy.cornerIndex(24_000_000L))
    }

    @Test
    fun watermarkPositionIsDeterministicAndNegativeTimestampsStartAtZero() {
        assertEquals(
            WatermarkPositionPolicy.cornerIndex(19_300_000L),
            WatermarkPositionPolicy.cornerIndex(19_300_000L)
        )
        assertEquals(0, WatermarkPositionPolicy.cornerIndex(-1L))
    }
}
