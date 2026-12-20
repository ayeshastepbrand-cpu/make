import crypto from "node:crypto";
import { normalizeEmail } from "./password-auth.mjs";

const DEFAULT_ADMIN_EMAILS = ["delhi.stepbrand@gmail.com", "ayesha.stepbrand@gmail.com"];
const DEFAULT_RESET_TTL_SEC = 15 * 60; // 15 minutes

function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const bufA = Buffer.from(a, "utf8");
  const bufB = Buffer.from(b, "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

export function parseAdminEmailAllowlist(raw) {
  if (typeof raw !== "string" || raw.trim().length === 0) {
    return new Set(DEFAULT_ADMIN_EMAILS);
  }
  const set = new Set();
  for (const part of raw.split(",")) {
    const email = normalizeEmail(part);
    if (email && email.includes("@")) {
      set.add(email);
    }
  }
  return set.size > 0 ? set : new Set(DEFAULT_ADMIN_EMAILS);
}

/**
 * Issues and verifies short-lived, single-use HMAC-SHA256 password reset tokens
 * scoped strictly to configured admin emails.
 */
export function createAdminResetService({
  resetSecretKey,
  adminEmails = new Set(DEFAULT_ADMIN_EMAILS),
  ttlSec = DEFAULT_RESET_TTL_SEC,
} = {}) {
  if (!resetSecretKey || !Buffer.isBuffer(resetSecretKey) || resetSecretKey.length < 32) {
    throw new Error("Admin reset service requires a 32-byte secret key.");
  }
  const allowedAdmins = adminEmails instanceof Set ? adminEmails : parseAdminEmailAllowlist(String(adminEmails || ""));
  const tokenTtlSec = Math.min(Math.max(Number(ttlSec) || DEFAULT_RESET_TTL_SEC, 60), 3600);
  // Maps SHA-256 hash of consumed token jti -> expiry timestamp (ms)
  const consumedJtis = new Map();

  function hashJti(jti) {
    return crypto.createHash("sha256").update(jti, "utf8").digest("hex");
  }

  function sweepExpired(nowMs = Date.now()) {
    for (const [key, expMs] of consumedJtis.entries()) {
      if (expMs <= nowMs) consumedJtis.delete(key);
    }
  }

  function signPayload(encodedPayload) {
    return crypto
      .createHmac("sha256", resetSecretKey)
      .update(`admin-reset:${encodedPayload}`, "utf8")
      .digest("base64url");
  }

  return {
    ttlSec: tokenTtlSec,

    isAdminEmail(email) {
      const normalized = normalizeEmail(email);
      return Boolean(normalized) && allowedAdmins.has(normalized);
    },

    issueToken(email) {
      const normalized = normalizeEmail(email);
      if (!normalized || !allowedAdmins.has(normalized)) {
        return null;
      }
      const nowSec = Math.floor(Date.now() / 1000);
      const exp = nowSec + tokenTtlSec;
      const jti = crypto.randomBytes(24).toString("base64url");
      const payload = {
        sub: normalized,
        purpose: "admin_reset",
        jti,
        exp,
      };
      const encoded = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
      const sig = signPayload(encoded);
      return {
        token: `${encoded}.${sig}`,
        expiresInSec: tokenTtlSec,
        expMs: exp * 1000,
      };
    },

    verifyToken(token) {
      sweepExpired();
      if (typeof token !== "string" || token.length < 40 || token.length > 1024) {
        return null;
      }
      const parts = token.split(".");
      if (parts.length !== 2 || !/^[A-Za-z0-9_-]+$/.test(parts[0]) || !/^[A-Za-z0-9_-]+$/.test(parts[1])) {
        return null;
      }
      const expectedSig = signPayload(parts[0]);
      if (!constantTimeEqual(parts[1], expectedSig)) {
        return null;
      }
      let payload;
      try {
        payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      } catch {
        return null;
      }
      if (
        !payload ||
        payload.purpose !== "admin_reset" ||
        typeof payload.sub !== "string" ||
        typeof payload.jti !== "string" ||
        typeof payload.exp !== "number"
      ) {
        return null;
      }
      const nowSec = Math.floor(Date.now() / 1000);
      if (payload.exp <= nowSec) {
        return null;
      }
      const email = normalizeEmail(payload.sub);
      if (!allowedAdmins.has(email)) {
        return null;
      }
      const jtiKey = hashJti(payload.jti);
      if (consumedJtis.has(jtiKey)) {
        return null;
      }
      return { email, jtiKey, expMs: payload.exp * 1000 };
    },

    consume(verified) {
      if (!verified || !verified.jtiKey) return false;
      if (consumedJtis.has(verified.jtiKey)) return false;
      consumedJtis.set(verified.jtiKey, verified.expMs);
      return true;
    },

    verifyAndConsume(token) {
      const verified = this.verifyToken(token);
      if (!verified) return null;
      if (!this.consume(verified)) return null;
      return { email: verified.email };
    },
  };
}
