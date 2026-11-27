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
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.ConsentInformation
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

object AdsController {
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    private const val TAG = "AdsController"
    private val sdkInitialized = AtomicBoolean(false)
    private var rewardedAd: RewardedAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var loadingRewardedAd = false
    private var loadingInterstitialAd = false

    var rewardedAdReady by mutableStateOf(false)
        private set
    var interstitialAdReady by mutableStateOf(false)
        private set
    var consentReady by mutableStateOf(false)
        private set
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    fun requestConsentAndInitialize(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form unavailable (code ${error.errorCode})")
                    syncConsent(info)
                    if (consentReady) initializeAndLoad(activity)
                }
            },
            { error ->
                Log.w(TAG, "Consent update unavailable (code ${error.errorCode})")
                // A previously stored UMP decision may still permit requests offline.
                syncConsent(info)
                if (consentReady) initializeAndLoad(activity)
            }
        )
    }

    private fun syncConsent(info: ConsentInformation) {
        privacyOptionsRequired =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        consentReady = info.canRequestAds()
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
                loadInterstitialAd(activity)
            }
        } else {
            loadRewardedAd(activity)
            loadInterstitialAd(activity)
        }
    }

    fun loadRewardedAd(activity: Activity) {
        if (!consentReady || loadingRewardedAd || rewardedAd != null || activity.isFinishing) return
        loadingRewardedAd = true
        rewardedAdReady = false
        RewardedAd.load(activity, TEST_REWARDED_AD_UNIT_ID, AdRequest.Builder().build(),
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
                    Log.i(TAG, "Rewarded test ad unavailable (code ${error.code})")
                }
            })
    }

    fun show4kReward(activity: Activity, onRewardEarned: () -> Unit, onUnavailable: () -> Unit) {
        val ad = rewardedAd
        if (!consentReady || ad == null || activity.isFinishing) {
            loadRewardedAd(activity)
            onUnavailable()
            return
        }
        rewardedAd = null
        rewardedAdReady = false
        var rewardGranted = false
        var unavailableReported = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                loadRewardedAd(activity)
            }
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                Log.w(TAG, "Rewarded ad failed to show (code ${error.code})")
                if (!unavailableReported) {
                    unavailableReported = true
                    onUnavailable()
                }
                rewardedAd = null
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

    fun loadInterstitialAd(activity: Activity) {
        if (!consentReady || loadingInterstitialAd || interstitialAd != null || activity.isFinishing) return
        loadingInterstitialAd = true
        interstitialAdReady = false
        InterstitialAd.load(activity, TEST_INTERSTITIAL_AD_UNIT_ID, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    loadingInterstitialAd = false
                    interstitialAd = ad
                    interstitialAdReady = true
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    loadingInterstitialAd = false
                    interstitialAd = null
                    interstitialAdReady = false
                    Log.i(TAG, "Interstitial test ad unavailable (code ${error.code})")
                }
            })
    }

    fun showPostExportInterstitial(activity: Activity, onFinished: () -> Unit = {}) {
        val ad = interstitialAd
        if (!consentReady || ad == null || activity.isFinishing) {
            loadInterstitialAd(activity)
            onFinished()
            return
        }
        interstitialAd = null
        interstitialAdReady = false
        var finished = false
        fun finishOnce() {
            if (!finished) {
                finished = true
                onFinished()
                loadInterstitialAd(activity)
            }
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = finishOnce()
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                Log.i(TAG, "Interstitial show failed (code ${error.code})")
                finishOnce()
            }
        }
        runCatching { ad.show(activity) }.onFailure {
            Log.i(TAG, "Interstitial skipped: ${it.javaClass.simpleName}")
            finishOnce()
        }
    }

    fun showPrivacyOptions(activity: Activity, onComplete: () -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options unavailable (code ${error.errorCode})")
            syncConsent(UserMessagingPlatform.getConsentInformation(activity))
            if (consentReady) initializeAndLoad(activity) else {
                rewardedAd = null
                rewardedAdReady = false
                interstitialAd = null
                interstitialAdReady = false
            }
            onComplete()
        }
    }

    fun refresh(activity: Activity) {
        syncConsent(UserMessagingPlatform.getConsentInformation(activity))
        if (consentReady) initializeAndLoad(activity) else {
            rewardedAd = null
            rewardedAdReady = false
            interstitialAd = null
            interstitialAdReady = false
        }
    }
}
