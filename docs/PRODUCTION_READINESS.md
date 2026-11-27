# Production readiness — Phases 13–18

**Status:** planning and hardening record for the implementation branch. This is not a declaration that the app is production-ready. Performance figures below are acceptance budgets, not measured results. Any item marked **OPEN** blocks the corresponding rollout stage.

## Phase 13 — Release hardening

### Build and signing

The app targets Android 16 / API 36 (compileSdk 36, targetSdk 36). New Google Play apps and updates must target API 36 from 31 August 2026. Toolchain baseline: JDK 17, AGP 8.10.1, Gradle 8.11.1, Android build-tools 36.0.0.

Three variants are configured:

| Variant | Application ID | Purpose | Signing |
|---|---|---|---|
| debug | com.screenrecorderstudio.app | Local/CI tests | Android debug key |
| staging | com.screenrecorderstudio.app.staging | QA / pre-release | Android debug key; isolated package |
| release | com.screenrecorderstudio.app | Play production | Upload keystore required |

Release signing is environment-only. Locally set `ANDROID_RELEASE_STORE_FILE`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS` and `ANDROID_RELEASE_KEY_PASSWORD`. In GitHub Actions, store the base64-encoded upload key as secret `ANDROID_RELEASE_KEYSTORE_BASE64` and the three passwords/alias as secrets; the workflow decodes the file into the runner's temporary directory. The keystore file must exist at the supplied path. Do not commit the keystore, passwords, signing properties, or Play service-account keys. Back up the upload key offline in two secure locations. Use Play App Signing; the local upload key is not the app-signing key.

Build examples:

```bash
gradle :app:assembleDebug
gradle :app:assembleStaging
gradle :app:assembleRelease
gradle :app:bundleRelease
```

A release built without signing secrets is suitable only to validate R8/shrinking. It is not a Play-uploadable release. Release signing is **OPEN** until a production keystore is created, backed up, placed in CI secrets, and the signed AAB is verified.

Variant BuildConfig values are separated: `ENVIRONMENT`, `PRIVACY_POLICY_URL`, `TERMS_OF_USE_URL`, `SENTRY_DSN`, and `STRIPE_PUBLISHABLE_KEY`. Privacy, terms, Sentry and Stripe values use their matching `*_DEBUG`, `*_STAGING`, and `*_RELEASE` environment variables. Stripe publishable keys are public client identifiers; **Stripe secret keys and Chapa secrets must remain server-side and must never enter BuildConfig, resources, logs, or the APK**. Google Mobile Ads app ID and rewarded test-unit ID are currently declared as test constants in the manifest and `AdsController`, not BuildConfig fields.

R8 keeps manifest-created foreground services, the app-side capture engine and metadata used by reflection. MediaProjection, MediaCodec and MediaMuxer are Android framework APIs; they are not app classes to preserve with broad keep rules. Media3, Sentry, Google Mobile Ads and UMP supply consumer rules. Room keep rules remain conditional because Room is not currently a dependency.

### Crash and ANR diagnostics

Sentry Android SDK 8.64.0 is included, but auto-init is disabled. Diagnostics are available only when the corresponding build variant has a non-empty DSN and the user separately enables **Share crash and ANR reports** in Privacy & terms. The switch is off by default. Disabling consent closes the SDK. Configuration disables default PII, screenshots, view hierarchies, interaction tracing, request payloads, URL query parameters, user identity, file paths, extras and breadcrumbs. The implementation must still be reviewed against the SDK's effective transmitted event schema before production; the Data Safety form must disclose crash/diagnostic data for variants where this feature is enabled.

No diagnostic upload occurs when the DSN is blank. A Sentry DSN is an endpoint identifier, not an authentication secret. A production DSN must be stored in protected CI configuration and is distinct from user consent.

### Startup budget

Target: **cold-start P95 ≤2.5 seconds** on a physical 4 GB RAM / Android 12–14 device, measured from launcher tap to first fully drawn interactive frame. Run 30 cold launches after force-stop, with storage above 2 GB and no background update. Capture Perfetto/Android Studio Startup Profiler traces; report median/P95 and device/build identifiers. No baseline has been measured yet: **OPEN**.

## Phase 14 — Scale and reliability

### Performance acceptance budgets

These are release targets, not claims about current performance.

| Metric | Target | Proof required |
|---|---:|---|
| Peak app PSS during 10-minute 1080p30 capture | ≤300 MiB | `dumpsys meminfo` every 5 seconds; 3 repeated runs per device |
| Battery drain during 10-minute 1080p30 capture | ≤5 percentage points | 100%→90% battery window; fixed 50% brightness, airplane mode, screen on, same device temperature; repeat 3 times |
| 60-second vertical export on 4 GB class device | ≤120 seconds | 5 exports of same source; report median and P95, no thermal cooldown omitted |
| Cold start | P95 ≤2.5 seconds | 30 force-stop launches on 4 GB tier |
| Capture frame rate | ≥27 fps average of 30 fps target | Perfetto/SurfaceFlinger frame sampling during a 10-minute capture |

Battery and performance measurements are device-dependent. Record OS build, SoC, battery health, ambient temperature, display brightness, free storage, encoder name and thermal status with each result. **No hardware performance result is currently verified.**

### Graceful degradation ladder

Apply the following order; do not silently produce corrupted or stretched video:

1. **Resolution: 1080p → 720p.** Use 720p when physical RAM is ≤3.5 GiB or thermal status is SEVERE or above. The current code has a startup-time Auto policy and an export-time low-memory/thermal policy; forced 1080p is still subject to safety fallback. Live resolution switching after capture begins is not implemented.
2. **Frame rate: 30 → 24 fps.** Planned trigger: rolling 30-second frame delivery below 27 fps or thermal status SEVERE for 3 consecutive samples. This is not yet implemented; until then stop safely on sustained encoder failure rather than claiming adaptive FPS.
3. **Facecam.** Facecam is not in MVP. In V2, disable facecam before sacrificing screen content if CPU exceeds 80% for 10 seconds or encoder frame loss exceeds 5% over a rolling 30 seconds.
4. **Auto-polish.** In V2, disable blur/animated marker zoom before compromising source legibility when export exceeds 2× real-time or thermal status reaches SEVERE. The current MVP has one 9:16 composition path; a user-facing auto-polish toggle is not implemented.

### Storage pressure and media integrity

- Start gate: require at least **1 GiB** free storage.
- Export preflight: estimate source size × 2 + 128 MiB for cache and published output.
- Emergency recording reserve: when available shared storage falls below **256 MiB**, the service asks the encoder to stop, drains encoder output on the shutdown worker, closes the muxer, and publishes the pending MediaStore file. This is intended to save a playable partial recording rather than write until ENOSPC.
- If finalization itself fails, delete the pending incomplete item and show a recoverable error. Never leave a partially written item presented as a completed video.
- The emergency stop and file-playability behavior need physical-device fault injection (fill storage during capture) before release: **OPEN**.

### Failure-path policy

| Failure | User surface | Recovery / telemetry |
|---|---|---|
| MediaProjection consent denied | No recording starts; return to Ready state | No capture token is retained; user can retry. No remote event when diagnostics consent is off. |
| Foreground-service start rejected | Plain-language start error | Do not create encoder; return to Ready; local Android log excludes screen content and identifiers. |
| Encoder discovery / initialization fails | “Screen recording could not start” plus actionable retry | Release codec/surface/virtual display and delete pending MediaStore row. |
| Encoder drain / muxer failure | “The recording could not be finalized” | Delete invalid pending item; stop projection; permit a fresh session. |
| Critical storage reserve reached | “Storage is critically low. The recording is being finalized now.” | Stop, drain, close and publish partial capture; verify by playback. |
| Export preflight / Transformer / publish error | Export error dialog and no success toast | Delete temporary/pending destination; retain source; allow retry after space or source fix. |
| Android mediaProcessing timeout | Notification and in-app export failure | Cancel export, remove temp output, keep source; user can restart while app is open. |
| ANR / process crash | Android/Play Vitals; optional Sentry only after opt-in | Restart into library; abandoned pending items older than 24h are cleaned. Test whether recent exports recover. |
| Ad fill failure | Standard export remains available | The rewarded placement is optional; no-fill or show failure must never block recording, saving, trimming or standard export. |

The current code sends foreground-service capture errors to the activity and export errors through a package-scoped broadcast. Remote event upload for operational failures is not implemented; Sentry captures consented crash/ANR reports only. Do not log screen contents, microphone audio, file names, source URI, account identifiers, or raw exception extras to a remote backend.

## Phase 15 — Accessibility, localization and inclusion

### Accessibility acceptance

The three primary surfaces are: (1) recorder home / recording controls, (2) recent-recordings library and trim/export dialog, and (3) floating recording overlay.

Required TalkBack names and roles include: Start recording; Stop recording; Pause recording; Resume recording; microphone audio toggle; capture resolution selector and current value; floating controls enable/disable; Settings / Privacy & terms; open recording; trim and vertical export; trim start and trim end sliders including current time; export progress; cancel export; share; delete; confirm delete; dismiss; overlay Marker / Pause / Resume / Stop. Use visible text as the accessible name where present; icon-only controls need explicit `contentDescription` / Compose semantics. State changes must be announced, particularly recording, pause, low-storage stop and export completion.

Minimum target: **48 × 48 dp** for every touch target, including overlay controls. Verify with Android Accessibility Scanner and Compose UI tests. Normal text contrast target **4.5:1**; large text and essential non-text controls **3:1** (WCAG AA). Decorative brand red (#E34B43) is not used for small text on white (3.92:1). The app uses #B52D27 for text/accent controls (6.23:1 against white) and #6B6E72 for muted text (4.74:1 against the #F6F6F4 app canvas). Re-run a contrast audit after theme or palette changes. Text must remain readable at **200% font scale**; the overlay may reflow into a vertical layout but must keep the primary Stop control available. Automated checks and TalkBack runs are **OPEN**.

### Language plan

Priority language set for the Ethiopia-first launch: **English, Amharic, Afaan Oromo, Somali and Tigrinya**. This is a market-priority selection, not a claim about measured Play install shares.

- English: source copy; developer-reviewed.
- Amharic, Afaan Oromo, Somali, Tigrinya: machine-assisted first drafts only. Each requires a fluent human review, terminology review for recording/privacy permissions and in-context QA before release.
- Ge'ez script (Amharic and Tigrinya) and Latin-script Afaan Oromo/Somali use left-to-right layout. No RTL override is required for these five locales; use locale-driven layout direction for future Arabic support.
- Extract all user-facing strings from Compose/Kotlin and notifications into Android resources, create per-locale resource directories, and test line wrapping, pluralization and 200% font scale. The current code still contains hard-coded English UI and notification strings; the five-language release is **NOT IMPLEMENTED** and blocks a multilingual launch.

## Phase 16 — Google Play store and policy readiness

### Reviewer-facing permission declarations

**MediaProjection / screen recording (reviewer-facing text):**

> Screen Recorder Studio is a user-initiated screen-recording tool for creating tutorials and demonstrations. When the user taps Start recording, Android's system MediaProjection consent dialog is shown and the app proceeds only after the user grants that session-specific approval. The app then starts a mediaProjection foreground service and creates a virtual display to encode the visible screen into an MP4 recording saved locally in the device's Movies/Screen Recorder Studio folder. A persistent foreground-service notification remains visible and includes a Stop action; the user can also stop from the app or the optional floating controls. Capture ends when the user taps Stop, revokes the system projection, or Android terminates the session. Screen capture is used only for the recording explicitly requested by the user. The app does not start capture at boot or in the background without a user-initiated session, does not hide the recording indicator, does not upload screen content, and does not bypass Android secure surfaces or DRM restrictions.

**Foreground service — mediaProjection:** user-started screen capture continues while the user switches apps to demonstrate workflows; persistent notification and Stop action remain available. Submit the Play Console FGS declaration and a reviewer video showing consent, persistent notification, switching apps, and Stop.

**Foreground service — microphone:** only when the user turns on Microphone audio and grants Android RECORD_AUDIO permission; records the user's voice into the same local MP4. It must not run for silent capture. If microphone use is removed from the product, remove its permission and FGS type rather than retaining unused access.

**Foreground service — mediaProcessing:** only for a user-requested 9:16 transcode/trim job; notification shows progress and Cancel. The user can cancel; the source recording is retained. The service handles Android's processing timeout and cleans incomplete output.

**SYSTEM_ALERT_WINDOW overlay:** optional and separate from recording. It is requested only after the user enables Floating controls. The overlay displays draggable Pause/Marker/Stop controls while a recording is active. If permission is declined, recording remains available with in-app and notification controls. No overlay is shown outside an active user-initiated recording.

**Camera:** not used in MVP; no camera permission should be declared. Facecam remains a V2 feature and would require a separate permission review.

### Data Safety and declarations

These are the repository-level facts to use as a starting point; complete the final Data Safety form against the exact signed AAB, merged manifest and SDK versions:

- Account creation: no. No account system exists. Therefore no account deletion flow is applicable. Local recordings can be deleted in the library or via Android media apps; app-private preferences are removed on uninstall.
- Screen video and optional microphone audio are processed and stored locally. The app itself does not upload or share them. A user-initiated Android Share action can transfer a file to the selected third-party app; explain this in the privacy policy and the Play Data Safety responses if the form asks about user-directed sharing.
- Advertising: Google Mobile Ads SDK 25.5.0 and UMP are integrated with Google's test IDs and one user-triggered rewarded placement for optional 1440p export. No banner, interstitial or app-open ad is implemented. Select Yes for the Play Ads declaration when this placement is present in the submitted binary. The SDK may collect/share IP-derived approximate location, app interactions, diagnostics and device/account identifiers as described in Google's current Play data disclosure.
- Analytics and diagnostics: Google Mobile Ads SDK data categories must be declared for any build containing that SDK. Optional Sentry diagnostics are user opt-in and variant-dependent. When a DSN is configured and a user opts in, disclose sanitized crash/ANR diagnostics and relevant device/app metadata as collected/shared by the final SDK configuration. Complete the actual Play form against the exact SDKs, merged manifest and final binary.
- No precise-location, contacts, messages, camera, payment or account-service permission is requested. Google Mobile Ads may infer approximate location from IP and may process device/account identifiers as described above; do not omit these SDK data categories.
- The current ad unit IDs are Google's test IDs and do not earn publisher revenue. Re-evaluate ad personalization, sharing and SDK processing before replacing them with production publisher IDs or adding another advertising/analytics SDK.
- Privacy policy URL: **OPEN — no public URL has been configured**. Play requires a public, active privacy-policy link even where an app declares no data collection. Host the complete policy on a stable HTTPS developer-owned website, link it in Play Console and from the in-app Privacy & terms screen. Do not submit a fabricated URL.
- Terms URL: host the full terms on the same developer-controlled domain and add an in-app openable link. Jurisdiction-specific legal review remains outstanding.
- Target audience: general productivity/creator tool; not designed or marketed for children. Choose the actual intended adult/teen age bands in Play Console and complete Families/child-directed declarations truthfully; do not select a child audience to increase reach.
- Content rating: complete the IARC questionnaire against the actual binary. Expected answers for app-supplied content: no violence, sexual content, gambling, controlled substances or user-to-user interaction; the app lets users capture arbitrary third-party content, so answer any user-generated-content question according to the exact wording and actual functionality. IARC, not the developer, assigns the final rating. Re-run if ads or new features change the content profile.
- Ads declaration: answer Yes for a submitted binary that retains the optional rewarded test-ad placement; confirm against the exact uploaded variant. The source uses Google's official test IDs and does not earn publisher revenue. app-ads.txt becomes relevant when real publisher inventory is configured.
- Foreground service declarations: include mediaProjection, mediaProcessing and microphone only if those features ship; complete each use case, user impact and demonstration video field accurately. Do not declare camera.

### app-ads.txt when advertising is introduced

The current source uses Google's test identifiers and has no production publisher ID or monetized inventory, so do not publish a placeholder. Once real AdMob publisher inventory is configured, obtain the publisher ID from the AdMob account and host this line at the exact root path of the developer website:

```text
google.com, pub-<YOUR_ADMOB_PUBLISHER_ID>, DIRECT, f08c47fec0942fa0
```

Replace the placeholder with the actual publisher ID, publish at `https://<your-developer-domain>/app-ads.txt`, enter that same developer website in the Play Store listing, and verify the crawler status in AdMob. Do not publish a placeholder seller ID.

