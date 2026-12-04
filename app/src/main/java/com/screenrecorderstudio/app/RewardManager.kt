package com.screenrecorderstudio.app

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * Reward-gated features that already exist in the app.
 * Session grants expire when the current screen-recording session ends.
 */
enum class RewardFeature(
    val title: String,
    val benefit: String,
    val sessionScoped: Boolean
) {
    HIGH_QUALITY_CAPTURE(
        "Unlock 1080p60 and 4K",
        "Watch a short video to unlock 1080p60 or 4K capture for this recording session.",
        true
    ),
    GIF_EXPORT(
        "Create an animated GIF",
        "Watch a short video to unlock one GIF export from the selected recording.",
        false
    ),
    CLEAN_EXPORT(
        "Unlock Pro Export",
        "One completed rewarded video removes the watermark from this export and also unlocks the selected quality when it is above 720p.",
        false
    )
}

internal object RewardFallbackPolicy {
    fun canBypassWhenAdsDisabled(feature: RewardFeature, adsEnabled: Boolean): Boolean =
        !adsEnabled && feature == RewardFeature.GIF_EXPORT

    fun canContinueWithoutAd(feature: RewardFeature): Boolean =
        feature == RewardFeature.GIF_EXPORT || feature == RewardFeature.CLEAN_EXPORT

    fun continuesWithWatermark(feature: RewardFeature): Boolean =
        feature == RewardFeature.CLEAN_EXPORT
}

enum class RewardWallStatus {
    IDLE,
    LOADING,
    SHOWING,
    SKIPPED,
    UNAVAILABLE
}

enum class RewardAdOutcome {
    EARNED,
    SKIPPED,
    UNAVAILABLE,
    FAILED
}

/** Small, SDK-independent entitlement store so reward rules can be unit-tested. */
internal class RewardEntitlementStore {
    private val pendingSessionGrants = mutableSetOf<RewardFeature>()
    private val activeSessionGrants = mutableSetOf<RewardFeature>()
    private val oneTimeCredits = mutableMapOf<RewardFeature, Int>()
    private var recordingSessionActive = false

    fun hasUnlock(feature: RewardFeature): Boolean = if (feature.sessionScoped) {
        feature in pendingSessionGrants || feature in activeSessionGrants
    } else {
        (oneTimeCredits[feature] ?: 0) > 0
    }

    fun grant(feature: RewardFeature) {
        if (feature.sessionScoped) {
            if (recordingSessionActive) activeSessionGrants += feature
            else pendingSessionGrants += feature
        } else {
            oneTimeCredits[feature] = (oneTimeCredits[feature] ?: 0) + 1
        }
    }

    fun consume(feature: RewardFeature): Boolean {
        if (feature.sessionScoped) return hasUnlock(feature)
        val credits = oneTimeCredits[feature] ?: 0
        if (credits <= 0) return false
        if (credits == 1) oneTimeCredits.remove(feature)
        else oneTimeCredits[feature] = credits - 1
        return true
    }

    fun beginRecordingSession() {
        if (recordingSessionActive) return
        activeSessionGrants.clear()
        activeSessionGrants += pendingSessionGrants
        pendingSessionGrants.clear()
        recordingSessionActive = true
    }

    fun endRecordingSession() {
        activeSessionGrants.clear()
        recordingSessionActive = false
    }
}

/** The ad boundary is injectable; UI and entitlement rules do not depend on AdMob classes. */
internal interface RewardedAdGateway {
    fun initialize()
    fun show(
        activity: Activity,
        onStatus: (RewardWallStatus) -> Unit,
        onResult: (RewardAdOutcome) -> Unit
    )
    fun cancelPendingReward()
    fun dispose()
}

class RewardManager(context: Context) {
    private val entitlements = RewardEntitlementStore()
    private val gateway: RewardedAdGateway =
        GoogleRewardedAdGateway(context.applicationContext)

    fun initialize() = gateway.initialize()

    fun hasUnlock(feature: RewardFeature): Boolean = entitlements.hasUnlock(feature)

    fun grant(feature: RewardFeature) = entitlements.grant(feature)

    fun consume(feature: RewardFeature): Boolean = entitlements.consume(feature)

    fun beginRecordingSession() = entitlements.beginRecordingSession()

    fun endRecordingSession() = entitlements.endRecordingSession()

