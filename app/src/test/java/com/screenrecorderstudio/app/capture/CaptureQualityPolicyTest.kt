package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureQualityPolicyTest {
    @Test
    fun autoUses720OnUnconstrainedDevice() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto", false, false))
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

    @Test
    fun presets480And4kRespectThermalFallback() {
        assertEquals(480, CaptureQualityPolicy.maxShortSide("480", false, false))
        assertEquals(2160, CaptureQualityPolicy.maxShortSide("4k", false, false))
        assertEquals(720, CaptureQualityPolicy.maxShortSide("4k", false, true))
        assertEquals(4800, CaptureQualityPolicy.maxLongSide("4k", false, false))
        assertEquals(1600, CaptureQualityPolicy.maxLongSide("720", false, false))
        assertEquals(2400, CaptureQualityPolicy.maxLongSide("1080", false, false))
        assertEquals(1600, CaptureQualityPolicy.maxLongSide("4k", true, false))
    }

    @Test
    fun frameRateAndBitrateAreBounded() {
        assertEquals(24, CaptureQualityPolicy.normalizeFrameRate(24))
        assertEquals(60, CaptureQualityPolicy.normalizeFrameRate(60))
        assertEquals(30, CaptureQualityPolicy.normalizeFrameRate(59))
        assertEquals(8_000_000, CaptureQualityPolicy.bitrate(1920, 1080, 30, "8"))
        assertEquals(5_529_600, CaptureQualityPolicy.bitrate(1280, 720, 30, "auto"))
        assertEquals(750_000, CaptureQualityPolicy.bitrate(2, 2, 24, "auto"))
    }
}
