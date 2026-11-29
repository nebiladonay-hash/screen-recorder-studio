import crypto from "node:crypto";

export const MAX_CLOCK_SKEW_SECONDS = 300;
const HEX_SHA256 = /^[a-f0-9]{64}$/i;
const DEVICE_ID = /^[A-Za-z0-9_-]{8,80}$/;
const NONCE = /^[A-Za-z0-9_-]{16,80}$/;

export function sha256Hex(body) {
  return crypto.createHash("sha256").update(body).digest("hex");
}

export function canonicalRequest({ method, path, timestamp, nonce, body }) {
  return [
    String(method).toUpperCase(),
    path,
    String(timestamp),
    nonce,
    sha256Hex(body),
  ].join("\n");
}

export function signRequest({ key, method, path, timestamp, nonce, body }) {
  return crypto
    .createHmac("sha256", key)
    .update(canonicalRequest({ method, path, timestamp, nonce, body }), "utf8")
    .digest("hex");
}

/**
 * Verifies a per-device signature with constant-time MAC comparison.
 * The caller must atomically consume the nonce in its shared replay store after
 * this MAC check succeeds (the HTTP server uses Redis SET NX + TTL in production).
 */
export function verifySignedRequest({
  headers,
  method,
  path,
  body,
  keys,
  replayStore,
  nowSeconds = Math.floor(Date.now() / 1000),
}) {
  const deviceId = headers["x-device-id"];
  const timestampText = headers["x-timestamp"];
  const nonce = headers["x-nonce"];
  const signature = headers["x-signature"];

  if (
    typeof deviceId !== "string" ||
    !DEVICE_ID.test(deviceId) ||
    typeof timestampText !== "string" ||
    !/^\d{10}$/.test(timestampText) ||
    typeof nonce !== "string" ||
    !NONCE.test(nonce) ||
    typeof signature !== "string" ||
    !HEX_SHA256.test(signature)
  ) {
    return { ok: false, reason: "malformed_signature_headers" };
  }

  const timestamp = Number(timestampText);
  if (Math.abs(nowSeconds - timestamp) > MAX_CLOCK_SKEW_SECONDS) {
    return { ok: false, reason: "timestamp_out_of_window" };
  }

  const key = keys.get(deviceId);
  if (!key) return { ok: false, reason: "unknown_device" };

  const replayKey = deviceId + ":" + nonce;
  const expiresAt = replayStore.get(replayKey);
  if (expiresAt && expiresAt > nowSeconds) {
    return { ok: false, reason: "replayed_nonce" };
  }

  const expected = Buffer.from(
    signRequest({ key, method, path, timestamp, nonce, body }),
    "hex"
  );
  const supplied = Buffer.from(signature, "hex");
  if (
    supplied.length !== expected.length ||
    !crypto.timingSafeEqual(supplied, expected)
  ) {
    return { ok: false, reason: "invalid_signature" };
  }

  replayStore.set(replayKey, nowSeconds + MAX_CLOCK_SKEW_SECONDS * 2);
  for (const [entry, expiry] of replayStore) {
    if (expiry <= nowSeconds) replayStore.delete(entry);
  }
  return { ok: true, deviceId };
}

export function verifyExistingDeviceProof({
  headers,
  deviceId,
  method,
  path,
  body,
  key,
  nowSeconds = Math.floor(Date.now() / 1000),
}) {
  if (headers["x-device-id"] !== deviceId) {
    return { ok: false, reason: "device_id_mismatch" };
  }
  return verifySignedRequest({
    headers,
    method,
    path,
    body,
    keys: new Map([[deviceId, key]]),
    replayStore: new Map(),
    nowSeconds,
  });
}

export function parseDeviceKeys(jsonText) {
  const source = JSON.parse(jsonText || "{}");
  const result = new Map();
  for (const [deviceId, value] of Object.entries(source)) {
    if (!DEVICE_ID.test(deviceId) || typeof value !== "string" || !/^[a-f0-9]{64}$/i.test(value)) {
      throw new Error("Each DEVICE_HMAC_KEYS_JSON value must be a 32-byte hex key keyed by a valid device ID.");
    }
    result.set(deviceId, Buffer.from(value, "hex"));
  }
  return result;
}
