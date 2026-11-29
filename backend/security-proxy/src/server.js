import http from "node:http";
import crypto from "node:crypto";
import { GoogleAuth } from "google-auth-library";
import { createClient } from "redis";
import {
  createIntegrityChallenge,
  expectedIntegrityRequestHash,
  validateIntegrityPayload,
  DEVICE_KEY_TTL_SECONDS,
} from "./integrity.js";
import { verifySignedRequest, verifyExistingDeviceProof } from "./security.js";

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || "127.0.0.1";
const BODY_LIMIT = 1_048_576;
const MAX_CLOCK_SKEW_SECONDS = 300;
const NONCE_TTL_SECONDS = MAX_CLOCK_SKEW_SECONDS * 2;
const DEVICE_KEY_PREFIX = "screenrecorder:device:hmac:";
const CHALLENGE_PREFIX = "screenrecorder:integrity:challenge:";
const NONCE_PREFIX = "screenrecorder:hmac:nonce:";
const RATE_PREFIX = "screenrecorder:rate:";
const REVOKED_DEVICE_PREFIX = "screenrecorder:device:revoked:";

const upstreamBase = process.env.UPSTREAM_API_BASE_URL
  ? new URL(process.env.UPSTREAM_API_BASE_URL)
  : null;
const upstreamApiKey = process.env.UPSTREAM_API_KEY || "";
const operations = JSON.parse(process.env.UPSTREAM_OPERATIONS_JSON || "{}");
const integrityPackageName = process.env.PLAY_INTEGRITY_PACKAGE_NAME || "";
const deviceKeyEncryptionSecret = process.env.DEVICE_KEY_ENCRYPTION_SECRET_B64
  ? Buffer.from(process.env.DEVICE_KEY_ENCRYPTION_SECRET_B64, "base64")
  : null;
const integrityCertificateDigests = (process.env.PLAY_INTEGRITY_CERT_SHA256_B64 || "")
  .split(",").map((value) => value.trim()).filter(Boolean);
const googleAuth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/playintegrity"] });

if (upstreamBase && upstreamBase.protocol !== "https:") {
  throw new Error("UPSTREAM_API_BASE_URL must use HTTPS.");
}
for (const [operationName, config] of Object.entries(operations)) {
  if (
    !/^[A-Za-z0-9_-]{1,40}$/.test(operationName) ||
    !config ||
    typeof config.path !== "string" ||
    !config.path.startsWith("/") ||
    config.path.startsWith("//") ||
    !["POST", "PUT"].includes(String(config.method).toUpperCase())
  ) throw new Error("Invalid UPSTREAM_OPERATIONS_JSON allowlist entry.");
  const target = new URL(config.path, upstreamBase || "https://invalid.example");
  if (upstreamBase && target.origin !== upstreamBase.origin) {
    throw new Error("Configured upstream operation escaped the fixed upstream origin.");
  }
}
if (integrityCertificateDigests.some((digest) => !/^[A-Za-z0-9_-]{20,100}={0,2}$/.test(digest))) {
  throw new Error("PLAY_INTEGRITY_CERT_SHA256_B64 must contain comma-separated URL-safe Base64 certificate digests.");
}
if (deviceKeyEncryptionSecret && deviceKeyEncryptionSecret.length !== 32) {
  throw new Error("DEVICE_KEY_ENCRYPTION_SECRET_B64 must decode to exactly 32 bytes.");
}
if (process.env.NODE_ENV === "production" && (!deviceKeyEncryptionSecret || !process.env.REDIS_URL)) {
  throw new Error("REDIS_URL and a 32-byte device-key encryption secret are mandatory in production.");
}
if (process.env.NODE_ENV === "production" && !process.env.REDIS_URL.startsWith("rediss://")) {
  throw new Error("Production REDIS_URL must use TLS (rediss://).");
}
if (process.env.NODE_ENV === "production" && (!integrityPackageName || integrityCertificateDigests.length === 0)) {
  throw new Error("Play Integrity package name and Play App Signing certificate digest must be configured in production.");
}

