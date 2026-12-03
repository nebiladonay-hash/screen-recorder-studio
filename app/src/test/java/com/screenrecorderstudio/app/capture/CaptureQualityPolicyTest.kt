package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertEquals(1080, CaptureQualityPolicy.maxShortSide("1080", true, false))
        assertEquals(null, CaptureQualityPolicy.unavailableReason("1080", false, false, 6L * 1024 * 1024 * 1024))
        assertEquals(
            "1080p is unavailable while this device is low on memory or thermally constrained. Choose 720p.",
            CaptureQualityPolicy.unavailableReason("1080", true, false, 6L * 1024 * 1024 * 1024)
        )
    }

    @Test
    fun 2kUsesQhdDimensionsAndIsAvailableBelowThe4kTier() {
        assertEquals(1440, CaptureQualityPolicy.maxShortSide("2k", false, false))
        assertEquals(3200, CaptureQualityPolicy.maxLongSide("2k", false, false))
        assertEquals(setOf("auto", "480", "720", "1080", "2k"), CaptureQualityPolicy.availableQualityModes(false))
        assertEquals(setOf("auto", "480", "720", "1080", "2k", "4k"), CaptureQualityPolicy.availableQualityModes(true))
    }

    @Test
    fun automaticBitrateIncreasesWithSelectedCaptureResolution() {
        val bitrate720 = CaptureQualityPolicy.bitrate(720, 1600, 30, "auto")
        val bitrate1080 = CaptureQualityPolicy.bitrate(1080, 2400, 30, "auto")
        val bitrate2k = CaptureQualityPolicy.bitrate(1440, 3200, 30, "auto")
        val bitrate4k = CaptureQualityPolicy.bitrate(2160, 4800, 30, "auto")
        assertTrue(bitrate720 < bitrate1080)
        assertTrue(bitrate1080 < bitrate2k)
        assertTrue(bitrate2k < bitrate4k)
    }

    @Test
    fun presets480And4kRespectDeviceLimits() {
        assertEquals(480, CaptureQualityPolicy.maxShortSide("480", false, false))
        assertEquals(2160, CaptureQualityPolicy.maxShortSide("4k", false, false))
        assertEquals(4800, CaptureQualityPolicy.maxLongSide("4k", false, false))
        assertEquals(
            "4K recording requires at least 8 GB RAM. Choose 1080p on this device.",
            CaptureQualityPolicy.unavailableReason("4k", false, false, 6L * 1024 * 1024 * 1024)
        )
        assertEquals(
            "4K recording is temporarily unavailable because the device is too hot. Let it cool or choose 1080p.",
            CaptureQualityPolicy.unavailableReason("4k", false, true, 8L * 1024 * 1024 * 1024)
        )
        assertEquals(1600, CaptureQualityPolicy.maxLongSide("720", false, false))
        assertEquals(2400, CaptureQualityPolicy.maxLongSide("1080", false, false))
        assertEquals(2160, CaptureQualityPolicy.maxShortSide("4k", true, false))
        assertEquals(4800, CaptureQualityPolicy.maxLongSide("4k", true, false))
        assertEquals(
            "4K recording is temporarily unavailable because available memory is low. Close other apps and try again, or choose 1080p.",
            CaptureQualityPolicy.unavailableReason("4k", true, false, 8L * 1024 * 1024 * 1024)
        )
    }

    @Test
    fun explicitPresetsRejectNativeDisplaysBelowTheSelectedResolutionButAutoAdapts() {
        assertEquals(null, CaptureQualityPolicy.nativeResolutionUnavailableReason("1080", 1080))
        assertEquals(
            "This display cannot provide the selected 1080p capture resolution. Choose a lower preset or Auto.",
            CaptureQualityPolicy.nativeResolutionUnavailableReason("1080", 720)
        )
        assertEquals(
            "This display cannot provide the selected 480p capture resolution. Choose a lower preset or Auto.",
            CaptureQualityPolicy.nativeResolutionUnavailableReason("480", 360)
        )
        assertEquals(null, CaptureQualityPolicy.nativeResolutionUnavailableReason("auto", 360))
        assertEquals(null, CaptureQualityPolicy.nativeResolutionUnavailableReason("4k", 1080))
    }

    @Test
    fun standard1080p30IsFreeBut4kAnd60FpsRequireAnUnlock() {
        assertFalse(CaptureQualityPolicy.requiresHighQualityReward("1080", 30))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("1080", 60))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("720", 60))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("4k", 30))
        assertFalse(CaptureQualityPolicy.requiresHighQualityReward("720", 30))
    }

    @Test
    fun freeQualityListIncludes1080AndAdds4kOnlyOnSupportedDevices() {
        assertEquals(setOf("auto", "480", "720", "1080", "2k"), CaptureQualityPolicy.availableQualityModes(false))
        assertEquals(setOf("auto", "480", "720", "1080", "2k", "4k"), CaptureQualityPolicy.availableQualityModes(true))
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
