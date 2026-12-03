# Screen Recorder Studio — Final Release Closure Checklist

**Last audited:** 3 December 2026  
**Authoritative branch:** `implementation`  
**Package:** `com.screenrecorderstudio.app`  
**Minimum Android:** API 29 (Android 10)  
**Target/compile SDK:** API 36 (Android 16)

This is the current release checklist. Do not use the older publication notes as a source of truth; they contain stale references to vertical export, missing camera support, and UMP being integrated.

## 1. Current repository state

| Area | Current state | Next action |
|---|---|---|
| Full-display MediaProjection capture | Existing implementation; previously built successfully | Verify actual output on device at each preset |
| Floating controls motion | PR #4 merged; overshoot/bouncy motion reduced and docking policy tests added | Device acceptance test for tap, drag, snap, dim panel and app lifecycle |
| Facecam shape popup and pinch resize | PR #9 open; includes PR #8 idle-menu synchronization | Wait for CI, merge only after green, then test on Galaxy A31 |
| Capture quality / 2K / no silent fallback | PR #6 open; 2K tier and strict encoder policy added | Wait for latest CI and test output metadata on device |
| MP4 export / GIF / no-fill fallback | PR #5 open; real MP4 export flow and quality picker added | Wait for latest CI; verify gallery output and ad/no-fill paths |
| Production ads | Disabled in release until UMP consent and real AdMob IDs are configured | Create/finish AdMob setup before monetized release |
| Release App Bundle | Manual signed AAB workflow exists; no final release AAB run recorded | Dispatch after merged code, using an unused Play versionCode |
| Play Console declarations | Not submitted from this repository | Complete manually against the exact signed AAB |
| Play store assets | Adaptive launcher vector exists; 512×512 store PNG and listing media still needed | Prepare icon, feature graphic and genuine screenshots |
| Physical-device testing | Not verified by CI | Run the Galaxy A31 checklist below |

Relevant pull requests:
- PR #5 — [Rewarded MP4 export with quality presets](https://github.com/nebiladonay-hash/screen-recorder-studio/pull/5)
- PR #6 — [Strict recording quality / encoder capability](https://github.com/nebiladonay-hash/screen-recorder-studio/pull/6)
- PR #9 — [Resizable facecam and shape picker](https://github.com/nebiladonay-hash/screen-recorder-studio/pull/9)

PR #9 includes the idle facecam state and recording-only drawing guard from PR #8. Once #9 merges, close #8 without merging it separately.

## 2. User-facing feature contract

The release UI should expose these recording/export options only:
- Screen recording at Auto, 480p, 720p, 1080p, 2K and 4K where device capability permits.
- Microphone and internal/app audio controls.
- Facecam shape: Circle or 4:3 Rectangle. The facecam toolbar icon stays visible while its two-choice popup is open.
- Facecam direct pinch resize and one-finger reposition. No X/close/settings buttons on the camera preview itself. Size is persisted.
- Brush and eraser while recording; drawing must not attach while idle.
- MP4 export with original aspect ratio and 720p, 1080p, 2K and 4K choices. The original recording remains unchanged.
- GIF as the only animated export choice. No user-facing vertical/Shorts/crop or animated-WebP export option.
- Exported MP4 copies use a separate `ScreenExport_` name/folder and must not appear as duplicate original recordings in the app's Recent list.

Quality rules:
- 720p < 1080p < 2K < 4K by output dimensions and automatic bitrate.
- An explicit preset must never silently turn into a different preset. Low memory, thermal limits or encoder rejection must return a clear reason.
- 2K/4K may upscale from a lower-resolution screen; additional output pixels do not recreate detail absent from the source.
- 4K is gated by the existing device-memory rule (8 GB minimum) and thermal/encoder checks. 1080p60 and 4K remain rewarded premium capture tiers.
- 1080p30 and 2K are not shown as ad-locked.
- When production ads are disabled, MP4/GIF exports remain usable without an ad. When rewarded ads are configured, the quick reward gate applies; if a reward ad has no fill, export offers an explicit continue-without-ad fallback. Premium capture quality remains locked without a successful reward.

## 3. Foreground-service and permissions declaration

The manifest declares **five** foreground-service types. Play Console needs a declaration and suitable demonstration for each type actually used:

| FGS type | App function | User-visible reason |
|---|---|---|
| `mediaProjection` | Screen capture, screenshot capture and live stream capture | Captures the display only after explicit user action and Android's fresh MediaProjection consent |
| `microphone` | Microphone audio during recording/live stream and live speech captions | User turns on microphone/captions; ongoing notification remains visible |
| `camera` | Facecam overlay | User enables facecam and grants Camera plus Display over other apps |
| `mediaProcessing` | MP4/GIF export | User explicitly starts an export; foreground progress/stop/error handling remains visible |
| `specialUse` | Persistent floating screen-recording controls | User enables the floating controls so record/screenshot/brush actions remain available over other apps |

