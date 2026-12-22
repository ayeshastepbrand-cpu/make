import http from "node:http";
import https from "node:https";
import { pathToFileURL } from "node:url";
import { AuthError, createFirebaseTokenVerifier } from "./auth.mjs";
import { isHlsPlaylist, rewriteHlsManifest } from "./hls.mjs";
import {
  AuthRequestError,
  createPasswordAuthService,
  evaluatePasswordPolicy,
  normalizeEmail,
  verifyCsrfAndOrigin,
} from "./password-auth.mjs";
import { createAdminResetService, parseAdminEmailAllowlist } from "./admin-reset.mjs";
import { createAdminOtpService } from "./admin-otp.mjs";
import { createUserOtpService, isValidUserEmail } from "./user-otp.mjs";
import { loadSmtpConfigFromEnv, sendSmtpMail } from "./mailer.mjs";
import {
  ProxyValidationError,
  createRateLimiter,
  createWindowRateLimiter,
  defaultLookupAll,
  deriveSecretKey,
  isAllowedMediaContentType,
  isValidRangeHeader,
  openStreamToken,
  parseHostAllowlist,
  sealStreamToken,
  validateAndResolveUrl,
} from "./security.mjs";

const MAX_SESSION_BODY_BYTES = 8 * 1024;
const MAX_PLAYLIST_BYTES = 5 * 1024 * 1024;
const MAX_REDIRECTS = 5;
const UPSTREAM_TIMEOUT_MS = 15_000;

const SAFE_FORWARD_RESPONSE_HEADERS = [
  "content-type",
  "content-length",
  "content-range",
  "accept-ranges",
  "etag",
  "last-modified",
];

function parseAllowedOrigins(raw) {
  if (!raw || typeof raw !== "string") return new Set();
  const out = new Set();
  for (const part of raw.split(",")) {
    const trimmed = part.trim().replace(/\/+$/, "");
    if (!trimmed || trimmed === "*") continue;
    try {
      const u = new URL(trimmed);
      if (u.protocol === "https:" || u.protocol === "http:") {
        out.add(u.origin);
      }
    } catch {
      // Ignore malformed origins
    }
  }
  return out;
}

const AUTH_PATHS = new Set([
  "/api/auth/csrf",
  "/api/auth/register",
  "/api/auth/login",
  "/api/auth/logout",
  "/api/auth/me",
  "/api/admin/forgot-password",
  "/api/admin/reset-password",
  "/api/admin/otp/request",
  "/api/admin/otp/verify",
  "/api/admin/otp/me",
  "/api/admin/otp/logout",
  "/api/auth/otp/request",
  "/api/auth/otp/verify",
  "/api/auth/otp/me",
  "/api/auth/otp/logout",
]);

function verifyOriginIfPresent(req, allowedOrigins) {
  const origin = req.headers.origin;
  if (typeof origin !== "string" || origin.trim().length === 0) return;
  let originHost = "";
  try {
    originHost = new URL(origin).host.toLowerCase();
  } catch {
    throw new AuthRequestError(403, "Invalid request origin.", { code: "BAD_ORIGIN" });
  }
  const rawHost = typeof req.headers["x-forwarded-host"] === "string"
    ? req.headers["x-forwarded-host"].split(",")[0].trim().toLowerCase()
    : typeof req.headers.host === "string"
      ? req.headers.host.trim().toLowerCase()
      : "";
  const isSameOrigin = rawHost.length > 0 && originHost === rawHost;
  if (!isSameOrigin && !allowedOrigins.has(origin)) {
    throw new AuthRequestError(403, "Cross-origin request denied.", { code: "BAD_ORIGIN" });
  }
}

function applySecurityAndCorsHeaders(req, res, allowedOrigins) {
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("Referrer-Policy", "no-referrer");
  res.setHeader("X-Frame-Options", "DENY");
  res.setHeader("Vary", "Origin");

  const origin = req.headers.origin;
  if (typeof origin === "string" && allowedOrigins.has(origin)) {
    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Access-Control-Allow-Credentials", "true");
    res.setHeader("Access-Control-Allow-Methods", "GET, HEAD, POST, OPTIONS");
    res.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Range, X-CSRF-Token");
    res.setHeader(
      "Access-Control-Expose-Headers",
      "Content-Length, Content-Range, Accept-Ranges, Content-Type, Retry-After"
    );
    res.setHeader("Access-Control-Max-Age", "600");
  }
}

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  if (res.headersSent) return;
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(body),
    "Cache-Control": "private, no-store",
    ...extraHeaders,
  });
  res.end(body);
}

