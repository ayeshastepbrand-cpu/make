import crypto from "node:crypto";
import { normalizeEmail } from "./password-auth.mjs";
import { parseAdminEmailAllowlist } from "./admin-reset.mjs";

const DEFAULT_OTP_TTL_SEC = 10 * 60; // 10 minutes
const DEFAULT_SESSION_TTL_SEC = 12 * 60 * 60; // 12 hours
const MAX_VERIFY_ATTEMPTS = 5;

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const bufA = Buffer.from(a, "utf8");
  const bufB = Buffer.from(b, "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function hashId(value) {
  return crypto.createHash("sha256").update(value, "utf8").digest("hex");
}

function isValidOtpCode(code) {
  return typeof code === "string" && /^\d{6}$/.test(code);
}

/**
 * Stateless HMAC-SHA256 Admin Email OTP & Admin Session service.
 * Works identically on both persistent Node hosts (stream-proxy) and
 * serverless runtimes (Netlify Functions) without requiring an external database.
 */
export function createAdminOtpService({
  otpSecretKey,
  adminEmails = parseAdminEmailAllowlist(""),
  otpTtlSec = DEFAULT_OTP_TTL_SEC,
  sessionTtlSec = DEFAULT_SESSION_TTL_SEC,
} = {}) {
  if (!otpSecretKey || !Buffer.isBuffer(otpSecretKey) || otpSecretKey.length < 32) {
    throw new Error("Admin OTP service requires a 32-byte secret key.");
  }
  const allowedAdmins = adminEmails instanceof Set
    ? adminEmails
    : parseAdminEmailAllowlist(String(adminEmails || ""));
  const codeTtlSec = Math.min(Math.max(Number(otpTtlSec) || DEFAULT_OTP_TTL_SEC, 60), 1800);
  const sessTtlSec = Math.min(Math.max(Number(sessionTtlSec) || DEFAULT_SESSION_TTL_SEC, 300), 7 * 24 * 3600);

  // Best-effort single-use / lockout / revocation maps (authoritative on persistent hosts, warm-instance on serverless).
  const consumedChallenges = new Map();
  const failedAttempts = new Map();
  const revokedSessions = new Map();

  function sweepMap(map, nowMs = Date.now()) {
    for (const [k, expMs] of map.entries()) {
      const expireAt = typeof expMs === "number" ? expMs : expMs.expMs;
      if (expireAt <= nowMs) map.delete(k);
    }
  }

  function signWithScope(scope, encodedPayload) {
    return crypto
      .createHmac("sha256", otpSecretKey)
      .update(`${scope}:${encodedPayload}`, "utf8")
      .digest("base64url");
  }

  function computeOtpHash(jti, email, otp) {
    return crypto
      .createHmac("sha256", otpSecretKey)
      .update(`otp-code:${jti}:${email}:${otp}`, "utf8")
      .digest("base64url");
  }

  function buildChallengeToken(email, otp, active) {
    const nowSec = Math.floor(Date.now() / 1000);
    const exp = nowSec + codeTtlSec;
    const jti = crypto.randomBytes(16).toString("base64url");
    const otpHash = computeOtpHash(jti, email, otp);
    const payload = {
      sub: email,
      purpose: active ? "admin_otp" : "admin_otp_noop",
      jti,
      h: otpHash,
      exp,
    };
    const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
    const sig = signWithScope("admin-otp-challenge", encoded);
    return { challenge: `${encoded}.${sig}`, expiresInSec: codeTtlSec, expMs: exp * 1000 };
  }

  function issueSessionToken(email) {
    const nowSec = Math.floor(Date.now() / 1000);
    const exp = nowSec + sessTtlSec;
    const jti = crypto.randomBytes(18).toString("base64url");
    const uid = `admin_otp_${hashId(email).slice(0, 16)}`;
    const displayName = email.split("@")[0] || "Admin";
    const payload = {
      sub: email,
      uid,
      name: displayName,
      role: "admin",
      authMethod: "email_otp",
      purpose: "admin_otp_session",
      jti,
      exp,
    };
    const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
    const sig = signWithScope("admin-otp-session", encoded);
    return {
      token: `${encoded}.${sig}`,
      expiresInSec: sessTtlSec,
      user: {
        uid,
        email,
        displayName,
        role: "admin",
        authMethod: "email_otp",
      },
    };
  }

  return {
    otpTtlSec: codeTtlSec,
    sessionTtlSec: sessTtlSec,

    isAdminEmail(email) {
      const normalized = normalizeEmail(email);
      return Boolean(normalized) && allowedAdmins.has(normalized);
    },

    /**
     * Always returns a signed challenge envelope so callers cannot tell whether
     * an email is in the admin allowlist from the HTTP response shape alone.
     * `shouldSendEmail` is true only for authorized admin emails.
     */
    issueOtpChallenge(email) {
      const normalized = normalizeEmail(email);
      const isAdmin = Boolean(normalized) && allowedAdmins.has(normalized);
      const otp = String(crypto.randomInt(100000, 1000000));
      const { challenge, expiresInSec, expMs } = buildChallengeToken(normalized || "unknown", otp, isAdmin);
      return {
        shouldSendEmail: isAdmin,
        email: normalized,
        otp: isAdmin ? otp : null,
        challenge,
        expiresInSec,
        expMs,
      };
    },

    verifyOtpAndIssueSession({ email, otp, challenge }) {
      sweepMap(consumedChallenges);
      sweepMap(failedAttempts);

      const normalized = normalizeEmail(email);
      if (!normalized || !allowedAdmins.has(normalized)) {
        return { ok: false, error: "Invalid or expired verification code." };
      }
      if (!isValidOtpCode(otp)) {
        return { ok: false, error: "Enter the 6-digit verification code from your email." };
      }
      if (typeof challenge !== "string" || challenge.length < 40 || challenge.length > 1024) {
        return { ok: false, error: "Invalid or expired verification code." };
      }
      const parts = challenge.split(".");
      if (parts.length !== 2 || !/^[A-Za-z0-9_-]+$/.test(parts[0]) || !/^[A-Za-z0-9_-]+$/.test(parts[1])) {
        return { ok: false, error: "Invalid or expired verification code." };
      }
      const expectedSig = signWithScope("admin-otp-challenge", parts[0]);
      if (!constantTimeEqual(parts[1], expectedSig)) {
        return { ok: false, error: "Invalid or expired verification code." };
      }

      let payload;
      try {
        payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      } catch {
        return { ok: false, error: "Invalid or expired verification code." };
      }

      const nowSec = Math.floor(Date.now() / 1000);
      if (
        !payload ||
        payload.purpose !== "admin_otp" ||
        typeof payload.sub !== "string" ||
        typeof payload.jti !== "string" ||
        typeof payload.h !== "string" ||
        typeof payload.exp !== "number" ||
        payload.exp <= nowSec
      ) {
        return { ok: false, error: "This OTP has expired. Please request a new code." };
      }

      if (normalizeEmail(payload.sub) !== normalized) {
        return { ok: false, error: "Invalid or expired verification code." };
      }

      const jtiKey = hashId(payload.jti);
      if (consumedChallenges.has(jtiKey)) {
        return { ok: false, error: "This OTP has already been used. Please request a new code." };
      }

      const expMs = payload.exp * 1000;
      const attemptEntry = failedAttempts.get(jtiKey);
      if (attemptEntry && attemptEntry.count >= MAX_VERIFY_ATTEMPTS) {
        return { ok: false, error: "Too many incorrect attempts. Please request a new OTP code." };
      }

      const expectedOtpHash = computeOtpHash(payload.jti, normalized, otp);
      if (!constantTimeEqual(payload.h, expectedOtpHash)) {
        const nextCount = (attemptEntry?.count ?? 0) + 1;
        failedAttempts.set(jtiKey, { count: nextCount, expMs });
        return {
          ok: false,
          error: nextCount >= MAX_VERIFY_ATTEMPTS
            ? "Too many incorrect attempts. Please request a new OTP code."
            : "Incorrect OTP code. Please check your email and try again.",
        };
      }

      consumedChallenges.set(jtiKey, expMs);
      failedAttempts.delete(jtiKey);
      const session = issueSessionToken(normalized);
      return { ok: true, ...session };
    },

    verifySessionToken(token) {
      sweepMap(revokedSessions);
      if (typeof token !== "string" || token.length < 40 || token.length > 1536) {
        return null;
      }
      const parts = token.split(".");
      if (parts.length !== 2 || !/^[A-Za-z0-9_-]+$/.test(parts[0]) || !/^[A-Za-z0-9_-]+$/.test(parts[1])) {
        return null;
      }
      const expectedSig = signWithScope("admin-otp-session", parts[0]);
      if (!constantTimeEqual(parts[1], expectedSig)) {
        return null;
      }

      let payload;
      try {
        payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      } catch {
        return null;
      }

      const nowSec = Math.floor(Date.now() / 1000);
      if (
        !payload ||
        payload.purpose !== "admin_otp_session" ||
        payload.role !== "admin" ||
        typeof payload.sub !== "string" ||
        typeof payload.uid !== "string" ||
        typeof payload.jti !== "string" ||
        typeof payload.exp !== "number" ||
        payload.exp <= nowSec
      ) {
        return null;
      }

      const email = normalizeEmail(payload.sub);
      if (!allowedAdmins.has(email)) {
        return null;
      }

      const jtiKey = hashId(payload.jti);
      if (revokedSessions.has(jtiKey)) {
        return null;
      }

      return {
        uid: payload.uid,
        email,
        displayName: typeof payload.name === "string" && payload.name.trim() ? payload.name.trim() : "Admin",
        role: "admin",
        authMethod: "email_otp",
        exp: payload.exp,
        jtiKey,
      };
    },

    revokeSessionToken(token) {
      const verified = this.verifySessionToken(token);
      if (!verified) return false;
      revokedSessions.set(verified.jtiKey, verified.exp * 1000);
      return true;
    },
  };
}
