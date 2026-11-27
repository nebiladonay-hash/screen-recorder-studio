# Screen Recorder Studio — Play Console publication checklist

This checklist is for the publisher. It does not represent a Play Console submission or policy approval.

## 1. Signing and release workflow

- [ ] Confirm the upload keystore is backed up in at least two secure locations.
- [ ] Confirm these GitHub Actions repository secrets exist and are correct:
  - `ANDROID_RELEASE_KEYSTORE_BASE64`
  - `ANDROID_RELEASE_STORE_PASSWORD`
  - `ANDROID_RELEASE_KEY_ALIAS`
  - `ANDROID_RELEASE_KEY_PASSWORD`
- [ ] Never commit the keystore, decoded keystore, passwords, or signing files.
- [ ] Set GitHub repository variables:
  - `PRIVACY_POLICY_URL_RELEASE` — public HTTPS URL for `docs/privacy.html`
  - `TERMS_OF_USE_URL_RELEASE` — public HTTPS URL for `docs/terms.html`
  - `SENTRY_DSN_RELEASE` — optional; leave unset to disable remote diagnostics
- [ ] Enable GitHub Pages or another static HTTPS host and verify both policy URLs load without authentication.
- [ ] Run **Actions → Signed Play release bundle → Run workflow**.
- [ ] Supply a versionCode greater than every version previously uploaded to any Play track and a matching versionName.
- [ ] Download the `screen-recorder-studio-release-aab` artifact and retain its checksum with the release record.
- [ ] Confirm Play App Signing is enabled when uploading the first bundle.

## 2. Foreground service declaration

In Play Console, declare the `mediaProjection` foreground service use accurately. Explain that users initiate every session from the visible app, approve Android's system MediaProjection prompt for each session, and receive a persistent ongoing notification with Pause/Resume and Stop controls. Explain that the service stops when Android revokes projection or the user stops capture. Declare microphone use as optional and user-enabled, with microphone permission requested at runtime only when selected. Provide the requested reviewer demonstration video showing consent, notification visibility, controls and stopping.

Do not claim hidden, unattended or indefinite background recording.

## 3. Data Safety answers — validate against final SDK behavior

- [ ] Declare Google Mobile Ads and UMP as third-party SDKs. Verify the current Google SDK disclosure for device or other identifiers, IP/network information, ad interaction/app activity and diagnostics, including which data is collected and which is shared with Google or its ad partners.
- [ ] Declare optional Sentry diagnostics only if a production DSN is configured. The app asks for opt-in, then sends crash/ANR technical diagnostics to Sentry. It does not intentionally attach screen recordings, microphone audio, screenshots or view hierarchy.
- [ ] State that screen recordings and microphone audio are stored locally in MediaStore and are not automatically uploaded by Screen Recorder Studio.
- [ ] State that the app does not offer accounts and does not collect account/profile data.
- [ ] Confirm whether any data is encrypted in transit for every configured SDK and complete the corresponding form question accurately.
- [ ] Complete the Data Deletion questions consistently with the absence of an account service; provide the applicable contact route for third-party data requests.
- [ ] Recheck all answers whenever an SDK version, DSN, ad configuration or collection behavior changes.

Do not copy these notes into the form without verifying the current SDK disclosures and the exact release configuration.

## 4. App content and audience

- [ ] Complete the content-rating questionnaire accurately.
- [ ] Set the target audience based on the actual intended audience; do not declare the app child-directed if it is not.
- [ ] Complete the Ads declaration. This project contains Google Mobile Ads/UMP integration and an optional rewarded ad placement.
- [ ] Confirm app access instructions. No sign-in is required; describe how reviewers start a recording and grant overlay permission if they choose floating controls.
- [ ] Complete the privacy policy URL field with the public HTTPS policy page.

## 5. Permissions and sensitive APIs

- [ ] Foreground service declaration: `mediaProjection`, plus optional `microphone` use.
- [ ] Explain `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PROJECTION` as necessary to keep an explicitly user-started capture session visible and alive while recording.
- [ ] Explain `RECORD_AUDIO` and `FOREGROUND_SERVICE_MICROPHONE` as optional, used only when the user enables microphone capture.
- [ ] Explain `POST_NOTIFICATIONS` as the persistent capture status and session controls.
- [ ] Explain `SYSTEM_ALERT_WINDOW` as an optional draggable on-screen control; recording still requires Android's separate MediaProjection approval.
- [ ] Provide the MediaProjection/foreground-service demonstration video requested by Play Console.
- [ ] Confirm Android's system capture prompt appears for every new recording session and the foreground notification remains present throughout capture.

## 6. Closed testing and rollout

- [ ] Recruit at least 12 eligible closed-test participants.
- [ ] Keep the closed test active for at least 14 consecutive days, subject to the requirements shown in the account's Play Console.
- [ ] Collect and resolve crashes, ANRs, permission failures, encoder failures and export failures.
- [ ] Test at least one Android 10 device, Android 14/15 devices and an Android 16/API 36 device, including a low-memory device.
- [ ] Verify install, upgrade, notification visibility, microphone opt-in/denial, overlay grant/denial, drag-to-remove, restore from notification, pause/resume, stop, saved file playback, deletion, sharing and vertical export.
- [ ] Promote to production only after all Play Console testing requirements and the application's release gates are satisfied.

## 7. Store listing assets

- [ ] Final 512×512 PNG high-resolution app icon.
- [ ] Feature graphic at 1024×500.
- [ ] Phone screenshots showing the redesigned dashboard, Settings, recording pill, expanded controls, recording library and export flow.
- [ ] Store title, short description and full description with accurate permission explanations.
- [ ] Support contact and developer contact details.
- [ ] Public privacy policy and terms URLs.
- [ ] Complete `app-ads.txt` on the developer website root using the exact publisher/seller line provided by the AdMob account. Do not invent a publisher ID. Verify the file is publicly accessible at `https://YOUR_DOMAIN/app-ads.txt`.

## 8. Final release verification

- [ ] Verify the AAB signature and bundletool validation succeeded in GitHub Actions.
- [ ] Inspect the Play Console App Bundle Explorer for supported ABIs and generated APK splits.
- [ ] Confirm no production AdMob IDs were introduced before the release-preparation decision; this repository currently uses Google's test app and rewarded-ad IDs.
- [ ] Review the final merged manifest and Data Safety disclosure for every bundled SDK.
- [ ] Save the release artifact, checksum, commit SHA, test results and rollout decision.
