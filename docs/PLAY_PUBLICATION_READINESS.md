# Screen Recorder Studio — Play Publication & AdMob Readiness

Audit date: 27 November 2026  
Branch: implementation  
Application ID: com.screenrecorderstudio.app  
Target / compile SDK: 36 / 36  
Advertising in current source: Google Mobile Ads SDK 25.5.0 + UMP; Google sample test app ID and rewarded-ad unit only. One user-initiated rewarded placement is offered for optional 1440p export; no banner, interstitial or app-open placements are implemented. Test IDs are not production monetization.

This audit separates repository evidence from Play Console and AdMob state that the GitHub connection cannot inspect. Do not submit an AAB while a blocking row in Block 9 is FAIL or UNKNOWN.

## Block 1 — Eligibility hard gates

| Gate | Evidence / decision | Result |
|---|---|---|
| targetSdk | app/build.gradle.kts: targetSdk = 36, compileSdk = 36 | PASS |
| minSdk | app/build.gradle.kts: minSdk = 29 | PASS |
| 64-bit ABI | No app-authored native code or ABI exclusions. Prior APK inspected had no packaged .so files. Final signed AAB still requires bundletool and Play pre-launch verification. | UNKNOWN until AAB validation |
| Production AAB | .github/workflows/release.yml builds :app:bundleRelease and uploads app-release.aab | PASS workflow; artifact pending signed build |
| Play App Signing | Must enroll in Play App Signing. Google app-signing key must be separate from the upload key. Console state is not accessible. | UNKNOWN |
| Keystore hygiene | Workflow decodes upload keystore from ANDROID_RELEASE_KEYSTORE_BASE64 to runner temp only. No keystore is committed. | PASS at current tree; keep checking future commits |
| Package | com.screenrecorderstudio.app | PASS |
| Version | Initial Play release versionCode 1 / versionName 1.0.0. Gradle now accepts VERSION_CODE and VERSION_NAME. Increment code by 1 for every subsequent Play upload. | PASS |

Release workflow is manual. Required GitHub Actions secrets: ANDROID_RELEASE_KEYSTORE_BASE64, ANDROID_RELEASE_STORE_PASSWORD, ANDROID_RELEASE_KEY_ALIAS, ANDROID_RELEASE_KEY_PASSWORD. Missing secrets intentionally fail the release job. The workflow accepts a versionCode input and signs the AAB with the upload key. Do not commit the keystore or passwords.

## Block 2 — Foreground service declaration

Play Console path: Monitor and improve → Policy and programs → App content → Foreground service permissions. The exact card label can vary as Play Console UI changes.

MediaProjection declaration text:

> Screen Recorder Studio is a user-initiated screen-recording utility. Recording starts only after the user taps Record Screen (or the optional idle floating record control) and approves Android's system MediaProjection consent dialog for that session. The app then runs ScreenCaptureService as a mediaProjection foreground service for the active recording, creates a virtual display and encodes the visible screen to a local MP4 in Movies/Screen Recorder Studio. A persistent foreground-service notification remains visible throughout recording and provides an explicit Stop action; the user can also stop from the app or floating controls. Recording ends when the user selects Stop, revokes the Android projection session, or Android terminates the service. The app has no boot-triggered, hidden or unattended screen capture path. Screen content is processed and stored locally and is not uploaded to a developer server.

Manifest declarations that must match:

    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" />

    <service
        android:name=".capture.ScreenCaptureService"
        android:exported="false"
        android:foregroundServiceType="mediaProjection|microphone" />

    <service
        android:name=".media.VerticalExportService"
        android:exported="false"
        android:foregroundServiceType="mediaProcessing" />

Declare microphone separately because the capture service uses it only when the user enables microphone audio and grants RECORD_AUDIO. Declare mediaProcessing because vertical export runs in its own foreground media-processing service. Do not declare camera; no camera permission or facecam feature is in the current app.

Notification accuracy: the current notification uses setOngoing(true), so it is intended to remain ongoing and is not swipe-dismissible. Do not tell Play reviewers that swiping it away stops recording. The explicit Stop action ends the session. A MediaProjection revocation also ends the session.

Review video: record a continuous 45–90 second demonstration. Show first launch and the in-app floating-button disclosure; choose Enable floating button and grant Android Display over other apps access; show the idle bubble; tap it; show Android MediaProjection approval; record a normal app with the ongoing notification; Pause and Resume; Stop; return to Screen Recorder Studio; and open the saved local MP4 from Recent recordings. Also show Not now on a second fresh install/reset if the reviewer needs evidence that overlay access is optional. Include optional floating controls only if they are enabled in the submitted build. Host the video on an unlisted YouTube URL or an accessible MP4 link and paste it into the Play declaration. This video is not yet available.

