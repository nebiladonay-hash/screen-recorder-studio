# Screen Recorder Studio

Native Android screen recorder for mobile tutorial creators. The MVP captures on-device screen video and prepares a vertical 9:16 composition for export.

## Project status

The `implementation` branch contains the initial Android scaffold and the first MediaProjection/H.264 capture implementation. This is an active development branch, not a release build. The current capture path is video-only; audio capture, vertical composition/export, the local library, legal onboarding, and monetization are not complete.

## Technical baseline

- Kotlin + Jetpack Compose
- minSdk 29 (Android 10)
- compileSdk / targetSdk 35
- Java 17
- Gradle 8.11.1
- Android MediaProjection + hardware MediaCodec H.264 + MediaMuxer
- MediaStore output under Movies/Screen Recorder Studio

## Build

The GitHub Actions workflow installs Gradle 8.11.1 directly and runs:

```bash
gradle :app:assembleDebug
```

A Gradle wrapper has not yet been committed. Local builds should use Gradle 8.11.1 with JDK 17 and Android SDK platform 35.

## Privacy

Screen capture starts only after the Android system MediaProjection consent flow. Recording remains local; this project does not currently include accounts, cloud upload, analytics, or advertising SDKs.

## Important limitations

- The current capture implementation requires a compatible hardware H.264 surface encoder.
- Capture is video-only in this phase.
- No pause/resume, overlay controls, audio capture, editor, or vertical export is available yet.
- A successful CI build and real-device test are required before treating capture as stable.