const redis = process.env.REDIS_URL ? createClient({ url: process.env.REDIS_URL }) : null;
if (redis) {
  redis.on("error", (error) => {
    // Do not print connection strings or request credentials.
    process.stderr.write("Redis connection error: " + error.name + "\n");
  });
  await redis.connect();
}

// Local-only development fallbacks. Production refuses to start without Redis.
const localChallenges = new Map();
const localDeviceKeys = new Map();
const localNonces = new Map();
const localRates = new Map();
const localRevokedDevices = new Set(JSON.parse(process.env.REVOKED_DEVICE_IDS_JSON || "[]"));

function sendJson(response, status, payload) {
  const data = Buffer.from(JSON.stringify(payload));
  response.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": data.length,
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "no-referrer",
  });
  response.end(data);
}

function clientIp(request) {
  if (process.env.TRUSTED_TLS_TERMINATION === "true") {
    const forwarded = request.headers["x-forwarded-for"];
    if (typeof forwarded === "string") {
      const candidate = forwarded.split(",")[0].trim();
      if (candidate && candidate.length <= 64) return candidate;
    }
  }
  return request.socket.remoteAddress || "unknown";
}

function isHttps(request) {
  // TRUSTED_TLS_TERMINATION is safe only when this process is private and
  // reachable solely through the TLS-terminating reverse proxy.
  return Boolean(request.socket.encrypted) ||
    (process.env.TRUSTED_TLS_TERMINATION === "true" &&
      request.headers["x-forwarded-proto"] === "https");
}

async function readBody(request) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    request.on("data", (chunk) => {
      size += chunk.length;
      if (size > BODY_LIMIT) {
        reject(Object.assign(new Error("request_too_large"), { statusCode: 413 }));
        request.destroy();
        return;
      }
      chunks.push(chunk);
    });
    request.on("end", () => resolve(Buffer.concat(chunks)));
    request.on("error", reject);
  });
}

async function isDeviceRevoked(deviceId) {
  if (localRevokedDevices.has(deviceId)) return true;
  if (redis) return (await redis.exists(REVOKED_DEVICE_PREFIX + deviceId)) > 0;
  return false;
}

async function rateAllowed(scope, identity, limit, windowSeconds) {
  const key = RATE_PREFIX + scope + ":" + identity;
  if (redis) {
    const count = Number(await redis.eval(
      "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],ARGV[1]); end; return n",
      { keys: [key], arguments: [String(windowSeconds)] }
    ));
    return count <= limit;
  }
  const now = Math.floor(Date.now() / 1000);
  const prior = localRates.get(key);
  if (!prior || now - prior.startedAt >= windowSeconds) {
    localRates.set(key, { startedAt: now, count: 1 });
    return true;
  }
  prior.count += 1;
  return prior.count <= limit;
}

async function saveChallenge(challenge, deviceId, ttlSeconds) {
  const key = CHALLENGE_PREFIX + challenge;
  if (redis) return (await redis.set(key, deviceId, { EX: ttlSeconds, NX: true })) === "OK";
  if (localChallenges.has(key)) return false;
  localChallenges.set(key, { deviceId, expiresAt: Date.now() + ttlSeconds * 1000 });
  return true;
}

async function consumeChallenge(challenge, deviceId) {
  const key = CHALLENGE_PREFIX + challenge;
  let registeredDevice;
  if (redis) {
    registeredDevice = await redis.getDel(key);
  } else {
    const entry = localChallenges.get(key);
    if (entry) localChallenges.delete(key);
    if (entry && entry.expiresAt > Date.now()) registeredDevice = entry.deviceId;
  }
  return registeredDevice === deviceId;
}

function encryptDeviceKey(plainBase64) {
  if (!deviceKeyEncryptionSecret) return plainBase64;
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", deviceKeyEncryptionSecret, iv);
  const ciphertext = Buffer.concat([cipher.update(plainBase64, "utf8"), cipher.final()]);
  return Buffer.concat([iv, cipher.getAuthTag(), ciphertext]).toString("base64");
}

