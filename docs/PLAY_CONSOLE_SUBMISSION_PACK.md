# Screen Recorder Studio — Play Console Submission Pack

Audit date: 1 December 2026  
Branch: implementation  
Audit source: implementation branch as of 27 November 2026; update this date and re-audit after material code or SDK changes.  
Package: com.screenrecorderstudio.app  
Current SDK: minSdk 29; targetSdk 36; compileSdk 36

This pack is based on the current source tree. It distinguishes what the code proves from Play Console or AdMob account state that cannot be read from GitHub. Do not submit while a required gate is FAIL or UNKNOWN.

## Block 1 — Eligibility hard gates

| Gate | Evidence | State |
|---|---|---|
| targetSdk 36 | app/build.gradle.kts sets targetSdk = 36 and compileSdk = 36 | PASS |
| minSdk | app/build.gradle.kts sets minSdk = 29 | PASS |
| 64-bit ABI | No app-authored native libraries or abiFilters. CI builds a debug AAB, runs bundletool validate, and checks any 32-bit native library has its 64-bit counterpart. The signed release AAB still requires the same final verification. | UNKNOWN until signed AAB artifact |
| Production App Bundle | .github/workflows/release.yml runs :app:bundleRelease and uploads app-release.aab after signing and bundle validation. | PASS workflow exists; signed artifact pending |
| Play App Signing | Play Console enrollment and app-signing certificate are account state; GitHub cannot inspect them. | UNKNOWN |
| Keystore not committed | The workflow reads the upload JKS from GitHub Secrets into the runner temporary directory. No keystore file is tracked. | PASS at current tree |
| Application ID | com.screenrecorderstudio.app | PASS |
| Initial version | VERSION_CODE defaults to 1; VERSION_NAME defaults to 1.0.0. | PASS for first upload only |
| Update strategy | Dispatch release workflow with a versionCode strictly greater than the highest code already uploaded to Play. Increment by at least one on every update. | PASS procedure; Play's current highest code must be checked |

The target API 36 requirement applies to new apps and updates submitted from 31 August 2026. This project targets API 36. See Google's target API schedule: https://support.google.com/googleplay/android-developer/answer/11926878

## Block 2 — Foreground service declaration

**Play Console path:** App content → Foreground service permissions declaration. In the current Play Console navigation, open Monitor and improve → Policy and programs → App content, then complete the Foreground service permissions section.

The app declares four foreground-service types: mediaProjection, microphone, mediaProcessing and camera. Declare all four; do not submit only mediaProjection.

### mediaProjection declaration — paste into Play Console

Screen Recorder Studio is a user-initiated Android screen-recording utility. A recording can start only after the user taps Record Screen or the optional idle floating record button and approves Android's system MediaProjection consent dialog for that session. The app then runs ScreenCaptureService with the mediaProjection foreground-service type, creates a virtual display and encodes the visible screen into a local MP4 in Movies/Screen Recorder Studio. An ongoing foreground-service notification is shown throughout the active capture and provides explicit Pause/Resume and Stop controls. The user can also stop from the app or the floating controls. Recording ends when the user selects Stop, Android revokes the MediaProjection session, or the system terminates the service. There is no boot-triggered, hidden or unattended capture. Screen content is processed and stored on-device; the app does not upload recordings to a developer server.

**User impact if deferred:** no capture begins until the user is in the foreground, taps a recording control and approves the Android consent prompt. No recording is queued or silently started later.

**User impact if interrupted:** the service stops capture when Android revokes the projection or the service is terminated. On orderly shutdown the encoder is drained and the app attempts to finalize the local MP4. If the process is forcibly killed before finalization, the incomplete clip may not be recoverable; the user can start a new session after returning to the app.

### microphone declaration — paste into Play Console

