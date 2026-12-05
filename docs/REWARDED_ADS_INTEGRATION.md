# Rewarded Ads Integration

## Current behavior

- Debug and staging builds use Google's official sample AdMob application ID and rewarded-ad unit ID.
- Release builds compile with rewarded ads disabled by default.
- Release ads can only be enabled after the real AdMob application ID and rewarded-ad unit ID are supplied and the User Messaging Platform (UMP) consent flow has been integrated and verified.
- The reward entitlement store is SDK-independent. The AdMob gateway is replaceable, so reward logic can be tested without displaying ads.
- A reward is granted only after the rewarded-ad SDK confirms `onUserEarnedReward`. Closing the ad without the reward callback leaves the feature locked.

## Build configuration

Debug/staging optionally accept:

- `ADMOB_APP_ID_DEBUG`
- `ADMOB_REWARDED_AD_UNIT_ID_DEBUG`

They default to Google's test IDs. Do not use live ad units for development or click your own production ads.

Release configuration uses:

- `ADMOB_APP_ID_RELEASE`
- `ADMOB_REWARDED_AD_UNIT_ID_RELEASE`
- Release ads are currently hard-disabled in Gradle because the UMP SDK and consent flow have not yet been implemented. A repository variable cannot override this safety gate.
- `ADMOB_ENABLE_IN_RELEASE=true` to explicitly enable release ad requests after the preceding requirements are satisfied.

The manifest placeholder is populated from the matching application ID. The release `ADMOB_ENABLED` flag also requires both real release IDs plus the UMP readiness flag; with no production configuration, reward sheets report that an ad is unavailable and the locked feature stays unavailable rather than granting a fake reward.

## Reward boundaries

Rewarded features currently wired:

- 2K and 4K capture, plus all 60 fps capture modes: one recording-session unlock after the rewarded-ad SDK confirms completion. 1080p30 and lower standard presets remain free; Auto mode remains capped at 720p. The shared capture-quality policy enforces these reward gates.
- GIF export: one export credit per completed reward.

Microphone capture, supported app/internal audio capture, live captions, facecam, screenshots, pause/resume, stop, and standard screen recording remain free. Standard vertical video and animated WebP exports also remain free.

Never gate core recording, local saving, playback, sharing, renaming, or deleting existing recordings. Watermark removal and MP3 extraction are not implemented in this build and are not advertised. Do not display placeholder controls or imply that these features are available until their actual processing flows are implemented.

## Production work still required

Before enabling release ads, integrate Google's UMP SDK and collect/refresh consent as required for each region before initializing or requesting ads. Then deliberately change the hard-coded release consent-readiness flag in `app/build.gradle.kts`, after code review and testing. Review the privacy policy, Data safety declaration, and app-ads.txt for the actual ad setup. Replace test IDs with IDs registered to this app. Do not enable release ads before those steps are complete.
