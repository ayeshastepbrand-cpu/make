import crypto from "node:crypto";
import { parseAdminEmailAllowlist } from "../../stream-proxy/admin-reset.mjs";
import { normalizeEmail, verifyPassword } from "../../stream-proxy/password-auth.mjs";

const DEFAULT_ORIGINS = [
  "https://makemytvapp.netlify.app",
  "https://makemytv.app",
  "https://www.makemytv.app",
  "https://gen-lang-client-0531953026.web.app",
];

const MAX_BODY_BYTES = 8 * 1024;
const CSRF_COOKIE_NAME = "makemytv_csrf";
const CSRF_TTL_SEC = 60 * 60; // 1 hour
const SESSION_TTL_SEC = 2 * 60 * 60; // 2 hours
const WINDOW_MS = 15 * 60 * 1000;
const NUMERIC_PIN_RE = /^\d{6,8}$/;

// Best-effort warm-instance rate limits and token revocations.
const loginIpHits = new Map();
const loginEmailHits = new Map();
const revokedJtis = new Map();

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const bufA = Buffer.from(a, "utf8");
  const bufB = Buffer.from(b, "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function sha256Equal(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const hashA = crypto.createHash("sha256").update(a, "utf8").digest();
  const hashB = crypto.createHash("sha256").update(b, "utf8").digest();
  return crypto.timingSafeEqual(hashA, hashB);
}

function checkLimit(map, key, max) {
  const now = Date.now();
  let entry = map.get(key);
  if (!entry || entry.resetAt <= now) {
    entry = { count: 0, resetAt: now + WINDOW_MS };
    map.set(key, entry);
  }
  entry.count += 1;
  return {
    allowed: entry.count <= max,
    retryAfterSec: Math.max(1, Math.ceil((entry.resetAt - now) / 1000)),
  };
}

function sweepRevoked(nowMs = Date.now()) {
  for (const [key, expMs] of revokedJtis.entries()) {
    if (expMs <= nowMs) revokedJtis.delete(key);
  }
}

