import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import {
  AuthRequestError,
  createPasswordAuthService,
  evaluatePasswordPolicy,
  hashPassword,
  validateRegistrationInput,
  verifyPassword,
} from "../password-auth.mjs";
import { loadSmtpConfigFromEnv } from "../mailer.mjs";
import { createProxyServer } from "../server.mjs";

const TEST_SECRET = crypto.randomBytes(32);

function listenServer(instance) {
  return new Promise((resolve) => {
    instance.server.listen(0, "127.0.0.1", () => {
      const addr = instance.server.address();
      resolve(`http://127.0.0.1:${addr.port}`);
    });
  });
}

async function getCsrf(baseUrl, origin = "https://makemytv.app") {
  const res = await fetch(`${baseUrl}/api/auth/csrf`, {
    headers: { Origin: origin },
  });
  assert.equal(res.status, 200);
  const setCookie = res.headers.get("set-cookie") || "";
  assert.match(setCookie, /HttpOnly/i);
  assert.match(setCookie, /Secure/i);
  assert.match(setCookie, /SameSite=None/i);
  assert.match(setCookie, /Partitioned/i);
  const cookiePair = setCookie.split(";")[0];
  const data = await res.json();
  assert.ok(typeof data.csrfToken === "string" && data.csrfToken.length > 40);
  return { csrfToken: data.csrfToken, cookie: cookiePair };
}

test("hashPassword uses memory-hard scrypt with unique salts and rejects tampered hashes", async () => {
  const pw = "482917";
  const h1 = await hashPassword(pw, { ln: 12, r: 8, p: 1 });
  const h2 = await hashPassword(pw, { ln: 12, r: 8, p: 1 });

  assert.match(h1, /^\$scrypt\$ln=12,r=8,p=1\$[A-Za-z0-9_-]+\$[A-Za-z0-9_-]+$/);
  assert.notEqual(h1, h2);
  assert.equal(await verifyPassword(pw, h1), true);
  assert.equal(await verifyPassword("555123", h1), false);

  // Tamper with hash bytes
  const tampered = h1.slice(0, -2) + (h1.endsWith("AA") ? "BB" : "AA");
  assert.equal(await verifyPassword(pw, tampered), false);

  // Out-of-bounds DoS cost parameter rejected
  assert.equal(await verifyPassword(pw, "$scrypt$ln=99,r=8,p=1$AAAAAAAAAAAAAAAAAAAAAA$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"), false);
});

test("registration input validation enforces 6–8 digit numeric PIN policy, email format, and name bounds", () => {
  assert.equal(evaluatePasswordPolicy("12345", "a@b.com").valid, false);
  assert.equal(evaluatePasswordPolicy("123456789", "a@b.com").valid, false);
  assert.equal(evaluatePasswordPolicy("abc123", "a@b.com").valid, false);
  assert.equal(evaluatePasswordPolicy("12-34-56", "a@b.com").valid, false);
  assert.equal(evaluatePasswordPolicy("111111", "a@b.com").valid, true);
  assert.equal(evaluatePasswordPolicy("000000", "a@b.com").valid, true);
  assert.equal(evaluatePasswordPolicy("123456", "a@b.com").valid, true);
  assert.equal(evaluatePasswordPolicy("12345678", "a@b.com").valid, true);
  assert.equal(evaluatePasswordPolicy("482917", "priya@makemytv.app").valid, true);
  assert.equal(evaluatePasswordPolicy("7391542", "priya@makemytv.app").valid, true);
  assert.equal(evaluatePasswordPolicy("90481625", "priya@makemytv.app").valid, true);

  assert.throws(
    () => validateRegistrationInput({ displayName: "A", email: "not-an-email", password: "abc" }),
    (err) =>
      err instanceof AuthRequestError &&
      err.statusCode === 400 &&
      Boolean(err.fieldErrors.displayName && err.fieldErrors.email && err.fieldErrors.password)
  );
});