### Store listing

**Title:** Screen Recorder Studio

**Short description:** Record app tutorials and turn them into vertical videos on your phone.

**Full description:**

Screen Recorder Studio helps you record mobile app walkthroughs and turn them into vertical 9:16 videos ready to share.

Start a recording with Android's screen-capture approval, switch to the app you want to demonstrate, and keep your recording controls available through the ongoing notification or optional floating controls. Pause, resume, and add markers while you explain a workflow. Your recordings stay on your device.

When the demonstration is ready, trim the beginning or end and create a vertical composition. The app fits your complete screen recording inside a 9:16 frame with a blurred background fill, so important interface details are not cropped away. Review the result, then open or share the saved video from your library.

Features:
- User-approved Android screen capture with a persistent Stop notification.
- Optional microphone audio for spoken tutorials.
- Pause, resume and add recording markers.
- Optional draggable floating controls.
- Auto, 720p and 1080p capture quality options, subject to device capability.
- Trim clips and export a vertical 9:16 video.
- Local recording library with open, share and delete controls.
- No account required; no cloud upload in the current version.

Screen recording may be blocked by protected apps or secure system surfaces. Microphone audio is optional and requires permission. Use screen recording lawfully and obtain any consent required before recording other people or conversations. Export speed and available resolution depend on your device.

