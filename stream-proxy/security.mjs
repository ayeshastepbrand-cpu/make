import crypto from "node:crypto";
import dns from "node:dns/promises";
import net from "node:net";

const BLOCKED_HOSTNAMES = new Set([
  "localhost",
  "localhost.localdomain",
  "metadata",
  "metadata.google.internal",
  "metadata.goog",
]);

const ALLOWED_MEDIA_EXTENSIONS = new Set([
  ".mp4",
  ".m4v",
  ".m4a",
  ".m4s",
  ".mov",
  ".webm",
  ".mkv",
  ".ts",
  ".m3u8",
  ".mpd",
  ".mp3",
  ".aac",
  ".ogg",
  ".opus",
  ".key",
  ".vtt",
  ".cmfv",
  ".cmfa",
]);

const ALLOWED_EXACT_CONTENT_TYPES = new Set([
  "application/vnd.apple.mpegurl",
  "application/x-mpegurl",
  "audio/mpegurl",
  "audio/x-mpegurl",
  "application/dash+xml",
  "video/mp2t",
  "text/vtt",
]);

export function parseHostAllowlist(raw) {
  if (!raw || typeof raw !== "string") return [];
  const entries = [];
  for (const part of raw.split(",")) {
    const cleaned = part.trim().toLowerCase().replace(/\.+$/, "");
    if (!cleaned || cleaned === "*") continue;
    if (cleaned.startsWith("*.")) {
      const suffix = cleaned.slice(2);
      if (suffix.includes(".") && !suffix.includes("*")) {
        entries.push({ type: "suffix", value: suffix });
      }
    } else if (!cleaned.includes("*")) {
      entries.push({ type: "exact", value: cleaned });
    }
  }
  return entries;
}

export function isHostAllowed(hostname, allowlist) {
  const host = hostname.toLowerCase().replace(/\.+$/, "");
  for (const entry of allowlist) {
    if (entry.type === "exact" && host === entry.value) return true;
    if (entry.type === "suffix" && (host === entry.value || host.endsWith(`.${entry.value}`))) {
      return true;
    }
  }
  return false;
}

function isPublicIpv4(ip) {
  const parts = ip.split(".").map((n) => Number.parseInt(n, 10));
  if (parts.length !== 4 || parts.some((n) => !Number.isInteger(n) || n < 0 || n > 255)) {
    return false;
  }
  const [a, b, c] = parts;
  if (a === 0 || a === 10 || a === 127) return false;
  if (a === 100 && b >= 64 && b <= 127) return false; // CGNAT 100.64.0.0/10
  if (a === 169 && b === 254) return false; // Link-local & cloud metadata
  if (a === 172 && b >= 16 && b <= 31) return false; // Private 172.16.0.0/12
  if (a === 192 && b === 0 && (c === 0 || c === 2)) return false;
  if (a === 192 && b === 168) return false; // Private 192.168.0.0/16
  if (a === 198 && (b === 18 || b === 19)) return false; // Benchmarking
  if (a === 198 && b === 51 && c === 100) return false;
  if (a === 203 && b === 0 && c === 113) return false;
  if (a >= 224) return false; // Multicast & reserved
  return true;
}

function expandIpv6(ip) {
  const zoneIdx = ip.indexOf("%");
  const raw = zoneIdx >= 0 ? ip.slice(0, zoneIdx) : ip;
  const halves = raw.split("::");
  if (halves.length > 2) return null;

  const parseSide = (side) => {
    if (!side) return [];
    const tokens = side.split(":");
    const groups = [];
    for (const token of tokens) {
      if (token.includes(".")) {
        const v4 = token.split(".").map((n) => Number.parseInt(n, 10));
        if (v4.length !== 4 || v4.some((n) => !Number.isInteger(n) || n < 0 || n > 255)) {
          return null;
        }
        groups.push((v4[0] << 8) | v4[1], (v4[2] << 8) | v4[3]);
      } else {
        if (!/^[0-9a-fA-F]{1,4}$/.test(token)) return null;
        groups.push(Number.parseInt(token, 16));
      }
    }
    return groups;
  };

  const left = parseSide(halves[0]);
  const right = halves.length === 2 ? parseSide(halves[1]) : [];
  if (!left || !right) return null;
  if (halves.length === 1) {
    return left.length === 8 ? left : null;
  }
  const missing = 8 - left.length - right.length;
  if (missing < 1) return null;
  return [...left, ...new Array(missing).fill(0), ...right];
}

