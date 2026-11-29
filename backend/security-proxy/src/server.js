import http from "node:http";
import { GoogleAuth } from "google-auth-library";
import { createIntegrityChallenge, consumeIntegrityChallenge, expectedIntegrityRequestHash, validateIntegrityPayload } from "./integrity.js";
import { parseDeviceKeys, verifySignedRequest } from "./security.js";

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || "127.0.0.1";
const BODY_LIMIT = 1_048_576;
const WINDOW_SECONDS = 60;
const MAX_REQUESTS_PER_WINDOW = 30;
const replayStore = new Map();
const rateBuckets = new Map();
const integrityRateBuckets = new Map();

const upstreamBase = process.env.UPSTREAM_API_BASE_URL
  ? new URL(process.env.UPSTREAM_API_BASE_URL)
  : null;
const upstreamApiKey = process.env.UPSTREAM_API_KEY || "";
const operations = JSON.parse(process.env.UPSTREAM_OPERATIONS_JSON || "{}");
const deviceKeys = parseDeviceKeys(process.env.DEVICE_HMAC_KEYS_JSON || "{}");
const integrityPackageName = process.env.PLAY_INTEGRITY_PACKAGE_NAME || "";
const integrityCertificateSha256 = process.env.PLAY_INTEGRITY_CERT_SHA256 || "";
const integrityRequireLicensed = process.env.PLAY_INTEGRITY_REQUIRE_LICENSED !== "false";
const integrityRequireDevice = process.env.PLAY_INTEGRITY_REQUIRE_DEVICE !== "false";
const googleAuth = new GoogleAuth({ scopes: ["https://www.googleapis.com/auth/playintegrity"] });

if (upstreamBase && upstreamBase.protocol !== "https:") {
  throw new Error("UPSTREAM_API_BASE_URL must use HTTPS.");
}
for (const [operation, config] of Object.entries(operations)) {
  if (
    !/^[A-Za-z0-9_-]{1,40}$/.test(operation) ||
    !config ||
    typeof config.path !== "string" ||
    !config.path.startsWith("/") ||
    config.path.startsWith("//") ||
    !["POST", "PUT"].includes(String(config.method).toUpperCase())
  ) {
    throw new Error("Invalid UPSTREAM_OPERATIONS_JSON allowlist entry.");
  }
  const target = new URL(config.path, upstreamBase || "https://invalid.example");
  if (upstreamBase && target.origin !== upstreamBase.origin) {
    throw new Error("Configured upstream operation escaped the fixed upstream origin.");
  }
}

function sendJson(response, status, payload) {
  const data = Buffer.from(JSON.stringify(payload));
  response.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": data.length,
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
  });
  response.end(data);
}

