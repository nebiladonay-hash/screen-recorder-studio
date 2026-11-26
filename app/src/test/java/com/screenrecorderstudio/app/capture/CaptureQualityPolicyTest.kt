package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureQualityPolicyTest {
    @Test
    fun autoUses1080OnUnconstrainedDevice() {
        assertEquals(1080, CaptureQualityPolicy.maxShortSide("auto", false, false))
    }

    @Test
    fun autoFallsBackTo720OnLowMemoryOrThermalLimit() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto", true, false))
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto", false, true))
    }

    @Test
    fun explicit720AlwaysUses720() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("720", false, false))
    }

    @Test
    fun explicit1080StillRespectsDeviceSafetyFallback() {
        assertEquals(1080, CaptureQualityPolicy.maxShortSide("1080", false, false))
        assertEquals(720, CaptureQualityPolicy.maxShortSide("1080", true, false))
    }
}
