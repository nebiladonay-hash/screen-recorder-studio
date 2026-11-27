# Screen Recorder Studio — Play Console release checklist

This checklist separates local code requirements from actions that must be completed in the developer's own Play Console, AdMob account and public web hosting.

## Before uploading an AAB

- [ ] Enable public hosting for the Privacy Policy and Terms of Use. The HTML source is in `docs/privacy-policy.html` and `docs/terms-of-use.html`. The application repository is private, so these files are not public URLs by themselves.
- [ ] Add GitHub Actions repository variables `PRIVACY_POLICY_URL_RELEASE` and `TERMS_OF_USE_URL_RELEASE` with the final public HTTPS URLs. The release workflow checks that both URLs respond successfully.
- [ ] Generate an upload keystore locally. Never commit it. Keep an offline backup and protect the passwords.
- [ ] Add these GitHub Actions secrets: `ANDROID_RELEASE_KEYSTORE_BASE64`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`, `ANDROID_RELEASE_KEY_PASSWORD`.
- [ ] Set optional `SENTRY_DSN_RELEASE` only after the privacy notice and support process are ready. Crash/ANR reporting remains disabled until the user opts in.
- [ ] Trigger **Actions → Signed Play release bundle → Run workflow** with a versionCode higher than any version already uploaded and a versionName.
- [ ] Download `screen-recorder-studio-release-aab` and retain a copy of the signed AAB and upload-key backup.

## Play Console declarations

- [ ] Declare the `mediaProjection` foreground-service type for screen recording and provide the required user-facing explanation and demonstration video.
- [ ] Declare the microphone foreground-service type only for the optional microphone audio path. Explain that microphone audio is user-enabled and separately permission-gated.
- [ ] Declare the `mediaProcessing` foreground-service type for user-initiated vertical video export.
- [ ] Demonstrate that every recording begins after the Android MediaProjection consent dialog and shows a persistent foreground-service notification with Pause and Stop actions.
- [ ] Complete Data Safety using the final SDK versions and actual production configuration. State that the app itself does not upload recordings; disclose Google Mobile Ads/UMP data processing and optional consented Sentry diagnostics.
- [ ] Complete the ads declaration and content rating questionnaire. The implementation caps ad content at G and currently uses Google's test app/rewarded unit IDs only.
- [ ] Set the correct target audience. Do not declare the app as designed for children unless the product and all SDKs are configured for that audience.
- [ ] Complete the required closed test with at least 12 opted-in testers for 14 continuous days before applying for production access, if Play Console applies this requirement to the account.
- [ ] Upload the privacy policy URL and verify that it opens without a login or access restriction.
- [ ] Upload store listing assets: app icon, feature graphic, phone screenshots, title, short description, full description and support contact details.

## AdMob and app-ads.txt

- [ ] Keep the test IDs while developing. Do not publish production monetization configuration with test IDs.
- [ ] When an AdMob publisher account and production ad units exist, replace the sample test application ID and rewarded unit ID in a separately reviewed release change.
- [ ] Create `app-ads.txt` using the exact publisher ID and seller relationship supplied by the AdMob account. Do not publish Google's sample test publisher ID as a production seller record.
- [ ] Host `app-ads.txt` at the root of the developer website (for example, `https://your-domain.example/app-ads.txt`) and register that website in AdMob.
- [ ] Verify AdMob has successfully crawled the file before enabling production ads.

## Device and release validation

- [ ] Test Android 10, 13, 14, 15 and 16 on physical devices where available.
- [ ] Confirm the recording service cannot start without fresh MediaProjection approval, notification permission/channel availability, and the persistent notification.
- [ ] Test microphone denial, overlay denial, notification revocation, projection revocation, storage exhaustion, Stop from notification, Stop from overlay and app-task dismissal.
- [ ] Verify no recording continues after the persistent recording notification is unavailable.
- [ ] Test the signed AAB through Play internal testing before production rollout.