export function isPublicIp(ip) {
  if (!ip || typeof ip !== "string") return false;
  const version = net.isIP(ip);
  if (version === 4) return isPublicIpv4(ip);
  if (version !== 6) return false;

  const groups = expandIpv6(ip);
  if (!groups) return false;

  const allZeroFirst5 = groups[0] === 0 && groups[1] === 0 && groups[2] === 0 && groups[3] === 0 && groups[4] === 0;
  // Unspecified :: and loopback ::1
  if (allZeroFirst5 && groups[5] === 0 && groups[6] === 0 && (groups[7] === 0 || groups[7] === 1)) {
    return false;
  }
  // IPv4-mapped ::ffff:0:0/96 or IPv4-compatible ::/96
  if (allZeroFirst5 && (groups[5] === 0xffff || groups[5] === 0)) {
    const v4 = `${groups[6] >> 8}.${groups[6] & 0xff}.${groups[7] >> 8}.${groups[7] & 0xff}`;
    return isPublicIpv4(v4);
  }
  // NAT64 64:ff9b::/96
  if (groups[0] === 0x0064 && groups[1] === 0xff9b && groups[2] === 0 && groups[3] === 0 && groups[4] === 0 && groups[5] === 0) {
    const v4 = `${groups[6] >> 8}.${groups[6] & 0xff}.${groups[7] >> 8}.${groups[7] & 0xff}`;
    return isPublicIpv4(v4);
  }
  const first = groups[0];
  if ((first & 0xfe00) === 0xfc00) return false; // Unique local fc00::/7
  if ((first & 0xffc0) === 0xfe80) return false; // Link-local fe80::/10
  if ((first & 0xff00) === 0xff00) return false; // Multicast ff00::/8
  if (first === 0x2001 && groups[1] === 0x0db8) return false; // Documentation
  return true;
}

export async function defaultLookupAll(hostname) {
  return dns.lookup(hostname, { all: true, verbatim: true });
}

export class ProxyValidationError extends Error {
  constructor(statusCode, message) {
    super(message);
    this.statusCode = statusCode;
  }
}

export async function validateAndResolveUrl(rawUrl, options = {}) {
  const {
    allowlist = [],
    allowAnyPublicHost = false,
    allowPrivateForTests = false,
    lookupAll = defaultLookupAll,
    maxUrlLength = 2000,
  } = options;

  if (typeof rawUrl !== "string") {
    throw new ProxyValidationError(400, "A valid video URL is required.");
  }
  const trimmed = rawUrl.trim();
  if (trimmed.length < 8 || trimmed.length > maxUrlLength) {
    throw new ProxyValidationError(400, "Video URL length is invalid.");
  }

  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    throw new ProxyValidationError(400, "Video URL is malformed.");
  }

  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    throw new ProxyValidationError(400, "Only HTTP and HTTPS video URLs are supported.");
  }
  if (parsed.username || parsed.password) {
    throw new ProxyValidationError(400, "Embedded URL credentials are not permitted.");
  }

  const hostname = parsed.hostname.replace(/^\[|\]$/g, "").toLowerCase().replace(/\.+$/, "");
  if (!hostname) {
    throw new ProxyValidationError(400, "Video URL is missing a host.");
  }
  if (!allowPrivateForTests) {
    if (BLOCKED_HOSTNAMES.has(hostname) || hostname.endsWith(".local") || hostname.endsWith(".internal")) {
      throw new ProxyValidationError(403, "That host is not allowed.");
    }
  }
  if (!allowAnyPublicHost) {
    if (allowlist.length === 0 || !isHostAllowed(hostname, allowlist)) {
      throw new ProxyValidationError(403, "Stream host is not on the configured allowlist.");
    }
  }

  let records;
  const ipVersion = net.isIP(hostname);
  if (ipVersion !== 0) {
    records = [{ address: hostname, family: ipVersion }];
  } else {
    try {
      records = await lookupAll(hostname);
    } catch {
      throw new ProxyValidationError(502, "Could not resolve the stream host.");
    }
  }

  if (!Array.isArray(records) || records.length === 0) {
    throw new ProxyValidationError(502, "Stream host returned no addresses.");
  }

  if (!allowPrivateForTests) {
    for (const rec of records) {
      if (!isPublicIp(rec.address)) {
        throw new ProxyValidationError(403, "Stream host resolves to a restricted address.");
      }
    }
  }

  const chosen = records[0];
  return {
    url: parsed,
    address: chosen.address,
    family: chosen.family,
  };
}

