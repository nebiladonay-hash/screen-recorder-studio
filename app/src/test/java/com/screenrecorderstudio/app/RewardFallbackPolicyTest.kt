package com.screenrecorderstudio.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardFallbackPolicyTest {
    @Test
    fun onlyMp4AndGifExportsBypassRewardsWhenAdsAreDisabled() {
        assertTrue(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.VIDEO_EXPORT, false))
        assertTrue(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.GIF_EXPORT, false))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.HIGH_QUALITY_CAPTURE, false))
    }

    @Test
    fun configuredAdsKeepExportsRewardGated() {
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.VIDEO_EXPORT, true))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.GIF_EXPORT, true))
    }

    @Test
    fun noFillFallbackNeverUnlocksPremiumCaptureQuality() {
        assertTrue(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.VIDEO_EXPORT))
        assertTrue(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.GIF_EXPORT))
        assertFalse(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.HIGH_QUALITY_CAPTURE))
    }
}
