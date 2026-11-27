# Screen Recorder Studio

Native Android screen recorder built with Kotlin and Jetpack Compose.

## Current product behavior

- Home dashboard with a compact Record Screen action, microphone and resolution quick settings, and a local recent-recordings list.
- Android MediaProjection consent is required for every new recording session.
- Recording is encoded locally as MP4 and saved through MediaStore under Movies/Screen Recorder Studio.
- A foreground recording service owns the capture session and displays an ongoing notification with Pause/Resume and Stop controls.
- Optional microphone capture is user-enabled and requires Android RECORD_AUDIO permission.
- Floating Controls is enabled by default on a fresh install. The first launch shows a short disclosure and opens Android's Display over other apps settings only after the user selects Enable floating button. Once granted, the idle floating record button appears automatically whenever the app opens. The Settings switch remains available to turn it off or on.
- The floating pill can be dragged; dismissing it removes only the overlay, not an active recording. During recording, the notification offers a Show controls action.
- Recording list supports open, share, delete, trim and vertical 9:16 export.
- No account system, no developer-operated recording upload, no AdMob SDK, and no active advertising units in the current release source.
- Sentry is a dependency for optional, consent-gated development diagnostics. The signed Play release workflow deliberately builds with an empty SENTRY_DSN_RELEASE, so Sentry does not transmit diagnostics in that production bundle.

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

To download the installable test APK:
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

It also requires valid public HTTPS repository variables:
- `PRIVACY_POLICY_URL_RELEASE`
- `TERMS_OF_USE_URL_RELEASE`

Dispatch the workflow from Actions → Signed Play release bundle → Run workflow. Enter a versionCode higher than the last version uploaded to Play Console, and the corresponding versionName. The first upload may use versionCode 1 only if no version has previously been uploaded for this package.

The upload keystore must remain outside Git. Google Play App Signing must be enabled in Play Console; the upload key used by GitHub Actions must remain separate from Google's app-signing key. The GitHub workflow cannot verify the Play Console enrollment state.

## Privacy and publication gates

- The current binary is ad-free. In Play Console, declare **No** under Ads for this binary.
- No AdMob SDK or ad unit is integrated. Do not publish the app-ads.txt template with its placeholder publisher ID.
- `docs/PRIVACY_POLICY.md` and `docs/TERMS_OF_USE.md` are drafts in this private repository, not public policy URLs. Publish them at public HTTPS addresses before running the signed release workflow.
- Complete the MediaProjection, microphone and mediaProcessing foreground-service declarations in Play Console and provide demonstration video links.
- Complete the Data Safety and IARC forms against the exact release binary.
- If the Play developer account is a personal account created after 13 November 2023, complete the required closed test with at least 12 opted-in testers for 14 continuous days before applying for production access.
- Complete real-device tests for screen capture, pause/resume, microphone synchronization, floating overlay, notification controls, storage exhaustion and vertical export before production rollout.

## Known product limitations

- Internal playback audio capture is not implemented.
- The 1440p rewarded-export incentive is not implemented; the app currently supports Auto, 720p and 1080p capture/export.
- AdMob and UMP consent are not integrated. This build is not monetized.
- Real-device acceptance testing and legal review remain required.