Manifest verification must include:
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_MEDIA_PROJECTION`
- `FOREGROUND_SERVICE_MICROPHONE`
- `FOREGROUND_SERVICE_CAMERA`
- `FOREGROUND_SERVICE_MEDIA_PROCESSING`
- `FOREGROUND_SERVICE_SPECIAL_USE`
- `CAMERA`, `RECORD_AUDIO`, `SYSTEM_ALERT_WINDOW`, and notification permissions where applicable
- A `specialUse` service declaration with `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE` describing the user-enabled floating screen-recording controls.

The CI manifest guards were extended to check camera and special-use declarations. Final AAB validation is still required. Play Console can reject a special-use declaration if its explanation does not satisfy the current use-case policy; the user-enabled overlay is not automatically approved merely because the manifest is correct.

Record a demonstration video showing each foreground-service use case in the actual submission build. For the special-use type, show the in-app explanation, the overlay permission grant, the bubble returning automatically, and how the user hides/disables it.

## 4. Data Safety — source-based draft, not yet submitted

**Do not submit a blanket “no data collected/shared” response without reviewing the final signed AAB and the service providers below.** Local media files are not the same as data transmitted to a developer server.

Current repository evidence:
- No user account or sign-in flow is part of the app.
- Ordinary screen recordings, screenshots, MP4 exports and GIFs are saved in Android media storage; the app's normal local recording flow does not upload them to a developer-operated storage server.
- If a user explicitly starts an RTMP/RTMPS live stream, the selected screen and enabled microphone/internal audio/facecam feeds are sent to the destination URL the user configured.
- Live captions use Android's `SpeechRecognizer` service with an offline preference. Offline preference is not a guarantee that every device/provider processes recognition only on-device; verify the selected provider and declare any audio sharing that occurs.
- Optional crash/diagnostic reporting is gated by the user's diagnostics setting and requires a configured release Sentry DSN. Check whether `SENTRY_DSN_RELEASE` is set in repository Actions variables before answering.
- The Play Integrity enrollment class is present in the source tree, but the release workflow does not configure a security-backend URL and no call site was found in the current app flow. Do not declare this as active collection unless it is enabled in the final build.
- Production AdMob functionality is currently disabled: `releaseUmpConsentReady=false`, release ad enablement is false, and the release workflow checks that the merged AAB does not contain Mobile Ads auto-initialization, an AdMob application ID, Advertising ID permission or Android ad-services permissions. Debug/staging builds may use Google's sample test IDs. Re-check the exact signed AAB before submitting.

Data Safety review items:
1. Confirm whether the live-caption provider sends voice/audio off-device on the devices supported by the app. The current `EXTRA_PREFER_OFFLINE` setting is only a preference.
2. Classify user-directed RTMP/RTMPS transfer correctly under the current Play definitions; the recipient is the user-configured streaming provider.
3. Check the release Sentry DSN and diagnostics default; declare crash/diagnostic data only as it is actually enabled and transmitted.
4. Confirm the final release AAB contains no active advertising request path. If AdMob is enabled later, update this form, the privacy policy, the Ads declaration and app-ads.txt before that release.
5. Do not mark screen recordings as developer-collected merely because the app records them locally.

The public policy pages are deployed at:
- Privacy: https://screen-recorder-studio-privacy.pages.dev/
- Terms: https://screen-recorder-studio-privacy.pages.dev/terms.html

Update their “last updated” date when the final privacy text is revised.

## 5. Ads / rewarded unlocks

Current release configuration:
- Release rewarded ads are deliberately off until UMP consent and real publisher/ad-unit configuration are complete.
- Debug/staging may use Google's official test IDs only.
- There are no banner, interstitial or app-open ad placements.
- MP4/GIF export remains available without ads in builds where production ads are disabled. When ads are configured, the reward gate is shown; a no-fill state offers an explicit continue-without-ad fallback.
- 1080p60 and 4K capture remain premium reward unlocks; a no-fill state does not grant those capture tiers.

Manual AdMob work before monetization:
1. Create/finish the AdMob account and register the Play app/package.
2. Create the real AdMob App ID and rewarded-ad unit ID.
3. Configure a UMP consent message and verify consent / privacy-options behavior in supported regions.
4. Provide the IDs through private GitHub Actions secrets/variables; do not commit IDs or secrets into source.
5. Enable release advertising only after the UMP readiness flag and AAB validation are updated.
6. Replace the placeholder publisher ID in `app-ads.txt` with the real AdMob publisher ID and deploy it at the developer website root. Do not publish the `pub-XXXXXXXXXXXXXXXX` placeholder.
7. Re-audit Data Safety, privacy policy, Play Ads declaration and the actual signed AAB.

No additional plugin can create an AdMob publisher ID or accept its terms for the developer; this requires the user's AdMob account.

## 6. Release build and signing

The repository contains a manual signed release workflow at `.github/workflows/release.yml`. It requires a Play versionCode and versionName, validates release signing material, builds `:app:bundleRelease`, checks the AAB manifest and uploads the signed AAB artifact.

Still required:
- Run the release workflow after PRs #5, #6 and #9 are merged and the integrated implementation CI is green.
- Use a versionCode greater than any version previously uploaded to Play Console. The workflow's fallback values are not proof of the Console's latest version.
- Download the **release AAB**, not the debug AAB or debug APK.
- Verify the AAB signature and upload it to Play Console internal/closed testing as appropriate.
- The minified release APK CI check is not a substitute for a signed release AAB run.

## 7. Store listing assets and declarations

Still required:
- 512×512 PNG store listing icon. Current Android adaptive/vector launcher resources are not the same as the Play Store 512×512 asset.
- Feature graphic 1024×500.
- At least two genuine phone screenshots (preferably the actual Galaxy A31 build) showing the home/recording controls, facecam options and recording library. Do not use screenshots of features not in the final build.
- Accurate app title, short/full description, category, contact email and developer website.
- Complete App content: Content rating (IARC), Target audience, Ads declaration (expected “No” only for the current ads-disabled production AAB), App access (no account/login if still true), and Data Safety.
- Complete the Foreground service declaration for all five types and provide the required demonstration video(s).
- Check the app's target SDK and 64-bit ABIs in the final AAB. Current source targets API 36 and includes 64-bit `arm64-v8a` and `x86_64`.

Store description must not promise vertical/Shorts export or animated WebP, because those are not user-facing export choices. Describe 4K/2K as device-dependent and explain that upscaling cannot restore source detail.

## 8. Physical-device acceptance — required before “finished”

Run on the Galaxy A31 and record pass/fail evidence:

### Floating controls
- Grant overlay permission once; bubble appears automatically without another manual enable.
- Bubble remains visible over the app and after closing the app; the persistent notification remains.
- Tap does not move it; drag works without long-press; no jump, flicker, clipping or rectangular dim scrim.
- When released in the middle, it docks to the nearest edge, shrinks smoothly and stays inside safe bounds.
- Expanded controls close/compress smoothly; drag-to-remove works only by dragging to the removal target.
- Permission return, app resume, rotation and service restart restore the correct state.

### Facecam
- Icon remains in the recording toolbar while the popup is open; popup contains only Circle and Rectangle.
- Selecting a shape starts facecam if off and reconfigures if on.
- Circle is circular; Rectangle is 4:3; camera feed fills the frame without stretching, black bars or tiny corner preview.
- Pinch outward/inward resizes, one-finger drag repositions, size persists after restart, and the overlay has no X or extra controls.
- Facecam stops when recording stops; camera errors are visible and do not leave a hidden camera service running.

### Capture, audio and drawing
- Capture the entire display, including another app and system surfaces that permit capture; verify no app-window crop or unwanted bars.
- Verify actual encoded dimensions and bitrate for 720p, 1080p, 2K and any device-supported 4K; verify unsupported tiers fail clearly rather than downgrade.
- Verify internal audio and microphone mixing, microphone mute from app/overlay/notification, app-audio mute, pause/resume and stop.
- Brush and eraser work only during recording, are visible in the capture and detach on stop/error.
- Verify persistent notification, fresh MediaProjection consent each session, screen-off behavior, storage-low handling, orientation restoration and touch-indicator restoration.

### Export and library
- MP4 export opens the quality picker, preserves source aspect ratio and original recording, and saves to Gallery under the selected location's Exports folder.
- Exported MP4 copy does not appear as a duplicate original in the app's Recent recordings.
- GIF is the only animated export option; ad reward/no-fill/no-ad paths behave as described above.
- Verify low-storage and export failure handling; no overlay dialog conflict or incomplete file published as complete.

### UI
- White/light mode is the first-run default; dark mode remains consistent.
- Verify navigation, recent recordings/See All, export action, custom resolution selector and premium/reward sheet.
- Premium presentation uses the app's coral/charcoal identity, subtle motion and no emoji decoration or unrelated gradients.

CI compilation/lint cannot prove any of the above runtime behavior. Also run a current Android 14/15/16 pre-launch report because the Galaxy A31's Android 12 does not exercise all target-SDK foreground-service restrictions.

## 9. Manual tasks still owned by the developer

1. Confirm the Play Console account type and creation date; for personal accounts created after 13 November 2023, the production-access rule requires at least 12 opted-in testers continuously for 14 days. The console itself must confirm completion.
2. Create AdMob and UMP configuration only if production rewarded ads are required for launch.
3. Record real foreground-service demonstration videos.
4. Capture genuine store screenshots and feature graphic from the final installed build.
5. Complete Data Safety and App content forms in Play Console using the exact signed AAB.
6. Run the final signed release AAB workflow and upload it to Play Console.
7. Run the Galaxy A31 acceptance checklist and report any failed case with a screenshot or short screen recording.

## 10. Exit criteria

The project is ready for Play submission only when:
- PRs #5, #6 and #9 are merged after green CI.
- Integrated `implementation` CI is green.
- The signed release AAB workflow succeeds and its merged manifest passes verification.
- All device acceptance cases above are marked PASS or explicitly deferred with a documented reason.
- Play Console declarations, Data Safety, store listing assets and testing gates are completed.
- The release binary and the public privacy/terms pages describe the same enabled features and data flows.