function readBody(request) {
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

function allowIntegrityRate(ip, nowSeconds) {
  const current = integrityRateBuckets.get(ip);
  if (!current || nowSeconds - current.startedAt >= 60) {
    integrityRateBuckets.set(ip, { startedAt: nowSeconds, count: 1 });
    return true;
  }
  current.count += 1;
  return current.count <= 20;
}
function allowRate(deviceId, nowSeconds) {
  const current = rateBuckets.get(deviceId);
  if (!current || nowSeconds - current.startedAt >= WINDOW_SECONDS) {
    rateBuckets.set(deviceId, { startedAt: nowSeconds, count: 1 });
    return true;
  }
  current.count += 1;
  return current.count <= MAX_REQUESTS_PER_WINDOW;
}

async function decodePlayIntegrityToken(token) {
  const client = await googleAuth.getClient();
  const tokenResult = await client.getAccessToken();
  const accessToken = typeof tokenResult === "string" ? tokenResult : tokenResult?.token;
  if (!accessToken) throw new Error("google_auth_unavailable");
  const endpoint = "https://playintegrity.googleapis.com/v1/" + encodeURIComponent(integrityPackageName) + ":decodeIntegrityToken";
  const result = await fetch(endpoint, {
    method: "POST",
    headers: { "Authorization": "Bearer " + accessToken, "Content-Type": "application/json" },
    body: JSON.stringify({ integrity_token: token }),
    signal: AbortSignal.timeout(15_000),
  });
  if (!result.ok) throw new Error("google_integrity_decode_failed");
  const decoded = await result.json();
  return decoded.tokenPayloadExternal;
}

const server = http.createServer(async (request, response) => {
  if (request.url === "/healthz" && request.method === "GET") {
    return sendJson(response, 200, { ok: true });
  }

  if (request.url === "/v1/integrity/challenge" && request.method === "POST") {
    const tlsActive = Boolean(request.socket.encrypted) || (process.env.TRUSTED_TLS_TERMINATION === "true" && request.headers["x-forwarded-proto"] === "https");
    if (!tlsActive) return sendJson(response, 400, { error: "https_required" });
    if (!allowIntegrityRate(request.socket.remoteAddress || "unknown", Math.floor(Date.now() / 1000))) return sendJson(response, 429, { error: "rate_limited" });
    let raw;
    try { raw = await readBody(request); } catch { return sendJson(response, 400, { error: "invalid_request_body" }); }
    let input;
    try { input = JSON.parse(raw.toString("utf8")); } catch { return sendJson(response, 400, { error: "invalid_json" }); }
    try { return sendJson(response, 200, createIntegrityChallenge(input.deviceId)); }
    catch { return sendJson(response, 400, { error: "invalid_device_id" }); }
  }

  if (request.url === "/v1/integrity/verify" && request.method === "POST") {
    const tlsActive = Boolean(request.socket.encrypted) || (process.env.TRUSTED_TLS_TERMINATION === "true" && request.headers["x-forwarded-proto"] === "https");
    if (!tlsActive) return sendJson(response, 400, { error: "https_required" });
    if (!allowIntegrityRate(request.socket.remoteAddress || "unknown", Math.floor(Date.now() / 1000))) return sendJson(response, 429, { error: "rate_limited" });
    if (!integrityPackageName || !/^[a-f0-9]{64}$/i.test(integrityCertificateSha256)) {
      return sendJson(response, 503, { error: "play_integrity_not_configured" });
    }
    let raw;
    try { raw = await readBody(request); } catch { return sendJson(response, 400, { error: "invalid_request_body" }); }
    let input;
    try { input = JSON.parse(raw.toString("utf8")); } catch { return sendJson(response, 400, { error: "invalid_json" }); }
    if (typeof input.integrityToken !== "string" || input.integrityToken.length < 100 || input.integrityToken.length > 20000 || typeof input.challenge !== "string" || typeof input.deviceId !== "string" || typeof input.requestHash !== "string") {
      return sendJson(response, 400, { error: "invalid_integrity_request" });
    }
    if (!consumeIntegrityChallenge(input.challenge, input.deviceId)) {
      return sendJson(response, 401, { error: "challenge_invalid_or_expired" });
    }
    const expectedHash = expectedIntegrityRequestHash({ packageName: integrityPackageName, deviceId: input.deviceId, challenge: input.challenge });
    if (input.requestHash !== expectedHash) return sendJson(response, 401, { error: "request_hash_mismatch" });
    try {
      const payload = await decodePlayIntegrityToken(input.integrityToken);
      const verdict = validateIntegrityPayload(payload, {
        packageName: integrityPackageName,
        certificateSha256: integrityCertificateSha256,
        requireLicensed: integrityRequireLicensed,
        requireDeviceIntegrity: integrityRequireDevice,
      });
      if (verdict.requestPackageName !== integrityPackageName || verdict.requestHash !== expectedHash || !verdict.appRecognized || !verdict.deviceRecognized || !verdict.licensed) {
        return sendJson(response, 403, { error: "integrity_verdict_rejected" });
      }
      return sendJson(response, 200, { attested: true, appRecognized: true, deviceRecognized: true, licensed: true });
    } catch {
      return sendJson(response, 502, { error: "integrity_verification_unavailable" });
    }
  }
  if (request.url !== "/v1/proxy" || request.method !== "POST") {
    return sendJson(response, 404, { error: "not_found" });
  }

  const trustedTlsProxy = process.env.TRUSTED_TLS_TERMINATION === "true";
  const tlsIsActive = Boolean(request.socket.encrypted) ||
    (trustedTlsProxy && request.headers["x-forwarded-proto"] === "https");
  if (!tlsIsActive) return sendJson(response, 400, { error: "https_required" });

  let body;
  try {
    body = await readBody(request);
  } catch (error) {
    return sendJson(response, error.statusCode || 400, { error: "invalid_request_body" });
  }

  const nowSeconds = Math.floor(Date.now() / 1000);
  const verification = verifySignedRequest({
    headers: request.headers,
    method: request.method,
    path: request.url,
    body,
    keys: deviceKeys,
    replayStore,
    nowSeconds,
  });
  if (!verification.ok) {
    return sendJson(response, 401, { error: "unauthorized" });
  }
  if (!allowRate(verification.deviceId, nowSeconds)) {
    return sendJson(response, 429, { error: "rate_limited" });
  }
  if (!upstreamBase || !upstreamApiKey) {
    return sendJson(response, 503, { error: "proxy_not_configured" });
  }

  let requestJson;
  try {
    requestJson = JSON.parse(body.toString("utf8"));
  } catch {
    return sendJson(response, 400, { error: "invalid_json" });
  }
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

    if (!upstreamResponse.ok) {
      // Do not relay provider error bodies, which may contain internal details.
      return sendJson(response, 502, { error: "upstream_request_failed" });
    }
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
});

server.listen(PORT, HOST, () => {
  // Log only bind details. Never log keys, signed headers, request bodies or provider responses.
  process.stdout.write(`security proxy listening on ${HOST}:${PORT}\n`);
});
