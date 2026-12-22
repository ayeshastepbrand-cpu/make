import crypto from "node:crypto";
import { normalizeEmail } from "./password-auth.mjs";

const DEFAULT_OTP_TTL_SEC = 10 * 60; // 10 minutes
const DEFAULT_SESSION_TTL_SEC = 24 * 60 * 60; // 24 hours
const MAX_VERIFY_ATTEMPTS = 5;

const EMAIL_REGEX = /^[^\s@<>()[\]\\,;:"]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/;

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

export function isValidUserEmail(raw) {
  const normalized = normalizeEmail(raw);
  return Boolean(normalized) && normalized.length <= 160 && EMAIL_REGEX.test(normalized);
}

/**
 * Stateless HMAC-SHA256 Email OTP & viewer session service for regular users.
 * Always issues role: "user" (never admin privileges). Works on both persistent
 * Node hosts (stream-proxy) and serverless runtimes (Netlify Functions).
 */
export function createUserOtpService({
  otpSecretKey,
  otpTtlSec = DEFAULT_OTP_TTL_SEC,
  sessionTtlSec = DEFAULT_SESSION_TTL_SEC,
} = {}) {
  if (!otpSecretKey || !Buffer.isBuffer(otpSecretKey) || otpSecretKey.length < 32) {
    throw new Error("User OTP service requires a 32-byte secret key.");
  }
  const codeTtlSec = Math.min(Math.max(Number(otpTtlSec) || DEFAULT_OTP_TTL_SEC, 60), 1800);
  const sessTtlSec = Math.min(Math.max(Number(sessionTtlSec) || DEFAULT_SESSION_TTL_SEC, 300), 7 * 24 * 3600);

  // Best-effort single-use / lockout / revocation maps (authoritative on persistent hosts, warm-instance on serverless).
  const consumedChallenges = new Map();
  const failedAttempts = new Map();
  const revokedSessions = new Map();

  function sweepMap(map, nowMs = Date.now()) {
    for (const [k, entry] of map.entries()) {
      const expireAt = typeof entry === "number" ? entry : entry.expMs;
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
      .update(`user-otp-code:${jti}:${email}:${otp}`, "utf8")
      .digest("base64url");
  }

  function issueSessionToken(email) {
    const nowSec = Math.floor(Date.now() / 1000);
    const exp = nowSec + sessTtlSec;
    const jti = crypto.randomBytes(18).toString("base64url");
    const uid = `otp_${hashId(email).slice(0, 16)}`;
    const displayName = (email.split("@")[0] || "Viewer").slice(0, 60);
    const payload = {
      sub: email,
      uid,
      name: displayName,
      role: "user",
      authMethod: "user_email_otp",
      purpose: "user_otp_session",
      jti,
      exp,
    };
    const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
    const sig = signWithScope("user-otp-session", encoded);
    return {
      token: `${encoded}.${sig}`,
      expiresInSec: sessTtlSec,
      user: {
        uid,
        email,
        displayName,
        role: "user",
        authMethod: "user_email_otp",
      },
    };
  }

  return {
    otpTtlSec: codeTtlSec,
    sessionTtlSec: sessTtlSec,

    issueOtpChallenge(rawEmail) {
      const email = normalizeEmail(rawEmail);
      if (!isValidUserEmail(email)) return null;
      const nowSec = Math.floor(Date.now() / 1000);
      const exp = nowSec + codeTtlSec;
      const jti = crypto.randomBytes(16).toString("base64url");
      const otp = String(crypto.randomInt(100000, 1000000));
      const payload = {
        sub: email,
        purpose: "user_otp",
        jti,
        h: computeOtpHash(jti, email, otp),
        exp,
      };
      const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
      const sig = signWithScope("user-otp-challenge", encoded);
      return {
        email,
        otp,
        challenge: `${encoded}.${sig}`,
        expiresInSec: codeTtlSec,
        expMs: exp * 1000,
      };
    },

    verifyOtpAndIssueSession({ email: rawEmail, otp, challenge }) {
      sweepMap(consumedChallenges);
      sweepMap(failedAttempts);

      const email = normalizeEmail(rawEmail);
      if (!isValidUserEmail(email)) {
        return { ok: false, error: "Please enter a valid email address." };
      }
      if (!isValidOtpCode(otp)) {
        return { ok: false, error: "Enter the 6-digit OTP code from your email." };
      }
      if (typeof challenge !== "string" || challenge.length < 40 || challenge.length > 1024) {
        return { ok: false, error: "Invalid or expired OTP code. Please request a new one." };
      }
      const parts = challenge.split(".");
      if (parts.length !== 2 || !/^[A-Za-z0-9_-]+$/.test(parts[0]) || !/^[A-Za-z0-9_-]+$/.test(parts[1])) {
        return { ok: false, error: "Invalid or expired OTP code. Please request a new one." };
      }
      const expectedSig = signWithScope("user-otp-challenge", parts[0]);
      if (!constantTimeEqual(parts[1], expectedSig)) {
        return { ok: false, error: "Invalid or expired OTP code. Please request a new one." };
      }

      let payload;
      try {
        payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      } catch {
        return { ok: false, error: "Invalid or expired OTP code. Please request a new one." };
      }

      const nowSec = Math.floor(Date.now() / 1000);
      if (
        !payload ||
        payload.purpose !== "user_otp" ||
        typeof payload.sub !== "string" ||
        typeof payload.jti !== "string" ||
        typeof payload.h !== "string" ||
        typeof payload.exp !== "number" ||
        payload.exp <= nowSec
      ) {
        return { ok: false, error: "This OTP has expired. Please request a new code." };
      }
      if (normalizeEmail(payload.sub) !== email) {
        return { ok: false, error: "Invalid or expired OTP code. Please request a new one." };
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

      const expectedHash = computeOtpHash(payload.jti, email, otp);
      if (!constantTimeEqual(payload.h, expectedHash)) {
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
      return { ok: true, ...issueSessionToken(email) };
    },

    verifySessionToken(token) {
      sweepMap(revokedSessions);
      if (typeof token !== "string" || token.length < 40 || token.length > 1536) return null;
      const parts = token.split(".");
      if (parts.length !== 2 || !/^[A-Za-z0-9_-]+$/.test(parts[0]) || !/^[A-Za-z0-9_-]+$/.test(parts[1])) {
        return null;
      }
      const expectedSig = signWithScope("user-otp-session", parts[0]);
      if (!constantTimeEqual(parts[1], expectedSig)) return null;

      let payload;
      try {
        payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      } catch {
        return null;
      }

      const nowSec = Math.floor(Date.now() / 1000);
      if (
        !payload ||
        payload.purpose !== "user_otp_session" ||
        payload.role !== "user" ||
        typeof payload.sub !== "string" ||
        typeof payload.uid !== "string" ||
        typeof payload.jti !== "string" ||
        typeof payload.exp !== "number" ||
        payload.exp <= nowSec
      ) {
        return null;
      }
      const jtiKey = hashId(payload.jti);
      if (revokedSessions.has(jtiKey)) return null;

      return {
        uid: payload.uid,
        email: normalizeEmail(payload.sub),
        displayName: typeof payload.name === "string" && payload.name.trim() ? payload.name.trim() : "Viewer",
        role: "user",
        authMethod: "user_email_otp",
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
