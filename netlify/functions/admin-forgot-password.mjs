import crypto from "node:crypto";
import { createAdminResetService, parseAdminEmailAllowlist } from "../../stream-proxy/admin-reset.mjs";
import { loadSmtpConfigFromEnv, sendSmtpMail } from "../../stream-proxy/mailer.mjs";
import { normalizeEmail } from "../../stream-proxy/password-auth.mjs";

const DEFAULT_ORIGINS = [
  "https://makemytvapp.netlify.app",
  "https://makemytv.app",
  "https://www.makemytv.app",
  "https://gen-lang-client-0531953026.web.app",
];

const MAX_BODY_BYTES = 8 * 1024;
const GENERIC_MESSAGE =
  "If this admin email is registered, a reset link has been sent. Please check your email.";

// Best-effort warm-instance rate limiters (deploy stream-proxy on Cloud Run for durable multi-instance limits).
const ipHits = new Map();
const emailHits = new Map();
const WINDOW_MS = 15 * 60 * 1000;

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

function getResetSecretKey() {
  const raw = (process.env.RESET_TOKEN_SECRET || process.env.STREAM_PROXY_SECRET || "").trim();
  if (raw.length > 0) {
    return crypto.createHash("sha256").update(raw, "utf8").digest();
  }
  console.warn("RESET_TOKEN_SECRET is not set in Netlify environment variables; using an ephemeral key.");
  return crypto.randomBytes(32);
}

function buildResetUrl(token) {
  const configuredResetUrl = (process.env.APP_RESET_URL || "").trim();
  if (configuredResetUrl && /^https?:\/\//i.test(configuredResetUrl)) {
    const sep = configuredResetUrl.includes("?") ? "&" : "?";
    return `${configuredResetUrl}${sep}token=${encodeURIComponent(token)}`;
  }
  const publicBase = (process.env.PUBLIC_APP_URL || "https://makemytvapp.netlify.app").trim().replace(/\/+$/, "");
  return `${publicBase}/admin/forgot-password/?token=${encodeURIComponent(token)}`;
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
    headers["Access-Control-Allow-Methods"] = "POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "Content-Type";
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

  if (event.httpMethod !== "POST") {
    return jsonResponse(405, { error: "Method not allowed." }, headers, { Allow: "POST, OPTIONS" });
  }

  const contentType = String(event.headers?.["content-type"] || event.headers?.["Content-Type"] || "");
  if (contentType.split(";")[0].trim().toLowerCase() !== "application/json") {
    return jsonResponse(415, { error: "Requests must use Content-Type: application/json." }, headers);
  }

  const rawBody = typeof event.body === "string" ? event.body : "";
  if (Buffer.byteLength(rawBody, "utf8") > MAX_BODY_BYTES) {
    return jsonResponse(413, { error: "Request payload is too large." }, headers);
  }

  let body;
  try {
    body = rawBody ? JSON.parse(rawBody) : {};
  } catch {
    return jsonResponse(400, { error: "Request body must be valid JSON." }, headers);
  }

  const clientIp = String(
    event.headers?.["x-nf-client-connection-ip"] ||
      (event.headers?.["x-forwarded-for"] || "").split(",")[0] ||
      "unknown"
  ).trim().slice(0, 64);

  const ipCheck = checkLimit(ipHits, clientIp, 5);
  if (!ipCheck.allowed) {
    return jsonResponse(
      429,
      { error: "Too many reset requests. Please try again later." },
      headers,
      { "Retry-After": String(ipCheck.retryAfterSec) }
    );
  }

  const email = normalizeEmail(body?.email);
  if (!email || !email.includes("@")) {
    return jsonResponse(400, { error: "Please enter a valid admin email address." }, headers);
  }

  const emailCheck = checkLimit(emailHits, email, 3);
  if (!emailCheck.allowed) {
    return jsonResponse(
      429,
      { error: "Please wait before requesting another reset link for this email." },
      headers,
      { "Retry-After": String(emailCheck.retryAfterSec) }
    );
  }

  const smtpConfig = loadSmtpConfigFromEnv(process.env);
  if (!smtpConfig.configured) {
    return jsonResponse(
      503,
      {
        error:
          "Gmail SMTP is not linked on Netlify yet. Add SMTP_USER (your Gmail), SMTP_PASS (16-char Google App Password), and RESET_TOKEN_SECRET in Netlify Site Environment Variables and redeploy.",
      },
      headers
    );
  }

  const resetService = createAdminResetService({
    resetSecretKey: getResetSecretKey(),
    adminEmails: parseAdminEmailAllowlist(process.env.ADMIN_EMAIL || ""),
  });

  if (resetService.isAdminEmail(email)) {
    const issued = resetService.issueToken(email);
    if (issued) {
      const resetUrl = buildResetUrl(issued.token);
      try {
        await sendSmtpMail(smtpConfig, {
          to: email,
          subject: "MakeMyTV Control Center — PIN Reset Link",
          text: [
            "Hello,",
            "",
            "We received a request to reset your MakeMyTV Control Center PIN.",
            "Open the link below to set a new 6–8 digit PIN (valid for 15 minutes and single-use only):",
            "",
            resetUrl,
            "",
            "Or copy this reset token into the app:",
            issued.token,
            "",
            "If you did not request this, you can safely ignore this email.",
          ].join("\n"),
        });
      } catch {
        console.warn("Admin password reset email delivery failed on Netlify function.");
      }
    }
  }

  return jsonResponse(200, { ok: true, message: GENERIC_MESSAGE }, headers);
}
