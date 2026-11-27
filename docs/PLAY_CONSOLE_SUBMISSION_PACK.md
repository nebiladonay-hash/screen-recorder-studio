# Screen Recorder Studio — Play Console Submission Pack

Audit date: 27 November 2026  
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

The app declares three foreground-service types. Declare all three; do not submit only mediaProjection.

### mediaProjection declaration — paste into Play Console

Screen Recorder Studio is a user-initiated Android screen-recording utility. A recording can start only after the user taps Record Screen or the optional idle floating record button and approves Android's system MediaProjection consent dialog for that session. The app then runs ScreenCaptureService with the mediaProjection foreground-service type, creates a virtual display and encodes the visible screen into a local MP4 in Movies/Screen Recorder Studio. An ongoing foreground-service notification is shown throughout the active capture and provides explicit Pause/Resume and Stop controls. The user can also stop from the app or the floating controls. Recording ends when the user selects Stop, Android revokes the MediaProjection session, or the system terminates the service. There is no boot-triggered, hidden or unattended capture. Screen content is processed and stored on-device; the app does not upload recordings to a developer server.

**User impact if deferred:** no capture begins until the user is in the foreground, taps a recording control and approves the Android consent prompt. No recording is queued or silently started later.

**User impact if interrupted:** the service stops capture when Android revokes the projection or the service is terminated. On orderly shutdown the encoder is drained and the app attempts to finalize the local MP4. If the process is forcibly killed before finalization, the incomplete clip may not be recoverable; the user can start a new session after returning to the app.

### microphone declaration — paste into Play Console

Screen Recorder Studio uses the microphone foreground-service type only when the user enables Microphone before a screen-recording session and grants Android RECORD_AUDIO permission. Microphone capture is started together with the user-approved screen-recording session and is written into that session's local MP4. The microphone is not recorded independently or while no recording session is active. If microphone permission is not granted, the app continues with screen-only recording. If microphone capture or finalization is interrupted during a microphone-enabled session, the app reports the recording failure and does not silently continue recording audio.

**User impact if deferred:** the session cannot include microphone narration until the user grants permission; screen-only recording remains available.

**User impact if interrupted:** the microphone track cannot be completed. The current implementation reports finalization failure and may discard the pending output rather than publish a corrupt file.

### mediaProcessing declaration — paste into Play Console

Screen Recorder Studio uses the mediaProcessing foreground-service type only after the user opens a local recording, selects Trim & export vertical, confirms the trim range and starts a 9:16 export. The service reads the selected local MediaStore video, applies the vertical composition and marker zoom effects, and writes a separate exported MP4 to local MediaStore. It does not upload source or output media.

**User impact if deferred:** no export starts until the user explicitly requests it; the source recording remains available in the library.

**User impact if interrupted:** the current export may fail and must be restarted by the user. The original recording remains unchanged; an incomplete export is not treated as a completed result.

### Manifest declarations — must match the Play declaration

    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" />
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

Do not claim that swiping away the recording notification stops the session. The current notification uses setOngoing(true) and is intended to remain non-dismissible. Its Stop action explicitly stops capture. Android projection revocation also stops capture. On Android 13 and later, the app now requires notification permission before starting a recording, so the ongoing recording notification is not knowingly omitted because permission was denied.

### Reviewer demonstration video

Record one continuous 60–120 second video from the actual submission build. Show: fresh install; in-app explanation for the idle floating button; the Android Display over other apps settings grant; return to the app with the idle bubble visible automatically; tap the bubble; Android MediaProjection system consent; active recording in another app; the ongoing notification; Pause and Resume; optional microphone enabled before recording and microphone mute during capture; Stop; return to the app; the saved local MP4; Trim & export vertical; progress notification; completed local vertical output. Show the Not now path on a separate fresh install/reset to demonstrate that overlay access is optional. Provide a publicly reachable YouTube unlisted URL or direct MP4 URL in each relevant Play foreground-service declaration. The video is not currently recorded or hosted.

## Block 3 — Data Safety form: current production binary

**Current source configuration:** Google Mobile Ads SDK 25.5.0 and UMP are included, with Google's official test app ID and test rewarded-ad unit ID. The app can request a rewarded ad only after the user explicitly chooses the optional 1440p export upgrade. The release workflow passes SENTRY_DSN_RELEASE from GitHub Actions variables; Sentry reports are off unless a DSN is configured and the user enables the diagnostics switch.

