import test from "node:test";
import assert from "node:assert/strict";
import {
  createIntegrityChallenge,
  consumeIntegrityChallenge,
  expectedIntegrityRequestHash,
  validateIntegrityPayload,
} from "../src/integrity.js";

const packageName = "com.screenrecorderstudio.app";
const certificateSha256 = "A".repeat(64);
const deviceId = "install_0123456789abcdef0123456789abcdef";

test("integrity challenge is bound to device and can only be consumed once", () => {
  const issued = createIntegrityChallenge(deviceId, 1000);
  assert.equal(consumeIntegrityChallenge(issued.challenge, deviceId, 1001), true);
  assert.equal(consumeIntegrityChallenge(issued.challenge, deviceId, 1001), false);
});

test("integrity challenge expires and cannot be used by another installation", () => {
  const issued = createIntegrityChallenge(deviceId, 1000);
  assert.equal(consumeIntegrityChallenge(issued.challenge, "install_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 1001), false);
  assert.equal(consumeIntegrityChallenge(issued.challenge, deviceId, 1000 + 120_001), false);
});

test("request hash binds package, installation and challenge", () => {
  const first = expectedIntegrityRequestHash({ packageName, deviceId, challenge: "challenge-A" });
  const second = expectedIntegrityRequestHash({ packageName, deviceId, challenge: "challenge-B" });
  assert.notEqual(first, second);
});

test("only expected app, signing certificate, device and licensing verdicts pass", () => {
  const payload = {
    requestDetails: { requestPackageName: packageName },
    appIntegrity: {
      appRecognitionVerdict: "PLAY_RECOGNIZED",
      packageName,
      certificateSha256Digest: [certificateSha256],
    },
    deviceIntegrity: { deviceRecognitionVerdict: ["MEETS_DEVICE_INTEGRITY"] },
    accountDetails: { appLicensingVerdict: "LICENSED" },
  };
  const result = validateIntegrityPayload(payload, { packageName, certificateSha256 });
  assert.equal(result.appRecognized, true);
  assert.equal(result.deviceRecognized, true);
  assert.equal(result.licensed, true);
});

test("modified app or missing device verdict is rejected", () => {
  const payload = {
    requestDetails: {},
    appIntegrity: {
      appRecognitionVerdict: "UNRECOGNIZED_VERSION",
      packageName,
      certificateSha256Digest: [],
    },
    deviceIntegrity: { deviceRecognitionVerdict: [] },
    accountDetails: { appLicensingVerdict: "UNLICENSED" },
  };
  const result = validateIntegrityPayload(payload, { packageName, certificateSha256 });
  assert.equal(result.appRecognized, false);
  assert.equal(result.deviceRecognized, false);
  assert.equal(result.licensed, false);
});