Do not add claims about internal audio, facecam, captions, ad-free forever, guaranteed 1080p, or all-app compatibility until those capabilities are implemented and validated.

### Screenshot and feature graphic plan

Capture these from a production-like build using real UI; do not use mock feature artwork to imply unshipped functionality.

| # | Exact screenshot frame | Caption |
|---:|---|---|
| 1 | Recorder home idle state, Start recording visible, Recent recordings empty | Start a clean screen recording |
| 2 | Android MediaProjection consent screen with app's user-initiated request | You control every recording session |
| 3 | Recording active in a demo app with persistent notification visible | Pause, mark and stop as you work |
| 4 | Optional floating controller over a harmless tutorial app screen | Keep controls within reach |
| 5 | Library showing source clip with Trim & vertical action | Find and prepare your clips |
| 6 | Trim screen with start/end handles and preview | Trim before you export |
| 7 | Actual completed 9:16 export showing full-screen foreground and blurred background | Make a vertical video on your phone |
| 8 | Saved vertical result in library with Share action | Review and share locally |

Feature graphic: **1024 × 500 px**, PNG or JPEG, no fake device screenshots, no unreadable small text, no store badges/ratings, one clear phone frame showing the real 9:16 export. Headline: “Record. Compose. Share.” Supporting line: “Mobile tutorials, ready for vertical video.” Keep the red brand accent, neutral background and strong safe margins.

