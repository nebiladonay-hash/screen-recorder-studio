package com.screenrecorderstudio.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardFallbackPolicyTest {
    @Test
    fun gifCreationCanContinueWithoutAnAdWhenPublisherIdsAreNotConfigured() {
        assertTrue(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.GIF_EXPORT))
        assertTrue(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.GIF_EXPORT, false))
    }

    @Test
    fun cleanExportCannotBypassRewardedAdWhenAdsAreDisabledOrUnavailable() {
        assertTrue(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.CLEAN_EXPORT))
        assertTrue(RewardFallbackPolicy.continuesWithWatermark(RewardFeature.CLEAN_EXPORT))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.CLEAN_EXPORT, false))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.CLEAN_EXPORT, true))
    }
}
