# Privacy Policy — Screen Recorder Studio

**Last updated: 27 November 2026**

**Developer:** Screen Recorder Studio (independent developer)  
**Privacy contact:** nebiladonay@gmail.com  
**Application:** Screen Recorder Studio  
**Android package:** `com.screenrecorderstudio.app`

## What the app does

Screen Recorder Studio records the device screen only after the user initiates recording and approves Android's MediaProjection system consent dialog for that session. The user can enable microphone audio separately and grant Android microphone permission. Recordings are saved locally in the device's Movies/Screen Recorder Studio media folder.

## Recordings and audio

Screen recordings and optional microphone audio are processed on the device. The app does not provide user accounts, cloud recording uploads or developer-operated video storage. The app does not send screen content, screenshots or microphone audio to the developer.

When the user chooses Share, Android hands the selected local video URI to the destination app chosen by the user. That app or service receives the video and handles it under its own terms and privacy policy. The user controls that transfer.

## Permissions

- **MediaProjection:** used only for a screen-recording session approved by the user in Android's system consent dialog.
- **Microphone / RECORD_AUDIO:** optional; used only when enabled by the user and permitted by Android.
- **Display over other apps:** optional; used for the floating quick-start bubble and active recording controls after the user grants Android's special access.
- **Notifications:** used to show the ongoing foreground-service recording notification and provide recording controls. Recording is blocked if the required notification cannot be shown.
- **Internet and network state:** used by Google Mobile Ads and the User Messaging Platform (UMP) for consent and ad requests, and by Sentry only when diagnostics are configured and the user opts in.
- The app does not request camera, contacts, location or SMS runtime permissions.

## Advertising, consent and SDK data

The app includes Google Mobile Ads SDK 25.5.0 and Google's User Messaging Platform (UMP). UMP refreshes the consent state at app launch, displays any required privacy message, and provides a privacy-options form when Google requires one. The app requests a rewarded ad only when the user explicitly chooses the optional 1440p export reward. The app does not implement banner, interstitial or app-open ads. The reward is granted only when Google's rewarded-ad SDK reports that the reward was earned. If an ad is unavailable or fails to load or show, the standard export remains available.

The source currently uses Google's official test AdMob application ID and test rewarded-ad unit ID. These test identifiers do not create publisher monetization. They are not production publisher identifiers.

When the Google Mobile Ads SDK is initialized and permitted to request ads, Google states that the SDK automatically collects and shares the device IP address, user product interactions (such as app launches, taps and ad/video views), diagnostic information (such as crash logs, app launch time, hang rate and energy use), and device/account identifiers (including the Android advertising ID where permitted, App Set ID and applicable account-related identifiers). Google uses these data for advertising, analytics and fraud prevention. Google states that SDK-collected data is encrypted in transit using TLS. UMP also processes consent and privacy-choice information to determine whether ad requests are allowed. The app does not send recorded screen content, microphone audio or saved videos to Google through its own recording or export code.

You can review or change advertising privacy choices from the app's Privacy & Terms screen when UMP indicates that a privacy-options form is required. Google's handling of information is described in [Google's Privacy Policy](https://policies.google.com/privacy) and its [Google Mobile Ads SDK data disclosure](https://developers.google.com/admob/android/privacy/play-data-disclosure).

## Optional crash and ANR diagnostics

Crash and ANR diagnostics are disabled by default. They are initialized only if a Sentry DSN is configured for the build and you enable the diagnostics consent switch in Privacy & Terms. If enabled, Sentry may receive technical diagnostic information, including app/build version, Android/device context and sanitized exception or stack-trace data, to help diagnose stability issues. The app disables default personal information, screenshots, view hierarchies, user identity, request data, breadcrumbs, tags and extras, and redacts exception messages. Screen recordings, microphone audio and screenshots are not attached by the app. You can turn diagnostics off in the app; disabling consent closes the Sentry client for the current process. See [Sentry's Privacy Policy](https://sentry.io/privacy/).

## Retention and deletion

Recordings remain in Android shared media storage until the user deletes them from Screen Recorder Studio or another media app. Android removes app-private preferences and cache when the app is uninstalled. Videos saved in shared MediaStore remain until the user deletes them.

There are no accounts in the current app, so no account deletion procedure is applicable.

## Security and sharing

The app uses Android scoped media storage and does not create a developer cloud copy of recordings. The user selects any sharing destination through Android's Sharesheet. The selected destination receives the video and controls its own processing and retention.

## Children

Screen Recorder Studio is a general-purpose utility and is not designed or directed to children.

## Policy updates and contact

Material changes to data handling or third-party SDK configuration will be reflected in this policy and the Google Play Data Safety declaration before release. For privacy questions, contact **nebiladonay@gmail.com**.