| Data type | Collected/shared by developer in current release? | Purpose | Optional/required | Encrypted in transit | Deletion route |
|---|---|---|---|---|---|
| Screen recordings / screen content | No. Files stay in local Android MediaStore; not sent to developer servers. | Core recording | User-initiated | N/A: no transmission by this app | Delete from app library or Android media app |
| Microphone audio | No. Optional audio is mixed into the local MP4 only. | Optional narration | Optional; user toggle and RECORD_AUDIO permission | N/A: no transmission by this app | Delete associated MP4 |
| Approximate location (IP-derived) | Google Mobile Ads SDK automatically collects/shares IP address, which may estimate general location | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| App interactions | Google Mobile Ads SDK automatically collects/shares app launches, taps and ad/video views | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| App info and performance / diagnostics | Google Mobile Ads SDK automatically collects/shares crash logs, app launch time, hang rate and energy-use diagnostics | Advertising, analytics and fraud prevention | Subject to UMP consent and SDK request state; verify final binary | TLS in transit, per Google's disclosure | Google's privacy controls |
| Device or other identifiers | Google Mobile Ads SDK may collect Android Advertising ID (where permitted), App Set ID and applicable account-related identifiers | Advertising, analytics and fraud prevention | AAID collection is optional; inspect merged manifest and SDK configuration | TLS in transit, per Google's disclosure | Android advertising ID settings and Google's privacy controls |\n| Crash / ANR diagnostics (Sentry) | Only when SENTRY_DSN_RELEASE is configured and the user enables diagnostics; events are sanitized by the app | Stability diagnostics | Optional; off by default and consent-gated | HTTPS/TLS | User can disable future reports; retention depends on Sentry project settings |
| Account identifiers / credentials | No accounts or sign-in | None | N/A | N/A | No account deletion flow applies |
| Payment / financial information | No payment processing | None | N/A | N/A | N/A |
| Location, contacts, messages, camera | Not requested or collected | None | N/A | N/A | N/A |

**Data Safety action:** do not submit a blanket 'no data collected' declaration. Include the Google Mobile Ads SDK data categories above for the version that contains the SDK. Confirm the exact SDK version's disclosure and the final merged manifest in the signed AAB. Do not mark screen content or microphone media as developer-collected merely because the user records it locally: those files remain in MediaStore unless the user explicitly shares them. Android Sharesheet transfers the selected URI to the user's chosen destination app.

**Privacy policy URL:** NOT LIVE. The repository is private, so repository document URLs are not public privacy-policy URLs. Publish docs/PRIVACY_POLICY.md at a public HTTPS website, then set GitHub Actions variable PRIVACY_POLICY_URL_RELEASE to that URL. The release workflow checks the URL and requires a successful HTTPS response. Do not submit until a real public URL is saved in Play Console and tested outside a logged-in GitHub session.

**Account deletion:** no account creation or login exists in this version; no account deletion flow applies. Local recordings can be deleted from the app library or another Android media app. Shared MediaStore videos remain after app uninstall until the user deletes them.

## Block 4 — MediaProjection permission justification

Screen Recorder Studio's core function is screen recording. Recording is always initiated by the user through the Record Screen control or optional floating record control and cannot begin until the user approves Android's system MediaProjection consent dialog for that session. A persistent foreground-service notification is shown throughout the active recording session and contains an explicit Stop action. The user can stop recording from the app, floating controls or notification; Android can also revoke the projection session, which ends capture. The app has no boot-triggered, hidden or unattended screen-recording capability. Recorded video and optional microphone audio are saved locally, and no recording content is uploaded to a server; a user may separately select an Android Share destination.

## Block 5 — AdMob placement audit

**Current source binary:** Google Mobile Ads SDK + UMP are included, and a user-triggered rewarded test ad is offered for the optional 1440p export. There are no banner, interstitial or app-open placements. Because an ad can be displayed in this configuration, answer the Play Console Ads declaration **Yes** for a binary that retains this placement. Re-check against the exact submitted variant.

| Format | Current placement | Trigger | Closeable within 15 seconds? | Accidental-click protection |
|---|---|---|---|---|
| Banner | None | None | N/A | No ad rendered |
| Interstitial | None | None | N/A | No full-screen ad rendered |
| Rewarded | Optional 1440p vertical export upgrade | User explicitly taps the rewarded 1440p option | **Not guaranteed by app code.** Google controls creative duration and close-button timing; test actual creatives. If <=15 seconds is mandatory, disable placement until verified. | Standard Google rewarded-ad UI; no fake close control |

