package com.screenrecorderstudio.app.ads

/**
 * Allows at most one interstitial for each two successfully completed exports.
 * Failed, cancelled, and still-running exports must not call this policy.
 */
object ExportInterstitialFrequencyCap {
    const val EXPORTS_PER_AD = 2

    data class Decision(
        val completedSinceLastAd: Int,
        val shouldShowAd: Boolean
    )

    fun onSuccessfulExport(completedSinceLastAd: Int): Decision {
        val next = completedSinceLastAd.coerceAtLeast(0) + 1
        return if (next >= EXPORTS_PER_AD) {
            Decision(completedSinceLastAd = 0, shouldShowAd = true)
        } else {
            Decision(completedSinceLastAd = next, shouldShowAd = false)
        }
    }
}
