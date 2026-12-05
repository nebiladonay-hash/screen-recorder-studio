package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureQualityPolicyTest {
    @Test
    fun autoUses720OnUnconstrainedDevice() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto"))
    }

    @Test
    fun autoFallsBackTo720OnLowMemoryOrThermalLimit() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto"))
        assertEquals(720, CaptureQualityPolicy.maxShortSide("auto"))
    }

    @Test
    fun explicit720AlwaysUses720() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("720"))
    }

    @Test
    fun explicit1080StillRespectsDeviceSafetyFallback() {
        assertEquals(1080, CaptureQualityPolicy.maxShortSide("1080"))
        assertEquals(1080, CaptureQualityPolicy.maxShortSide("1080"))
        assertEquals(null, CaptureQualityPolicy.unavailableReason("1080", false, false, 6L * 1024 * 1024 * 1024))
        assertEquals(
            "1080p is unavailable while this device is low on memory or thermally constrained. Choose 720p.",
            CaptureQualityPolicy.unavailableReason("1080", true, false, 6L * 1024 * 1024 * 1024)
        )
    }

    @Test
    fun twoKUsesQhdDimensionsAndIsAvailableBelowThe4kTier() {
        assertEquals(1440, CaptureQualityPolicy.maxShortSide("2k"))
        assertEquals(3200, CaptureQualityPolicy.maxLongSide("2k"))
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
        // 2K and 4K both reach the configured 50 Mbps encoder ceiling.
        assertEquals(50_000_000, bitrate2k)
        assertEquals(50_000_000, bitrate4k)
    }

    @Test
    fun presets480And4kRespectDeviceLimits() {
        assertEquals(480, CaptureQualityPolicy.maxShortSide("480"))
        assertEquals(2160, CaptureQualityPolicy.maxShortSide("4k"))
        assertEquals(4800, CaptureQualityPolicy.maxLongSide("4k"))
        assertEquals(
            "4K recording requires at least 8 GB RAM. Choose 1080p on this device.",
            CaptureQualityPolicy.unavailableReason("4k", false, false, 6L * 1024 * 1024 * 1024)
        )
        assertEquals(
            "4K recording is temporarily unavailable because the device is too hot. Let it cool or choose 1080p.",
            CaptureQualityPolicy.unavailableReason("4k", false, true, 8L * 1024 * 1024 * 1024)
        )
        assertEquals(1600, CaptureQualityPolicy.maxLongSide("720"))
        assertEquals(2400, CaptureQualityPolicy.maxLongSide("1080"))
        assertEquals(2160, CaptureQualityPolicy.maxShortSide("4k"))
        assertEquals(4800, CaptureQualityPolicy.maxLongSide("4k"))
        assertEquals(
            "4K recording is temporarily unavailable because available memory is low. Close other apps and try again, or choose 1080p.",
            CaptureQualityPolicy.unavailableReason("4k", true, false, 8L * 1024 * 1024 * 1024)
        )
    }

    @Test
    fun requestedPresetDefinesAnUpperBoundAndDoesNotRejectThePhysicalDisplaySize() {
        assertEquals(720, CaptureQualityPolicy.maxShortSide("720"))
        assertEquals(1600, CaptureQualityPolicy.maxLongSide("720"))
        assertEquals(null, CaptureQualityPolicy.unavailableReason("720", false, false, 6L * 1024 * 1024 * 1024))
    }

    @Test
    fun standard1080p30IsFreeBut2k4kAnd60FpsRequireAnUnlock() {
        assertFalse(CaptureQualityPolicy.requiresHighQualityReward("1080", 30))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("1080", 60))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("720", 60))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("2k", 30))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("2k", 60))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("4k", 30))
        assertTrue(CaptureQualityPolicy.requiresHighQualityReward("4k", 60))
        assertFalse(CaptureQualityPolicy.requiresHighQualityReward("720", 30))
    }

    @Test
    fun freeQualityListIncludes1080AndAdds4kOnlyOnSupportedDevices() {
        assertEquals(setOf("auto", "480", "720", "1080", "2k"), CaptureQualityPolicy.availableQualityModes(false))
        assertEquals(setOf("auto", "480", "720", "1080", "2k", "4k"), CaptureQualityPolicy.availableQualityModes(true))
    }

    @Test
    fun overlayDirectStartHonorsRewardedQualityWithoutForcingTheMainScreen() {
        assertTrue(CaptureQualityPolicy.canStartFromOverlay("720", 30, false))
        assertTrue(CaptureQualityPolicy.canStartFromOverlay("1080", 30, false))
        assertFalse(CaptureQualityPolicy.canStartFromOverlay("1080", 60, false))
        assertFalse(CaptureQualityPolicy.canStartFromOverlay("4k", 30, false))
        assertTrue(CaptureQualityPolicy.canStartFromOverlay("1080", 60, true))
        assertTrue(CaptureQualityPolicy.canStartFromOverlay("4k", 30, true))
    }

    @Test
    fun frameRateAndBitrateAreBounded() {
        assertEquals(24, CaptureQualityPolicy.normalizeFrameRate(24))
        assertEquals(60, CaptureQualityPolicy.normalizeFrameRate(60))
        assertEquals(30, CaptureQualityPolicy.normalizeFrameRate(59))
        assertEquals(8_000_000, CaptureQualityPolicy.bitrate(1920, 1080, 30, "8"))
        assertEquals(10_000_000, CaptureQualityPolicy.bitrate(1280, 720, 30, "auto"))
        assertEquals(12_500_000, CaptureQualityPolicy.bitrate(720, 1600, 30, "auto"))
        assertEquals(750_000, CaptureQualityPolicy.bitrate(2, 2, 24, "auto"))
    }
}
