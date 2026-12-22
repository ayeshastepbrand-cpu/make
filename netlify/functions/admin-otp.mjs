import crypto from "node:crypto";
import { createAdminOtpService } from "../../stream-proxy/admin-otp.mjs";
import { parseAdminEmailAllowlist } from "../../stream-proxy/admin-reset.mjs";
import { loadSmtpConfigFromEnv, sendSmtpMail } from "../../stream-proxy/mailer.mjs";
import { normalizeEmail } from "../../stream-proxy/password-auth.mjs";

const DEFAULT_ORIGINS = [
  "https://makemytvapp.netlify.app",
  "https://makemytv.app",
  "https://www.makemytv.app",
  "https://gen-lang-client-0531953026.web.app",
];

const MAX_BODY_BYTES = 8 * 1024;
const GENERIC_OTP_MESSAGE =
  "If this email is authorized for Admin access, a 6-digit OTP has been sent. Please check your inbox.";

// Best-effort warm-instance rate limiters and single-use cache (reused across warm invocations).
const WINDOW_MS = 15 * 60 * 1000;
const reqIpHits = new Map();
const reqEmailHits = new Map();
const verifyIpHits = new Map();
const verifyEmailHits = new Map();

let cachedServiceKey = null;
let cachedService = null;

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
  const raw = process.env.ALLOWED_ORIGINS || "";
  for (const part of raw.split(",")) {
    const cleaned = part.trim().replace(/\/+$/, "");
    if (cleaned && cleaned !== "*") set.add(cleaned);
  }
  return set;
}

function getConfiguredSecretRaw() {
  return (
    process.env.OTP_SECRET ||
    process.env.RESET_TOKEN_SECRET ||
    process.env.STREAM_PROXY_SECRET ||
    ""
  ).trim();
}

