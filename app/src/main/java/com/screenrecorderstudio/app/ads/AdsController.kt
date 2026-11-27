package com.screenrecorderstudio.app.ads

import android.app.Activity
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.ConsentInformation
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

object AdsController {
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    private const val TAG = "AdsController"
    private val sdkInitialized = AtomicBoolean(false)
    private var rewardedAd: RewardedAd? = null
    private var loadingRewardedAd = false

    var rewardedAdReady by mutableStateOf(false)
        private set

    var consentReady by mutableStateOf(false)
        private set

    var privacyOptionsRequired by mutableStateOf(false)
        private set

    fun requestConsentAndInitialize(activity: Activity) {
        val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
        val parameters = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            activity,
            parameters,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) {
                        Log.w(TAG, "Consent form was not shown (code ${formError.errorCode})")
                    }
                    privacyOptionsRequired = consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    consentReady = consentInformation.canRequestAds()
                    if (consentReady) initializeAndLoad(activity)
                }
            },
            { requestError ->
                Log.w(TAG, "Consent information update failed (code ${requestError.errorCode})")
                privacyOptionsRequired = consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                consentReady = consentInformation.canRequestAds()
                if (consentReady) initializeAndLoad(activity)
            }
        )
    }

    private fun initializeAndLoad(activity: Activity) {
        MobileAds.setRequestConfiguration(
            RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
                .build()
        )
        if (sdkInitialized.compareAndSet(false, true)) {
            MobileAds.initialize(activity) {
                loadRewardedAd(activity)
            }
        } else {
            loadRewardedAd(activity)
        }
    }

    fun loadRewardedAd(activity: Activity) {
        if (!consentReady || loadingRewardedAd || rewardedAd != null) return
        loadingRewardedAd = true
        rewardedAdReady = false
        RewardedAd.load(
            activity,
            TEST_REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    loadingRewardedAd = false
                    rewardedAd = ad
                    rewardedAdReady = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loadingRewardedAd = false
                    rewardedAd = null
                    rewardedAdReady = false
                    Log.i(TAG, "Rewarded test ad unavailable: ${error.code}")
                }
            }
        )
    }

    fun show1440pReward(
        activity: Activity,
        onRewardEarned: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        val ad = rewardedAd
        if (!consentReady || ad == null) {
            loadRewardedAd(activity)
            onUnavailable()
            return
        }

        rewardedAd = null
        rewardedAdReady = false
        var rewardGranted = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                loadRewardedAd(activity)
            }

            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                rewardedAd = null
                rewardedAdReady = false
                Log.w(TAG, "Rewarded test ad failed to show: ${error.code}")
                onUnavailable()
                loadRewardedAd(activity)
            }
        }
        ad.show(activity) {
            if (!rewardGranted) {
                rewardGranted = true
                onRewardEarned()
            }
        }
    }

    fun showPrivacyOptions(activity: Activity, onComplete: () -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            if (formError != null) Log.w(TAG, "Privacy options form failed (code ${formError.errorCode})")
            val info = UserMessagingPlatform.getConsentInformation(activity)
            privacyOptionsRequired = info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
            consentReady = info.canRequestAds()
            if (consentReady) initializeAndLoad(activity) else {
                rewardedAd = null
                rewardedAdReady = false
            }
            onComplete()
        }
    }

    fun refresh(activity: Activity) {
        val consentInformation = UserMessagingPlatform.getConsentInformation(activity)
        privacyOptionsRequired = consentInformation.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        consentReady = consentInformation.canRequestAds()
        if (consentReady) {
            initializeAndLoad(activity)
        } else {
            rewardedAd = null
            rewardedAdReady = false
        }
    }
}
