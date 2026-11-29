import test from "node:test";
import assert from "node:assert/strict";
import {
  createIntegrityChallenge,
  expectedIntegrityRequestHash,
  validateIntegrityPayload,
} from "../src/integrity.js";

const packageName = "com.screenrecorderstudio.app";
const certificateDigest = "YWJjZGVmZ2hpamtsbW5vcA";
const deviceId = "install_0123456789abcdef0123456789abcdef";
const challenge = "challenge-test-0123456789";
const requestHash = expectedIntegrityRequestHash({ packageName, deviceId, challenge });
const now = 1_800_000_000_000;

function payload(overrides = {}) {
  return {
    requestDetails: {
      requestPackageName: packageName,
      requestHash,
      timestampMillis: String(now),
    },
    appIntegrity: {
      appRecognitionVerdict: "PLAY_RECOGNIZED",
      packageName,
      certificateSha256Digest: [certificateDigest],
    },
    deviceIntegrity: { deviceRecognitionVerdict: ["MEETS_DEVICE_INTEGRITY"] },
    accountDetails: { appLicensingVerdict: "LICENSED" },
    ...overrides,
  };
}

test("creates a cryptographically random installation challenge", () => {
  const a = createIntegrityChallenge(deviceId);
  const b = createIntegrityChallenge(deviceId);
  assert.notEqual(a.challenge, b.challenge);
  assert.equal(a.ttlSeconds, 120);
});

test("rejects invalid installation identifiers", () => {
  assert.throws(() => createIntegrityChallenge("../untrusted"));
});

test("request hash binds package, installation and challenge", () => {
  const first = expectedIntegrityRequestHash({ packageName, deviceId, challenge: "A" });
  const second = expectedIntegrityRequestHash({ packageName, deviceId, challenge: "B" });
  assert.notEqual(first, second);
});

test("accepts matching app, URL-safe Base64 certificate, device and licensing verdicts", () => {
  const result = validateIntegrityPayload(payload(), {
    packageName,
    certificateSha256Digests: [certificateDigest],
    nowMillis: now,
  });
  assert.equal(result.appRecognized, true);
  assert.equal(result.deviceRecognized, true);
  assert.equal(result.licensed, true);
  assert.equal(result.tokenFresh, true);
});

test("rejects a signing certificate digest mismatch", () => {
  const result = validateIntegrityPayload(payload(), {
    packageName,
    certificateSha256Digests: ["different_digest"],
    nowMillis: now,
  });
  assert.equal(result.appRecognized, false);
});

test("rejects stale tokens", () => {
  const result = validateIntegrityPayload(payload(), {
    packageName,
    certificateSha256Digests: [certificateDigest],
    nowMillis: now + 120_001,
  });
  assert.equal(result.tokenFresh, false);
});

test("rejects an altered app, device or Play licensing verdict", () => {
  const source = payload();
  source.appIntegrity.appRecognitionVerdict = "UNRECOGNIZED_VERSION";
  source.deviceIntegrity.deviceRecognitionVerdict = [];
  source.accountDetails.appLicensingVerdict = "UNLICENSED";
  const result = validateIntegrityPayload(source, {
    packageName,
    certificateSha256Digests: [certificateDigest],
    nowMillis: now,
  });
  assert.equal(result.appRecognized, false);
  assert.equal(result.deviceRecognized, false);
  assert.equal(result.licensed, false);
});
