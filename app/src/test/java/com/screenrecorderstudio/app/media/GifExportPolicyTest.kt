package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GifExportPolicyTest {
    @Test fun capsTheSelectedSegmentAtTenSeconds() {
        val range = GifExportPolicy.resolveRange(1_500L, 18_000L, 20_000L)
        assertEquals(1_500L, range?.startMs)
        assertEquals(11_500L, range?.endMs)
    }

    @Test fun clampsEndToSourceDuration() {
        val range = GifExportPolicy.resolveRange(8_000L, 20_000L, 9_000L)
        assertEquals(8_000L, range?.startMs)
        assertEquals(9_000L, range?.endMs)
    }

    @Test fun rejectsInvalidOrTinyRanges() {
        assertNull(GifExportPolicy.resolveRange(2_000L, 1_000L, 10_000L))
        assertNull(GifExportPolicy.resolveRange(0L, 100L, 10_000L))
    }

    @Test fun samplesAtFiveFramesPerSecond() {
        assertEquals(
            listOf(1_000L, 1_200L, 1_400L, 1_600L, 1_800L),
            GifExportPolicy.frameTimes(GifExportRange(1_000L, 2_000L))
        )
    }

    @Test fun estimatesDecodedFrameWorkingStorageWithoutIntegerOverflow() {
        assertEquals(
            640L * 360L * 4L * 50L,
            GifExportPolicy.estimatedWorkingBytes(640, 360, 50)
        )
        assertEquals(Long.MAX_VALUE, GifExportPolicy.estimatedWorkingBytes(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun capsLongestFrameEdgeWithoutUpscaling() {
        assertEquals(640 to 360, GifExportPolicy.outputSize(1920, 1080))
        assertEquals(360 to 640, GifExportPolicy.outputSize(360, 640))
    }
}