function decryptDeviceKey(encoded) {
  if (!deviceKeyEncryptionSecret) return encoded;
  const sealed = Buffer.from(encoded, "base64");
  if (sealed.length < 29) throw new Error("stored_device_key_invalid");
  const decipher = crypto.createDecipheriv("aes-256-gcm", deviceKeyEncryptionSecret, sealed.subarray(0, 12));
  decipher.setAuthTag(sealed.subarray(12, 28));
  return Buffer.concat([decipher.update(sealed.subarray(28)), decipher.final()]).toString("utf8");
}

async function getOrCreateDeviceKey(deviceId) {
  const key = DEVICE_KEY_PREFIX + deviceId;
  if (redis) {
    let stored = await redis.get(key);
    if (stored) return decryptDeviceKey(stored);
    const created = crypto.randomBytes(32).toString("base64");
    const setResult = await redis.set(key, encryptDeviceKey(created), {
      EX: DEVICE_KEY_TTL_SECONDS,
      NX: true,
    });
    if (setResult === "OK") return created;
    stored = await redis.get(key);
    if (!stored) throw new Error("device_key_persistence_failed");
    return decryptDeviceKey(stored);
  }
  const existing = localDeviceKeys.get(key);
  if (existing) return existing;
  const created = crypto.randomBytes(32).toString("base64");
  localDeviceKeys.set(key, created);
  return created;
}

async function decodePlayIntegrityToken(token) {
  const client = await googleAuth.getClient();
  const tokenResult = await client.getAccessToken();
  const accessToken = typeof tokenResult === "string" ? tokenResult : tokenResult?.token;
  if (!accessToken) throw new Error("google_auth_unavailable");

  const endpoint = "https://playintegrity.googleapis.com/v1/" +
    encodeURIComponent(integrityPackageName) + ":decodeIntegrityToken";
  const googleResponse = await fetch(endpoint, {
    method: "POST",
    headers: {
      "Authorization": "Bearer " + accessToken,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ integrity_token: token }),
    signal: AbortSignal.timeout(15_000),
  });
  if (!googleResponse.ok) throw new Error("google_integrity_decode_failed");
  const decoded = await googleResponse.json();
  return decoded.tokenPayloadExternal;
}

async function handleIntegrityChallenge(request, response) {
  if (!isHttps(request)) return sendJson(response, 400, { error: "https_required" });
  const ip = clientIp(request);
  if (!await rateAllowed("integrity-ip", ip, 20, 60)) {
    return sendJson(response, 429, { error: "rate_limited" });
  }
  let rawBody;
  let input;
  try {
    rawBody = await readBody(request);
    input = JSON.parse(rawBody.toString("utf8"));
  } catch {
    return sendJson(response, 400, { error: "invalid_request_body" });
  }

  try {
    const deviceId = input.deviceId;
    if (typeof deviceId !== "string") return sendJson(response, 400, { error: "invalid_device_id" });
    if (!await rateAllowed("integrity-device", deviceId, 10, 3600)) return sendJson(response, 429, { error: "rate_limited" });
    if (await isDeviceRevoked(deviceId)) return sendJson(response, 403, { error: "device_revoked" });

    // A known installation cannot be rebound to a new client merely by knowing
    // its public installation ID. Re-enrollment requires proof of its existing key.
    if (await isDeviceRevoked(deviceId)) return sendJson(response, 403, { error: "device_revoked" });
  const storedDeviceKey = redis
      ? await redis.get(DEVICE_KEY_PREFIX + deviceId)
      : localDeviceKeys.get(DEVICE_KEY_PREFIX + deviceId);
    if (storedDeviceKey) {
      const existingKey = Buffer.from(decryptDeviceKey(storedDeviceKey), "base64");
      const auth = verifyExistingDeviceProof({
        headers: request.headers,
        deviceId,
        method: request.method,
        path: request.url,
        body: rawBody,
        key: existingKey,
      });
      existingKey.fill(0);
      if (!auth.ok) return sendJson(response, 401, { error: "existing_device_proof_required" });

      const nonceKey = NONCE_PREFIX + deviceId + ":" + request.headers["x-nonce"];
      if (redis) {
        const accepted = await redis.set(nonceKey, "1", { EX: NONCE_TTL_SECONDS, NX: true });
        if (accepted !== "OK") return sendJson(response, 401, { error: "replayed_request" });
      } else {
        if (localNonces.has(nonceKey)) return sendJson(response, 401, { error: "replayed_request" });
        localNonces.set(nonceKey, Date.now() + NONCE_TTL_SECONDS * 1000);
      }
    }

    const issued = createIntegrityChallenge(deviceId);
    if (!await saveChallenge(issued.challenge, deviceId, issued.ttlSeconds)) {
      return sendJson(response, 503, { error: "challenge_collision" });
    }
    return sendJson(response, 200, issued);
  } catch {
    return sendJson(response, 400, { error: "invalid_device_id" });
  }
}