## Phase 17 — Testing and rollout

### Device matrix

These are reference device/OS combinations to acquire for QA. Exact OTA availability and installed build must be logged before test sign-off; this is a proposed matrix, not a record of completed tests.

| Tier | Device / OS target | Coverage |
|---|---|---|
| Low | Redmi 9A / Android 10 | Minimum SDK, low RAM, storage pressure |
| Low | Samsung Galaxy A04e / Android 12 | Entry-level MediaCodec, long capture |
| Low | Infinix Hot 30i / Android 12 | Vendor encoder and thermal behavior |
| Core | Samsung Galaxy A31 / Android 12 | Realistic reference device |
| Core | TECNO Spark 10 / Android 13 | Permission and notification behavior |
| Core | Samsung Galaxy A15 / Android 14 | Foreground-service restrictions |
| Core | Redmi Note 13 / Android 14 | 1080p capture, trim/export |
| Current OS | Google Pixel 10 / Android 17 | Newest platform behavior and API compatibility |

Add at least one device from each manufacturer actually present in the target market. Record SoC, RAM, storage type, OS patch level, encoder name and battery condition. A simulator is not a substitute for physical encoder/thermal tests.

### Twelve beta scenarios

1. Deny MediaProjection consent. **Pass:** no service/encoder starts, no pending video row remains, Ready screen stays usable.
2. Grant consent and record a 10-minute portrait session at Auto. **Pass:** MP4 decodes end-to-end, duration matches within 2 seconds, no audio/video timestamp regression.
3. Force 720p and record a 5-minute session. **Pass:** correct dimensions, stable 30fps target or documented measured average, playable output.
4. Pause for 30 seconds, resume, stop. **Pass:** paused interval is absent from output; A/V sync remains within 150ms.
5. Enable microphone, speak for 2 minutes, pause/resume once. **Pass:** audio is audible, no permission bypass, sync drift ≤150ms at beginning and end.
6. Enable overlay, drag to each edge, invoke Marker and Stop. **Pass:** no off-screen control, no overlay without permission, Stop finalizes playable file.
7. Receive a phone call / revoke projection / rotate app during capture. **Pass:** capture stops safely when projection ends; no orphan service or corrupt file.
8. Attempt capture of a protected/secure app. **Pass:** protected surfaces remain black/blocked as Android enforces; app does not bypass restrictions or crash.
9. Fill storage until free space crosses 256 MiB while recording. **Pass:** emergency stop triggers, muxer closes, resulting partial file plays, error/notification is visible.
10. Export a portrait source to 9:16, trim first/last 5 seconds. **Pass:** output is 1080×1920 or 720×1280 per policy, trim boundary error ≤250ms, foreground is not cropped.
11. Export a landscape source with two markers, then cancel a second export. **Pass:** layout remains legible; marker zooms are trimmed to correct timestamps; cancel removes temp output and preserves original.
12. Reboot device, reopen library, play/share/delete source and exported clips. **Pass:** no stale pending rows, readable media permissions, user can share/delete without app crash.