test("full email/password flow: register, duplicate denial, login, /me, stream session, and logout revocation", async () => {
  const allowedOrigins = new Set(["https://makemytv.app"]);
  const instance = createProxyServer({
    secretKey: TEST_SECRET,
    allowedOrigins,
    allowAnyPublicHost: true,
    allowPrivateForTests: true,
    registerRateLimitPer15Min: 20,
    loginRateLimitPer15Min: 20,
    loginEmailRateLimitPer15Min: 20,
  });
  const baseUrl = await listenServer(instance);
  try {
    const csrf = await getCsrf(baseUrl);

    // Register
    const regRes = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({
        displayName: "Priya Sharma",
        email: "Priya.Test@MakeMyTV.app",
        password: "7391542",
      }),
    });
    assert.equal(regRes.status, 201);
    assert.equal(regRes.headers.get("access-control-allow-origin"), "https://makemytv.app");
    assert.equal(regRes.headers.get("access-control-allow-credentials"), "true");
    assert.equal(regRes.headers.get("cache-control"), "private, no-store");
    const regData = await regRes.json();
    assert.equal(regData.user.email, "priya.test@makemytv.app");
    assert.equal(regData.user.displayName, "Priya Sharma");
    assert.equal("passwordHash" in regData.user, false);
    assert.equal("password" in regData.user, false);
    assert.ok(regData.token.length >= 40);

    // Duplicate email rejected with 409
    const dupRes = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({
        displayName: "Priya Duplicate",
        email: "priya.test@makemytv.app",
        password: "90481625",
      }),
    });
    assert.equal(dupRes.status, 409);

    // Wrong password vs unknown email return identical generic 401 message
    const wrongRes = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "priya.test@makemytv.app", password: "555123" }),
    });
    const unknownRes = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "nobody@makemytv.app", password: "555123" }),
    });
    assert.equal(wrongRes.status, 401);
    assert.equal(unknownRes.status, 401);
    assert.equal((await wrongRes.json()).error, (await unknownRes.json()).error);

    // Login succeeds
    const loginRes = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "priya.test@makemytv.app", password: "7391542" }),
    });
    assert.equal(loginRes.status, 200);
    const { token } = await loginRes.json();

    // /api/auth/me works with Bearer token
    const meRes = await fetch(`${baseUrl}/api/auth/me`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    assert.equal(meRes.status, 200);
    const meData = await meRes.json();
    assert.equal(meData.user.email, "priya.test@makemytv.app");
    assert.equal(meData.user.authMethod, "password");

    // Token works on /api/stream/session too
    const streamSessionRes = await fetch(`${baseUrl}/api/stream/session`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ url: "https://example.com/sample.mp4" }),
    });
    assert.equal(streamSessionRes.status, 200);
    const streamSessionData = await streamSessionRes.json();
    assert.ok(streamSessionData.streamUrl.includes("/api/stream?token="));

    // Logout revokes token immediately
    const logoutRes = await fetch(`${baseUrl}/api/auth/logout`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        Authorization: `Bearer ${token}`,
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
    });
    assert.equal(logoutRes.status, 200);

    const afterLogoutMe = await fetch(`${baseUrl}/api/auth/me`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    assert.equal(afterLogoutMe.status, 401);
  } finally {
    await instance.close();
  }
});

test("CSRF, Origin allowlist, and Content-Type protections block cross-site and form attacks", async () => {
  const allowedOrigins = new Set(["https://makemytv.app"]);
  const instance = createProxyServer({
    secretKey: TEST_SECRET,
    allowedOrigins,
    registerRateLimitPer15Min: 20,
  });
  const baseUrl = await listenServer(instance);
  try {
    const csrf = await getCsrf(baseUrl);
    const body = JSON.stringify({
      displayName: "Test User",
      email: "csrf@makemytv.app",
      password: "482917",
    });

    // Missing CSRF header
    const noHeader = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json", Cookie: csrf.cookie },
      body,
    });
    assert.equal(noHeader.status, 403);

    // Mismatched CSRF cookie vs header
    const otherCsrf = await getCsrf(baseUrl);
    const mismatch = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": otherCsrf.csrfToken,
      },
      body,
    });
    assert.equal(mismatch.status, 403);

    // Disallowed cross-origin Origin
    const badOrigin = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://evil.example",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body,
    });
    assert.equal(badOrigin.status, 403);
    assert.equal(badOrigin.headers.get("access-control-allow-origin"), null);

    // Non-JSON form Content-Type rejected
    const formPost = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/x-www-form-urlencoded",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: "email=a%40b.com&password=x",
    });
    assert.equal(formPost.status, 415);
  } finally {
    await instance.close();
  }
});