export function deriveSecretKey(envSecret) {
  if (typeof envSecret === "string" && envSecret.trim().length > 0) {
    return crypto.createHash("sha256").update(envSecret.trim(), "utf8").digest();
  }
  return crypto.randomBytes(32);
}

export function sealStreamToken(payload, secretKey) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", secretKey, iv);
  const plaintext = Buffer.from(JSON.stringify(payload), "utf8");
  const encrypted = Buffer.concat([cipher.update(plaintext), cipher.final()]);
  const tag = cipher.getAuthTag();
  return Buffer.concat([iv, tag, encrypted]).toString("base64url");
}

export function openStreamToken(token, secretKey) {
  if (typeof token !== "string" || token.length < 40 || token.length > 6000) {
    throw new ProxyValidationError(400, "Invalid stream token.");
  }
  if (token.length % 4 === 1 || !/^[A-Za-z0-9_-]+$/.test(token)) {
    throw new ProxyValidationError(401, "Stream token is invalid or tampered.");
  }
  let raw;
  try {
    raw = Buffer.from(token, "base64url");
  } catch {
    throw new ProxyValidationError(401, "Stream token is invalid or tampered.");
  }
  if (raw.length < 29 || raw.toString("base64url") !== token) {
    throw new ProxyValidationError(401, "Stream token is invalid or tampered.");
  }
  const iv = raw.subarray(0, 12);
  const tag = raw.subarray(12, 28);
  const ciphertext = raw.subarray(28);
  try {
    const decipher = crypto.createDecipheriv("aes-256-gcm", secretKey, iv);
    decipher.setAuthTag(tag);
    const decrypted = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
    const parsed = JSON.parse(decrypted.toString("utf8"));
    if (!parsed || typeof parsed.u !== "string" || typeof parsed.uid !== "string" || typeof parsed.exp !== "number") {
      throw new ProxyValidationError(401, "Invalid stream token payload.");
    }
    return parsed;
  } catch (err) {
    if (err instanceof ProxyValidationError) throw err;
    throw new ProxyValidationError(401, "Stream token is invalid or tampered.");
  }
}

export function isValidRangeHeader(value) {
  if (typeof value !== "string" || value.length === 0 || value.length > 128) return false;
  return /^bytes=(\d+-\d*|\d*-\d+)(,\s*(\d+-\d*|\d*-\d+))*$/.test(value.trim());
}

export function isAllowedMediaContentType(contentTypeHeader, pathname = "") {
  const mime = typeof contentTypeHeader === "string"
    ? contentTypeHeader.split(";")[0].trim().toLowerCase()
    : "";

  if (mime.startsWith("video/") || mime.startsWith("audio/") || ALLOWED_EXACT_CONTENT_TYPES.has(mime)) {
    return true;
  }

  const lowerPath = pathname.toLowerCase();
  const dotIdx = lowerPath.lastIndexOf(".");
  const ext = dotIdx >= 0 ? lowerPath.slice(dotIdx) : "";
  if ((mime === "" || mime === "application/octet-stream" || mime === "binary/octet-stream") && ALLOWED_MEDIA_EXTENSIONS.has(ext)) {
    return true;
  }
  if ((mime === "application/xml" || mime === "text/xml") && ext === ".mpd") {
    return true;
  }
  return false;
}

export function createWindowRateLimiter({ windowMs, max }) {
  const buckets = new Map();
  let lastSweep = Date.now();

  return function check(key) {
    const now = Date.now();
    if (now - lastSweep > windowMs) {
      for (const [k, entry] of buckets.entries()) {
        if (entry.resetAt <= now) buckets.delete(k);
      }
      lastSweep = now;
    }
    let entry = buckets.get(key);
    if (!entry || entry.resetAt <= now) {
      entry = { count: 0, resetAt: now + windowMs };
      buckets.set(key, entry);
    }
    entry.count += 1;
    const allowed = entry.count <= max;
    const remaining = Math.max(0, max - entry.count);
    const retryAfterSec = allowed ? 0 : Math.max(1, Math.ceil((entry.resetAt - now) / 1000));
    return { allowed, remaining, retryAfterSec };
  };
}

export function createRateLimiter({ windowMs, max }) {
  const check = createWindowRateLimiter({ windowMs, max });
  return function allow(key) {
    return check(key).allowed;
  };
}