### Rollout sequence

| Stage | Cohort | Minimum time / sample | Promotion gate |
|---|---:|---|---|
| Internal | ≤100 invited testers | 7 days; all 12 scenarios on every matrix device | All P0/P1 bugs closed; 100% scenario pass; no corrupt output |
| Closed | 2% of intended beta cohort | 14 days and ≥100 active testers / ≥200 exports | crash-free sessions ≥99.5%; ANR ≤0.2%; export success ≥95%; EIER ≥70% |
| Open | 5% initial open-test reach, expand to 20% | 14 days and ≥500 active testers / ≥500 exports | Same reliability gates; D1 ≥25%; D7 ≥10%; no unresolved privacy/policy issue |
| Production staged | 5% → 10% → 25% → 50% → 100% | Hold at least 48 hours at each step | All launch gates below hold; halt immediately on threshold breach |

### Launch gate — numeric targets

- Cold start P95 ≤2.5s on 4GB class hardware.
- Peak app PSS ≤300MiB during 10-minute 1080p30 capture.
- Battery drain ≤5 percentage points per 10-minute 1080p30 session under the fixed protocol above.
- 60-second 9:16 export ≤120 seconds on the 4GB class.
- Crash-free sessions ≥99.5%.
- ANR rate ≤0.2%.
- Export success rate ≥95% over at least 200 exports.
- EIER ≥70% (successful vertical exports without using another editor / successful screen recordings).
- D1 retention ≥25%; D7 retention ≥10%.
- Emergency storage reserve must preserve a playable MP4 in 20/20 fault-injection runs.
- Ad fill rate: **not applicable to MVP** because no ad request exists. If ads are introduced later, fill ≥80% of eligible requests; zero ad requests during capture, pause, recording finalization, or export.
- 100% of 12 beta scenarios pass; 0 open P0/P1 issues.