test("rate limiting and account lockout throttle brute-force login attempts", async () => {
  const allowedOrigins = new Set(["https://makemytv.app"]);
  const instance = createProxyServer({
    secretKey: TEST_SECRET,
    allowedOrigins,
    registerRateLimitPer15Min: 10,
    loginRateLimitPer15Min: 3,
    loginEmailRateLimitPer15Min: 10,
  });
  const baseUrl = await listenServer(instance);
  try {
    const csrf = await getCsrf(baseUrl);
    for (let i = 0; i < 3; i += 1) {
      const res = await fetch(`${baseUrl}/api/auth/login`, {
        method: "POST",
        headers: {
          Origin: "https://makemytv.app",
          "Content-Type": "application/json",
          Cookie: csrf.cookie,
          "X-CSRF-Token": csrf.csrfToken,
        },
        body: JSON.stringify({ email: "rate@makemytv.app", password: "555123" }),
      });
      assert.equal(res.status, 401);
    }
    const blocked = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "rate@makemytv.app", password: "555123" }),
    });
    assert.equal(blocked.status, 429);
    assert.ok(Number.parseInt(blocked.headers.get("retry-after") || "0", 10) >= 1);
  } finally {
    await instance.close();
  }

  // Test per-account lockout directly
  const svc = createPasswordAuthService({
    secretKey: TEST_SECRET,
    scryptParams: { ln: 12, r: 8, p: 1 },
  });
  await svc.register({ displayName: "Rahul M", email: "rahul@makemytv.app", password: "90481625" });
  for (let i = 0; i < 5; i += 1) {
    await assert.rejects(
      () => svc.login({ email: "rahul@makemytv.app", password: "555123" }),
      (err) => err instanceof AuthRequestError && err.statusCode === 401
    );
  }
  await assert.rejects(
    () => svc.login({ email: "rahul@makemytv.app", password: "90481625" }),
    (err) => err instanceof AuthRequestError && err.statusCode === 429 && err.code === "ACCOUNT_LOCKED"
  );
});

