# Screen Recorder Studio — publication checklist

## Build and signing

- [ ] Enable GitHub Pages for this repository using the `implementation` branch and `/docs` as the publishing source, or host these pages on another public HTTPS origin.
- [ ] Set repository Actions variables `PRIVACY_POLICY_URL_RELEASE` and `TERMS_OF_USE_URL_RELEASE` to the live page URLs. The release workflow checks that both URLs respond over HTTPS.
- [ ] Create an upload keystore offline. Never commit it. Store the base64-encoded keystore and passwords as GitHub Actions Secrets: `ANDROID_RELEASE_KEYSTORE_BASE64`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`, and `ANDROID_RELEASE_KEY_PASSWORD`.
- [ ] Run the `Signed Play release bundle` workflow with a versionCode higher than the last Play upload. Download and retain the AAB and keep the upload key backed up offline.

## AdMob

- [ ] Register the Android app in AdMob and configure the production app ID and ad units only after the test integration has been validated.
- [ ] Create a rewarded ad unit and test its close/skip behavior on every served creative. The SDK does not expose a programmatic guarantee that every live rewarded creative will be dismissible within 15 seconds; do not enable any live full-screen format unless this requirement has been independently verified.
- [ ] Keep interstitial and app-open ads disabled. No interstitial implementation is included in this build.
- [ ] Add a real publisher entry to `app-ads.txt` using the exact seller line supplied by AdMob. Do not publish a placeholder publisher ID.
- [ ] Host `app-ads.txt` at the root of the developer website registered in the AdMob app settings and verify that it returns HTTP 200.

## Play Console

- [ ] Complete the Foreground Service declaration for `mediaProjection` (and `microphone` when that optional recording function is enabled), including the requested use-case description and demo video.
- [ ] Complete the Data Safety form using the final merged manifest and SDK data disclosures: local screen/microphone media; Google Mobile Ads/UMP ad request and device/interaction data when ads are enabled and consent permits; optional Sentry diagnostics only after opt-in. Verify these answers against the live SDK disclosure pages at submission time.
- [ ] Complete the target-audience and content-rating questionnaires. Do not declare the app as child-directed unless the product is actually redesigned and reviewed for that audience.
- [ ] If Play Console requires the new personal-account production test, run a closed test with at least 12 opted-in testers continuously for 14 days before applying for production access.
- [ ] Publish privacy policy and terms URLs in the Play Console store listing and app content declarations.
- [ ] Complete Ads declaration and provide the AdMob app association.
- [ ] Upload store listing assets: app icon, feature graphic, phone screenshots, short and full descriptions, and localized listing text.
- [ ] Provide any permission demonstration video and reviewer instructions requested by Play Console.

## Device validation before rollout

- [ ] Verify on Android 10, 13, 14, 15 and 16 devices that capture always starts only after the system MediaProjection prompt and while the persistent notification is visible.
- [ ] Deny notification permission or disable the Screen recording notification channel; verify recording is blocked before MediaProjection consent.
- [ ] Test microphone permission granted/denied and mute/unmute during recording.
- [ ] Test notification Pause/Resume/Stop controls and foreground-service cleanup.
- [ ] Test floating overlay drag, remove target, notification restoration, and continued recording after the overlay is removed.
- [ ] Test normal 720p/1080p vertical export and the rewarded 1440p path; verify an ad dismissal/failure does not grant a reward and standard export remains available.
- [ ] Test UMP consent update, privacy options form, and consent-denied no-ad fallback.
- [ ] Test Sentry disabled by default, opt-in, opt-out, and verify no screenshots, view hierarchy, user, request, or breadcrumb fields are sent.
