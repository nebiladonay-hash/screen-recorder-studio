# Screen Recorder Studio

Native Android screen recorder for mobile tutorial creators. The product goal is to turn a screen capture into a publishable vertical 9:16 video without requiring a separate editor.

## Current implementation status

The `implementation` branch is an active development branch. It is not a release build and has not yet passed a verified CI build or real-device acceptance test.

Implemented in source:
- Kotlin + Jetpack Compose application scaffold.
- Android MediaProjection consent flow for each recording session.
- Foreground media-projection service with persistent notification and Stop action.
- Hardware H.264 encoding through MediaCodec and MP4 muxing through MediaMuxer.
- Scoped MediaStore save under `Movies/Screen Recorder Studio`.
- Persistent notification marker, pause/resume, and Stop actions with locally stored active-time marker timestamps.
- Pause/resume controls in the recording screen with video timestamp-gap correction.
- Local library with open, share, delete-confirmation, duration, and marker-count actions.
- Cleanup of abandoned pending recordings older than 24 hours.
- First-run recording responsibility notice and in-app privacy/terms summary.
- Recording state synchronization between the service and activity.
- Local recording library with open-in-player action.
- First-run recording responsibility notice.
- In-app development-build privacy summary and terms screen.
- GitHub Actions build workflow.

Not implemented yet:
- Microphone and internal playback capture/mixing.
- Floating draggable recording controls and overlay permission flow.
- Pause/resume timing correction still requires real-device validation.
- Automatic 9:16 blurred-background composition through Media3 Transformer (implementation committed; export still needs build/device validation).
- Trim, marker-driven zoom, editor, and Media3 export.
- Delete/share workflows and storage cleanup.
- AdMob, UMP consent, and production app-ads.txt.
- Full hosted privacy policy, contact details, and jurisdiction-specific legal review.

## Technical baseline

- Kotlin + Jetpack Compose
- minSdk 29 (Android 10)
- compileSdk / targetSdk 35
- Java 17
- Gradle 8.11.1
- Android MediaProjection + hardware MediaCodec H.264 + MediaMuxer
- MediaStore scoped output

## Build

GitHub Actions installs Gradle 8.11.1 and runs:

```bash
gradle :app:assembleDebug
```

The repository currently does not contain the Gradle wrapper JAR/scripts. Use Gradle 8.11.1 with JDK 17 and Android SDK platform 35 for a local build until the wrapper is added.

## Privacy and capture boundaries

Capture begins only after Android's MediaProjection system consent. The service displays an ongoing recording notification. Secure surfaces and protected content are not bypassed. This build does not include accounts, cloud upload, analytics, or advertising SDKs.

The first-run notice is an acknowledgement of user responsibility, not consent on behalf of other people. Obtain all consent required by applicable law before recording.

## Release gate

Do not distribute as production until the project has:
- Successful clean CI and reproducible local builds.
- Real-device capture tests across the supported Android/device matrix.
- Audio capture, vertical composition, export, and library management.
- Verified projection termination and cleanup behavior.
- Completed privacy, Data Safety, foreground-service, and advertising policy reviews.
- A hosted privacy policy and developer contact.
