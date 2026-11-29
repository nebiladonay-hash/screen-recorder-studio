import crypto from "node:crypto";

const DEVICE_ID = /^install_[a-f0-9]{32}$/;
const CHALLENGE_TTL_SECONDS = 120;

export function createIntegrityChallenge(deviceId) {
  if (typeof deviceId !== "string" || !DEVICE_ID.test(deviceId)) {
    throw new Error("invalid_device_id");
  }
  return {
    challenge: crypto.randomBytes(32).toString("base64url"),
    ttlSeconds: CHALLENGE_TTL_SECONDS,
  };
}

export function expectedIntegrityRequestHash({ packageName, deviceId, challenge }) {
  return crypto.createHash("sha256")
    .update([
      "screen-recorder-installation-v1",
      packageName,
      deviceId,
      challenge,
    ].join("\n"), "utf8")
    .digest("hex");
}

export function validateIntegrityPayload(payload, {
  packageName,
  certificateSha256Digests,
  nowMillis = Date.now(),
  maxTokenAgeMillis = 120_000,
  requireLicensed = true,
  requireDeviceIntegrity = true,
}) {
  const requestDetails = payload?.requestDetails ?? {};
  const appIntegrity = payload?.appIntegrity ?? {};
  const deviceIntegrity = payload?.deviceIntegrity ?? {};
  const accountDetails = payload?.accountDetails ?? {};

  const suppliedCertificateDigests = Array.isArray(appIntegrity.certificateSha256Digest)
    ? appIntegrity.certificateSha256Digest
    : [];

  // Google returns signing certificate digests in URL-safe Base64, not hex.
  const appRecognized =
    appIntegrity.appRecognitionVerdict === "PLAY_RECOGNIZED" &&
    appIntegrity.packageName === packageName &&
    suppliedCertificateDigests.some((digest) => certificateSha256Digests.includes(digest));

  const deviceRecognized =
    Array.isArray(deviceIntegrity.deviceRecognitionVerdict) &&
    deviceIntegrity.deviceRecognitionVerdict.includes("MEETS_DEVICE_INTEGRITY");

  const licensed = accountDetails.appLicensingVerdict === "LICENSED";
  const requestTimestampMillis = Number(requestDetails.timestampMillis);
  const tokenFresh =
    Number.isFinite(requestTimestampMillis) &&
    requestTimestampMillis > 0 &&
    nowMillis - requestTimestampMillis >= -30_000 &&
    nowMillis - requestTimestampMillis <= maxTokenAgeMillis;

  return {
    appRecognized,
    deviceRecognized: requireDeviceIntegrity ? deviceRecognized : true,
    licensed: requireLicensed ? licensed : true,
    tokenFresh,
    requestPackageName: requestDetails.requestPackageName ?? null,
    requestHash: requestDetails.requestHash ?? null,
    requestTimestampMillis: Number.isFinite(requestTimestampMillis) ? requestTimestampMillis : null,
  };
}

export const DEVICE_KEY_TTL_SECONDS = 60 * 60 * 24 * 180;