Screen Recorder Studio uses the microphone foreground-service type for two user-initiated features: (1) microphone narration when the user enables Microphone before a screen-recording session and approves Android's MediaProjection consent, and (2) live captions when the user explicitly enables captions in Live & Assist and grants RECORD_AUDIO permission. During recording, microphone audio is mixed into the local MP4. During live captions, the app uses Android SpeechRecognizer to display recognized text in a floating overlay. The app requests offline recognition, but the Android-selected speech provider may ignore that preference and may process audio on-device or through its network service depending on device and provider configuration. The app itself does not upload microphone tracks or caption audio to a developer-operated server. See the public Privacy Policy for the provider disclosure.

**User impact if deferred:** microphone narration and live captions remain unavailable until the user grants permission; screen-only recording remains available.

**User impact if interrupted:** the affected audio capture or caption session stops. The app reports a recording failure rather than silently continuing microphone capture.

### mediaProcessing declaration — paste into Play Console

Screen Recorder Studio uses the mediaProcessing foreground-service type only after the user opens a local recording, selects Trim & export vertical, confirms the trim range and starts a 9:16 export. The service reads the selected local MediaStore video, applies the vertical composition and marker zoom effects, and writes a separate exported MP4 to local MediaStore. It does not upload source or output media.

**User impact if deferred:** no export starts until the user explicitly requests it; the source recording remains available in the library.

**User impact if interrupted:** the current export may fail and must be restarted by the user. The original recording remains unchanged; an incomplete export is not treated as a completed result.

### camera declaration — paste into Play Console

Screen Recorder Studio uses the camera foreground-service type only when the user explicitly starts the optional facecam overlay and grants CAMERA and Display over other apps permissions. The service opens the front-facing camera and displays a compact circular preview over the screen. When screen recording is active, the facecam appears in the captured screen video; during a user-started live stream, the enabled camera feed may be sent to the RTMP/RTMPS destination the user configured. The app does not send camera footage to a developer-operated server. The user can close the facecam overlay, and the service stops when the recording session ends or the user turns facecam off.

**User impact if deferred:** facecam remains unavailable until camera and overlay permissions are granted; screen recording without facecam remains available.

**User impact if interrupted:** the camera preview closes and the app reports the failure. Screen recording can continue without facecam if the recording session itself remains active.

### Manifest declarations — must match the Play declaration

    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_CAMERA" />
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />

    <service
        android:name=".capture.ScreenCaptureService"
        android:exported="false"
        android:foregroundServiceType="mediaProjection|microphone" />

    <service
        android:name=".media.VerticalExportService"
        android:exported="false"
        android:foregroundServiceType="mediaProcessing" />

    <service
        android:name=".capture.FacecamOverlayService"
        android:exported="false"
        android:foregroundServiceType="camera" />

Do not claim that swiping away the recording notification stops the session. The current notification uses setOngoing(true) and is intended to remain non-dismissible. Its Stop action explicitly stops capture. Android projection revocation also stops capture. On Android 13 and later, the app now requires notification permission before starting a recording, so the ongoing recording notification is not knowingly omitted because permission was denied.

### Reviewer demonstration video

Record one continuous 60–120 second video from the actual submission build. Show: fresh install; in-app explanation for the idle floating button; the Android Display over other apps settings grant; return to the app with the idle bubble visible automatically; tap the bubble; Android MediaProjection system consent; active recording in another app; the ongoing notification; Pause and Resume; optional microphone enabled before recording and microphone mute during capture; optional facecam permission and its circular overlay; confirm facecam stops when recording ends; Stop; return to the app; the saved local MP4; Trim & export vertical; progress notification; completed local vertical output. Show the Not now path on a separate fresh install/reset to demonstrate that overlay access is optional. Provide a publicly reachable YouTube unlisted URL or direct MP4 URL in each relevant Play foreground-service declaration. The video is not currently recorded or hosted.

## Block 3 — Data Safety form: current production binary