    fun showRewardedAd(
        activity: Activity,
        onStatus: (RewardWallStatus) -> Unit,
        onResult: (RewardAdOutcome) -> Unit
    ) = gateway.show(activity, onStatus, onResult)

    fun cancelPendingReward() = gateway.cancelPendingReward()

    fun dispose() = gateway.dispose()
}

private class GoogleRewardedAdGateway(
    private val appContext: Context
) : RewardedAdGateway {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var initializationStarted = false
    private var initialized = false
    private var initializationFailed = false
    private val initializationCallbacks = mutableListOf<() -> Unit>()
    private var pendingRequest: PendingRequest? = null

    private data class PendingRequest(
        val activity: Activity,
        val onStatus: (RewardWallStatus) -> Unit,
        val onResult: (RewardAdOutcome) -> Unit
    )

    override fun initialize() {
        onMain {
            if (!BuildConfig.ADMOB_ENABLED || initializationStarted || initialized) return@onMain
            ensureInitialized {}
        }
    }

    override fun show(
        activity: Activity,
        onStatus: (RewardWallStatus) -> Unit,
        onResult: (RewardAdOutcome) -> Unit
    ) {
        onMain {
            if (!BuildConfig.ADMOB_ENABLED) {
                onStatus(RewardWallStatus.UNAVAILABLE)
                onResult(RewardAdOutcome.UNAVAILABLE)
                return@onMain
            }
            if (pendingRequest != null) {
                onStatus(RewardWallStatus.UNAVAILABLE)
                onResult(RewardAdOutcome.FAILED)
                return@onMain
            }
            val request = PendingRequest(activity, onStatus, onResult)
            pendingRequest = request
            onStatus(RewardWallStatus.LOADING)
            ensureInitialized {
                if (initializationFailed) finish(request, RewardAdOutcome.UNAVAILABLE)
                else loadAndShow(request)
            }
        }
    }

    private fun ensureInitialized(onReady: () -> Unit) {
        // After a failed initialization, don't enqueue callbacks behind a worker that
        // will never restart. Complete each later request as unavailable immediately.
        if (initialized || initializationFailed) {
            onReady()
            return
        }
        initializationCallbacks += onReady
        if (initializationStarted) return
        initializationStarted = true
        Thread({
            try {
                // Google recommends initializing the Mobile Ads SDK on a background thread.
                MobileAds.initialize(appContext) {
                    mainHandler.post {
                        initialized = true
                        val callbacks = initializationCallbacks.toList()
                        initializationCallbacks.clear()
                        callbacks.forEach { it() }
                    }
                }
            } catch (_: Throwable) {
                mainHandler.post {
                    initializationFailed = true
                    val callbacks = initializationCallbacks.toList()
                    initializationCallbacks.clear()
                    callbacks.forEach { it() }
                }
            }
        }, "AdMob-SDK-Initialization").start()
    }

    private fun loadAndShow(request: PendingRequest) {
        if (pendingRequest !== request) return
        if (request.activity.isFinishing || request.activity.isDestroyed) {
            finish(request, RewardAdOutcome.FAILED)
            return
        }
        RewardedAd.load(
            request.activity,
            BuildConfig.ADMOB_REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (pendingRequest !== request) return
                    request.onStatus(RewardWallStatus.SHOWING)
                    var earned = false
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {
                            if (!earned) finish(request, RewardAdOutcome.SKIPPED)
                        }

                        override fun onAdFailedToShowFullScreenContent(error: AdError) {
                            finish(request, RewardAdOutcome.FAILED)
                        }
                    }
                    try {
                        ad.show(request.activity) {
                            // Commit the entitlement at the exact SDK reward callback.
                            if (!earned) {
                                earned = true
                                finish(request, RewardAdOutcome.EARNED)
                            }
                        }
                    } catch (_: Throwable) {
                        finish(request, RewardAdOutcome.FAILED)
                    }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    finish(request, RewardAdOutcome.UNAVAILABLE)
                }
            }
        )
    }

    private fun finish(request: PendingRequest, outcome: RewardAdOutcome) {
        if (pendingRequest !== request) return
        pendingRequest = null
        request.onResult(outcome)
    }

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post { block() }
    }

    override fun cancelPendingReward() {
        onMain { pendingRequest = null }
    }

    override fun dispose() {
        onMain {
            pendingRequest = null
            initializationCallbacks.clear()
        }
    }
}
