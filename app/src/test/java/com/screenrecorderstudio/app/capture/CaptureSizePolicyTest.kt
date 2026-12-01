package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureSizePolicyTest {
    @Test fun capsLandscapeAppWindowWithoutChangingAspectRatio() {
        assertEquals(CaptureDimensions(1280, 720), CaptureSizePolicy.fit(1600, 900, 720, 1920))
    }

    @Test fun preservesTallPortraitWindowWhenWithinLimits() {
        assertEquals(CaptureDimensions(720, 1600), CaptureSizePolicy.fit(720, 1600, 720, 1920))
    }

    @Test fun capsVeryLargeDisplayToRequestedQuality() {
        assertEquals(CaptureDimensions(1920, 1080), CaptureSizePolicy.fit(3840, 2160, 1080, 1920))
    }

    @Test fun hdFullHdAnd4kProduceDistinctPortraitDimensions() {
        assertEquals(CaptureDimensions(720, 1600), CaptureSizePolicy.fit(1080, 2400, 720, 1600))
        assertEquals(CaptureDimensions(1080, 2400), CaptureSizePolicy.fit(1080, 2400, 1080, 2400))
        assertEquals(
            CaptureDimensions(2160, 4800),
            CaptureSizePolicy.fit(1080, 2400, 2160, 4800, allowUpscale = true)
        )
    }

    @Test fun roundsOddDimensionsDownToEven() {
        val size = CaptureSizePolicy.fit(1001, 701, 720, 1920)
        assertEquals(0, size.width % 2)
        assertEquals(0, size.height % 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroSourceWidth() {
        CaptureSizePolicy.fit(0, 720, 720, 1920)
    }
}