async function handleIntegrityVerify(request, response) {
  if (!isHttps(request)) return sendJson(response, 400, { error: "https_required" });
  const ip = clientIp(request);
  if (!await rateAllowed("integrity-ip", ip, 20, 60)) {
    return sendJson(response, 429, { error: "rate_limited" });
  }
  if (!integrityPackageName || integrityCertificateDigests.length === 0) {
    return sendJson(response, 503, { error: "play_integrity_not_configured" });
  }
  let input;
  try { input = JSON.parse((await readBody(request)).toString("utf8")); }
  catch { return sendJson(response, 400, { error: "invalid_request_body" }); }

  if (typeof input.deviceId === "string") {
    if (!await rateAllowed("integrity-device", input.deviceId, 10, 3600)) return sendJson(response, 429, { error: "rate_limited" });
    if (await isDeviceRevoked(input.deviceId)) return sendJson(response, 403, { error: "device_revoked" });
  }

  if (
    typeof input.integrityToken !== "string" ||
    input.integrityToken.length < 100 ||
    input.integrityToken.length > 20_000 ||
    typeof input.challenge !== "string" ||
    typeof input.deviceId !== "string" ||
    typeof input.requestHash !== "string"
  ) return sendJson(response, 400, { error: "invalid_integrity_request" });

  // The challenge is consumed before decoding. A failed attempt must obtain a fresh challenge.
  if (!await consumeChallenge(input.challenge, input.deviceId)) {
    return sendJson(response, 401, { error: "challenge_invalid_or_expired" });
  }

  const expectedHash = expectedIntegrityRequestHash({
    packageName: integrityPackageName,
    deviceId: input.deviceId,
    challenge: input.challenge,
  });
  if (input.requestHash !== expectedHash) {
    return sendJson(response, 401, { error: "request_hash_mismatch" });
  }

  try {
    const payload = await decodePlayIntegrityToken(input.integrityToken);
    const verdict = validateIntegrityPayload(payload, {
      packageName: integrityPackageName,
      certificateSha256Digests: integrityCertificateDigests,
    });
    if (
      verdict.requestPackageName !== integrityPackageName ||
      verdict.requestHash !== expectedHash ||
      !verdict.tokenFresh ||
      !verdict.appRecognized ||
      !verdict.deviceRecognized ||
      !verdict.licensed
    ) return sendJson(response, 403, { error: "integrity_verdict_rejected" });

    const deviceHmacKeyBase64 = await getOrCreateDeviceKey(input.deviceId);
    return sendJson(response, 200, {
      attested: true,
      deviceId: input.deviceId,
      deviceHmacKeyBase64,
      appRecognized: true,
      deviceRecognized: true,
      licensed: true,
    });
  } catch {
    return sendJson(response, 502, { error: "integrity_verification_unavailable" });
  }
}

