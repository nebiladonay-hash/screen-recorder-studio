package com.screenrecorderstudio.app.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportInterstitialFrequencyCapTest {
    @Test
    fun firstSuccessfulExportDoesNotShowInterstitial() {
        val decision = ExportInterstitialFrequencyCap.onSuccessfulExport(0)
        assertEquals(1, decision.completedSinceLastAd)
        assertFalse(decision.shouldShowAd)
    }

    @Test
    fun secondSuccessfulExportShowsOneInterstitialAndResetsCounter() {
        val decision = ExportInterstitialFrequencyCap.onSuccessfulExport(1)
        assertEquals(0, decision.completedSinceLastAd)
        assertTrue(decision.shouldShowAd)
    }

    @Test
    fun capRepeatsOnlyAfterAnotherTwoSuccessfulExports() {
        val first = ExportInterstitialFrequencyCap.onSuccessfulExport(0)
        val second = ExportInterstitialFrequencyCap.onSuccessfulExport(first.completedSinceLastAd)
        val third = ExportInterstitialFrequencyCap.onSuccessfulExport(second.completedSinceLastAd)
        assertFalse(first.shouldShowAd)
        assertTrue(second.shouldShowAd)
        assertFalse(third.shouldShowAd)
    }
}
