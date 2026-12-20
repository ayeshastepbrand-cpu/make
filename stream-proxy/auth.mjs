import crypto from "node:crypto";

const FIREBASE_CERTS_URL =
  "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com";

export class AuthError extends Error {
  constructor(message = "Unauthorized") {
    super(message);
    this.statusCode = 401;
  }
}

export function createFirebaseTokenVerifier({ projectId, fetchImpl = fetch } = {}) {
  let cachedCerts = null;
  let expiresAtMs = 0;

  async function loadCerts() {
    const now = Date.now();
    if (cachedCerts && now < expiresAtMs) {
      return cachedCerts;
    }
    const res = await fetchImpl(FIREBASE_CERTS_URL, {
      headers: { Accept: "application/json" },
    });
    if (!res.ok) {
      throw new AuthError("Unable to verify sign-in right now.");
    }
    const body = await res.json();
    const cacheControl = res.headers.get("cache-control") || "";
    const match = /max-age=(\d+)/i.exec(cacheControl);
    const maxAgeSec = match ? Math.min(Math.max(Number.parseInt(match[1], 10), 60), 86400) : 3600;
    cachedCerts = body;
    expiresAtMs = now + maxAgeSec * 1000;
    return cachedCerts;
  }

  return async function verifyFirebaseIdToken(token) {
    if (!projectId) {
      throw new AuthError("Authentication is not configured on the proxy server.");
    }
    if (typeof token !== "string" || token.length < 20 || token.length > 8192) {
      throw new AuthError("Missing or malformed Bearer token.");
    }
    const parts = token.split(".");
    if (parts.length !== 3) {
      throw new AuthError("Invalid token structure.");
    }

    let header;
    let payload;
    try {
      header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
      payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    } catch {
      throw new AuthError("Invalid token encoding.");
    }

    if (header.alg !== "RS256" || typeof header.kid !== "string" || !header.kid) {
      throw new AuthError("Unsupported token algorithm.");
    }

    const certs = await loadCerts();
    const cert = certs?.[header.kid];
    if (typeof cert !== "string") {
      throw new AuthError("Unknown token signing key.");
    }

    const verifier = crypto.createVerify("RSA-SHA256");
    verifier.update(`${parts[0]}.${parts[1]}`);
    verifier.end();
    const signature = Buffer.from(parts[2], "base64url");
    if (!verifier.verify(cert, signature)) {
      throw new AuthError("Invalid token signature.");
    }

    const nowSec = Math.floor(Date.now() / 1000);
    const expectedIssuer = `https://securetoken.google.com/${projectId}`;
    if (payload.aud !== projectId) throw new AuthError("Invalid token audience.");
    if (payload.iss !== expectedIssuer) throw new AuthError("Invalid token issuer.");
    if (typeof payload.sub !== "string" || payload.sub.length === 0 || payload.sub.length > 128) {
      throw new AuthError("Invalid token subject.");
    }
    if (typeof payload.exp !== "number" || payload.exp <= nowSec - 30) {
      throw new AuthError("Token has expired.");
    }
    if (typeof payload.iat !== "number" || payload.iat > nowSec + 60) {
      throw new AuthError("Invalid token issue time.");
    }

    return {
      uid: payload.sub,
      email: typeof payload.email === "string" ? payload.email : null,
      emailVerified: payload.email_verified === true,
    };
  };
}
