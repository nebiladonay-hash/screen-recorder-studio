package com.screenrecorderstudio.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardFallbackPolicyTest {
    @Test
    fun ordinaryVideoExportDoesNotRequireAnAd() {
        assertTrue(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.GIF_EXPORT))
    }

    @Test
    fun cleanExportCannotBypassRewardedAdWhenAdsAreDisabledOrUnavailable() {
        assertFalse(RewardFallbackPolicy.canContinueWithoutAd(RewardFeature.CLEAN_EXPORT))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.CLEAN_EXPORT, false))
        assertFalse(RewardFallbackPolicy.canBypassWhenAdsDisabled(RewardFeature.CLEAN_EXPORT, true))
    }
}
