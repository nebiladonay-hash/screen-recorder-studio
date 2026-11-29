# Screen Recorder Studio — Security Hardening

## Implemented security baseline

### Android client
- Release R8 minification, repackaging and resource shrinking are enabled.
- Android backup is disabled and cleartext HTTP is prohibited.
- The first-party security backend transport uses OkHttp certificate pinning. It refuses backend requests unless a primary and backup SPKI SHA-256 pin are configured for the backend hostname.
- A unique 32-byte HMAC key is imported into Android Keystore per installation. No shared HMAC secret is embedded in the APK.
- Standard Play Integrity enrollment runs automatically on the first protected backend operation when project number, HTTPS backend URL and certificate pins are configured.
- Protected backend requests are signed over the exact HTTP method, path, timestamp, random nonce and body hash.
- A 401 caused by expired or missing server enrollment triggers one re-attestation and key renewal attempt.
- Local screen recording remains available independently of backend enrollment.

### Play Integrity verification
The Android app requests a one-use server challenge, binds package name, installation ID and challenge into a SHA-256 request hash, and requests a Standard Integrity token. The server decodes the token using Google's decodeIntegrityToken API and checks the exact request package and hash, token freshness, PLAY_RECOGNIZED, expected package name, the URL-safe Base64 SHA-256 digest of the Play App Signing certificate, MEETS_DEVICE_INTEGRITY and LICENSED.

Google requires the server to compare requestDetails with the originating request and decode the token on the server. See Google's Standard Integrity request guide: https://developer.android.com/google/play/integrity/standard and verdict reference: https://developer.android.com/google/play/integrity/verdicts.

### Device enrollment and HMAC
After successful server-side verification, the backend creates a random 32-byte key for the installation and returns it over pinned HTTPS. Android imports it into the Android Keystore alias screen_recorder_device_hmac_v1.

The server verifies signatures with a constant-time comparison, permits five minutes of clock skew, atomically consumes the nonce in Redis, and applies a per-device rate limit. Device HMAC keys are encrypted using AES-256-GCM before being stored in Redis. Production refuses to start without TLS-enabled Redis and a separate 32-byte encryption secret.

HMAC is not user authentication. The current app has no account-login system. Play Integrity attests the app/device installation; future account-owned operations must additionally authenticate the account and enforce user-level authorization on the server.

### Backend proxy
The Node.js service accepts only configured operation identifiers and maps them to fixed upstream HTTPS paths. It never accepts an arbitrary upstream URL from the client. Provider API keys remain in backend environment secrets and are attached server-side.

Challenge records, device keys, replay nonces and rate counters use Redis in production. An in-memory fallback exists only for local development; production startup fails closed without Redis.

## Required Google Play and Google Cloud configuration
These steps require access to the actual Play Console and Cloud project; they cannot be completed by repository code alone.

1. Create or select a Google Cloud project and enable the Play Integrity API.
2. Link that Cloud project to Screen Recorder Studio in Play Console under Play Integrity settings.
3. Create a backend service identity with permission to call Google's Play Integrity decode API. Prefer an attached workload identity; never put service-account credentials in Git.
4. Configure backend environment using backend/security-proxy/.env.example:
   - PLAY_INTEGRITY_PACKAGE_NAME=com.screenrecorderstudio.app
   - PLAY_INTEGRITY_CERT_SHA256_B64: exact URL-safe Base64 digest from the decoded verdict. Use the Play App Signing certificate, not the upload certificate. Multiple rotation digests may be comma-separated.
   - GOOGLE_APPLICATION_CREDENTIALS: server-only service-account path, or use the hosting platform's attached service identity.
   - REDIS_URL: managed Redis URL using rediss://.
   - DEVICE_KEY_ENCRYPTION_SECRET_B64: generate with openssl rand -base64 32 and store only in the backend secret manager.
5. Configure Gradle/GitHub Actions variables:
   - PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER: numeric Cloud project number.
   - SECURITY_BACKEND_BASE_URL: real HTTPS API origin.
   - SECURITY_BACKEND_SPKI_PINS: comma-separated two or more sha256/<base64> SPKI pins, primary and backup.
6. Deploy the backend container behind a managed TLS reverse proxy. Keep the Node listener private. When TRUSTED_TLS_TERMINATION=true, the proxy must overwrite X-Forwarded-Proto and X-Forwarded-For; the Node service must not be directly reachable from the public internet.
7. Install a build from a Play internal-testing track. Sideloaded debug builds may correctly fail PLAY_RECOGNIZED or LICENSED.

## Certificate pinning
Pins are scoped only to the first-party backend hostname. The app does not pin Google, AdMob or Sentry endpoints. Keep at least two valid pins and rotate them before certificate/key changes. A bad or expired pin blocks backend calls; local recording remains independent.

To calculate an SPKI pin for the currently served certificate, use:

    openssl s_client -servername api.example.com -connect api.example.com:443 </dev/null 2>/dev/null | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | openssl base64

Prefix the result with sha256/. Obtain the backup pin from a separately controlled backup key/certificate, not by copying the primary pin.

## MediaProjection
All three MediaProjection paths (screen recording, screenshot capture and live streaming) enter foreground service state with the mediaProjection type before calling getMediaProjection(). The Activity requests fresh system consent for each capture session. The consent result is single-use and is never persisted or reused. CI checks this ordering.

## CI and testing
The Android workflow verifies the Network Security Configuration, disabled backup, release R8 configuration, Android Keystore signer and MediaProjection ordering; installs and tests the backend dependencies; runs HMAC and integrity-verdict tests; assembles debug/staging APKs and the debug AAB; assembles the minified release APK; runs JVM tests and Android lint; and uploads debug artifacts.

Backend tests cover HMAC tampering, timestamp expiry, nonce replay, installation challenge uniqueness, request-hash binding, certificate-digest matching, stale tokens and invalid verdicts.

## External actions still required before production
The repository implementation is prepared, but no live production security service is active until the project owner configures and deploys the real external resources:
- Google Cloud project number and Play Console project link.
- Play App Signing certificate digest.
- Backend hostname and verified primary/backup SPKI pins.
- Google backend service identity.
- Managed TLS Redis and device-key encryption secret.
- Production deployment and reverse-proxy/network restrictions.

The proxy has a configurable allowlisted operation map, but the app currently has no first-party business API or account system wired to it. Do not treat device attestation as account authentication or use it alone to authorize user-owned resources. AdMob Server-Side Verification remains out of scope as requested; client-side AdMob rewards must not represent server-side monetary value.

## Device revocation and key renewal
The backend checks a device revocation marker on challenge, verdict verification and every signed proxy request. Revoke a compromised installation by setting the following key in the managed Redis instance with no expiry:

    SET screenrecorder:device:revoked:<device-id> 1

A revoked installation cannot request a new challenge or obtain another HMAC key. Existing installations must prove possession of their current HMAC key before requesting a renewal challenge; knowing the public installation ID alone is insufficient. Remove a revocation marker only after a security review. The backend also applies per-device enrollment rate limits.