async function handleSignedProxy(request, response) {
  if (!isHttps(request)) return sendJson(response, 400, { error: "https_required" });
  let body;
  try { body = await readBody(request); }
  catch (error) { return sendJson(response, error.statusCode || 400, { error: "invalid_request_body" }); }

  const deviceId = request.headers["x-device-id"];
  if (typeof deviceId !== "string" || !/^[A-Za-z0-9_-]{8,80}$/.test(deviceId)) {
    return sendJson(response, 401, { error: "unauthorized" });
  }
  const storedDeviceKey = redis
    ? await redis.get(DEVICE_KEY_PREFIX + deviceId)
    : localDeviceKeys.get(DEVICE_KEY_PREFIX + deviceId);
  if (!storedDeviceKey) return sendJson(response, 401, { error: "device_not_enrolled" });

  const encodedKey = decryptDeviceKey(storedDeviceKey);
  const key = Buffer.from(encodedKey, "base64");
  const verification = verifySignedRequest({
    headers: request.headers,
    method: request.method,
    path: request.url,
    body,
    keys: new Map([[deviceId, key]]),
    replayStore: new Map(),
  });
  if (!verification.ok) return sendJson(response, 401, { error: "unauthorized" });

  const nonceKey = NONCE_PREFIX + deviceId + ":" + request.headers["x-nonce"];
  if (redis) {
    const accepted = await redis.set(nonceKey, "1", { EX: NONCE_TTL_SECONDS, NX: true });
    if (accepted !== "OK") return sendJson(response, 401, { error: "replayed_request" });
  } else {
    if (localNonces.has(nonceKey)) return sendJson(response, 401, { error: "replayed_request" });
    localNonces.set(nonceKey, Date.now() + NONCE_TTL_SECONDS * 1000);
  }

  if (!await rateAllowed("device", deviceId, 30, 60)) {
    return sendJson(response, 429, { error: "rate_limited" });
  }
  if (!upstreamBase || !upstreamApiKey) {
    return sendJson(response, 503, { error: "proxy_not_configured" });
  }

  let requestJson;
  try { requestJson = JSON.parse(body.toString("utf8")); }
  catch { return sendJson(response, 400, { error: "invalid_json" }); }
  const operation = typeof requestJson.operation === "string"
    ? operations[requestJson.operation]
    : null;
  if (!operation) return sendJson(response, 400, { error: "operation_not_allowed" });

  const target = new URL(operation.path, upstreamBase);
  try {
    const upstreamResponse = await fetch(target, {
      method: String(operation.method).toUpperCase(),
      headers: {
        "Authorization": "Bearer " + upstreamApiKey,
        "Content-Type": "application/json",
        "Accept": "application/json",
      },
      body: JSON.stringify(requestJson.payload ?? {}),
      signal: AbortSignal.timeout(15_000),
      redirect: "error",
    });
    if (!upstreamResponse.ok) return sendJson(response, 502, { error: "upstream_request_failed" });
    const result = await upstreamResponse.text();
    if (Buffer.byteLength(result) > BODY_LIMIT) {
      return sendJson(response, 502, { error: "upstream_response_too_large" });
    }
    response.writeHead(200, {
      "Content-Type": upstreamResponse.headers.get("content-type") || "application/json",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    });
    return response.end(result);
  } catch {
    return sendJson(response, 502, { error: "upstream_unavailable" });
  }
}

const server = http.createServer(async (request, response) => {
  try {
    if (request.url === "/healthz" && request.method === "GET") {
      return sendJson(response, 200, { ok: true });
    }
    if (request.url === "/v1/integrity/challenge" && request.method === "POST") {
      return await handleIntegrityChallenge(request, response);
    }
    if (request.url === "/v1/integrity/verify" && request.method === "POST") {
      return await handleIntegrityVerify(request, response);
    }
    if (request.url === "/v1/proxy" && request.method === "POST") {
      return await handleSignedProxy(request, response);
    }
    return sendJson(response, 404, { error: "not_found" });
  } catch {
    return sendJson(response, 500, { error: "internal_error" });
  }
});

server.listen(PORT, HOST, () => {
  process.stdout.write(`security proxy listening on ${HOST}:${PORT}\n`);
});