function getClientIp(req, trustProxy) {
  if (trustProxy) {
    const xff = req.headers["x-forwarded-for"];
    if (typeof xff === "string" && xff.trim().length > 0) {
      return xff.split(",")[0].trim().slice(0, 64);
    }
  }
  return (req.socket?.remoteAddress || "unknown").slice(0, 64);
}

function requireJsonContentType(req) {
  const ct = typeof req.headers["content-type"] === "string" ? req.headers["content-type"] : "";
  const mime = ct.split(";")[0].trim().toLowerCase();
  if (mime !== "application/json") {
    throw new AuthRequestError(415, "Requests must use Content-Type: application/json.");
  }
}

function readJsonBody(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on("data", (chunk) => {
      total += chunk.length;
      if (total > maxBytes) {
        req.destroy();
        reject(new ProxyValidationError(413, "Request payload is too large."));
        return;
      }
      chunks.push(chunk);
    });
    req.on("error", () => reject(new ProxyValidationError(400, "Failed to read request body.")));
    req.on("end", () => {
      try {
        const text = Buffer.concat(chunks).toString("utf8").trim();
        resolve(text ? JSON.parse(text) : {});
      } catch {
        reject(new ProxyValidationError(400, "Request body must be valid JSON."));
      }
    });
  });
}

function readStreamWithLimit(stream, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    stream.on("data", (chunk) => {
      total += chunk.length;
      if (total > maxBytes) {
        stream.destroy();
        reject(new ProxyValidationError(502, "Playlist response exceeds allowed size."));
        return;
      }
      chunks.push(chunk);
    });
    stream.on("error", (err) => reject(err));
    stream.on("end", () => resolve(Buffer.concat(chunks)));
  });
}

function computePublicBaseUrl(req, configuredBase) {
  if (configuredBase) return configuredBase.replace(/\/+$/, "");
  const forwardedProto = typeof req.headers["x-forwarded-proto"] === "string"
    ? req.headers["x-forwarded-proto"].split(",")[0].trim().toLowerCase()
    : "";
  const proto = forwardedProto === "https" || forwardedProto === "http" ? forwardedProto : "http";
  const host = typeof req.headers.host === "string" && /^[a-zA-Z0-9.\-:\[\]]+$/.test(req.headers.host)
    ? req.headers.host
    : "localhost";
  return `${proto}://${host}`;
}

function requestPinnedUpstream({ url, address, family, method, rangeHeader, timeoutMs }) {
  return new Promise((resolve, reject) => {
    const isHttps = url.protocol === "https:";
    const transport = isHttps ? https : http;
    const headers = {
      "User-Agent": "MakeMyTV-StreamProxy/1.0",
      "Accept-Encoding": "identity",
      Host: url.host,
    };
    if (rangeHeader) {
      headers.Range = rangeHeader;
    }

    const reqOptions = {
      protocol: url.protocol,
      hostname: url.hostname,
      port: url.port || (isHttps ? 443 : 80),
      path: `${url.pathname}${url.search}`,
      method,
      headers,
      timeout: timeoutMs,
      // Pin outbound connection strictly to the already-validated IP address to prevent DNS rebinding.
      lookup: (_hostname, _opts, cb) => {
        if (typeof _opts === "function") {
          _opts(null, address, family);
        } else if (_opts && _opts.all) {
          cb(null, [{ address, family }]);
        } else {
          cb(null, address, family);
        }
      },
    };
    if (isHttps) {
      reqOptions.servername = url.hostname;
    }

    const upstreamReq = transport.request(reqOptions, (upstreamRes) => {
      resolve({ upstreamReq, upstreamRes });
    });
    upstreamReq.on("timeout", () => {
      upstreamReq.destroy(new ProxyValidationError(504, "Upstream video source timed out."));
    });
    upstreamReq.on("error", (err) => {
      reject(err);
    });
    upstreamReq.end();
  });
}

async function fetchUpstreamWithRedirects(initialUrl, method, rangeHeader, validationOptions, timeoutMs) {
  let currentUrl = initialUrl;
  for (let hop = 0; hop <= MAX_REDIRECTS; hop += 1) {
    const target = await validateAndResolveUrl(currentUrl, validationOptions);
    const { upstreamReq, upstreamRes } = await requestPinnedUpstream({
      url: target.url,
      address: target.address,
      family: target.family,
      method,
      rangeHeader,
      timeoutMs,
    });

    const status = upstreamRes.statusCode || 502;
    if (status === 301 || status === 302 || status === 303 || status === 307 || status === 308) {
      const location = upstreamRes.headers.location;
      upstreamRes.resume();
      upstreamReq.destroy();
      if (!location || hop === MAX_REDIRECTS) {
        throw new ProxyValidationError(502, "Upstream redirect limit exceeded.");
      }
      try {
        currentUrl = new URL(location, target.url).toString();
      } catch {
        throw new ProxyValidationError(502, "Upstream returned an invalid redirect.");
      }
      continue;
    }

    return { finalUrl: target.url, upstreamReq, upstreamRes };
  }
  throw new ProxyValidationError(502, "Too many upstream redirects.");
}

