import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const SCRYPT_LN = 15; // N = 32768 (32 MiB memory-hard cost)
const SCRYPT_R = 8;
const SCRYPT_P = 1;
const SCRYPT_KEYLEN = 64;
const SCRYPT_SALT_BYTES = 16;
const SCRYPT_MAXMEM = 64 * 1024 * 1024;

const MIN_SCRYPT_LN = 10;
const MAX_SCRYPT_LN = 17;
const MIN_SCRYPT_R = 1;
const MAX_SCRYPT_R = 16;
const MIN_SCRYPT_P = 1;
const MAX_SCRYPT_P = 4;

const MIN_PASSWORD_LEN = 6;
const MAX_PASSWORD_LEN = 8;
const MAX_EMAIL_LEN = 160;
const MIN_NAME_LEN = 2;
const MAX_NAME_LEN = 80;

const MAX_FAILED_ATTEMPTS = 5;
const LOCKOUT_MS = 15 * 60 * 1000;
const DEFAULT_SESSION_TTL_SEC = 7200; // 2 hours
const CSRF_COOKIE_NAME = "makemytv_csrf";
const CSRF_TTL_SEC = 3600;

const EMAIL_RE =
  /^[^\s@<>()[\]\\,;:"]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/;
const NUMERIC_PIN_RE = /^\d{6,8}$/;
const CONTROL_CHAR_RE = /[\u0000-\u001F\u007F]/;

export class AuthRequestError extends Error {
  constructor(statusCode, message, { fieldErrors = null, retryAfterSec = null, code = null } = {}) {
    super(message);
    this.statusCode = statusCode;
    this.fieldErrors = fieldErrors;
    this.retryAfterSec = retryAfterSec;
    this.code = code;
  }
}

function scryptAsync(password, salt, keylen, opts) {
  return new Promise((resolve, reject) => {
    crypto.scrypt(password, salt, keylen, opts, (err, derivedKey) => {
      if (err) reject(err);
      else resolve(derivedKey);
    });
  });
}

function constantTimeStringEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const bufA = Buffer.from(a, "utf8");
  const bufB = Buffer.from(b, "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

/**
 * Hashes a plaintext password using memory-hard scrypt (N=32768, r=8, p=1, 32 MiB)
 * encoded in a self-describing PHC-style string so parameters can be upgraded over time.
 */
export async function hashPassword(password, { ln = SCRYPT_LN, r = SCRYPT_R, p = SCRYPT_P } = {}) {
  if (typeof password !== "string" || password.length === 0 || password.length > MAX_PASSWORD_LEN) {
    throw new Error("Invalid password length for hashing.");
  }
  const n = 2 ** ln;
  const salt = crypto.randomBytes(SCRYPT_SALT_BYTES);
  const derived = await scryptAsync(password.normalize("NFKC"), salt, SCRYPT_KEYLEN, {
    N: n,
    r,
    p,
    maxmem: SCRYPT_MAXMEM,
  });
  return `$scrypt$ln=${ln},r=${r},p=${p}$${salt.toString("base64url")}$${derived.toString("base64url")}`;
}

/**
 * Verifies a password against a stored PHC-style scrypt hash using constant-time comparison.
 */
export async function verifyPassword(password, encodedHash) {
  if (typeof password !== "string" || password.length === 0 || password.length > MAX_PASSWORD_LEN) {
    return false;
  }
  if (typeof encodedHash !== "string" || encodedHash.length > 512) {
    return false;
  }
  const parts = encodedHash.split("$");
  if (parts.length !== 5 || parts[0] !== "" || parts[1] !== "scrypt") {
    return false;
  }
  const paramMatch = /^ln=(\d{1,2}),r=(\d{1,2}),p=(\d{1,2})$/.exec(parts[2]);
  if (!paramMatch) return false;
  const ln = Number.parseInt(paramMatch[1], 10);
  const r = Number.parseInt(paramMatch[2], 10);
  const p = Number.parseInt(paramMatch[3], 10);
  if (ln < MIN_SCRYPT_LN || ln > MAX_SCRYPT_LN || r < MIN_SCRYPT_R || r > MAX_SCRYPT_R || p < MIN_SCRYPT_P || p > MAX_SCRYPT_P) {
    return false;
  }
  if (!/^[A-Za-z0-9_-]+$/.test(parts[3]) || !/^[A-Za-z0-9_-]+$/.test(parts[4])) {
    return false;
  }
  let salt;
  let expected;
  try {
    salt = Buffer.from(parts[3], "base64url");
    expected = Buffer.from(parts[4], "base64url");
  } catch {
    return false;
  }
  if (salt.length < 16 || expected.length < 32 || expected.length > 128) {
    return false;
  }
  const derived = await scryptAsync(password.normalize("NFKC"), salt, expected.length, {
    N: 2 ** ln,
    r,
    p,
    maxmem: SCRYPT_MAXMEM,
  });
  return crypto.timingSafeEqual(derived, expected);
}

export function normalizeEmail(raw) {
  if (typeof raw !== "string") return "";
  return raw.trim().toLowerCase();
}

export function evaluatePasswordPolicy(password, _email = "") {
  const issues = [];
  if (typeof password !== "string") {
    return { valid: false, score: 0, issues: ["Enter a 6 to 8 digit numeric PIN."] };
  }
  const digitsOnly = /^\d+$/.test(password);
  const validLength = password.length >= MIN_PASSWORD_LEN && password.length <= MAX_PASSWORD_LEN;
  if (!digitsOnly) {
    issues.push("Use numbers only (0–9).");
  }
  if (!validLength) {
    issues.push(`Use ${MIN_PASSWORD_LEN} to ${MAX_PASSWORD_LEN} digits.`);
  }
  let score = 0;
  if (digitsOnly && validLength) {
    score = password.length === MAX_PASSWORD_LEN ? 4 : password.length === 7 ? 3 : 2;
  }

  return { valid: issues.length === 0, score, issues };
}

export function validateRegistrationInput(body) {
  const fieldErrors = {};
  const displayName = typeof body?.displayName === "string" ? body.displayName.trim() : "";
  const email = normalizeEmail(body?.email);
  const password = typeof body?.password === "string" ? body.password : "";

  if (displayName.length < MIN_NAME_LEN || displayName.length > MAX_NAME_LEN || CONTROL_CHAR_RE.test(displayName)) {
    fieldErrors.displayName = `Enter a name between ${MIN_NAME_LEN} and ${MAX_NAME_LEN} characters.`;
  }
  if (!email || email.length > MAX_EMAIL_LEN || CONTROL_CHAR_RE.test(email) || !EMAIL_RE.test(email)) {
    fieldErrors.email = "Enter a valid email address.";
  }
  const pwCheck = evaluatePasswordPolicy(password, email);
  if (!pwCheck.valid) {
    fieldErrors.password = pwCheck.issues[0];
  }

  if (Object.keys(fieldErrors).length > 0) {
    throw new AuthRequestError(400, "Please correct the highlighted fields.", { fieldErrors });
  }
  return { displayName, email, password };
}

export function validateLoginInput(body) {
  const fieldErrors = {};
  const email = normalizeEmail(body?.email);
  const password = typeof body?.password === "string" ? body.password : "";

  if (!email || email.length > MAX_EMAIL_LEN || CONTROL_CHAR_RE.test(email) || !EMAIL_RE.test(email)) {
    fieldErrors.email = "Enter a valid email address.";
  }
  if (!NUMERIC_PIN_RE.test(password)) {
    fieldErrors.password = "Enter your 6 to 8 digit numeric PIN.";
  }

  if (Object.keys(fieldErrors).length > 0) {
    throw new AuthRequestError(400, "Please enter a valid email and 6–8 digit PIN.", { fieldErrors });
  }
  return { email, password };
}

function hashSessionToken(token) {
  return crypto.createHash("sha256").update(token, "utf8").digest("hex");
}

function signCsrfValue(nonce, secretKey) {
  const sig = crypto.createHmac("sha256", secretKey).update(`csrf:${nonce}`, "utf8").digest("base64url");
  return `${nonce}.${sig}`;
}

export function issueCsrfToken(secretKey) {
  const nonce = crypto.randomBytes(24).toString("base64url");
  const token = signCsrfValue(nonce, secretKey);
  const cookie = `${CSRF_COOKIE_NAME}=${token}; Path=/; HttpOnly; Secure; SameSite=None; Partitioned; Max-Age=${CSRF_TTL_SEC}`;
  return { token, cookie, expiresInSec: CSRF_TTL_SEC };
}

function verifySignedCsrfToken(token, secretKey) {
  if (typeof token !== "string" || token.length < 40 || token.length > 200) return false;
  const parts = token.split(".");
  if (parts.length !== 2 || !/^[A-Za-z0-9_-]{24,64}$/.test(parts[0])) return false;
  const expected = signCsrfValue(parts[0], secretKey);
  return constantTimeStringEqual(token, expected);
}

export function parseCookieHeader(cookieHeader) {
  const out = {};
  if (typeof cookieHeader !== "string" || cookieHeader.length === 0 || cookieHeader.length > 8192) {
    return out;
  }
  for (const part of cookieHeader.split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    const key = part.slice(0, idx).trim();
    const val = part.slice(idx + 1).trim();
    if (key && !(key in out)) {
      out[key] = val;
    }
  }
  return out;
}

/**
 * Verifies same-origin/allowlisted Origin header (when present) and HMAC-bound
 * double-submit CSRF token between the HttpOnly cookie and X-CSRF-Token header.
 */
export function verifyCsrfAndOrigin(req, { secretKey, allowedOrigins = new Set() } = {}) {
  const origin = req.headers.origin;
  if (typeof origin === "string" && origin.trim().length > 0) {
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

  const cookies = parseCookieHeader(req.headers.cookie);
  const cookieToken = cookies[CSRF_COOKIE_NAME] || "";
  const headerToken = typeof req.headers["x-csrf-token"] === "string" ? req.headers["x-csrf-token"].trim() : "";

  if (!cookieToken || !headerToken) {
    throw new AuthRequestError(403, "Missing CSRF security token. Refresh and try again.", {
      code: "CSRF_MISSING",
    });
  }
  if (!verifySignedCsrfToken(cookieToken, secretKey) || !verifySignedCsrfToken(headerToken, secretKey)) {
    throw new AuthRequestError(403, "Invalid CSRF security token. Refresh and try again.", {
      code: "CSRF_INVALID",
    });
  }
  if (!constantTimeStringEqual(cookieToken, headerToken)) {
    throw new AuthRequestError(403, "CSRF token mismatch. Refresh and try again.", {
      code: "CSRF_MISMATCH",
    });
  }
}

function sanitizePublicUser(record) {
  return {
    uid: record.uid,
    email: record.email,
    displayName: record.displayName,
    createdAt: record.createdAt,
  };
}

function resolveSafeStorePath(storePath) {
  if (!storePath || typeof storePath !== "string" || !storePath.trim()) return null;
  const resolved = path.resolve(storePath.trim());
  const baseDir = path.dirname(resolved);
  if (!resolved.startsWith(baseDir + path.sep)) {
    throw new Error("Invalid AUTH_STORE_PATH.");
  }
  return resolved;
}

export function createPasswordAuthService({
  secretKey,
  storePath = "",
  sessionTtlSec = DEFAULT_SESSION_TTL_SEC,
  scryptParams = { ln: SCRYPT_LN, r: SCRYPT_R, p: SCRYPT_P },
} = {}) {
  if (!secretKey || !Buffer.isBuffer(secretKey) || secretKey.length < 32) {
    throw new Error("Password auth service requires a 32-byte secret key.");
  }
  const safeStorePath = resolveSafeStorePath(storePath);
  const ttlSec = Math.min(Math.max(Number(sessionTtlSec) || DEFAULT_SESSION_TTL_SEC, 60), 86400);

  const usersByEmail = new Map();
  const usersByUid = new Map();
  const sessionsByHash = new Map();

  let dummyHashPromise = null;
  function getDummyHash() {
    if (!dummyHashPromise) {
      dummyHashPromise = hashPassword("94827163", scryptParams);
    }
    return dummyHashPromise;
  }

  function loadStoreFromDisk() {
    if (!safeStorePath || !fs.existsSync(safeStorePath)) return;
    try {
      const raw = JSON.parse(fs.readFileSync(safeStorePath, "utf8"));
      if (raw && Array.isArray(raw.users)) {
        for (const u of raw.users) {
          if (
            u &&
            typeof u.uid === "string" &&
            typeof u.email === "string" &&
            typeof u.displayName === "string" &&
            typeof u.passwordHash === "string"
          ) {
            const record = {
              uid: u.uid,
              email: normalizeEmail(u.email),
              displayName: u.displayName,
              passwordHash: u.passwordHash,
              createdAt: typeof u.createdAt === "string" ? u.createdAt : new Date().toISOString(),
              updatedAt: typeof u.updatedAt === "string" ? u.updatedAt : new Date().toISOString(),
              failedAttempts: Number.isInteger(u.failedAttempts) ? u.failedAttempts : 0,
              lockedUntil: typeof u.lockedUntil === "number" ? u.lockedUntil : 0,
            };
            usersByEmail.set(record.email, record);
            usersByUid.set(record.uid, record);
          }
        }
      }
    } catch {
      throw new Error("Failed to read configured AUTH_STORE_PATH.");
    }
  }

  function persistStoreToDisk() {
    if (!safeStorePath) return;
    const dir = path.dirname(safeStorePath);
    fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
    const tmpPath = `${safeStorePath}.${process.pid}.${crypto.randomBytes(6).toString("hex")}.tmp`;
    const payload = JSON.stringify({ users: Array.from(usersByEmail.values()) });
    fs.writeFileSync(tmpPath, payload, { encoding: "utf8", mode: 0o600 });
    fs.renameSync(tmpPath, safeStorePath);
  }

  loadStoreFromDisk();

  function sweepExpiredSessions(nowMs = Date.now()) {
    for (const [hash, session] of sessionsByHash.entries()) {
      if (session.expiresAtMs <= nowMs) {
        sessionsByHash.delete(hash);
      }
    }
  }

  function createSessionForUser(user) {
    sweepExpiredSessions();
    const token = crypto.randomBytes(32).toString("base64url");
    const tokenHash = hashSessionToken(token);
    const expiresAtMs = Date.now() + ttlSec * 1000;
    sessionsByHash.set(tokenHash, {
      uid: user.uid,
      expiresAtMs,
    });
    return { token, expiresInSec: ttlSec };
  }

  return {
    csrfCookieName: CSRF_COOKIE_NAME,

    issueCsrf() {
      return issueCsrfToken(secretKey);
    },

    async register(body) {
      const { displayName, email, password } = validateRegistrationInput(body);
      if (usersByEmail.has(email)) {
        // Compute a hash anyway to reduce registration timing differences.
        await hashPassword(password, scryptParams);
        throw new AuthRequestError(
          409,
          "Unable to create an account with those details. If you already registered, please sign in.",
          { code: "EMAIL_EXISTS" }
        );
      }
      const passwordHash = await hashPassword(password, scryptParams);
      const nowIso = new Date().toISOString();
      const record = {
        uid: `pwd_${crypto.randomBytes(16).toString("hex")}`,
        email,
        displayName,
        passwordHash,
        createdAt: nowIso,
        updatedAt: nowIso,
        failedAttempts: 0,
        lockedUntil: 0,
      };
      usersByEmail.set(email, record);
      usersByUid.set(record.uid, record);
      persistStoreToDisk();

      const session = createSessionForUser(record);
      return {
        user: sanitizePublicUser(record),
        token: session.token,
        expiresInSec: session.expiresInSec,
      };
    },

    async login(body) {
      const { email, password } = validateLoginInput(body);
      const record = usersByEmail.get(email);
      const nowMs = Date.now();

      if (record && record.lockedUntil > nowMs) {
        const retryAfterSec = Math.max(1, Math.ceil((record.lockedUntil - nowMs) / 1000));
        throw new AuthRequestError(
          429,
          `Account temporarily locked after too many attempts. Try again in ${Math.ceil(retryAfterSec / 60)} min.`,
          { retryAfterSec, code: "ACCOUNT_LOCKED" }
        );
      }

      const hashToCheck = record ? record.passwordHash : await getDummyHash();
      const matches = await verifyPassword(password, hashToCheck);

      if (!record || !matches) {
        if (record) {
          record.failedAttempts += 1;
          record.updatedAt = new Date(nowMs).toISOString();
          if (record.failedAttempts >= MAX_FAILED_ATTEMPTS) {
            record.lockedUntil = nowMs + LOCKOUT_MS;
            record.failedAttempts = 0;
          }
          persistStoreToDisk();
        }
        throw new AuthRequestError(401, "Invalid email or PIN.", {
          code: "INVALID_CREDENTIALS",
        });
      }

      if (record.failedAttempts > 0 || record.lockedUntil > 0) {
        record.failedAttempts = 0;
        record.lockedUntil = 0;
        record.updatedAt = new Date(nowMs).toISOString();
        persistStoreToDisk();
      }

      const session = createSessionForUser(record);
      return {
        user: sanitizePublicUser(record),
        token: session.token,
        expiresInSec: session.expiresInSec,
      };
    },

    verifySessionToken(token) {
      if (typeof token !== "string" || token.length < 32 || token.length > 256 || !/^[A-Za-z0-9_-]+$/.test(token)) {
        return null;
      }
      const tokenHash = hashSessionToken(token);
      const session = sessionsByHash.get(tokenHash);
      if (!session) return null;
      if (session.expiresAtMs <= Date.now()) {
        sessionsByHash.delete(tokenHash);
        return null;
      }
      const user = usersByUid.get(session.uid);
      if (!user) {
        sessionsByHash.delete(tokenHash);
        return null;
      }
      return {
        uid: user.uid,
        email: user.email,
        displayName: user.displayName,
        emailVerified: false,
        authMethod: "password",
        createdAt: user.createdAt,
      };
    },

    revokeSessionToken(token) {
      if (typeof token !== "string" || token.length < 32 || token.length > 256) return false;
      return sessionsByHash.delete(hashSessionToken(token));
    },

    revokeAllSessionsForUser(uid) {
      let removed = 0;
      for (const [hash, session] of sessionsByHash.entries()) {
        if (session.uid === uid) {
          sessionsByHash.delete(hash);
          removed += 1;
        }
      }
      return removed;
    },

    hasUser(email) {
      return usersByEmail.has(normalizeEmail(email));
    },

    async resetUserPasswordByEmail(email, newPassword) {
      const normalized = normalizeEmail(email);
      const pwCheck = evaluatePasswordPolicy(newPassword, normalized);
      if (!pwCheck.valid) {
        throw new AuthRequestError(400, pwCheck.issues[0], {
          fieldErrors: { newPin: pwCheck.issues[0] },
        });
      }
      const record = usersByEmail.get(normalized);
      if (!record) {
        throw new AuthRequestError(404, "Account is not registered for PIN login.", {
          code: "ACCOUNT_NOT_FOUND",
        });
      }
      record.passwordHash = await hashPassword(newPassword, scryptParams);
      record.failedAttempts = 0;
      record.lockedUntil = 0;
      record.updatedAt = new Date().toISOString();
      persistStoreToDisk();
      this.revokeAllSessionsForUser(record.uid);
      return sanitizePublicUser(record);
    },
  };
}