**Audit date:** 1 December 2026. This is a source/configuration audit, not a completed Play Console declaration. Do not submit the form until the exact signed AAB and the behavior of optional third-party services have been reviewed.

### Release configuration

- `releaseUmpConsentReady` is currently `false`. Release AdMob functionality is therefore disabled by the app's Gradle release configuration; debug and staging variants may use Google's official sample test IDs.
- Sentry diagnostics are off unless a Sentry endpoint is configured for the release and the user enables the diagnostics control. A blank `SENTRY_DSN_RELEASE` means no Sentry reporting endpoint is configured.
- Screen recordings, screenshots, vertical exports, GIFs and animated WebP outputs are ordinarily processed and saved locally. The app does not upload ordinary recordings to a developer-operated storage server.
- Live streaming deliberately transmits the user's selected screen and enabled audio/camera feeds to the RTMP/RTMPS destination the user configures.
- Live captions use Android `SpeechRecognizer`. The app requests offline recognition, but the Android-selected speech service may ignore that request and process audio on-device or through a network service.

### Data types that require an explicit decision in Play Console

| Feature / information | Current source behavior | What must be checked for the declaration |
|---|---|---|
| Screen recordings and screenshots | Saved locally during ordinary recording; not uploaded to the developer | Do not mark local-only files as developer-collected. When live streaming is used, screen/video content is sent to the user-configured destination; assess the relevant Photos and videos / shared-data entries and the provider's role. |
| Microphone and app audio | Optional audio is captured for a local recording; app audio is captured only where Android permits it | Local recording alone is not an off-device transmission to the developer. During live streaming, enabled audio is transmitted to the configured destination. |
| Live-caption speech input | The app passes microphone input to Android SpeechRecognizer and displays recognized text; offline mode is requested but not guaranteed | Identify the Android speech provider and determine whether audio or transcripts leave the device. Do not claim that all caption processing is on-device based solely on `EXTRA_PREFER_OFFLINE`. |
| Live-stream screen, camera and audio | Sent to the user's configured RTMP/RTMPS destination only after the user starts a stream | Determine how the selected provider receives and uses the stream and answer the Play sharing/collection questions for the actual transfer. |
| Crash / ANR diagnostics | Sentry is consent-gated and requires a configured DSN; data is sanitized by the app | Declare applicable diagnostic/device data only if the submitted release config has a DSN and reporting can occur. Inspect the exact release configuration and SDK behavior. |
| Advertising identifiers, ad interactions and ad diagnostics | Production ad functionality is disabled by current release configuration; debug/staging use official test IDs | Verify the final signed AAB's merged manifest and release behavior. Do not copy the old test-build AdMob data categories into a production declaration unless the submitted binary actually transmits them. |
| Account, payment, contact and location data | No account sign-in or in-app payments; no contacts/location permission is requested | Confirm against the exact release variant. |

**Data Safety decision:** do not submit a blanket "no data collected/shared" answer from this source audit. Equally, do not claim that locally saved recordings are developer-collected merely because the app creates them. The two off-device paths that require review are the user's explicitly configured live-stream destination and Android's selected speech-recognition provider for live captions. Use the data types and purposes that match the actual provider flow. If the speech provider is remote, determine which Audio files / voice recordings and related data types the Play form requires. Treat user-configured streaming transfers according to the receiving provider's role and the current Play Console definitions.

**Release SDK verification:** before saving the form, inspect the final signed AAB's merged base manifest and confirm the ad initialization provider, application ID, advertising ID permission and ad-services permissions match the disabled release configuration. The release workflow already checks these manifest entries. Also confirm whether Sentry has a release DSN and that the consent gate remains enabled.

**Privacy policy URL:** LIVE — https://screen-recorder-studio-privacy.pages.dev/. The page explains local recordings, RTMP/RTMPS streaming, optional diagnostics, test-build ads and the SpeechRecognizer offline-preference limitation. The Terms of Use is live at https://screen-recorder-studio-privacy.pages.dev/terms.html.

