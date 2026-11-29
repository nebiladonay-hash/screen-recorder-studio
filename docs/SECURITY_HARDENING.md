# Screen Recorder Studio — Security Hardening

This document records the implemented security baseline and the steps still required before connecting a production backend or enabling production ads.

## 1. Current mobile security baseline

- Android backup is disabled with `android:allowBackup="false"`.
- Android cleartext traffic is disabled and `network_security_config.xml` uses the system CA store.
- Release builds enable R8 minification and resource shrinking and use the app's ProGuard rules.
- Screen-capture, screenshot, streaming and overlay services are declared non-exported.
- The MediaProjection consent intent is created by the Activity first. Android returns a result only after the user approves it. The receiving service then calls `ServiceCompat.startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)` before calling `MediaProjectionManager.getMediaProjection()`.
- The app does not currently contain a general-purpose HTTP client or configured first-party API endpoint. The Stripe key exposed through BuildConfig is a publishable client key, not a Stripe secret key. Sentry DSNs and AdMob application/ad-unit IDs are client identifiers, not server secrets.

## 2. Backend proxy and request signing

A minimal Node.js 20+ backend proxy is in `backend/security-proxy`. It never accepts an arbitrary upstream URL from the app. It routes only server-configured operation names to fixed HTTPS paths and attaches the third-party API key on the server.

### Request format

The Android utility `DeviceHmacSigner` signs the exact request body and origin-form path. It sends:

- `X-Device-Id`
- `X-Timestamp` — Unix time in seconds
- `X-Nonce` — a cryptographically random per-request value
- `X-Signature` — HMAC-SHA256 hex digest

The canonical string is:

```text
UPPERCASE_METHOD
PATH_AND_QUERY
UNIX_TIMESTAMP_SECONDS
NONCE
LOWERCASE_HEX_SHA256_OF_EXACT_BODY_BYTES
```

The backend verifies the MAC with a constant-time comparison, permits at most five minutes of clock skew, rejects a repeated nonce, and rate-limits each device. The backend's provider API key and per-device HMAC-key registry are environment secrets and are never placed in the Android source.

### Provisioning rule

Never ship one shared HMAC key in the APK. Provision a unique random 32-byte key per installation only after an authenticated device-enrollment flow (recommended: Google Play Integrity verdict plus a short-lived, server-issued enrollment challenge; bind the device ID and package/signing-certificate identity). Store the matching value in the server's secret manager and import it into the app's Android Keystore alias `screen_recorder_device_hmac_v1` using `DeviceHmacSigner.provisionKeyFromBase64()`. Run Keystore operations off the main thread.

The enrollment flow and any API caller are deliberately not enabled in the current app: this repository has no deployed API hostname, user identity or Play Integrity project configuration yet. Until those exist, the backend proxy rejects unprovisioned device IDs and the app does not call it. Do not add an enrollment token or HMAC key to BuildConfig, resources, GitHub variables exposed to the APK, or source control.

HMAC authenticates a provisioned installation key; it does not prove that the official app is running on an uncompromised device. Play Integrity, server-side authorization, quotas, and abuse monitoring are separate controls. For horizontally scaled production backends, replace the in-memory nonce/rate-limit maps with atomic Redis operations.

### Running backend tests

```bash
cd backend/security-proxy
npm test
```

### Deploying the proxy

1. Deploy behind a managed HTTPS reverse proxy; keep the Node listener private.
2. Configure `UPSTREAM_API_BASE_URL` with the actual provider HTTPS origin.
3. Configure `UPSTREAM_API_KEY` in the hosting provider's secret manager.
4. Set `UPSTREAM_OPERATIONS_JSON` to an allowlist of fixed provider paths.
5. Set `DEVICE_HMAC_KEYS_JSON` from server-managed per-device keys. Do not commit populated values.
6. Use a shared Redis nonce store and rate limiter before running more than one backend instance.
7. Add an authenticated/attested enrollment endpoint before wiring the app to the proxy.

## 3. TLS and certificate pinning

The Android Network Security Configuration now explicitly prohibits cleartext traffic and trusts only Android's system CA store. This is **HTTPS enforcement, not certificate pinning**.

Android's guidance warns that pinning can strand users after certificate or CA rotation. Pin only the production first-party API after its hostname is owned and deployed. Add at least a primary and backup SPKI SHA-256 pin, maintain a rotation procedure and pin expiration, and test certificate renewal before release. Do not pin Google Mobile Ads, Sentry, or other third-party SDK domains using guessed pins. No first-party production API host or certificate chain exists in this repository today, so no fake pin was added.

