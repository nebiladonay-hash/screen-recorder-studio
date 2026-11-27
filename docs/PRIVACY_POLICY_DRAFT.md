# Privacy Policy — Screen Recorder Studio (Draft)

**Do not publish until the bracketed developer identity and privacy contact are completed.**  
Last updated: 27 November 2026

## Developer and contact

Developer / publisher: [ENTER THE EXACT DEVELOPER NAME USED IN GOOGLE PLAY CONSOLE]  
Privacy contact: [ENTER A MONITORED EMAIL ADDRESS]  
App: Screen Recorder Studio  
Android package: com.screenrecorderstudio.app

## What the app does

Screen Recorder Studio records the device screen only after the user initiates recording and approves Android's MediaProjection system dialog for that session. The user can enable microphone audio separately and grant Android microphone permission. Recordings are saved to the device's Movies/Screen Recorder Studio media folder.

## Recordings and audio

Screen recordings and optional microphone audio are processed on the device. The app does not provide an account, cloud video upload or developer-operated recording storage service in the current version. The app does not send screen content, screenshots or microphone audio to the developer.

When the user selects Share, Android hands the selected video URI to the app or destination chosen by the user. That destination handles the video under its own terms and privacy policy.

## Permissions

- MediaProjection: used only for a screen-recording session approved in Android's system consent UI.
- Microphone / RECORD_AUDIO: optional; used only when enabled by the user and permitted by Android.
- Display over other apps: optional; used for the draggable floating recording controls.
- Notifications: used to show an active foreground recording and provide Pause / Stop actions.
- The current app does not request camera, contacts, location or SMS permissions.

## Diagnostics

The production release workflow deliberately leaves SENTRY_DSN_RELEASE unset. The production binary from that workflow therefore does not initialize Sentry or transmit crash / ANR reports. If diagnostics are enabled in a future production build, this policy and Play Data Safety declaration must be updated to list the actual event fields, SDK destination, transport and retention.

## Advertising and analytics

The current app does not include the Google Mobile Ads SDK, request advertising identifiers, or display ads. No advertising analytics are sent by the current production release workflow.

## Retention and deletion

Recordings remain in the device's shared media storage until the user deletes them from Screen Recorder Studio or another Android media app. Android removes app-private preferences and cache when the app is uninstalled. Shared MediaStore recordings remain until the user deletes them.

## Security and sharing

The app uses Android scoped media storage and does not create a developer cloud copy of recordings. The user chooses any share destination through Android's Sharesheet. The destination receives the selected file and controls its own processing and retention.

## Children

Screen Recorder Studio is a general-purpose utility and is not designed or directed to children.

## Changes and contact

Material changes to data handling will be reflected in an updated policy and updated Play Data Safety disclosures. Privacy questions: [ENTER A MONITORED EMAIL ADDRESS].