All targets must be evaluated on the intended minimum and core device tiers. A missing sample is **NOT PASS**, not an assumed pass.

## Phase 18 — Post-launch operations

### Monitoring dashboard

Use Play Console Android Vitals, release-track stats, an opt-in Sentry project when diagnostics is enabled, and privacy-preserving app counters only after a separate product/privacy review. Eight operational metrics:

| Metric | Healthy | Alert |
|---|---:|---:|
| Crash-free sessions | ≥99.5% | <99.5% over 1 hour |
| ANR rate | ≤0.2% | >0.2% over 1 hour |
| Export completion success | ≥95% | <95% after 100 starts |
| Capture start success | ≥98% | <98% after 100 attempts |
| EIER | ≥70% | <70% in a 7-day cohort |
| P95 export time / source duration | ≤2.0× | >2.0× over 30 exports |
| Critical-storage auto-stop rate | <1% of sessions | >1% or any unrecoverable file |
| D7 retention | ≥10% | <10% after cohort reaches 7 days |

Do not create hidden per-user telemetry. If app counters are introduced, aggregate locally, disclose them, obtain any required consent, and exclude recording contents, URI, file names and identifiers. Without a consented telemetry implementation, operational dashboards rely on Play metrics, opted-in crash reports, and manual beta reports; export success/EIER cannot be inferred from Play Console alone.

### One-star review response playbook

**Permission denial:** “Screen Recorder Studio needs Android's screen-capture approval each time you start a session. Tap Start recording and approve the system prompt. If you prefer not to grant it, no recording will start. Floating controls are optional.”