## 4. R8 / reverse-engineering resistance

Release minification and resource shrinking are enabled. The release rule set preserves only required runtime metadata and uses R8 repackaging/visibility optimization. SDK consumer rules are supplied by the corresponding AAR dependencies. Obfuscation raises analysis cost; it does not make client-side entitlements or secrets trustworthy. Never put authorization decisions or long-lived secrets only in the APK.

## 5. MediaProjection lifecycle

Android 14+ requirements are enforced by the existing flow:

1. Activity calls `createScreenCaptureIntent()` (API 34+ uses the user-choice configuration).
2. User approves the system consent dialog.
3. Activity receives the consent result and starts the non-exported capture service with that result.
4. Service enters foreground with the `mediaProjection` type and notification.
5. Only then does the service call `getMediaProjection()` and register its stop callback.

A fresh system consent result is requested for each new capture session. Do not persist or reuse the projection result Intent. Stop the projection and unregister its resources when capture ends or the system revokes permission. The screen-capture, screenshot and live-stream service paths follow this order.

## 6. Remaining release security work

- Configure a real backend hostname and deploy the proxy before enabling any sensitive API integration.
- Implement and attest device enrollment with Play Integrity; do not accept anonymous key registration in production.
- Add server-side authorization, account/device quotas, Redis replay protection and audit monitoring.
- Add AdMob Server-Side Verification before trusting rewards for server-backed value. Local reward callbacks are not server authority.
- Add first-party SPKI pins only after obtaining and verifying primary and backup certificate hashes.
- Run OWASP MASVS checks and physical-device abuse testing (rooted device, debugger/hooking, tampered APK, replay, clock skew, key revocation, network interception, certificate rotation).


## 7. Play Integrity installation attestation (next security milestone)

The Android client now has a Standard Play Integrity API flow in
`security/PlayIntegrityEnrollment.kt`. It requests a short-lived server challenge,
binds the challenge, package name and installation identifier into a SHA-256
`requestHash`, obtains a Standard Integrity token, and sends that token to the
backend. The backend calls Google's `decodeIntegrityToken` API using its server
identity and validates:

- `requestPackageName` and the exact request hash
- `PLAY_RECOGNIZED` app verdict
- expected package name and Play App Signing certificate SHA-256 digest
- `MEETS_DEVICE_INTEGRITY` device verdict
- `LICENSED` Play account verdict

Challenges expire after two minutes, are installation-bound, and are single-use.
Both endpoints require HTTPS and have basic per-IP rate limits. The verifier
fails closed if package/certificate configuration is absent or Google cannot
decode the token.

### Required Google / Play Console setup

1. Create or select a Google Cloud project and enable the Play Integrity API.
2. In Play Console, link that Cloud project to this application under **Test and
   release / App integrity / Play Integrity** (the exact navigation label can vary).
3. Create a backend service identity with permission to decode Play Integrity
   tokens. Prefer a workload-attached service account; do not put its JSON key in
   Git or the Android app.
4. Configure the backend environment variables from
   `backend/security-proxy/.env.integrity.example`.
5. Set `PLAY_INTEGRITY_CERT_SHA256_B64` to the SHA-256 digest of the **Play App
   Signing certificate**, not the upload certificate. Add a separate allowlisted
   digest if you intentionally support multiple signing certificates.
6. Configure Android Gradle project properties:
   `PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER=<numeric-cloud-project-number>` and
   `SECURITY_BACKEND_BASE_URL=https://<your-real-api-host>`. The backend URL
   must be HTTPS. These values are configuration, not secrets.
7. Install the app from a Play internal-testing track to test the
   `PLAY_RECOGNIZED` and `LICENSED` verdicts. A sideloaded debug APK may
   correctly fail the strict licensing/app-recognition policy.

### Important current limitation

The attestation class is implemented but is not yet called by an existing
sensitive app action, because this repository still has no configured production
backend URL or linked Play Integrity Cloud project. The server verifies a token
and returns a verdict, but it does **not** yet provision/persist a device HMAC key
or bind the device to a signed-in user. Do not treat a successful client-side
attestation response as authorization. The next integration step is to connect
this verified verdict to a persistent device registry and an authenticated
account session, then provision a unique device key into Android Keystore and
require both the integrity enrollment and HMAC signature for protected backend
operations.

For production, move the in-memory challenge and IP-rate-limit stores to a
shared atomic store (for example Redis) before deploying multiple instances.
