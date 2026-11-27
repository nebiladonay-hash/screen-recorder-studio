# Screen Recorder Studio

Native Android screen recorder for tutorial creators, built with Kotlin and Jetpack Compose.

## Current product behavior

- Compact dashboard with Record Screen, Microphone and Resolution controls, plus a local Recent recordings list.
- Screen capture starts only after the user requests it and approves Android's MediaProjection system dialog for that session.
- Recordings are encoded locally as MP4 and saved through MediaStore under Movies/Screen Recorder Studio.
- A foreground capture service owns the recording session and displays an ongoing notification with Pause/Resume and Stop controls.
- Android 13+ notification permission is required before capture starts so the ongoing recording notification can be shown. If permission is denied, the app does not start a recording session.
- Optional microphone audio is user-enabled and requires Android RECORD_AUDIO permission.
- Floating Controls is enabled by default on a fresh install. A short in-app disclosure precedes the Android Display over other apps special-access setting. Once access is granted, the idle floating record button appears automatically when Screen Recorder Studio opens. The Settings switch remains available to disable or re-enable it.
- The idle button starts the in-app recording flow; Android still requests MediaProjection approval for each session.
- The active recording pill has a live timer, Pause/Resume, Stop, Microphone and Marker controls. Dragging it to the bottom remove target hides only the overlay; it does not stop capture. The active recording notification offers Show controls to restore it.
- The local library supports open, share, delete, trim and vertical 9:16 export.
- No user accounts, developer-operated recording upload, Google Mobile Ads SDK, or active ad units are present in the current release source.
- Sentry is a dependency for optional, consent-gated development diagnostics. The signed Play release workflow deliberately builds with an empty SENTRY_DSN_RELEASE, so Sentry does not transmit diagnostics in that production bundle.
- Internal playback audio capture is not implemented.
- 1440p export is not implemented. The app's current capture presets are Auto, 720p and 1080p.

## Android baseline

- applicationId: com.screenrecorderstudio.app
- minSdk: 29 (Android 10)
- compileSdk / targetSdk: 36 / 36 (Android 16)
- Java: 17
- Gradle: 8.11.1
- MediaProjection + MediaCodec H.264 + MediaMuxer
- Media3 Transformer 1.5.1
- Scoped MediaStore output

## CI build

The `implementation` branch runs `.github/workflows/android.yml`. It assembles debug and staging APKs, builds and validates a debug AAB, assembles a minified release APK for R8 validation, runs JVM unit tests and Android lint, then uploads the verified debug APK and debug AAB as separate artifacts.

To download the installable debug APK:
1. Open the repository's Actions tab.
2. Open the latest successful **Android build** run for the `implementation` branch.
3. Under Artifacts, download `screen-recorder-studio-debug`.
4. Extract the ZIP and install `app-debug.apk`.

The debug AAB artifact is for packaging/ABI validation only. It is not the signed production bundle and must not be uploaded to a production track.

## Signed Play release

The manual workflow is `.github/workflows/release.yml`. It produces `app-release.aab` only when the following GitHub Actions secrets exist:

- `ANDROID_RELEASE_KEYSTORE_BASE64`
- `ANDROID_RELEASE_STORE_PASSWORD`
- `ANDROID_RELEASE_KEY_ALIAS`
- `ANDROID_RELEASE_KEY_PASSWORD`

It also requires public HTTPS repository variables:

- `PRIVACY_POLICY_URL_RELEASE`
- `TERMS_OF_USE_URL_RELEASE`

Dispatch the workflow from Actions → Signed Play release bundle → Run workflow. Enter a versionCode higher than the highest version already uploaded to Play Console, and the corresponding versionName. The first upload may use versionCode 1 only if no version has previously been uploaded for this package.

The upload keystore must remain outside Git. Google Play App Signing must be enabled in Play Console; the upload key used by GitHub Actions must remain separate from Google's app-signing key. The GitHub workflow cannot verify the Play Console enrollment state.

## Publication blockers

- The repository is private. `docs/PRIVACY_POLICY.md` and `docs/TERMS_OF_USE.md` are not public URLs. Publish both at public HTTPS addresses and configure the release workflow variables before creating a signed release AAB.
- Complete Play Console foreground-service declarations for mediaProjection, microphone and mediaProcessing, with reviewer demonstration video links.
- Complete Data Safety, Ads, target-audience and IARC declarations against the exact signed release binary.
- The current release is ad-free and not monetized. Play Console Ads declaration must be **No** for this binary. Do not publish `docs/app-ads.txt.template` with its placeholder publisher ID.
- Configure the four upload-key secrets, enroll in Play App Signing and verify the upload-key / app-signing-key separation.
- If the personal developer account was created after 13 November 2023, complete the closed-test requirement of at least 12 testers continuously opted in for at least 14 days before applying for production access.
- Complete real-device testing for capture, pause/resume, microphone synchronization, automatic idle bubble, drag-to-remove, notification controls, low storage, and vertical export.

See `docs/PLAY_CONSOLE_SUBMISSION_PACK.md` for the nine-block declarations, reviewer copy, store listing, screenshot plan and final submission gate.