export function createProxyServer(options = {}) {
  const projectId = options.projectId ?? process.env.FIREBASE_PROJECT_ID ?? "";
  const secretKey = options.secretKey ?? deriveSecretKey(process.env.STREAM_PROXY_SECRET);
  const usingEphemeralSecret = !options.secretKey && !process.env.STREAM_PROXY_SECRET;
  const allowlist = options.allowlist ?? parseHostAllowlist(process.env.ALLOWED_STREAM_HOSTS ?? "");
  const allowAnyPublicHost =
    options.allowAnyPublicHost ?? process.env.ALLOW_ANY_PUBLIC_HOST === "true";
  const allowPrivateForTests = options.allowPrivateForTests === true;
  const lookupAll = options.lookupAll ?? defaultLookupAll;
  const allowedOrigins = options.allowedOrigins ?? parseAllowedOrigins(process.env.ALLOWED_ORIGINS ?? "");
  const publicBaseUrl = options.publicBaseUrl ?? process.env.PROXY_PUBLIC_BASE_URL ?? "";
  const ttlSec = Math.min(
    Math.max(Number.parseInt(String(options.tokenTtlSeconds ?? process.env.TOKEN_TTL_SECONDS ?? "7200"), 10) || 7200, 60),
    86400
  );
  const timeoutMs = options.upstreamTimeoutMs ?? UPSTREAM_TIMEOUT_MS;
  const verifyToken = options.verifyToken ?? createFirebaseTokenVerifier({ projectId });

  const trustProxy = options.trustProxy ?? process.env.TRUST_PROXY === "true";
  const passwordAuth =
    options.passwordAuth ??
    createPasswordAuthService({
      secretKey,
      storePath: options.authStorePath ?? process.env.AUTH_STORE_PATH ?? "",
      sessionTtlSec: ttlSec,
    });

  const sessionLimiter = createRateLimiter({
    windowMs: 60_000,
    max: options.sessionRateLimitPerMin ?? 60,
  });
  const streamLimiter = createRateLimiter({
    windowMs: 60_000,
    max: options.streamRateLimitPerMin ?? 300,
  });
  const csrfLimiter = createWindowRateLimiter({
    windowMs: 60_000,
    max: options.csrfRateLimitPerMin ?? 60,
  });
  const registerIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.registerRateLimitPer15Min ?? 5,
  });
  const loginIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.loginRateLimitPer15Min ?? 10,
  });
  const loginEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.loginEmailRateLimitPer15Min ?? 5,
  });
  const forgotIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.forgotRateLimitPer15Min ?? 5,
  });
  const forgotEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.forgotEmailRateLimitPer15Min ?? 3,
  });
  const resetIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.resetRateLimitPer15Min ?? 10,
  });

  const otpReqIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.otpRequestRateLimitPer15Min ?? 5,
  });
  const otpReqEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.otpRequestEmailRateLimitPer15Min ?? 3,
  });
  const otpVerifyIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.otpVerifyRateLimitPer15Min ?? 10,
  });
  const otpVerifyEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.otpVerifyEmailRateLimitPer15Min ?? 5,
  });

  const resetSecretKey = options.resetSecretKey ?? (
    process.env.RESET_TOKEN_SECRET && process.env.RESET_TOKEN_SECRET.trim().length > 0
      ? deriveSecretKey(process.env.RESET_TOKEN_SECRET)
      : secretKey
  );
  const otpSecretKey = options.otpSecretKey ?? (
    process.env.OTP_SECRET && process.env.OTP_SECRET.trim().length > 0
      ? deriveSecretKey(process.env.OTP_SECRET)
      : resetSecretKey
  );
  const adminEmails = options.adminEmails ?? parseAdminEmailAllowlist(process.env.ADMIN_EMAIL ?? "");
  const adminReset = options.adminReset ?? createAdminResetService({
    resetSecretKey,
    adminEmails,
  });
  const adminOtp = options.adminOtp ?? createAdminOtpService({
    otpSecretKey,
    adminEmails,
  });
  const userOtpSecretKey = options.userOtpSecretKey ?? deriveSecretKey(`user-otp:${otpSecretKey.toString("hex")}`);
  const userOtp = options.userOtp ?? createUserOtpService({
    otpSecretKey: userOtpSecretKey,
  });
  const userOtpReqIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.userOtpRequestRateLimitPer15Min ?? 8,
  });
  const userOtpReqEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.userOtpRequestEmailRateLimitPer15Min ?? 4,
  });
  const userOtpVerifyIpLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.userOtpVerifyRateLimitPer15Min ?? 15,
  });
  const userOtpVerifyEmailLimiter = createWindowRateLimiter({
    windowMs: 15 * 60_000,
    max: options.userOtpVerifyEmailRateLimitPer15Min ?? 6,
  });
  const smtpConfig = options.smtpConfig ?? loadSmtpConfigFromEnv(process.env);
  const sendMailFn = options.sendMail ?? ((msg) => sendSmtpMail(smtpConfig, msg));
  const configuredAppResetUrl = (options.appResetUrl ?? process.env.APP_RESET_URL ?? "").trim();
  const configuredAppUrl = (options.publicAppUrl ?? process.env.PUBLIC_APP_URL ?? publicBaseUrl ?? "").trim().replace(/\/+$/, "");

  function resolveResetBaseUrl() {
    if (configuredAppUrl && /^https?:\/\//i.test(configuredAppUrl)) {
      return configuredAppUrl;
    }
    const firstAllowed = Array.from(allowedOrigins)[0];
    if (firstAllowed) return firstAllowed.replace(/\/+$/, "");
    return "http://localhost:8080";
  }

  function buildResetUrl(token) {
    if (configuredAppResetUrl && /^https?:\/\//i.test(configuredAppResetUrl)) {
      const sep = configuredAppResetUrl.includes("?") ? "&" : "?";
      return `${configuredAppResetUrl}${sep}token=${encodeURIComponent(token)}`;
    }
    return `${resolveResetBaseUrl()}/admin/forgot-password/?token=${encodeURIComponent(token)}`;
  }

  const validationOptions = {
    allowlist,
    allowAnyPublicHost,
    allowPrivateForTests,
    lookupAll,
  };

  function extractBearerToken(req) {
    const authHeader = req.headers.authorization;
    if (typeof authHeader !== "string" || !authHeader.startsWith("Bearer ")) {
      throw new AuthError("Missing Authorization Bearer token.");
    }
    return authHeader.slice(7).trim();
  }

  const hasCustomVerifier = typeof options.verifyToken === "function";

  async function authenticate(req) {
    const token = extractBearerToken(req);
    if (token.split(".").length === 3) {
      return verifyToken(token);
    }
    const localUser = passwordAuth.verifySessionToken(token);
    if (localUser) {
      return localUser;
    }
    if (hasCustomVerifier) {
      return verifyToken(token);
    }
    throw new AuthError("Invalid or expired session token.");
  }

  function makeMaskedUrl(req, originUrl, uid) {
    const exp = Math.floor(Date.now() / 1000) + ttlSec;
    const token = sealStreamToken({ u: originUrl, uid, exp }, secretKey);
    const base = computePublicBaseUrl(req, publicBaseUrl);
    return `${base}/api/stream?token=${encodeURIComponent(token)}`;
  }

  const server = http.createServer(async (req, res) => {
    try {
      applySecurityAndCorsHeaders(req, res, allowedOrigins);
      const requestUrl = new URL(req.url || "/", "http://localhost");
      const rawPath = requestUrl.pathname;
      const pathname = rawPath.length > 1 ? rawPath.replace(/\/+$/, "") : rawPath;

      if (pathname === "/healthz" && req.method === "GET") {
        sendJson(res, 200, { ok: true });
        return;
      }

      if (
        req.method === "OPTIONS" &&
        (pathname === "/api/stream" || pathname === "/api/stream/session" || AUTH_PATHS.has(pathname))
      ) {
        const origin = req.headers.origin;
        if (origin && !allowedOrigins.has(origin)) {
          res.writeHead(403);
          res.end();
          return;
        }
        res.writeHead(204);
        res.end();
        return;
      }

      if (pathname === "/api/auth/csrf" && req.method === "GET") {
        const ip = getClientIp(req, trustProxy);
        const check = csrfLimiter(ip);
        if (!check.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many security token requests. Please wait." },
            { "Retry-After": String(check.retryAfterSec) }
          );
          return;
        }
        const csrf = passwordAuth.issueCsrf();
        sendJson(
          res,
          200,
          { csrfToken: csrf.token, expiresInSec: csrf.expiresInSec },
          { "Set-Cookie": csrf.cookie }
        );
        return;
      }

      if (pathname === "/api/auth/register" && req.method === "POST") {
        verifyCsrfAndOrigin(req, { secretKey, allowedOrigins });
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = registerIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many registration attempts. Please try again later." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const result = await passwordAuth.register(body);
        sendJson(res, 201, result);
        return;
      }

      if (pathname === "/api/auth/login" && req.method === "POST") {
        verifyCsrfAndOrigin(req, { secretKey, allowedOrigins });
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = loginIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many sign-in attempts. Please wait before trying again." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const normalizedEmail = normalizeEmail(body?.email);
        if (normalizedEmail) {
          const emailCheck = loginEmailLimiter(normalizedEmail);
          if (!emailCheck.allowed) {
            sendJson(
              res,
              429,
              { error: "Too many sign-in attempts for this account. Please try again later." },
              { "Retry-After": String(emailCheck.retryAfterSec) }
            );
            return;
          }
        }
        const result = await passwordAuth.login(body);
        sendJson(res, 200, result);
        return;
      }

      if (pathname === "/api/auth/logout" && req.method === "POST") {
        verifyCsrfAndOrigin(req, { secretKey, allowedOrigins });
        const authHeader = req.headers.authorization;
        if (typeof authHeader === "string" && authHeader.startsWith("Bearer ")) {
          passwordAuth.revokeSessionToken(authHeader.slice(7).trim());
        }
        sendJson(res, 200, { ok: true });
        return;
      }

      if (pathname === "/api/auth/me" && req.method === "GET") {
        const user = await authenticate(req);
        sendJson(res, 200, {
          user: {
            uid: user.uid,
            email: user.email,
            displayName: user.displayName || null,
            createdAt: user.createdAt || null,
            authMethod: user.authMethod || "firebase",
          },
        });
        return;
      }

      if (pathname === "/api/admin/forgot-password" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = forgotIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many reset requests. Please try again later." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const email = normalizeEmail(body?.email);
        if (!email || !email.includes("@")) {
          sendJson(res, 400, { error: "Please enter a valid admin email address." });
          return;
        }
        const emailCheck = forgotEmailLimiter(email);
        if (!emailCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Please wait before requesting another reset link for this email." },
            { "Retry-After": String(emailCheck.retryAfterSec) }
          );
          return;
        }

        // Always return the same generic response to prevent account enumeration.
        const genericMessage =
          "If this admin email is registered, a reset link has been sent. Please check your email.";

        if (adminReset.isAdminEmail(email) && passwordAuth.hasUser(email)) {
          const issued = adminReset.issueToken(email);
          if (issued) {
            const resetUrl = buildResetUrl(issued.token);
            if (options.sendMail || smtpConfig.configured) {
              try {
                await sendMailFn({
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
                // Never leak SMTP errors or tokens to clients.
                console.warn("Admin password reset email delivery failed.");
              }
            } else {
              console.warn("SMTP is not configured; set SMTP_HOST, SMTP_PORT, SMTP_USER, SMTP_PASS to email reset links.");
            }
          }
        }

        sendJson(res, 200, { ok: true, message: genericMessage });
        return;
      }

      if (pathname === "/api/admin/reset-password" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = resetIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many attempts. Please try again later." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const token = typeof body?.token === "string" ? body.token.trim() : "";
        const newPin = typeof body?.newPin === "string"
          ? body.newPin
          : (typeof body?.newPassword === "string" ? body.newPassword : "");

        const verified = adminReset.verifyToken(token);
        if (!verified) {
          sendJson(res, 400, { error: "Reset link or token is invalid or expired. Please request a new one." });
          return;
        }
        const pinCheck = evaluatePasswordPolicy(newPin, verified.email);
        if (!pinCheck.valid) {
          sendJson(res, 400, { error: pinCheck.issues[0], fieldErrors: { newPin: pinCheck.issues[0] } });
          return;
        }
        if (!adminReset.consume(verified)) {
          sendJson(res, 400, { error: "Reset link or token is invalid or expired. Please request a new one." });
          return;
        }

        await passwordAuth.resetUserPasswordByEmail(verified.email, newPin);
        sendJson(res, 200, {
          ok: true,
          message: "Your new PIN has been saved. You can sign in now.",
        });
        return;
      }

      if (pathname === "/api/admin/otp/request" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = otpReqIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many OTP requests. Please try again later." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const email = normalizeEmail(body?.email);
        if (!email || !email.includes("@")) {
          sendJson(res, 400, { error: "Please enter a valid admin email address." });
          return;
        }
        const emailCheck = otpReqEmailLimiter(email);
        if (!emailCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Please wait before requesting another OTP for this email." },
            { "Retry-After": String(emailCheck.retryAfterSec) }
          );
          return;
        }

        const genericMessage =
          "If this email is authorized for Admin access, a 6-digit OTP has been sent. Please check your inbox.";

        if (!options.sendMail && !smtpConfig.configured) {
          sendJson(res, 503, {
            error: "Gmail SMTP is not configured. Set SMTP_HOST, SMTP_PORT, SMTP_SECURE, SMTP_USER, SMTP_PASS, ADMIN_EMAIL, and RESET_TOKEN_SECRET.",
          });
          return;
        }

        const issued = adminOtp.issueOtpChallenge(email);
        if (issued.shouldSendEmail && issued.otp) {
          try {
            await sendMailFn({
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
            console.warn("Admin OTP email delivery failed:", safeCode);
            sendJson(res, 502, {
              error:
                "Could not send OTP email via Gmail SMTP. Check SMTP_HOST, SMTP_PORT, SMTP_SECURE, SMTP_USER, and your 16-character Google App Password.",
            });
            return;
          }
        }

        sendJson(res, 200, {
          ok: true,
          challenge: issued.challenge,
          expiresInSec: issued.expiresInSec,
          message: genericMessage,
        });
        return;
      }

      if (pathname === "/api/admin/otp/verify" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = otpVerifyIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many verification attempts. Please try again later." },
            { "Retry-After": String(ipCheck.retryAfterSec) }
          );
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const email = normalizeEmail(body?.email);
        const otp = typeof body?.otp === "string" ? body.otp.trim() : "";
        const challenge = typeof body?.challenge === "string" ? body.challenge.trim() : "";
        if (!email || !email.includes("@")) {
          sendJson(res, 400, { error: "Please enter a valid admin email address." });
          return;
        }
        const emailCheck = otpVerifyEmailLimiter(email);
        if (!emailCheck.allowed) {
          sendJson(
            res,
            429,
            { error: "Too many OTP verification attempts for this email. Please wait before trying again." },
            { "Retry-After": String(emailCheck.retryAfterSec) }
          );
          return;
        }
        const result = adminOtp.verifyOtpAndIssueSession({ email, otp, challenge });
        if (!result.ok) {
          sendJson(res, 401, { error: result.error });
          return;
        }
        sendJson(res, 200, {
          ok: true,
          token: result.token,
          expiresInSec: result.expiresInSec,
          user: result.user,
        });
        return;
      }

      if (pathname === "/api/admin/otp/me" && req.method === "GET") {
        const token = extractBearerToken(req);
        const sessionUser = adminOtp.verifySessionToken(token);
        if (!sessionUser) {
          sendJson(res, 401, { error: "Admin session is invalid or expired." });
          return;
        }
        sendJson(res, 200, {
          ok: true,
          user: {
            uid: sessionUser.uid,
            email: sessionUser.email,
            displayName: sessionUser.displayName,
            role: sessionUser.role,
            authMethod: sessionUser.authMethod,
          },
        });
        return;
      }

      if (pathname === "/api/admin/otp/logout" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        const authHeader = req.headers.authorization;
        if (typeof authHeader === "string" && authHeader.startsWith("Bearer ")) {
          adminOtp.revokeSessionToken(authHeader.slice(7).trim());
        }
        sendJson(res, 200, { ok: true });
        return;
      }

      if (pathname === "/api/auth/otp/request" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = userOtpReqIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(res, 429, { error: "Too many OTP requests. Please try again later." }, { "Retry-After": String(ipCheck.retryAfterSec) });
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const email = normalizeEmail(body?.email);
        if (!isValidUserEmail(email)) {
          sendJson(res, 400, { error: "Please enter a valid email address." });
          return;
        }
        const emailCheck = userOtpReqEmailLimiter(email);
        if (!emailCheck.allowed) {
          sendJson(res, 429, { error: "Please wait before requesting another OTP for this email." }, { "Retry-After": String(emailCheck.retryAfterSec) });
          return;
        }
        if (!options.sendMail && !smtpConfig.configured) {
          sendJson(res, 503, { error: "Gmail SMTP is not configured. Set SMTP_HOST, SMTP_PORT, SMTP_SECURE, SMTP_USER, SMTP_PASS, and RESET_TOKEN_SECRET." });
          return;
        }
        const issued = userOtp.issueOtpChallenge(email);
        if (!issued) {
          sendJson(res, 400, { error: "Please enter a valid email address." });
          return;
        }
        try {
          await sendMailFn({
            to: issued.email,
            subject: "MakeMyTV — Your Login OTP Code",
            text: [
              "Hello,",
              "",
              "Your one-time login code for MakeMyTV is:",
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
          console.warn("User OTP email delivery failed:", safeCode);
          sendJson(res, 502, { error: "Could not send OTP email via Gmail SMTP. Check SMTP settings and your 16-character Google App Password." });
          return;
        }
        sendJson(res, 200, {
          ok: true,
          challenge: issued.challenge,
          expiresInSec: issued.expiresInSec,
          message: `A 6-digit OTP has been sent to ${issued.email}. Please check your inbox.`,
        });
        return;
      }

      if (pathname === "/api/auth/otp/verify" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        requireJsonContentType(req);
        const ip = getClientIp(req, trustProxy);
        const ipCheck = userOtpVerifyIpLimiter(ip);
        if (!ipCheck.allowed) {
          sendJson(res, 429, { error: "Too many verification attempts. Please try again later." }, { "Retry-After": String(ipCheck.retryAfterSec) });
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const email = normalizeEmail(body?.email);
        const otp = typeof body?.otp === "string" ? body.otp.trim() : "";
        const challenge = typeof body?.challenge === "string" ? body.challenge.trim() : "";
        if (!isValidUserEmail(email)) {
          sendJson(res, 400, { error: "Please enter a valid email address." });
          return;
        }
        const emailCheck = userOtpVerifyEmailLimiter(email);
        if (!emailCheck.allowed) {
          sendJson(res, 429, { error: "Too many OTP verification attempts for this email. Please wait before trying again." }, { "Retry-After": String(emailCheck.retryAfterSec) });
          return;
        }
        const result = userOtp.verifyOtpAndIssueSession({ email, otp, challenge });
        if (!result.ok) {
          sendJson(res, 401, { error: result.error });
          return;
        }
        sendJson(res, 200, {
          ok: true,
          token: result.token,
          expiresInSec: result.expiresInSec,
          user: result.user,
        });
        return;
      }

      if (pathname === "/api/auth/otp/me" && req.method === "GET") {
        const token = extractBearerToken(req);
        const sessionUser = userOtp.verifySessionToken(token);
        if (!sessionUser) {
          sendJson(res, 401, { error: "Session is invalid or expired." });
          return;
        }
        sendJson(res, 200, {
          ok: true,
          user: {
            uid: sessionUser.uid,
            email: sessionUser.email,
            displayName: sessionUser.displayName,
            role: sessionUser.role,
            authMethod: sessionUser.authMethod,
          },
        });
        return;
      }

      if (pathname === "/api/auth/otp/logout" && req.method === "POST") {
        verifyOriginIfPresent(req, allowedOrigins);
        const authHeader = req.headers.authorization;
        if (typeof authHeader === "string" && authHeader.startsWith("Bearer ")) {
          userOtp.revokeSessionToken(authHeader.slice(7).trim());
        }
        sendJson(res, 200, { ok: true });
        return;
      }

      if (pathname === "/api/stream/session" && req.method === "POST") {
        const user = await authenticate(req);
        if (!sessionLimiter(user.uid)) {
          sendJson(res, 429, { error: "Too many stream session requests. Please wait." });
          return;
        }
        const body = await readJsonBody(req, MAX_SESSION_BODY_BYTES);
        const target = await validateAndResolveUrl(body?.url, validationOptions);
        const maskedUrl = makeMaskedUrl(req, target.url.toString(), user.uid);
        sendJson(res, 200, { streamUrl: maskedUrl, expiresInSec: ttlSec });
        return;
      }

      if (pathname === "/api/stream" && (req.method === "GET" || req.method === "HEAD")) {
        const user = await authenticate(req);
        if (!streamLimiter(user.uid)) {
          sendJson(res, 429, { error: "Too many stream requests. Please slow down." });
          return;
        }

        const tokenParam = requestUrl.searchParams.get("token");
        const directUrlParam = requestUrl.searchParams.get("url");
        let targetRawUrl;

        if (tokenParam) {
          const payload = openStreamToken(tokenParam, secretKey);
          const nowSec = Math.floor(Date.now() / 1000);
          if (payload.exp <= nowSec) {
            sendJson(res, 401, { error: "Stream session has expired." });
            return;
          }
          if (payload.uid !== user.uid) {
            sendJson(res, 403, { error: "Stream token does not belong to this user." });
            return;
          }
          targetRawUrl = payload.u;
        } else if (directUrlParam) {
          targetRawUrl = directUrlParam;
        } else {
          sendJson(res, 400, { error: "Missing stream token or url parameter." });
          return;
        }

        const rawRange = req.headers.range;
        let rangeHeader = null;
        if (typeof rawRange === "string" && rawRange.trim().length > 0) {
          if (!isValidRangeHeader(rawRange)) {
            sendJson(res, 416, { error: "Invalid Range header." });
            return;
          }
          rangeHeader = rawRange.trim();
        }

        const { finalUrl, upstreamReq, upstreamRes } = await fetchUpstreamWithRedirects(
          targetRawUrl,
          req.method,
          rangeHeader,
          validationOptions,
          timeoutMs
        );

        const cleanupUpstream = () => {
          if (!upstreamRes.destroyed) upstreamRes.destroy();
          if (!upstreamReq.destroyed) upstreamReq.destroy();
        };
        res.on("close", () => {
          if (!res.writableEnded) cleanupUpstream();
        });

        const status = upstreamRes.statusCode || 502;
        if (status >= 400) {
          cleanupUpstream();
          const mapped = status === 404 ? 404 : status === 416 ? 416 : 502;
          sendJson(res, mapped, { error: "Upstream stream could not be loaded." });
          return;
        }

        const contentType = upstreamRes.headers["content-type"] || "";
        if (!isAllowedMediaContentType(contentType, finalUrl.pathname)) {
          cleanupUpstream();
          sendJson(res, 415, { error: "Upstream resource is not a supported video or audio stream." });
          return;
        }

        if (isHlsPlaylist(contentType, finalUrl.pathname)) {
          if (req.method === "HEAD") {
            cleanupUpstream();
            res.writeHead(200, {
              "Content-Type": "application/vnd.apple.mpegurl; charset=utf-8",
              "Cache-Control": "private, no-store",
            });
            res.end();
            return;
          }
          const buf = await readStreamWithLimit(upstreamRes, MAX_PLAYLIST_BYTES);
          const rewritten = rewriteHlsManifest(
            buf.toString("utf8"),
            finalUrl.toString(),
            (resolved) => makeMaskedUrl(req, resolved, user.uid)
          );
          const outBuf = Buffer.from(rewritten, "utf8");
          res.writeHead(200, {
            "Content-Type": "application/vnd.apple.mpegurl; charset=utf-8",
            "Content-Length": outBuf.length,
            "Cache-Control": "private, no-store",
          });
          res.end(outBuf);
          return;
        }

        const outHeaders = {
          "Cache-Control": "private, max-age=60",
        };
        for (const headerName of SAFE_FORWARD_RESPONSE_HEADERS) {
          const val = upstreamRes.headers[headerName];
          if (typeof val === "string" && val.length > 0 && val.length <= 512) {
            outHeaders[headerName] = val;
          }
        }
        if (!outHeaders["content-type"]) {
          outHeaders["content-type"] = "application/octet-stream";
        }

        res.writeHead(status === 206 ? 206 : 200, outHeaders);
        if (req.method === "HEAD") {
          cleanupUpstream();
          res.end();
          return;
        }
        upstreamRes.on("error", () => {
          if (!res.destroyed) res.destroy();
        });
        upstreamRes.pipe(res);
        return;
      }

      sendJson(res, 404, { error: "Not found." });
    } catch (err) {
      if (err instanceof AuthError) {
        sendJson(res, 401, { error: err.message });
        return;
      }
      if (err instanceof AuthRequestError) {
        const extra = err.retryAfterSec ? { "Retry-After": String(err.retryAfterSec) } : {};
        const payload = { error: err.message };
        if (err.fieldErrors) payload.fieldErrors = err.fieldErrors;
        if (err.code) payload.code = err.code;
        sendJson(res, err.statusCode, payload, extra);
        return;
      }
      if (err instanceof ProxyValidationError) {
        sendJson(res, err.statusCode, { error: err.message });
        return;
      }
      sendJson(res, 502, { error: "Unable to stream video right now." });
    }
  });

  server.requestTimeout = 0; // Allow long-lived video streaming responses
  server.headersTimeout = 15_000;

  return {
    server,
    usingEphemeralSecret,
    close: () =>
      new Promise((resolve, reject) => {
        server.close((err) => (err ? reject(err) : resolve()));
      }),
  };
}

const isMain =
  typeof process.argv[1] === "string" &&
  import.meta.url === pathToFileURL(process.argv[1]).href;

if (isMain) {
  const port = Number.parseInt(process.env.PORT || "8080", 10) || 8080;
  const { server, usingEphemeralSecret } = createProxyServer();
  if (usingEphemeralSecret) {
    console.warn("STREAM_PROXY_SECRET is not set; using an ephemeral in-memory key for this process.");
  }
  if (!process.env.ALLOWED_STREAM_HOSTS && process.env.ALLOW_ANY_PUBLIC_HOST !== "true") {
    console.warn("ALLOWED_STREAM_HOSTS is empty; all upstream stream requests will be denied until configured.");
  }
  server.listen(port, "0.0.0.0", () => {
    console.log(`MakeMyTV stream proxy listening on port ${port}`);
  });
}
