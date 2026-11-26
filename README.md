# Screen Recorder Studio

Native Android screen recorder for mobile tutorial creators. The product goal is to turn a screen capture into a publishable vertical 9:16 video without requiring a separate editor.

## Current implementation status

The `implementation` branch is an active development branch. It is not a release build and has not yet passed a verified CI build or real-device acceptance test.

Implemented in source:
- Kotlin + Jetpack Compose application scaffold.
- Android MediaProjection consent flow for each recording session.
- Foreground media-projection service with persistent notification and Stop action.
- Hardware H.264 encoding through MediaCodec and MP4 muxing through MediaMuxer.
- Capture quality selector: Auto, 720p, or 1080p; Auto and forced 1080p safely fall back to 720p on low-memory or thermally constrained devices.
- Capture startup blocks when available storage falls below 1 GB.
- Vertical export estimates space for both temporary and published copies before starting.
- Adaptive capture resolution based on device memory, thermal status, and hardware encoder alignment.
- Scoped MediaStore save under `Movies/Screen Recorder Studio`.
- Notification marker, pause/resume, and Stop actions.
- Optional draggable floating controller with pause/resume, marker, and Stop actions; enabled only after explicit Android overlay permission.
- Pause/resume controls in the recording screen with video timestamp-gap correction; this behavior still requires real-device validation.
- Locally stored active-time marker timestamps, including marker counts in the library.
- Media3 9:16 composition pipeline with a blurred/darkened cropped background and an aspect-preserving foreground layer that avoids stretching or cropping source content.
- Trim start/end selection before vertical export, with source-duration validation, muted in-dialog preview, and background export notification.
- Marker-triggered eased center zoom during vertical export; marker times are adjusted to the selected trim range.
- Dedicated vertical export service with progress/cancel broadcasts; Android 15+ uses the mediaProcessing foreground-service type and a persistent progress notification.
- 1080x1920 export on stronger devices and 720x1280 export on low-memory or thermally constrained devices.
- Local library with open, share, delete confirmation, duration, and marker-count actions.
- Cleanup of abandoned pending recordings older than 24 hours.
- First-run recording responsibility notice and in-app development-build privacy/terms summary.
- Recording state synchronization between the service and activity.
- GitHub Actions workflow that assembles a debug APK, runs Android lint, and uploads it as a workflow artifact.
- JVM tests for pause timeline, capture quality policy, capture/export storage gates, trim range validation, marker zoom, and vertical composition fit.

Implemented in source (not yet build/device verified):
- Optional microphone capture using Android MediaRecorder, mixed into the final MP4 container with the screen video.

Not implemented yet:
- Internal playback audio capture and mixing.

- A full editor timeline with frame-accurate scrubbing and richer clip controls.
- Durable resumption of an export after the OS kills the process; interrupted exports must be restarted.
- AdMob, UMP consent, and production app-ads.txt.
- Full hosted privacy policy, developer contact details, and jurisdiction-specific legal review.

## Technical baseline

- Kotlin + Jetpack Compose
- minSdk 29 (Android 10)
- compileSdk / targetSdk 35
- Java 17
- Gradle 8.11.1
- MediaProjection + hardware MediaCodec H.264 + MediaMuxer
- Media3 Transformer 1.5.1
- MediaStore scoped output

## Build

GitHub Actions installs Gradle 8.11.1 and Android SDK 35, then runs:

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
- Real-device capture and pause/resume tests across the supported Android/device matrix.
- Real-device microphone synchronization, pause/resume, and recording tests.
- Internal playback audio capture/mixing, if included in the release feature set.
- Verified 9:16 export quality, synchronization, and failure recovery.
- Verified projection termination and cleanup behavior.
- Completed privacy, Data Safety, foreground-service, and advertising policy reviews.
- A hosted privacy policy and developer contact.
