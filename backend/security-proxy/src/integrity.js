import crypto from "node:crypto";

const DEVICE_ID = /^install_[a-f0-9]{32}$/;
const CHALLENGE_TTL_MS = 2 * 60 * 1000;
const challenges = new Map();

export function createIntegrityChallenge(deviceId, now = Date.now()) {
  if (typeof deviceId !== "string" || !DEVICE_ID.test(deviceId)) {
    throw new Error("invalid_device_id");
  }
  const challenge = crypto.randomBytes(32).toString("base64url");
  challenges.set(challenge, { deviceId, expiresAt: now + CHALLENGE_TTL_MS });
  for (const [key, entry] of challenges) {
    if (entry.expiresAt <= now) challenges.delete(key);
  }
  return { challenge, expiresAt: now + CHALLENGE_TTL_MS };
}

export function consumeIntegrityChallenge(challenge, deviceId, now = Date.now()) {
  const entry = challenges.get(challenge);
  // Consume before returning any decision so a failed verification cannot retry
  // the same challenge with a different token.
  if (entry) challenges.delete(challenge);
  return Boolean(
    entry &&
    entry.deviceId === deviceId &&
    entry.expiresAt > now
  );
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
  certificateSha256,
  requireLicensed = true,
  requireDeviceIntegrity = true,
}) {
  const requestDetails = payload?.requestDetails;
  const appIntegrity = payload?.appIntegrity;
  const deviceIntegrity = payload?.deviceIntegrity;
  const accountDetails = payload?.accountDetails;

  const appRecognized =
    appIntegrity?.appRecognitionVerdict === "PLAY_RECOGNIZED" &&
    appIntegrity?.packageName === packageName &&
    Array.isArray(appIntegrity?.certificateSha256Digest) &&
    appIntegrity.certificateSha256Digest.some(
      (digest) => digest.toLowerCase() === certificateSha256.toLowerCase()
    );

  const deviceRecognized =
    Array.isArray(deviceIntegrity?.deviceRecognitionVerdict) &&
    deviceIntegrity.deviceRecognitionVerdict.includes("MEETS_DEVICE_INTEGRITY");

  const licensed =
    accountDetails?.appLicensingVerdict === "LICENSED";

  return {
    appRecognized,
    deviceRecognized: requireDeviceIntegrity ? deviceRecognized : true,
    licensed: requireLicensed ? licensed : true,
    requestPackageName: requestDetails?.requestPackageName ?? null,
    requestHash: requestDetails?.requestHash ?? null,
  };
}
