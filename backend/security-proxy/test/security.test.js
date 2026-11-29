import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  signRequest,
  verifySignedRequest,
  parseDeviceKeys,
  verifyExistingDeviceProof,
} from "../src/security.js";

const key = crypto.randomBytes(32);
const deviceId = "install_12345678";
const timestamp = 1_800_000_000;
const body = Buffer.from(JSON.stringify({ operation: "example", payload: { value: 1 } }));
const path = "/v1/proxy";
const nonce = "qwertyuiopasdfghjklz";
const headers = {
  "x-device-id": deviceId,
  "x-timestamp": String(timestamp),
  "x-nonce": nonce,
  "x-signature": signRequest({ key, method: "POST", path, timestamp, nonce, body }),
};

test("accepts a valid per-device HMAC signature", () => {
  const result = verifySignedRequest({
    headers, method: "POST", path, body,
    keys: new Map([[deviceId, key]]),
    replayStore: new Map(),
    nowSeconds: timestamp,
  });
  assert.deepEqual(result, { ok: true, deviceId });
});

test("rejects a body changed after signing", () => {
  const result = verifySignedRequest({
    headers, method: "POST", path,
    body: Buffer.from(body.toString() + " "),
    keys: new Map([[deviceId, key]]),
    replayStore: new Map(),
    nowSeconds: timestamp,
  });
  assert.equal(result.ok, false);
});

test("rejects an expired timestamp", () => {
  const result = verifySignedRequest({
    headers, method: "POST", path, body,
    keys: new Map([[deviceId, key]]),
    replayStore: new Map(),
    nowSeconds: timestamp + 301,
  });
  assert.equal(result.reason, "timestamp_out_of_window");
});

test("rejects a replayed nonce", () => {
  const replayStore = new Map();
  const args = {
    headers, method: "POST", path, body,
    keys: new Map([[deviceId, key]]),
    replayStore, nowSeconds: timestamp,
  };
  assert.equal(verifySignedRequest(args).ok, true);
  assert.equal(verifySignedRequest(args).reason, "replayed_nonce");
});

test("rejects malformed or undersized provisioned device keys", () => {
  assert.throws(() => parseDeviceKeys(JSON.stringify({ [deviceId]: "deadbeef" })));
});

test("existing device proof must match the same installation ID", () => {
  const result = verifyExistingDeviceProof({
    headers: { ...headers, "x-device-id": "install_otherdevice123456789012345678" },
    deviceId,
    method: "POST",
    path,
    body,
    key,
  });
  assert.equal(result.reason, "device_id_mismatch");
});

test("existing device proof is bound to method, path and exact payload", () => {
  const valid = verifyExistingDeviceProof({
    headers,
    deviceId,
    method: "POST",
    path,
    body,
    key,
    nowSeconds: timestamp,
  });
  assert.equal(valid.ok, true);

  const wrongPath = verifyExistingDeviceProof({
    headers,
    deviceId,
    method: "POST",
    path: "/v1/other",
    body,
    key,
    nowSeconds: timestamp,
  });
  assert.equal(wrongPath.reason, "invalid_signature");

  const wrongMethod = verifyExistingDeviceProof({
    headers,
    deviceId,
    method: "PUT",
    path,
    body,
    key,
    nowSeconds: timestamp,
  });
  assert.equal(wrongMethod.reason, "invalid_signature");
});