**Ad frequency:** “Thanks for flagging this. The current MVP does not serve ads. Please share the app version and where you saw the ad so we can check whether it came from another app or a later build.” If ads are introduced in a future release, replace this with the actual placement policy and never show ads during capture/export.

**Export failure:** “Sorry the export did not finish. Keep the original recording, free at least the space shown by the app, update to the latest version, and retry. Please send the phone model, Android version and whether the error happened before or during export; do not share private recording content.”

**Watermark complaint:** “The current MVP does not intentionally add a watermark. Please share the app version and a screenshot of the exported frame with any private content hidden so we can verify whether an editor or platform added it.”

**Device-specific crash:** “We need to investigate this device-specific crash. Please share your phone model, Android version, app version and the step immediately before the crash. Avoid sending screen recordings containing private information. We will use the report to reproduce and prioritize a fix.”

**Battery drain:** “Screen capture and video encoding use the display and hardware encoder continuously. Lower capture quality to 720p, close demanding apps, avoid recording while charging if the phone heats up, and stop when you finish. Please share the phone model and session duration so we can assess the drain.”

### Update cadence and hotfix path

- Weekly during beta: dependency/security scan, crash/ANR review, device regression, update release notes.
- Stable channel: one planned monthly update, with smaller fixes as needed; Android target SDK and policy deadlines are checked continuously.
- Critical P0 crash, data loss, privacy or policy issue: create `hotfix/<issue>` from the last production tag; reproduce; patch; add a regression test; run debug/staging/release assemble, JVM tests and lint; build signed AAB; internal smoke test on affected device and one core device; promote a 5% staged rollout as soon as verified and monitor for 2 hours. Target is **under 24 hours from confirmed reproduction to a tested Play submission**, not a promise of Play review/approval within 24 hours. Pause rollout immediately if crash, ANR, or export gates fail.

### V2 backlog — purpose trace and promotion metric

1. **Internal playback audio capture/mixing** — tutorial completeness; promote when ≥30% of beta feedback requests system audio and capture reliability remains ≥95%.
2. **Frame-accurate editor timeline** — reduce external editor dependence; promote when EIER remains below 70% due to trimming/rearrangement limitations.
3. **Facecam** — creator explainers; promote after 1080p core-tier PSS/battery gates have passed for two releases and ≥25% of active testers request it.
4. **Captions/subtitles** — tutorial comprehension; promote when offline or on-device speech-to-text can demonstrate ≥95% word accuracy for supported languages and consent/privacy controls are reviewed.
5. **Advanced audio mixing and noise processing** — voice quality; promote when ≥20% of tester feedback identifies audio quality as a blocker.
6. **Auto-polish presets and title cards** — faster vertical publishing; promote only after core EIER ≥70% and export speed remains ≤2× source duration.
7. **Cloud sync/accounts** — deliberately deferred; no promotion without a demonstrated cross-device need, a funded secure backend, data-retention/delete design, and a full privacy/policy review.

## PRODUCTION READINESS GATE

**Current result: NOT READY.** Targets below are release gates, not achievements. Mark PASS only with retained test evidence for the release candidate.

| Gate | Numeric / binary threshold | Evidence required | Current |
|---|---|---|---|
| Android platform | targetSdk 36; compileSdk 36 | Release manifest / Gradle metadata | Implemented; CI pending |
| Cold startup | P95 ≤2.5s | 30 cold launches on 4GB device | OPEN |
| Recording memory | PSS ≤300MiB | 3×10-minute capture traces | OPEN |
| Battery | ≤5 percentage points / 10 min | Fixed 1080p30 protocol, 3 runs | OPEN |
| Export speed | ≤120s / 60s source on 4GB tier | 5 repeat exports/device | OPEN |
| Capture frame delivery | ≥27 fps average | Perfetto / SurfaceFlinger traces | OPEN |
| Crash-free sessions | ≥99.5% | ≥7-day beta cohort | OPEN |
| ANR rate | ≤0.2% | ≥7-day Play Vitals / Sentry cohort | OPEN |
| Export success | ≥95% over ≥200 exports | QA ledger / instrumented cohort | OPEN |
| EIER | ≥70% | Tester outcome survey + export ledger | OPEN |
| D1 retention | ≥25% | ≥500 open-test users | OPEN |
| D7 retention | ≥10% | ≥500 open-test users | OPEN |
| Low-storage integrity | 20/20 playable partial files | Fault-injection report | OPEN |
| Beta scenario suite | 12/12 pass; 0 P0/P1 | Signed QA matrix | OPEN |
| Touch target | every interactive target ≥48dp | Accessibility Scanner + UI audit | OPEN |
| Contrast | ≥4.5:1 normal; ≥3:1 large/non-text | Contrast audit | OPEN |
| Font scaling | 200% without clipping/hidden Stop | Physical device + Compose tests | OPEN |
| Localization | 5 languages human-reviewed; all strings resources | Translator sign-off + locale tests | OPEN |
| Play policy | privacy URL live; Data Safety/IARC/FGS forms match binary | Play Console review packet | OPEN |
| Signing | signed release AAB and verified upload key backup | CI artifact + offline recovery proof | OPEN |
| Ads | One optional rewarded test placement only; no banner/interstitial/app-open | AdMob test track + no-fill/interruption suite | OPEN |