test("atomic file persistence stores only scrypt hashes and reloads accounts safely", async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "makemytv-auth-"));
  const storePath = path.join(tmpDir, "users.json");
  try {
    const svc1 = createPasswordAuthService({
      secretKey: TEST_SECRET,
      storePath,
      scryptParams: { ln: 12, r: 8, p: 1 },
    });
    await svc1.register({
      displayName: "Ananya K",
      email: "ananya@makemytv.app",
      password: "8472916",
    });

    const rawDisk = fs.readFileSync(storePath, "utf8");
    assert.equal(rawDisk.includes("8472916"), false);
    assert.equal(rawDisk.includes("$scrypt$"), true);

    const svc2 = createPasswordAuthService({
      secretKey: TEST_SECRET,
      storePath,
      scryptParams: { ln: 12, r: 8, p: 1 },
    });
    const login = await svc2.login({
      email: "ananya@makemytv.app",
      password: "8472916",
    });
    assert.equal(login.user.displayName, "Ananya K");
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test("admin forgot-password issues single-use signed reset token via mail, prevents enumeration, and revokes old sessions", async () => {
  const allowedOrigins = new Set(["https://makemytv.app"]);
  const sentMessages = [];
  const instance = createProxyServer({
    secretKey: TEST_SECRET,
    resetSecretKey: crypto.randomBytes(32),
    adminEmails: new Set(["delhi.stepbrand@gmail.com"]),
    publicAppUrl: "https://makemytv.app",
    allowedOrigins,
    registerRateLimitPer15Min: 10,
    loginRateLimitPer15Min: 10,
    loginEmailRateLimitPer15Min: 10,
    forgotRateLimitPer15Min: 10,
    forgotEmailRateLimitPer15Min: 10,
    resetRateLimitPer15Min: 10,
    sendMail: async (msg) => {
      sentMessages.push(msg);
    },
  });
  const baseUrl = await listenServer(instance);
  try {
    const csrf = await getCsrf(baseUrl);
    // Register admin account with initial PIN
    const regRes = await fetch(`${baseUrl}/api/auth/register`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({
        displayName: "Stepbrand Admin",
        email: "delhi.stepbrand@gmail.com",
        password: "123456",
      }),
    });
    assert.equal(regRes.status, 201);
    const { token: activeSessionToken } = await regRes.json();

    // Unknown / non-admin email returns generic 200 without sending email
    const unknownForgot = await fetch(`${baseUrl}/api/admin/forgot-password`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json" },
      body: JSON.stringify({ email: "other@example.com" }),
    });
    assert.equal(unknownForgot.status, 200);
    const unknownBody = await unknownForgot.json();
    assert.equal(sentMessages.length, 0);

    // Cross-origin request is blocked
    const badOrigin = await fetch(`${baseUrl}/api/admin/forgot-password`, {
      method: "POST",
      headers: { Origin: "https://evil.example", "Content-Type": "application/json" },
      body: JSON.stringify({ email: "delhi.stepbrand@gmail.com" }),
    });
    assert.equal(badOrigin.status, 403);

    // Registered admin email returns identical generic message and sends email
    const adminForgot = await fetch(`${baseUrl}/api/admin/forgot-password`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json" },
      body: JSON.stringify({ email: "delhi.stepbrand@gmail.com" }),
    });
    assert.equal(adminForgot.status, 200);
    const adminBody = await adminForgot.json();
    assert.equal(adminBody.message, unknownBody.message);
    assert.equal("token" in adminBody, false);
    assert.equal(sentMessages.length, 1);
    assert.equal(sentMessages[0].to, "delhi.stepbrand@gmail.com");

    const match = sentMessages[0].text.match(/https:\/\/makemytv\.app\/admin\/forgot-password\/\?token=([^\s]+)/);
    assert.ok(match, "Expected reset link with token in email text");
    const resetToken = decodeURIComponent(match[1]);

    // Invalid PIN does not burn the reset token
    const badPinRes = await fetch(`${baseUrl}/api/admin/reset-password`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json" },
      body: JSON.stringify({ token: resetToken, newPin: "12ab" }),
    });
    assert.equal(badPinRes.status, 400);

    // Valid new PIN succeeds
    const resetRes = await fetch(`${baseUrl}/api/admin/reset-password`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json" },
      body: JSON.stringify({ token: resetToken, newPin: "9876543" }),
    });
    assert.equal(resetRes.status, 200);

    // Replay of same token fails
    const replayRes = await fetch(`${baseUrl}/api/admin/reset-password`, {
      method: "POST",
      headers: { Origin: "https://makemytv.app", "Content-Type": "application/json" },
      body: JSON.stringify({ token: resetToken, newPin: "2468135" }),
    });
    assert.equal(replayRes.status, 400);

    // Previous active session was revoked immediately
    const oldMe = await fetch(`${baseUrl}/api/auth/me`, {
      headers: { Authorization: `Bearer ${activeSessionToken}` },
    });
    assert.equal(oldMe.status, 401);

    // Old PIN rejected, new PIN works
    const oldPinLogin = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "delhi.stepbrand@gmail.com", password: "123456" }),
    });
    assert.equal(oldPinLogin.status, 401);

    const newPinLogin = await fetch(`${baseUrl}/api/auth/login`, {
      method: "POST",
      headers: {
        Origin: "https://makemytv.app",
        "Content-Type": "application/json",
        Cookie: csrf.cookie,
        "X-CSRF-Token": csrf.csrfToken,
      },
      body: JSON.stringify({ email: "delhi.stepbrand@gmail.com", password: "9876543" }),
    });
    assert.equal(newPinLogin.status, 200);
  } finally {
    await instance.close();
  }
});

test("loadSmtpConfigFromEnv supports SMTP_SECURE and display-name SMTP_FROM safely", () => {
  const startTls = loadSmtpConfigFromEnv({
    SMTP_HOST: "smtp.gmail.com",
    SMTP_PORT: "587",
    SMTP_SECURE: "false",
    SMTP_USER: "delhi.stepbrand@gmail.com",
    SMTP_PASS: "app-pass-placeholder",
    SMTP_FROM: '"MakeMyTV Support" <delhi.stepbrand@gmail.com>',
  });
  assert.equal(startTls.secure, false);
  assert.equal(startTls.port, 587);
  assert.equal(startTls.from, "delhi.stepbrand@gmail.com");
  assert.equal(startTls.fromHeader, '"MakeMyTV Support" <delhi.stepbrand@gmail.com>');
  assert.equal(startTls.configured, true);

  const implicitTls = loadSmtpConfigFromEnv({
    SMTP_HOST: "smtp.gmail.com",
    SMTP_PORT: "465",
    SMTP_SECURE: "true",
    SMTP_USER: "delhi.stepbrand@gmail.com",
    SMTP_PASS: "app-pass-placeholder",
    SMTP_FROM: "delhi.stepbrand@gmail.com\r\nBcc: evil@example.com",
  });
  assert.equal(implicitTls.secure, true);
  assert.equal(implicitTls.port, 465);
  assert.equal(implicitTls.from.includes("\n"), false);
  assert.equal(implicitTls.fromHeader.includes("\r"), false);
});