## Block 3 — Data Safety answers

The app includes Google Mobile Ads SDK 25.5.0 and UMP and uses Google's official test app and rewarded-ad identifiers. The SDK can collect and share IP-derived approximate location, app interactions, diagnostics and device/account identifiers when initialized and permitted to request ads. The release workflow passes SENTRY_DSN_RELEASE from GitHub Actions variables; Sentry remains disabled unless a DSN is configured and the user enables the in-app diagnostics switch.

| Data type | Collected / shared | Purpose | Optional / required | Encrypted in transit | Deletion |
|---|---|---|---|---|---|
| Screen recordings / screen content | Not collected by developer or uploaded. Saved locally in Android MediaStore. A user can explicitly share a selected URI to a destination app using Android Sharesheet. | Core recording function | Recording is user-initiated | N/A for local storage; selected destination controls its own transfer | Delete in Recent recordings or any Android media app |
| Microphone audio | Not collected by developer or uploaded. Written only into a local MP4 when enabled. | Optional narration | Optional; Android permission required | N/A for local storage | Delete the associated local MP4 |
| Approximate location (IP-derived) | Google Mobile Ads SDK automatically collects and shares the device IP address, which may estimate general location | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| App interactions | Google Mobile Ads SDK automatically collects and shares app launches, taps and ad/video views | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| App info and performance / diagnostics | Google Mobile Ads SDK automatically collects and shares crash logs, app launch time, hang rate and energy-use diagnostics | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| Device or other identifiers | Google Mobile Ads SDK may collect Android Advertising ID (where permitted), App Set ID and applicable account-related identifiers | Advertising, analytics and fraud prevention | AAID collection is optional; inspect merged manifest and SDK configuration | TLS in transit, per Google's disclosure | Android advertising ID settings and Google's privacy controls |\n| Crash / ANR diagnostics (Sentry) | Only when SENTRY_DSN_RELEASE is configured and the user enables diagnostics; events are sanitized by the app | Stability diagnostics | Optional; off by default and consent-gated | HTTPS/TLS | User can disable future reports; retention depends on Sentry project settings |
| Accounts / account identifiers | No account service or login | None | N/A | N/A | No account deletion flow applies |
| Payment / financial data | None | None | N/A | N/A | N/A |
| Location, contacts, messages, camera | Not requested in current manifest or used in current app | None | N/A | N/A | N/A |

The app’s Android Share action can hand the selected local video to the destination the user chooses. That transfer is user-directed and handled by the selected destination app; it is not a developer cloud upload.

Privacy policy URL: NOT LIVE. The source repository is private, so its GitHub file URLs are not accessible to Play reviewers. The policy draft is stored at docs/PRIVACY_POLICY.md but is not hosted publicly. Set the GitHub Actions variable PRIVACY_POLICY_URL_RELEASE to a real public HTTPS page after publishing it on a developer website or Firebase Hosting. The release workflow passes this URL into BuildConfig; when the variable is blank, the in-app policy link remains hidden. Do not submit while this URL is missing.

Account deletion statement: no accounts can be created in the current app, so there is no account deletion flow. Local recordings can be deleted from the app library or any Android media app. App-private preferences and cache are removed on uninstall; shared MediaStore videos remain until the user deletes them.

## Block 4 — MediaProjection justification

> Screen Recorder Studio's core function is screen recording. Recording is always initiated by the user through the Record Screen control or optional floating record control and cannot begin until the user approves Android's system MediaProjection consent dialog for that session. A persistent foreground-service notification is shown for the entire recording session and contains an explicit Stop action. The user can stop recording from the app, the floating controls or the notification; Android can also revoke the projection session, which ends capture. The app has no boot-triggered, hidden or unattended screen recording capability. Recorded video and optional microphone audio are saved locally, and no recording content is uploaded to a server; a user may separately choose an Android Share destination.

## Block 5 — AdMob placement audit

The current source includes Google Mobile Ads SDK and UMP, configured with Google's official test app ID and test rewarded-ad unit ID. The only placement is a user-initiated rewarded ad for optional 1440p export; standard capture, trim, local save and standard export remain free. There are no banner, interstitial or app-open placements. Because this build can display a test ad, answer **Yes** to the Play Console Ads declaration for a binary that retains this placement; re-check the exact submitted variant.\n\n| Format | Placement | Trigger | Closeable within 15s? | Accidental-click protection |\n|---|---|---|---|---|\n| Banner | None | None | N/A | No ad rendered |\n| Interstitial / app-open | None | None | N/A | No ad rendered |\n| Rewarded | Optional 1440p vertical export | User taps the rewarded 1440p option after selecting an export | **Not guaranteed by app code.** Google controls each creative's length and when its standard close control appears; test actual creatives. If <=15 seconds is mandatory, disable this placement until verified. | Standard Google rewarded-ad UI; no custom overlay or fake close control |\n\nHard-rule audit: no ad at launch, during capture/export, or between a normal action tap and its result. The rewarded placement appears only after a separate, explicit user choice for the optional 1440p upgrade. No fake close control or outside-app ad is implemented. If the ad is unavailable or fails to show, standard export remains available. The reward callback is guarded to grant the upgrade only once after Google reports earned reward.

