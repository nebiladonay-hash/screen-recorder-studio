# Privacy Policy — Screen Recorder Studio

**Last updated: 1 December 2026**

**Developer:** Screen Recorder Studio (independent developer)  
**Privacy contact:** nebiladonay@gmail.com  
**Application:** Screen Recorder Studio  
**Android package:** `com.screenrecorderstudio.app`

## What the app does

Screen Recorder Studio provides user-initiated screen recording, screenshots, local video editing and export, optional face-camera overlay, optional live captions, and optional live streaming. Screen recording begins only after the user approves Android's MediaProjection consent dialog for that session.

## Information stored on your device

The app can create screen recordings, screenshots, exported videos, GIFs, animated WebP files and editing metadata. Recordings and exports are saved to Android shared media storage. App preferences and editing metadata may be stored in app-private storage. Ordinary recording and editing files are processed on the device and are not uploaded to a developer-operated server.

You can delete recordings and screenshots using the app's library or another Android media/file-management app. Uninstalling the app removes app-private data, but media saved in shared storage may remain until you delete it.

## Permissions and capture features

- **Screen capture:** Android's screen-capture consent is requested when you start a capture. The selected screen content is processed to create the recording or screenshot you requested.
- **Microphone:** If you enable microphone recording, audio is captured for the recording you start and mixed into its local output. Microphone access is optional.
- **Camera:** If you enable the face-camera overlay, camera video is used in the capture or stream you initiate.
- **Live captions:** If you enable live captions, the app uses Android's `SpeechRecognizer` service to turn speech into text shown in the floating caption overlay. The app requests offline recognition, but Android's recognition provider may ignore that preference. Depending on the device, selected provider and settings, speech may be processed on-device or sent to the provider's service. The app does not send caption audio or recognized text to a developer-operated server. The Android speech-recognition provider may handle audio and transcripts under its own privacy policy and retention rules.
- **Display over other apps:** This permission supports the floating recording controls and optional overlays. It is not used to collect information about other apps.
- **Notifications and foreground services:** These support visible recording, streaming, captions and capture controls while the app is in use.
- **Network access:** Network access is used when the user starts a live stream, by optional third-party SDK features in applicable builds, and by Sentry only when diagnostics are configured and the user opts in.

## Live streaming

If you choose to start a live stream, the app sends the screen and any audio or camera feed you enabled to the RTMP/RTMPS server address you provide. The receiving streaming provider may process, store, publish or otherwise use that stream under its own terms and privacy policy. You are responsible for choosing a destination you trust and checking whether it uses an encrypted connection (RTMPS). Live-stream content is not sent to the app developer by the app's ordinary recording-storage feature.

## Optional crash and ANR diagnostics

Crash and ANR diagnostics are off by default. If a Sentry DSN is configured in the build and you enable "Share crash reports" in the app, the app uses Sentry to transmit limited technical diagnostic events so failures can be investigated. The app configures reporting to omit default personal information, screenshots, view hierarchies, request details, breadcrumbs, tags, extras and event context. Technical event metadata, such as app version, operating-system or device information, timestamps and sanitized crash details, may still be processed by Sentry.

You can turn diagnostics off in the app. Turning it off stops future reporting from the app; it does not necessarily erase diagnostic events already received by Sentry. See [Sentry's Privacy Policy](https://sentry.io/privacy/).

## Advertising and test builds

The current production release configuration disables advertising and rewarded-ad requests. Debug and staging builds may use Google's official test ad identifiers for development and testing; these builds are not the production advertising configuration. If advertising is enabled in a future release, this policy and the Google Play Data Safety declaration will be updated before that release.

## Service providers and sharing

- **Android speech-recognition provider:** receives speech input when you enable live captions. The app requests offline recognition, but the provider may ignore that preference and may use on-device or network processing depending on the device and service configuration.
- **Your selected streaming provider:** receives the live audio/video stream when you deliberately start streaming to the destination you configured.
- **Sentry:** may receive optional crash and ANR diagnostics only when the build has a Sentry endpoint configured and you enable diagnostics.
- **Google:** debug and staging builds may use Google Mobile Ads test inventory; the current production configuration keeps ad functionality disabled.

These providers may process information under their own privacy policies and terms. The app developer does not control their independent practices. The app does not sell your personal information.

## Security and retention

Saved recordings and screenshots remain in device storage unless you choose to share or stream content elsewhere. App-private settings and metadata are retained on the device until removed by the app or Android uninstall process. Diagnostic information, when enabled, is handled by Sentry under the applicable service configuration and retention terms. Speech-recognition and streaming providers apply their own retention rules.

The app disables cleartext network traffic in its Android configuration. A user-configured RTMP destination may not encrypt a stream; use RTMPS when available. No method of electronic storage or transmission is completely risk-free.

## Your choices and controls

- Choose whether to grant screen-capture, microphone, camera, notification and overlay permissions.
- Enable or disable live captions at any time.
- Keep optional diagnostics off, or disable them at any time in the app.
- Delete recordings and screenshots from the app library or Android media storage.
- Do not start a live stream unless you intend to transmit the selected content to the configured destination.
- Use Android settings to review or revoke app permissions and to review the speech-recognition service available on your device.

## Children's privacy

Screen Recorder Studio is a general-purpose utility and is not designed specifically for children. The app developer does not knowingly request personal information directly from children. If you believe information was sent through an optional third-party feature by a child, contact us so we can review the request.

## Changes to this policy

This policy may be updated when app features, SDKs or data practices change. The revised policy will be published at the same public address with an updated "Last updated" date. Material changes will be reflected in the app or its store listing where appropriate.

## Contact

For privacy questions, access or deletion requests relating to information processed through optional diagnostics, or concerns about this policy, contact:

**Screen Recorder Studio — Privacy**  
[nebiladonay@gmail.com](mailto:nebiladonay@gmail.com)