function getOtpService() {
  const rawSecret = getConfiguredSecretRaw();
  if (!rawSecret) return null;
  const allowlistRaw = (process.env.ADMIN_EMAIL || "").trim();
  const cacheTag = `${rawSecret}::${allowlistRaw}`;
  if (cachedService && cachedServiceKey === cacheTag) {
    return cachedService;
  }
  const secretKey = crypto.createHash("sha256").update(rawSecret, "utf8").digest();
  cachedService = createAdminOtpService({
    otpSecretKey: secretKey,
    adminEmails: parseAdminEmailAllowlist(allowlistRaw),
  });
  cachedServiceKey = cacheTag;
  return cachedService;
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
    headers["Access-Control-Allow-Methods"] = "GET, POST, OPTIONS";
    headers["Access-Control-Allow-Headers"] = "Content-Type, Authorization";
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
  if (rawPath.endsWith("/api/admin/otp/request") || rawPath.endsWith("/request")) return "request";
  if (rawPath.endsWith("/api/admin/otp/verify") || rawPath.endsWith("/verify")) return "verify";
  if (rawPath.endsWith("/api/admin/otp/me") || rawPath.endsWith("/me")) return "me";
  if (rawPath.endsWith("/api/admin/otp/logout") || rawPath.endsWith("/logout")) return "logout";
  const rawQueryAction = event.rawQuery ? new URLSearchParams(event.rawQuery).get("action") : "";
  const qAction = String(event.queryStringParameters?.action || rawQueryAction || "").trim().toLowerCase();
  if (["request", "verify", "me", "logout"].includes(qAction)) return qAction;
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
    return jsonResponse(404, { error: "Admin OTP route not found." }, headers);
  }

  const otpService = getOtpService();
  if (!otpService) {
    return jsonResponse(
      503,
      {
        error:
          "Admin Email OTP secret is not configured on Netlify yet. Add RESET_TOKEN_SECRET (or OTP_SECRET), SMTP_HOST, SMTP_PORT, SMTP_SECURE, SMTP_USER, SMTP_PASS (16-char Google App Password), and ADMIN_EMAIL in Netlify Site Environment Variables and redeploy.",
      },
      headers
    );
  }

  if (action === "me") {
    if (event.httpMethod !== "GET") {
      return jsonResponse(405, { error: "Method not allowed." }, headers, { Allow: "GET, OPTIONS" });
    }
    const token = extractBearerToken(event);
    const sessionUser = otpService.verifySessionToken(token);
    if (!sessionUser) {
      return jsonResponse(401, { error: "Admin session is invalid or expired." }, headers);
    }
    return jsonResponse(
      200,
      {
        ok: true,
        user: {
          uid: sessionUser.uid,
          email: sessionUser.email,
          displayName: sessionUser.displayName,
          role: sessionUser.role,
          authMethod: sessionUser.authMethod,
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
    if (token) otpService.revokeSessionToken(token);
    return jsonResponse(200, { ok: true }, headers);
  }

  const parsed = parseJsonBody(event);
  if (!parsed.ok) {
    return jsonResponse(parsed.status, { error: parsed.error }, headers);
  }

  const clientIp = extractClientIp(event);

  if (action === "request") {
    const ipCheck = checkLimit(reqIpHits, clientIp, 5);
    if (!ipCheck.allowed) {
      return jsonResponse(
        429,
        { error: "Too many OTP requests. Please try again later." },
        headers,
        { "Retry-After": String(ipCheck.retryAfterSec) }
      );
    }

    const email = normalizeEmail(parsed.data?.email);
    if (!email || !email.includes("@")) {
      return jsonResponse(400, { error: "Please enter a valid admin email address." }, headers);
    }

    const emailCheck = checkLimit(reqEmailHits, email, 3);
    if (!emailCheck.allowed) {
      return jsonResponse(
        429,
        { error: "Please wait before requesting another OTP for this email." },
        headers,
        { "Retry-After": String(emailCheck.retryAfterSec) }
      );
    }

    // Check SMTP configuration before issuing/allowlist-checking so missing SMTP never leaks admin emails.
    const smtpConfig = loadSmtpConfigFromEnv(process.env);
    if (!smtpConfig.configured) {
      return jsonResponse(
        503,
        {
          error:
            "Gmail SMTP is not linked on Netlify yet. Add SMTP_USER (your Gmail), SMTP_PASS (16-char Google App Password), and RESET_TOKEN_SECRET in Netlify Environment Variables and redeploy.",
        },
        headers
      );
    }

    const issued = otpService.issueOtpChallenge(email);
    if (issued.shouldSendEmail && issued.otp) {
      try {
        await sendSmtpMail(smtpConfig, {
          to: issued.email,
          subject: "MakeMyTV Control Center — Your Admin OTP Code",
          text: [
            "Hello,",
            "",
            "Your one-time verification code for MakeMyTV Control Center Admin access is:",
            "",
            `    ${issued.otp}`,
            "",
            "This 6-digit OTP expires in 10 minutes and can only be used once.",
            "If you did not request this code, you can safely ignore this email.",
          ].join("\n"),
        });
      } catch (err) {
        const safeCode = err && typeof err.message === "string" && /^SMTP error \d{3}$/.test(err.message)
          ? err.message
          : "SMTP connection/auth failed";
        console.warn("Admin OTP email delivery failed on Netlify function:", safeCode);
        return jsonResponse(
          502,
          {
            error:
              "Could not send OTP email via Gmail SMTP. Check SMTP_HOST (smtp.gmail.com), SMTP_PORT (587 with SMTP_SECURE=false or 465 with SMTP_SECURE=true), SMTP_USER, and your 16-character Google App Password in Netlify Environment Variables.",
          },
          headers
        );
      }
    }

    return jsonResponse(
      200,
      {
        ok: true,
        challenge: issued.challenge,
        expiresInSec: issued.expiresInSec,
        message: GENERIC_OTP_MESSAGE,
      },
      headers
    );
  }

  if (action === "verify") {
    const ipCheck = checkLimit(verifyIpHits, clientIp, 10);
    if (!ipCheck.allowed) {
      return jsonResponse(
        429,
        { error: "Too many verification attempts. Please try again later." },
        headers,
        { "Retry-After": String(ipCheck.retryAfterSec) }
      );
    }

    const email = normalizeEmail(parsed.data?.email);
    const otp = typeof parsed.data?.otp === "string" ? parsed.data.otp.trim() : "";
    const challenge = typeof parsed.data?.challenge === "string" ? parsed.data.challenge.trim() : "";

    if (!email || !email.includes("@")) {
      return jsonResponse(400, { error: "Please enter a valid admin email address." }, headers);
    }

    const emailCheck = checkLimit(verifyEmailHits, email, 5);
    if (!emailCheck.allowed) {
      return jsonResponse(
        429,
        { error: "Too many OTP verification attempts for this email. Please wait before trying again." },
        headers,
        { "Retry-After": String(emailCheck.retryAfterSec) }
      );
    }

    const result = otpService.verifyOtpAndIssueSession({ email, otp, challenge });
    if (!result.ok) {
      return jsonResponse(401, { error: result.error }, headers);
    }

    return jsonResponse(
      200,
      {
        ok: true,
        token: result.token,
        expiresInSec: result.expiresInSec,
        user: result.user,
      },
      headers
    );
  }

  return jsonResponse(404, { error: "Admin OTP route not found." }, headers);
}