## Block 6 — app-ads.txt

The source currently uses Google sample test IDs, not a production publisher ID, and does not earn publisher revenue. app-ads.txt becomes relevant when real publisher inventory is configured. When a production AdMob publisher ID and ad units exist, publish this exact template at the root of the same developer website entered in the Play listing:

    google.com, pub-XXXXXXXXXXXXXXXX, DIRECT, f08c47fec0942fa0

Replace pub-XXXXXXXXXXXXXXXX with the real publisher ID shown in AdMob → Settings. Never publish the placeholder. Host at https://YOUR_DEVELOPER_DOMAIN/app-ads.txt. If root-domain hosting is unavailable, Google documents Firebase Hosting as an alternative; publish to https://YOUR_PROJECT_ID.web.app/app-ads.txt and use https://YOUR_PROJECT_ID.web.app as the Play developer website. Allow at least 24 hours, then verify the crawler status in AdMob → Apps → app-ads.txt. Google describes app-ads.txt as recommended, not a prerequisite for serving ads.

## Block 7 — Closed testing gate

Condition: personal developer accounts created after 13 November 2023 must complete a closed test with at least 12 testers opted in continuously for at least 14 days before applying for production access. Account creation date and the current Play Console test state cannot be inspected here.

Tester checklist:
1. Recruit at least 12 real testers with active Google accounts and Android devices compatible with minSdk 29.
2. Add them to the closed-test track or its Google Group.
3. Each tester opens the opt-in URL while signed into the Google account they will use to install the test.
4. Confirm each person appears as opted in; invitations alone do not count.
5. Keep at least 12 testers opted in continuously for 14 complete consecutive days. Do not remove them or close the track during this interval.
6. Ask testers to install through Google Play closed testing and use the app throughout the period.
7. Keep daily records of devices, OS versions, app version, tests run, feedback and defects.

Internal production-promotion thresholds (engineering targets, not Google policy thresholds):

| Metric | Gate |
|---|---:|
| Crash-free sessions | ≥99.5% |
| User-perceived ANR rate | ≤0.30% |
| Recording finalization success | ≥98.0% |
| Vertical export success | ≥98.0% |
| MediaProjection start success after user grants consent | ≥98.0% |
| Permission denial | Measure and review; denial is a valid user choice, not an automatic release failure |
| Ad fill | N/A while ads are absent; if ads are introduced, target ≥70% over 7 days while ad failure never blocks core tasks |

Any failed recording/export gate blocks production even if the 14-day period is complete.

## Block 8 — Store listing and content rating

Title: Screen Recorder Studio

Short description: Record screen tutorials, trim clips and export vertical videos on your device.

Full description:

Screen Recorder Studio helps you record mobile app walkthroughs and turn them into vertical 9:16 videos on your phone.

Tap Record Screen, approve Android's screen-capture prompt and switch to the app you want to demonstrate. Keep recording controls available through the ongoing notification or optional floating controls. Pause, resume and add markers while you work.

When your recording is ready, open it from Recent recordings. Trim the beginning or end, create a vertical 9:16 composition and review the result before sharing it.

FEATURES
• User-approved Android screen recording.
• Persistent recording notification with Pause and Stop controls.
• Optional microphone audio for spoken tutorials.
• Draggable floating quick-start bubble and active recording controls, introduced by an in-app explanation and Android's separate overlay permission; can be disabled in Settings.
• Pause, resume and add recording markers.
• Auto, 720p and 1080p capture quality options, subject to device capability.
• Trim recordings and export vertical 9:16 videos.
• Local recording library with open, share and delete actions.
• No account required; no cloud recording upload in this version.

IMPORTANT
Android asks for permission before each screen-recording session. Microphone audio and floating controls are optional and require their respective Android permissions. Some apps and secure surfaces block screen capture. Export time and available quality depend on your device and storage. You are responsible for obtaining any consent required by local law and respecting copyright when recording and sharing content.