Any OPEN numeric gate blocks production rollout. An unmeasured target is not a pass.

## DECISION LOG

- **DL-13.1:** Move to API 36 immediately; the current release window is beyond the Play deadline for Android 16 target.
- **DL-13.2:** Use JDK 17 / AGP 8.10.1 / Gradle 8.11.1 with SDK 36; avoid upgrading Kotlin/Media3 in the same change to reduce compatibility churn.
- **DL-13.3:** Keep debug, staging and release isolated by package suffix and variant BuildConfig values.
- **DL-13.4:** Accept only environment-supplied release signing material; no keystore or passwords in Git.
- **DL-13.5:** Keep Stripe/Chapa secret keys backend-only; only provider-approved public client keys may reach an Android build.
- **DL-13.6:** Use Sentry 8.64.0 with auto-init disabled and separate opt-in; no DSN means diagnostics unavailable, not silently enabled.
- **DL-14.1:** Set conservative performance budgets as thresholds pending hardware measurement; do not publish them as achieved metrics.
- **DL-14.2:** Use 256MiB as emergency free-storage reserve; stop and finalize through the existing encoder drain path.
- **DL-14.3:** Keep degradation ladder in the order 1080p→720p, 30→24fps, facecam off, auto-polish off; do not claim unimplemented dynamic FPS/facecam controls.
- **DL-14.4:** The optional rewarded placement must remain non-blocking; ads cannot block capture or standard export and no-fill must leave the standard workflow available.
- **DL-15.1:** Prioritize English, Amharic, Afaan Oromo, Somali and Tigrinya for Ethiopia-first distribution; machine drafts require fluent human review.
- **DL-15.2:** Use 48dp touch targets, WCAG AA contrast and 200% font scaling as release criteria. Keep brand red for decorative use where contrast is insufficient.
- **DL-15.3:** Do not advertise localization as complete while strings remain hard-coded.
- **DL-16.1:** Declare no ads, no accounts and no camera for the current MVP; remove unused permissions/SDKs rather than over-declaring.
- **DL-16.2:** Describe MediaProjection as user-initiated, system-consented, visibly foregrounded and locally saved; no background/boot capture.
- **DL-16.3:** No app-ads.txt until an actual AdMob publisher/account exists; never publish placeholder IDs.
- **DL-16.4:** Do not invent a privacy-policy URL, contact address, content rating or Play Data Safety attestation; all must be confirmed against the shipped binary and real publisher data.
- **DL-17.1:** Use an 8-device physical matrix spanning Android 10 through Android 17 and entry/core devices; exact OTA/build identities must be logged at test time.
- **DL-17.2:** Roll out internal→closed→open→production with 5/10/25/50/100 staged production percentages and explicit reliability/retention gates.
- **DL-17.3:** Require at least 20/20 storage failure integrity passes; storage safety is not accepted on unit tests alone.
- **DL-18.1:** Use Play Console and consented diagnostics as the monitoring sources; no unconsented analytics layer.
- **DL-18.2:** Make weekly beta review and monthly stable release the default cadence; hotfix under 24h is a submission target, not a review guarantee.
- **DL-18.3:** Rank V2 by tutorial completeness and reduced need for a separate editor; defer cloud sync until funded and independently privacy-reviewed.