**Hard-rule result:** no pre-splash or app-exit interstitial; no ad during capture/export or between a normal action tap and its result; no ad beside interactive controls; no overlay ad; no custom refresh; no fake close control; no outside-app ads. The only placement is an opt-in rewarded ad after a separate explicit user choice for the optional 1440p export. If no ad is available or it fails to show, standard export remains available. The reward callback is guarded to grant the upgrade only once after Google reports earned reward.\n\n**Test-only status:** the source contains Google's official sample app and rewarded IDs; these are for development/testing and do not earn publisher revenue. Do not treat a test-ID build as a monetized production release. Production monetization requires real publisher configuration and a fresh privacy/Data Safety review.\n\n**Full-screen close timing:** app code uses the Google SDK's standard rewarded UI and cannot force an ad creative to expose its close control by 15 seconds. Verify actual test/production creatives on supported devices. If <=15 seconds is mandatory and cannot be verified, disable the rewarded placement rather than claim compliance.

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
| Ads | Yes for the current source configuration: optional rewarded test ad can be displayed; verify exact submitted binary |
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
6. Expanded floating pill showing timer, Pause/Resume, Stop, Microphone and Marker. Claim: compact controls stay accessible without a large panel.
7. Recent recordings showing thumbnail, filename, duration, file size and overflow menu. Claim: local recordings are manageable.
8. Actual trim/export screen and completed vertical 9:16 output. Claim: user can create a vertical clip on-device. Do not show the finished output if this exact export is not working in the release build.

Feature graphic spec: 1024 × 500 px; charcoal/coral design; use a genuine capture of the shipped 9:16 output; headline “Record. Compose. Share.” Do not show unshipped 1440p rewards, ads, camera/facecam, ratings, or features that do not exist.

## Block 9 — Final pre-submission gate

| Check | State | Exact blocker / next action |
|---|---|---|
| targetSdk 36 / minSdk 29 | PASS | No code change |
| 64-bit support in final signed AAB | UNKNOWN | Run signed release AAB through bundletool and Play pre-launch report; current source has no native .so files |
| Production AAB workflow exists | PASS | .github/workflows/release.yml |
| Signed production AAB artifact | UNKNOWN | Configure upload key secrets and public policy URLs, dispatch release workflow, verify artifact |
| Play App Signing enrollment | UNKNOWN | Check Play Console → App integrity and enroll using separate upload key |
| Upload keystore not committed | PASS | Keep JKS only in secure offline backup and GitHub Actions secrets |
| Package name | PASS | com.screenrecorderstudio.app |
| VersionCode increment | PASS procedure | Verify current Play highest versionCode before dispatch |
| Manifest foreground-service types | PASS in source | Confirm merged manifest from signed AAB |
| Play foreground-service declarations | UNKNOWN | Complete mediaProjection, microphone and mediaProcessing declarations |
| FGS demo video links | FAIL | Record and publish the 60–120 second reviewer demonstration |
| Data Safety saved in Play Console | UNKNOWN | Complete the form using Google Mobile Ads SDK 25.5.0 disclosures and the exact merged manifest / signed AAB |
| Public privacy policy URL | FAIL | Publish docs/PRIVACY_POLICY.md at public HTTPS URL; set PRIVACY_POLICY_URL_RELEASE |
| Public terms URL | FAIL | Publish docs/TERMS_OF_USE.md at public HTTPS URL after legal review; set TERMS_OF_USE_URL_RELEASE |
| Account deletion requirement | PASS | No accounts exist |
| Ads declaration | OPEN | Select Yes for a submitted binary that contains the optional rewarded test-ad placement; re-check the exact variant |
| AdMob app ID / units | TEST IDS ONLY | Google's sample IDs are in source; configure production IDs only after publisher setup and privacy review |
| Rewarded close timing | OPEN | SDK creative timing is not controlled by app code; verify <=15 seconds or disable the placement if mandatory |
| app-ads.txt | NOT READY | Replace publisher placeholder only after real AdMob publisher ID and developer website exist |
| 12 testers / 14 days | UNKNOWN | Check personal account creation date and Play closed-test dashboard |
| IARC rating | UNKNOWN | Complete IARC questionnaire in Play Console |
| Target audience | UNKNOWN | Select actual intended age groups; confirm not child-directed |
| Store listing screenshots | FAIL | Capture the eight genuine states above |
| Public support/developer website | FAIL | Add a public developer website to Play listing contact details |

**Submission decision:** BLOCKED. Do not upload to a production track while any applicable FAIL or UNKNOWN item remains unresolved.

## References

- Google Play target API requirements: https://support.google.com/googleplay/android-developer/answer/11926878
- Personal account closed-testing requirements: https://support.google.com/googleplay/android-developer/answer/14151465
- Foreground service declarations and review video: https://support.google.com/googleplay/android-developer/answer/13392821
- MediaProjection foreground service: https://developer.android.com/media/grow/media-projection
- Data Safety: https://support.google.com/googleplay/android-developer/answer/10144311
- Ads declaration: https://support.google.com/googleplay/android-developer/answer/9859455
- app-ads.txt: https://support.google.com/admob/answer/9363762
- AdMob interstitial placement policy: https://support.google.com/admob/answer/6201362