Content-rating answers for app-supplied content:
- Contains ads: Yes for this source configuration because it can display an optional Google rewarded test ad; confirm against the exact binary submitted to Play.
- Sexual content / nudity: No app-supplied content.
- Violence / gore: No app-supplied content.
- Gambling: No.
- Controlled substances: No.
- Strong language: No app-supplied content.
- User-to-user interaction: No.
- In-app user posts / community content: No. Sharing invokes Android Sharesheet; there is no hosted feed or social community.
- Screen recording: Yes, this is the utility function; it is not itself an age-rating category.
- Data collection: Google Mobile Ads SDK data categories must be included; no account; recordings remain local; Sentry is optional, DSN-configured and consent-gated.

Complete the actual IARC form and use the rating it assigns; do not guess the final rating. The app is not designed for children. Select target audience groups that match actual marketing and users.

Screenshot plan (capture from the actual submission build):
1. Home dashboard with compact Record Screen control and Recent recordings.
2. Android MediaProjection system consent prompt.
3. Active recording in another app with the ongoing notification visible.
4. Expanded floating recording pill showing Pause, Stop, Microphone and Marker.
5. Recent recordings list showing thumbnail, filename, duration, size and menu.
6. Trim screen with real start/end controls and preview.
7. Actual completed 9:16 export preview.
8. Local library with the Share action.

Feature graphic: 1024 × 500 px; charcoal/coral design; one genuine screenshot of a real 9:16 export; headline “Record. Compose. Share.” Do not show unshipped functions, Play badges, invented ratings or misleading screenshots.

## Block 9 — Final pre-submission gate

| Check | State | Required resolution |
|---|---|---|
| targetSdk 36 / minSdk 29 | PASS | None |
| 64-bit verified in signed AAB | UNKNOWN | Inspect final AAB with bundletool and Play pre-launch report |
| Signed release AAB workflow exists | PASS | Run after four upload-key secrets are configured |
| Signed production AAB artifact exists | UNKNOWN | Dispatch release workflow and verify artifact |
| Play App Signing enrollment | UNKNOWN | Confirm in Play Console App integrity |
| Upload key is separate and backed up | UNKNOWN | Generate, back up securely, configure secrets and test upload |
| Package name fixed | PASS | Preserve com.screenrecorderstudio.app |
| VersionCode increment strategy | PASS | Supply higher code on every release dispatch |
| Manifest FGS types | PASS in source | Inspect merged manifest in final AAB |
| Play FGS declarations | UNKNOWN | Complete declaration for mediaProjection, microphone and mediaProcessing |
| FGS demo video | UNKNOWN | Record and provide public video URL |
| Data Safety saved in Play Console | UNKNOWN | Complete using the exact production binary and SDK set |
| Public privacy-policy URL | FAIL | Publish docs/PRIVACY_POLICY.md at a public HTTPS website/Firebase Hosting URL; set PRIVACY_POLICY_URL_RELEASE |
| Public Terms URL | FAIL | Publish docs/TERMS_OF_USE.md at a public HTTPS URL and set TERMS_OF_USE_URL_RELEASE after legal review |
| Account deletion | PASS | No account service exists |
| AdMob / ad units | TEST-ONLY | Current source can show Google's rewarded test ad for optional 1440p export; answer the Play Ads question for the exact submitted variant |
| Production ad monetization | NOT CONFIGURED | Replace sample IDs only after publisher setup and privacy review; do not ship a test-only build as monetized |\n| Rewarded close timing | OPEN | Google controls creative duration and close availability; verify <=15 seconds or disable the placement if mandatory |
| app-ads.txt | NOT READY | Publish once a real AdMob publisher ID and developer website exist |
| Personal-account 12 / 14-day gate | UNKNOWN | Check account creation date and Play testing Dashboard |
| IARC rating | UNKNOWN | Complete questionnaire; use assigned rating |
| Store screenshots | UNKNOWN | Capture 5–8 genuine screenshots from submission build |

Submission is blocked until every applicable UNKNOWN / FAIL row is resolved.


## Current implementation addendum — 27 November 2026

The authoritative Play Console copy and full nine-block submission gate are now in `docs/PLAY_CONSOLE_SUBMISSION_PACK.md`. That pack includes the three foreground-service types currently in the manifest, the first-run floating-button disclosure, the current test-only rewarded-ad placement and SDK Data Safety disclosures, the closed-testing conditions, store listing copy, screenshot plan, and the combined submission gate.

Current source policy state: Google Mobile Ads SDK + UMP are integrated with official test IDs and one optional rewarded 1440p export placement; no banner, interstitial or app-open ads are implemented. Answer the Play Console Ads declaration for the exact binary (Yes while this rewarded placement is present). The release workflow passes SENTRY_DSN_RELEASE from Actions variables; reports are off unless a DSN is configured and the user opts in. Public HTTPS privacy-policy and terms URLs remain blocking because the repository itself is private.