**Account deletion:** no account creation or login exists in this version; no account deletion flow applies. Local recordings can be deleted from the app library or another Android media app. Shared MediaStore videos remain after app uninstall until the user deletes them.

## Block 4 — MediaProjection permission justification

Screen Recorder Studio's core function is screen recording. Recording is always initiated by the user through the Record Screen control or optional floating record control and cannot begin until the user approves Android's system MediaProjection consent dialog for that session. A persistent foreground-service notification is shown throughout the active recording session and contains an explicit Stop action. The user can stop recording from the app, floating controls or notification; Android can also revoke the projection session, which ends capture. The app has no boot-triggered, hidden or unattended screen-recording capability. Recorded video and optional microphone audio are saved locally, and no recording content is uploaded to a server; a user may separately select an Android Share destination.

## Block 5 — Advertising audit for the submitted release variant

**Current production configuration:** release UMP readiness is false, and release AdMob functionality is disabled. Debug and staging builds may use Google's official sample test app/ad IDs; they must not be submitted as the production binary. The existing release workflow checks that the signed AAB's merged manifest does not contain the automatic Mobile Ads initialization provider, the AdMob application ID, the advertising ID permission or Android ad-services permissions.

| Format | Submitted production release configuration | Required verification |
|---|---|---|
| Banner | Disabled / no placement | Confirm no banner is rendered in the signed release AAB. |
| Interstitial | Disabled / no placement | Confirm no interstitial request or placement is reachable in release. |
| Rewarded | Disabled until a real consent flow and release configuration are deliberately enabled | Confirm no rewarded request is made in the submitted release. |

**Play Console Ads declaration:** answer against the exact submitted AAB, not debug or staging. The expected release answer is **No** only if the signed AAB verification and device test confirm that no ads are displayed and no production ad functionality is active. If ad functionality is enabled before submission, re-audit the Data Safety form, privacy policy, app-ads.txt and Ads declaration.

**Test-only status:** Google's official sample IDs are for development/testing and do not earn publisher revenue. Do not treat a test-ID build as a monetized production release. No app-ads.txt publisher entry should be invented or published with a placeholder.

## Block 6 — app-ads.txt

Current source uses test ad IDs only and has no production publisher ID or monetized inventory. app-ads.txt is not ready until a real AdMob publisher ID is configured. The template is docs/app-ads.txt.template. When production AdMob inventory is configured, replace the placeholder publisher ID with the real ID copied from AdMob → Settings and publish this exact line:

    google.com, pub-XXXXXXXXXXXXXXXX, DIRECT, f08c47fec0942fa0

Never publish the placeholder. The file belongs at the root of the developer website shown in the Play Store listing: https://YOUR_DEVELOPER_DOMAIN/app-ads.txt. If no domain exists, Firebase Hosting is Google's documented alternative; deploy to https://YOUR_PROJECT_ID.web.app/app-ads.txt and add https://YOUR_PROJECT_ID.web.app as the developer website in the Play listing contact details. AdMob must be able to crawl the app after it is listed on Google Play. Wait for Google's crawler after publication and verify the app-ads.txt status in AdMob → Apps → app-ads.txt. Google says app-ads.txt is not required just to serve ads, but it establishes authorized seller inventory and should be completed before monetization.

## Block 7 — Closed testing gate

If the Play developer account is a personal account created after 13 November 2023, production access requires a closed test with at least 12 testers opted in continuously for at least 14 days. The account type is known from previous project context to be personal, but the account creation date and current track state are not available to this repository audit. Check Play Console → Dashboard / Testing before assuming the gate applies or is complete.