function getAllowedOrigins() {
  const set = new Set(DEFAULT_ORIGINS);
  for (const envOrigin of [process.env.URL, process.env.DEPLOY_PRIME_URL, process.env.DEPLOY_URL]) {
    const cleaned = String(envOrigin || "").trim().replace(/\/+$/, "");
    if (cleaned && /^https?:\/\//i.test(cleaned)) set.add(cleaned);
  }
  const raw = process.env.ALLOWED_ORIGINS || "";
  for (const part of raw.split(",")) {
    const cleaned = part.trim().replace(/\/+$/, "");
    if (cleaned && cleaned !== "*") set.add(cleaned);
  }
  return set;
}

function getSigningKey() {
  const raw = (
    process.env.SESSION_SECRET ||
    process.env.RESET_TOKEN_SECRET ||
    process.env.STREAM_PROXY_SECRET ||
    ""
  ).trim();
  if (!raw) return null;
  return crypto.createHash("sha256").update(raw, "utf8").digest();
}

function hasPinConfig() {
  const pinHash = (process.env.ADMIN_PIN_HASH || "").trim();
  const pinPlain = (process.env.ADMIN_PIN || "").trim();
  return Boolean(pinHash || NUMERIC_PIN_RE.test(pinPlain));
}

async function verifyConfiguredAdminPin(pin) {
  if (!NUMERIC_PIN_RE.test(pin)) return false;
  const pinHash = (process.env.ADMIN_PIN_HASH || "").trim();
  if (pinHash) {
    return verifyPassword(pin, pinHash);
  }
  const pinPlain = (process.env.ADMIN_PIN || "").trim();
  if (NUMERIC_PIN_RE.test(pinPlain)) {
    return sha256Equal(pin, pinPlain);
  }
  return false;
}

function signToken(key, domain, payloadObj) {
  const encoded = Buffer.from(JSON.stringify(payloadObj), "utf8").toString("base64url");
  const sig = crypto
    .createHmac("sha256", key)
    .update(`${domain}:${encoded}`, "utf8")
    .digest("base64url");
  return `${encoded}.${sig}`;
}

function verifyToken(key, domain, token) {
  if (!token || typeof token !== "string" || token.length > 2048) return null;
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const [encoded, sig] = parts;
  if (!encoded || !sig) return null;
  const expectedSig = crypto
    .createHmac("sha256", key)
    .update(`${domain}:${encoded}`, "utf8")
    .digest("base64url");
  if (!constantTimeEqual(sig, expectedSig)) return null;
  try {
    const payload = JSON.parse(Buffer.from(encoded, "base64url").toString("utf8"));
    if (!payload || typeof payload !== "object") return null;
    if (typeof payload.exp !== "number" || payload.exp <= Math.floor(Date.now() / 1000)) return null;
    return payload;
  } catch {
    return null;
  }
}

function parseCookies(cookieHeader) {
  const out = {};
  if (typeof cookieHeader !== "string") return out;
  for (const part of cookieHeader.split(";")) {
    const eq = part.indexOf("=");
    if (eq <= 0) continue;
    const name = part.slice(0, eq).trim();
    const val = part.slice(eq + 1).trim();
    if (name) out[name] = val;
  }
  return out;
}

function buildCookie(name, value, maxAgeSec, event) {
  const proto = String(event.headers?.["x-forwarded-proto"] || "https").toLowerCase();
  const secureFlag = proto === "http" ? "" : "; Secure";
  return `${name}=${value}; Path=/; HttpOnly; SameSite=Lax; Max-Age=${maxAgeSec}${secureFlag}`;
}

function makeHeaders(origin, allowedOrigins) {
  const headers = {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "private, no-store",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "no-referrer",
    Vary: "Origin",
  };
  if (origin && allowedOrigins.has(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
    headers["Access-Control-Allow-Credentials"] = "true";
    headers["Access-Control-Allow-Methods"] = "GET, POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "Content-Type, Authorization, X-CSRF-Token";
  }
  return headers;
}

function jsonResponse(statusCode, payload, headers, extraHeaders = {}) {
  return {
    statusCode,
    headers: { ...headers, ...extraHeaders },
    body: JSON.stringify(payload),
  };
}

function extractClientIp(event) {
  return String(
    event.headers?.["x-nf-client-connection-ip"] ||
      (event.headers?.["x-forwarded-for"] || "").split(",")[0] ||
      "unknown"
  ).trim().slice(0, 64);
}

function extractBearerToken(event) {
  const authHeader = String(event.headers?.authorization || event.headers?.Authorization || "");
  if (!authHeader.startsWith("Bearer ")) return "";
  return authHeader.slice(7).trim();
}

function resolveAction(event) {
  const rawPath = String(event.rawUrl || event.path || "").split("?")[0].replace(/\/+$/, "");
  if (rawPath.endsWith("/api/auth/csrf") || rawPath.endsWith("/csrf")) return "csrf";
  if (rawPath.endsWith("/api/auth/login") || rawPath.endsWith("/login")) return "login";
  if (rawPath.endsWith("/api/auth/me") || rawPath.endsWith("/me")) return "me";
  if (rawPath.endsWith("/api/auth/logout") || rawPath.endsWith("/logout")) return "logout";
  const rawQueryAction = event.rawQuery ? new URLSearchParams(event.rawQuery).get("action") : "";
  const qAction = String(event.queryStringParameters?.action || rawQueryAction || "").trim().toLowerCase();
  if (["csrf", "login", "me", "logout"].includes(qAction)) return qAction;
  return "";
}

function parseJsonBody(event) {
  const contentType = String(event.headers?.["content-type"] || event.headers?.["Content-Type"] || "");
  if (contentType.split(";")[0].trim().toLowerCase() !== "application/json") {
    return { status: 415, error: "Requests must use Content-Type: application/json." };
  }
  const rawBody = typeof event.body === "string" ? event.body : "";
  if (Buffer.byteLength(rawBody, "utf8") > MAX_BODY_BYTES) {
    return { status: 413, error: "Request payload is too large." };
  }
  try {
    return { ok: true, data: rawBody ? JSON.parse(rawBody) : {} };
  } catch {
    return { status: 400, error: "Request body must be valid JSON." };
  }
}

export async function handler(event) {
  const allowedOrigins = getAllowedOrigins();
  const origin = (event.headers?.origin || event.headers?.Origin || "").trim().replace(/\/+$/, "");
  const headers = makeHeaders(origin, allowedOrigins);

  if (event.httpMethod === "OPTIONS") {
    if (origin && !allowedOrigins.has(origin)) {
      return { statusCode: 403, headers, body: "" };
    }
    return { statusCode: 204, headers, body: "" };
  }

  if (origin && !allowedOrigins.has(origin)) {
    return jsonResponse(403, { error: "Cross-origin request denied." }, headers);
  }

  const action = resolveAction(event);
  if (!action) {
    return jsonResponse(404, { error: "Auth route not found." }, headers);
  }

  const signingKey = getSigningKey();
  if (!signingKey || !hasPinConfig()) {
    return jsonResponse(
      503,
      {
        error:
          "Web Admin PIN login is not configured on Netlify yet. Add RESET_TOKEN_SECRET and ADMIN_PIN_HASH (or 6–8 digit ADMIN_PIN) in Netlify Site Environment Variables and redeploy — or sign in with Google on the Android app.",
      },
      headers
    );
  }

  const allowedAdmins = parseAdminEmailAllowlist(process.env.ADMIN_EMAIL || "");

  if (action === "csrf") {
    if (event.httpMethod !== "GET") {
      return jsonResponse(405, { error: "Method not allowed." }, headers, { Allow: "GET, OPTIONS" });
    }
    const exp = Math.floor(Date.now() / 1000) + CSRF_TTL_SEC;
    const nonce = crypto.randomBytes(16).toString("base64url");
    const csrfToken = signToken(signingKey, "admin-csrf", { n: nonce, exp });
    return jsonResponse(
      200,
      { ok: true, csrfToken },
      headers,
      { "Set-Cookie": buildCookie(CSRF_COOKIE_NAME, csrfToken, CSRF_TTL_SEC, event) }
    );
  }

  if (action === "me") {
    if (event.httpMethod !== "GET") {
      return jsonResponse(405, { error: "Method not allowed." }, headers, { Allow: "GET, OPTIONS" });
    }
    sweepRevoked();
    const token = extractBearerToken(event);
    const payload = verifyToken(signingKey, "admin-session", token);
    if (!payload || payload.role !== "admin" || !payload.jti) {
      return jsonResponse(401, { error: "Admin session is invalid or expired." }, headers);
    }
    const jtiHash = crypto.createHash("sha256").update(String(payload.jti), "utf8").digest("hex");
    if (revokedJtis.has(jtiHash)) {
      return jsonResponse(401, { error: "Admin session has been signed out." }, headers);
    }
    const email = normalizeEmail(payload.email);
    if (!allowedAdmins.has(email)) {
      return jsonResponse(403, { error: "Access restricted to authorized Admin accounts." }, headers);
    }
    return jsonResponse(
      200,
      {
        ok: true,
        user: {
          uid: `admin:${email}`,
          email,
          displayName: "MakeMyTV Admin",
          role: "admin",
          authMethod: "email_pin",
        },
      },
      headers
    );
  }

  if (event.httpMethod !== "POST") {
    return jsonResponse(405, { error: "Method not allowed." }, headers, { Allow: "POST, OPTIONS" });
  }

  if (action === "logout") {
    const token = extractBearerToken(event);
    const payload = verifyToken(signingKey, "admin-session", token);
    if (payload && payload.jti && typeof payload.exp === "number") {
      const jtiHash = crypto.createHash("sha256").update(String(payload.jti), "utf8").digest("hex");
      revokedJtis.set(jtiHash, payload.exp * 1000);
    }
    return jsonResponse(
      200,
      { ok: true },
      headers,
      { "Set-Cookie": buildCookie(CSRF_COOKIE_NAME, "", 0, event) }
    );
  }

  // POST /api/auth/login — enforce CSRF double-submit verification.
  const csrfHeader = String(event.headers?.["x-csrf-token"] || event.headers?.["X-CSRF-Token"] || "").trim();
  const cookies = parseCookies(event.headers?.cookie || event.headers?.Cookie || "");
  const csrfCookie = String(cookies[CSRF_COOKIE_NAME] || "").trim();
  if (!csrfHeader || !csrfCookie || !constantTimeEqual(csrfHeader, csrfCookie) || !verifyToken(signingKey, "admin-csrf", csrfHeader)) {
    return jsonResponse(
      403,
      { error: "Security token expired or missing. Please refresh and try again.", code: "CSRF_INVALID" },
      headers
    );
  }

  const parsed = parseJsonBody(event);
  if (!parsed.ok) {
    return jsonResponse(parsed.status, { error: parsed.error }, headers);
  }

  const clientIp = extractClientIp(event);
  const ipCheck = checkLimit(loginIpHits, clientIp, 10);
  if (!ipCheck.allowed) {
    return jsonResponse(
      429,
      { error: "Too many login attempts. Please wait before trying again." },
      headers,
      { "Retry-After": String(ipCheck.retryAfterSec) }
    );
  }

  const email = normalizeEmail(parsed.data?.email);
  const password = typeof parsed.data?.password === "string" ? parsed.data.password.trim() : "";
  if (!email || !email.includes("@")) {
    return jsonResponse(400, { error: "Enter a valid admin email address." }, headers);
  }
  if (!NUMERIC_PIN_RE.test(password)) {
    return jsonResponse(400, { error: "Enter your 6 to 8 digit numeric PIN." }, headers);
  }

  const emailCheck = checkLimit(loginEmailHits, email, 5);
  if (!emailCheck.allowed) {
    return jsonResponse(
      429,
      { error: "Too many failed attempts for this email. Please wait before trying again." },
      headers,
      { "Retry-After": String(emailCheck.retryAfterSec) }
    );
  }

  const isAllowed = allowedAdmins.has(email);
  const pinValid = await verifyConfiguredAdminPin(password);
  if (!isAllowed || !pinValid) {
    return jsonResponse(401, { error: "Invalid admin email or PIN." }, headers);
  }

  const exp = Math.floor(Date.now() / 1000) + SESSION_TTL_SEC;
  const jti = crypto.randomBytes(16).toString("base64url");
  const token = signToken(signingKey, "admin-session", {
    email,
    role: "admin",
    authMethod: "email_pin",
    jti,
    exp,
  });

  return jsonResponse(
    200,
    {
      ok: true,
      token,
      expiresInSec: SESSION_TTL_SEC,
      user: {
        uid: `admin:${email}`,
        email,
        displayName: "MakeMyTV Admin",
        role: "admin",
        authMethod: "email_pin",
      },
    },
    headers
  );
}
