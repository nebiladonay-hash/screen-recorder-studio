package com.screenrecorderstudio.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardEntitlementStoreTest {
    @Test
    fun sessionRewardIsPendingUntilRecordingBeginsAndExpiresWhenItEnds() {
        val store = RewardEntitlementStore()
        assertFalse(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))

        store.grant(RewardFeature.HIGH_QUALITY_CAPTURE)
        assertTrue(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))

        store.beginRecordingSession()
        assertTrue(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))

        store.endRecordingSession()
        assertFalse(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))
    }

    @Test
    fun gifRewardIsSingleUse() {
        val store = RewardEntitlementStore()
        assertFalse(store.hasUnlock(RewardFeature.GIF_EXPORT))

        store.grant(RewardFeature.GIF_EXPORT)
        assertTrue(store.hasUnlock(RewardFeature.GIF_EXPORT))
        assertTrue(store.consume(RewardFeature.GIF_EXPORT))
        assertFalse(store.hasUnlock(RewardFeature.GIF_EXPORT))
        assertFalse(store.consume(RewardFeature.GIF_EXPORT))
    }

    @Test
    fun sessionRewardEarnedDuringRecordingAppliesImmediately() {
        val store = RewardEntitlementStore()
        store.beginRecordingSession()

        store.grant(RewardFeature.HIGH_QUALITY_CAPTURE)

        assertTrue(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))
        store.endRecordingSession()
        assertFalse(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))
    }
    @Test
    fun repeatedBeginDoesNotClearCurrentSessionUnlocks() {
        val store = RewardEntitlementStore()
        store.beginRecordingSession()
        store.grant(RewardFeature.HIGH_QUALITY_CAPTURE)

        // A second state snapshot (such as after rotation) must not reset this session.
        store.beginRecordingSession()

        assertTrue(store.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE))
    }

}
