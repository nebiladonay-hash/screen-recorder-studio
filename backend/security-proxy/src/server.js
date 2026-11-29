import http from "node:http";
import { parseDeviceKeys, verifySignedRequest } from "./security.js";

const PORT = Number(process.env.PORT || 8080);
const HOST = process.env.HOST || "127.0.0.1";
const BODY_LIMIT = 1_048_576;
const WINDOW_SECONDS = 60;
const MAX_REQUESTS_PER_WINDOW = 30;
const replayStore = new Map();
const rateBuckets = new Map();

const upstreamBase = process.env.UPSTREAM_API_BASE_URL
  ? new URL(process.env.UPSTREAM_API_BASE_URL)
  : null;
const upstreamApiKey = process.env.UPSTREAM_API_KEY || "";
const operations = JSON.parse(process.env.UPSTREAM_OPERATIONS_JSON || "{}");
const deviceKeys = parseDeviceKeys(process.env.DEVICE_HMAC_KEYS_JSON || "{}");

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

function allowRate(deviceId, nowSeconds) {
  const current = rateBuckets.get(deviceId);
  if (!current || nowSeconds - current.startedAt >= WINDOW_SECONDS) {
    rateBuckets.set(deviceId, { startedAt: nowSeconds, count: 1 });
    return true;
  }
  current.count += 1;
  return current.count <= MAX_REQUESTS_PER_WINDOW;
}

const server = http.createServer(async (request, response) => {
  if (request.url === "/healthz" && request.method === "GET") {
    return sendJson(response, 200, { ok: true });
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