Tester checklist:
1. Recruit at least 12 real testers with active Google accounts and compatible Android devices (API 29+).
2. Add those accounts to the closed-test track or a Google Group attached to the track.
3. Each tester opens the opt-in URL while signed into the same Google account used for Play installation.
4. Verify Play Console reports opted-in testers; invitations sent do not count as opt-ins.
5. Keep at least 12 opted in continuously for the full preceding 14 days. If the active opted-in count falls below 12, re-establish the full continuous 14-day window.
6. Have testers install from the Play closed-test page, not a sideloaded APK, and use the app through the test period.
7. Record device model, Android version, app version, tests completed, defects, feedback, crash counts and export results each day.

Internal release thresholds (engineering gates, not Google policy thresholds):

| Metric | Promotion gate |
|---|---:|
| Crash-free sessions | ≥99.5% over at least 100 sessions |
| Recording finalization success | ≥98.0% |
| Vertical export success | ≥98.0% |
| User-perceived ANR rate | ≤0.30% |
| MediaProjection start success after consent is granted | ≥98.0% |
| MediaProjection consent denial | ≤25% of consent attempts; if higher, investigate onboarding friction. A user's refusal is valid and must never be bypassed. |
| Overlay permission refusal | Monitor separately; overlay is optional and refusal must not block in-app recording. |
| Ad fill | Not a gate for test-ad fill; regardless of fill, standard export must remain available and no-fill must never block recording/export. |

Any recording or export reliability threshold failure blocks promotion regardless of the 14-day tester period.

## Block 8 — Store listing and content rating

**Title (22/30):** Screen Recorder Studio

**Short description (78/80):** Record screen tutorials, trim clips and export vertical videos on your device.

**Full description:**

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
Android asks for permission before each screen-recording session. Android 13 and later also require notification permission for the app to begin recording so the ongoing recording notification can be shown. Microphone audio and floating controls are optional and require their respective Android permissions. Some apps and secure surfaces block screen capture. Export time and available quality depend on your device and storage. You are responsible for obtaining any consent required by local law and respecting copyright when recording and sharing content.

**Content-rating questionnaire — truthful answers based on app-provided content:**

| Topic | Answer for this app |
|---|---|
| Ads | Expected No for the submitted release only after the signed AAB and device test confirm ads remain disabled; debug/staging test ads are not the submission binary |
| Sexual content / nudity | No app-supplied sexual content or nudity |
| Violence / gore | No app-supplied violence or gore |
| Strong language | No app-supplied strong language |
| Gambling | No gambling functionality |
| Controlled substances | No promotion or sale |
| User-to-user communication | No in-app chat, messaging or community |
| In-app public UGC feed | No |
| User recordings | The app creates local recordings; users may explicitly share a selected file through Android Sharesheet to another app |
| Screen recording | Yes, core utility capability; not itself a content-rating category |
| Data collection | Google Mobile Ads SDK data categories must be declared; user recordings remain local unless shared by the user; Sentry is optional and consent-gated |

Complete the IARC questionnaire in Play Console against the actual app. Use the rating IARC assigns; do not invent a rating. The app is not designed for children. The precise target-age groups must match real product design and marketing; the account's selection is not visible here and must be checked before saving.

**Screenshot plan — use only captures from the actual submission build:**

1. Home dashboard: compact Record Screen button, Microphone/Resolution chips, Recent recordings. Claim: recording controls and library are easy to find.
2. First-run overlay disclosure and Android special-access settings. Claim: floating controls are optional and clearly disclosed.
3. Idle floating record button visible over a normal app after permission was granted. Claim: quick-start bubble is available across apps.
4. Android MediaProjection consent prompt. Claim: every capture is system-approved and user initiated.
5. Active recording in another app with ongoing notification showing recording state and Pause/Stop controls. Claim: recording is transparent and stoppable.
6. Expanded compact recording pill showing only Microphone, Brush, Pause/Resume and Stop. Confirm there is no timer text in the pill. Claim: compact controls stay accessible without a large panel.
7. Recent recordings showing thumbnail, filename, duration, file size and overflow menu. Claim: local recordings are manageable.
8. Actual trim/export screen and completed vertical 9:16 output. Claim: user can create a vertical clip on-device. Do not show the finished output if this exact export is not working in the release build.

Feature graphic spec: 1024 × 500 px; charcoal/coral design; use a genuine capture of the shipped 9:16 output; headline “Record. Compose. Share.” Do not show unshipped 1440p rewards, ads, camera/facecam, ratings, or features that do not exist.

## Block 9 — Final pre-submission gate

| Check | State | Exact blocker / next action |
|---|---|---|
| targetSdk 36 / minSdk 29 | PASS in source | Confirm against the signed release AAB. |
| 64-bit support in final signed AAB | UNKNOWN | Run signed AAB through bundletool and Play pre-launch report. |
| Production AAB workflow exists | PASS | `.github/workflows/release.yml` |
| Signed production AAB artifact | UNKNOWN | Dispatch the release workflow and verify the signed AAB artifact. |
| Play App Signing enrollment | UNKNOWN | Check Play Console → App integrity and enroll using the separate upload key. |
| Upload keystore not committed | PASS in current repository | Keep JKS only in secure offline backup and GitHub Actions secrets. |
| Package name | PASS | `com.screenrecorderstudio.app` |
| VersionCode increment | MANUAL CHECK | Verify the highest Play versionCode before dispatch; the next release must be greater. |
| Manifest foreground-service types | PASS in source | Confirm the merged manifest from the signed AAB. |
| Play foreground-service declarations | UNKNOWN | Complete mediaProjection, microphone, mediaProcessing and camera declarations; include microphone use by live captions and the optional facecam service. |
| FGS demo video links | FAIL | Record and publish the 60–120 second reviewer demonstration. |
| Data Safety saved in Play Console | UNKNOWN / BLOCKED | Resolve live-caption SpeechRecognizer processing and live-stream recipient classification; then complete the form against the exact signed AAB. |
| Public privacy policy URL | PASS | https://screen-recorder-studio-privacy.pages.dev/ |
| Public terms URL | PASS | https://screen-recorder-studio-privacy.pages.dev/terms.html |
| Account deletion requirement | PASS | No accounts exist in this version. |
| Ads declaration | UNKNOWN until signed AAB/device verification | Expected No only if release ads remain disabled in the final binary. |
| Production AdMob inventory | DISABLED | Debug/staging use test IDs only; do not submit test inventory as monetized production ads. |
| app-ads.txt | NOT REQUIRED FOR CURRENT DISABLED ADS CONFIG | Revisit only if production AdMob monetization is deliberately enabled. |
| 12 testers / 14 days | UNKNOWN | Check personal account creation date and Play closed-test dashboard. |
| IARC rating | UNKNOWN | Complete IARC questionnaire in Play Console. |
| Target audience | UNKNOWN | Select actual intended age groups; confirm not child-directed. |
| Store listing screenshots | FAIL | Capture the genuine states listed above from the signed submission build. |
| Public support/developer website | FAIL | Add a public developer website to Play listing contact details. |

**Submission decision:** BLOCKED. Do not upload to a production track while any applicable FAIL or UNKNOWN item remains unresolved. The public legal pages are live, but the signed AAB, Play Console declarations, reviewer video, store listing assets and device testing remain open.

## References

- Google Play target API requirements: https://support.google.com/googleplay/android-developer/answer/11926878
- Personal account closed-testing requirements: https://support.google.com/googleplay/android-developer/answer/14151465
- Foreground service declarations and review video: https://support.google.com/googleplay/android-developer/answer/13392821
- MediaProjection foreground service: https://developer.android.com/media/grow/media-projection
- Data Safety: https://support.google.com/googleplay/android-developer/answer/10144311
- Ads declaration: https://support.google.com/googleplay/android-developer/answer/9859455
- app-ads.txt: https://support.google.com/admob/answer/9363762
- AdMob interstitial placement policy: https://support.google.com/admob/answer/6201362
