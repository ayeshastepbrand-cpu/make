import test from "node:test";
import assert from "node:assert/strict";
import http from "node:http";
import crypto from "node:crypto";
import { createProxyServer } from "../server.mjs";
import { AuthError } from "../auth.mjs";
import { isPublicIp, parseHostAllowlist, validateAndResolveUrl } from "../security.mjs";

const SAMPLE_VIDEO = Buffer.from("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ");

function startMockOrigin() {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      if (req.url === "/movie.mp4") {
        res.setHeader("Server", "SecretOriginServer/9.9");
        res.setHeader("X-Powered-By", "HiddenBackend");
        res.setHeader("X-Amz-Request-Id", "secret-amz-123");
        res.setHeader("Set-Cookie", "origin_session=secret");
        res.setHeader("Accept-Ranges", "bytes");
        const range = req.headers.range;
        if (range === "bytes=0-9") {
          const slice = SAMPLE_VIDEO.subarray(0, 10);
          res.writeHead(206, {
            "Content-Type": "video/mp4",
            "Content-Range": `bytes 0-9/${SAMPLE_VIDEO.length}`,
            "Content-Length": slice.length,
          });
          res.end(slice);
          return;
        }
        res.writeHead(200, {
          "Content-Type": "video/mp4",
          "Content-Length": SAMPLE_VIDEO.length,
        });
        res.end(SAMPLE_VIDEO);
        return;
      }

      if (req.url === "/hls/master.m3u8") {
        const manifest = [
          "#EXTM3U",
          '#EXT-X-VERSION:3',
          '#EXT-X-KEY:METHOD=AES-128,URI="keys/enc.key"',
          "#EXTINF:4.0,",
          "seg-001.ts",
          "#EXTINF:4.0,",
          "https://secret-cdn.example/other/seg-002.ts",
          "#EXT-X-ENDLIST",
        ].join("\n");
        res.writeHead(200, {
          "Content-Type": "application/vnd.apple.mpegurl",
          "Server": "SecretOrigin",
        });
        res.end(manifest);
        return;
      }

      if (req.url === "/secret-page.html") {
        res.writeHead(200, { "Content-Type": "text/html" });
        res.end("<h1>not a video</h1>");
        return;
      }

      if (req.url === "/redirect-private") {
        res.writeHead(302, { Location: "http://169.254.169.254/latest/meta-data/" });
        res.end();
        return;
      }

      res.writeHead(404);
      res.end();
    });
    server.listen(0, "127.0.0.1", () => {
      const addr = server.address();
      resolve({
        port: addr.port,
        base: `http://127.0.0.1:${addr.port}`,
        close: () => new Promise((r) => server.close(() => r())),
      });
    });
  });
}

test("isPublicIp blocks loopback, private, metadata, and IPv4-mapped IPv6 addresses", () => {
  for (const blocked of [
    "127.0.0.1",
    "10.0.0.1",
    "172.16.5.4",
    "192.168.1.10",
    "169.254.169.254",
    "100.64.0.1",
    "0.0.0.0",
    "::1",
    "::",
    "fc00::1",
    "fe80::1",
    "::ffff:127.0.0.1",
    "::ffff:169.254.169.254",
    "::ffff:7f00:1",
  ]) {
    assert.equal(isPublicIp(blocked), false, `Expected ${blocked} to be blocked`);
  }
  assert.equal(isPublicIp("8.8.8.8"), true);
  assert.equal(isPublicIp("34.117.59.81"), true);
  assert.equal(isPublicIp("2606:4700:4700::1111"), true);
});

test("validateAndResolveUrl enforces allowlist, scheme, and DNS-resolved IP checks", async () => {
  const allowlist = parseHostAllowlist("cdn.example.com, *.trustedcdn.net");
  await assert.rejects(() =>
    validateAndResolveUrl("https://evil.example.com/v.mp4", {
      allowlist,
      lookupAll: async () => [{ address: "8.8.8.8", family: 4 }],
    })
  );
  await assert.rejects(() =>
    validateAndResolveUrl("https://cdn.example.com/v.mp4", {
      allowlist,
      lookupAll: async () => [{ address: "127.0.0.1", family: 4 }],
    })
  );
  await assert.rejects(() =>
    validateAndResolveUrl("file:///etc/passwd", { allowlist })
  );
  await assert.rejects(() =>
    validateAndResolveUrl("https://user:pass@cdn.example.com/v.mp4", {
      allowlist,
      lookupAll: async () => [{ address: "8.8.8.8", family: 4 }],
    })
  );
  const ok = await validateAndResolveUrl("https://edge.trustedcdn.net/v.mp4", {
    allowlist,
    lookupAll: async () => [{ address: "8.8.8.8", family: 4 }],
  });
  assert.equal(ok.address, "8.8.8.8");
});

test("stream proxy masks origin, streams Range bytes, strips headers, rewrites HLS, and enforces auth & CORS", async () => {
  const origin = await startMockOrigin();
  const secretKey = crypto.randomBytes(32);
  const proxy = createProxyServer({
    secretKey,
    allowlist: parseHostAllowlist("127.0.0.1, secret-cdn.example"),
    allowPrivateForTests: true,
    allowedOrigins: new Set(["https://app.example.com"]),
    verifyToken: async (tok) => {
      if (tok === "valid-alice-token") return { uid: "alice", emailVerified: true };
      if (tok === "valid-bob-token") return { uid: "bob", emailVerified: true };
      throw new AuthError("Invalid token");
    },
  });

  await new Promise((r) => proxy.server.listen(0, "127.0.0.1", r));
  const proxyPort = proxy.server.address().port;
  const proxyBase = `http://127.0.0.1:${proxyPort}`;

  try {
    // 1. Health check
    const health = await fetch(`${proxyBase}/healthz`);
    assert.equal(health.status, 200);
    assert.deepEqual(await health.json(), { ok: true });

    // 2. Unauthenticated rejected
    const unauth = await fetch(`${proxyBase}/api/stream/session`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ url: `${origin.base}/movie.mp4` }),
    });
    assert.equal(unauth.status, 401);

    // 3. Create masked session for Alice
    const sessRes = await fetch(`${proxyBase}/api/stream/session`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid-alice-token",
        Origin: "https://app.example.com",
      },
      body: JSON.stringify({ url: `${origin.base}/movie.mp4` }),
    });
    assert.equal(sessRes.status, 200);
    assert.equal(sessRes.headers.get("access-control-allow-origin"), "https://app.example.com");
    assert.equal(sessRes.headers.get("vary"), "Origin");
    const sess = await sessRes.json();
    assert.ok(sess.streamUrl.startsWith(`${proxyBase}/api/stream?token=`));
    assert.equal(sess.streamUrl.includes("movie.mp4"), false, "Origin path must be masked");
    assert.equal(sess.streamUrl.includes(String(origin.port)), false, "Origin port must be masked");

    // 4. Bob cannot reuse Alice's token
    const bobRes = await fetch(sess.streamUrl, {
      headers: { Authorization: "Bearer valid-bob-token" },
    });
    assert.equal(bobRes.status, 403);

    // 5. Tampered token rejected (both trailing char and modified payload byte)
    const tampered = await fetch(`${sess.streamUrl}A`, {
      headers: { Authorization: "Bearer valid-alice-token" },
    });
    assert.equal(tampered.status, 401);
    const parsedSess = new URL(sess.streamUrl);
    const rawTok = parsedSess.searchParams.get("token");
    const flippedTok = rawTok.slice(0, 20) + (rawTok[20] === "A" ? "B" : "A") + rawTok.slice(21);
    const tamperedMid = await fetch(`${proxyBase}/api/stream?token=${encodeURIComponent(flippedTok)}`, {
      headers: { Authorization: "Bearer valid-alice-token" },
    });
    assert.equal(tamperedMid.status, 401);

    // 6. Range request streams 206 and strips origin headers
    const rangeRes = await fetch(sess.streamUrl, {
      headers: {
        Authorization: "Bearer valid-alice-token",
        Range: "bytes=0-9",
      },
    });
    assert.equal(rangeRes.status, 206);
    assert.equal(rangeRes.headers.get("content-type"), "video/mp4");
    assert.equal(rangeRes.headers.get("content-range"), `bytes 0-9/${SAMPLE_VIDEO.length}`);
    assert.equal(rangeRes.headers.get("server"), null);
    assert.equal(rangeRes.headers.get("x-powered-by"), null);
    assert.equal(rangeRes.headers.get("x-amz-request-id"), null);
    assert.equal(rangeRes.headers.get("set-cookie"), null);
    assert.equal(rangeRes.headers.get("x-content-type-options"), "nosniff");
    const chunk = Buffer.from(await rangeRes.arrayBuffer());
    assert.equal(chunk.toString("utf8"), "0123456789");

    // 7. Non-media HTML blocked with 415
    const htmlSess = await (
      await fetch(`${proxyBase}/api/stream/session`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: "Bearer valid-alice-token" },
        body: JSON.stringify({ url: `${origin.base}/secret-page.html` }),
      })
    ).json();
    const htmlRes = await fetch(htmlSess.streamUrl, {
      headers: { Authorization: "Bearer valid-alice-token" },
    });
    assert.equal(htmlRes.status, 415);

    // 8. Redirect to non-allowlisted metadata IP blocked
    const redirSess = await (
      await fetch(`${proxyBase}/api/stream/session`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: "Bearer valid-alice-token" },
        body: JSON.stringify({ url: `${origin.base}/redirect-private` }),
      })
    ).json();
    const redirRes = await fetch(redirSess.streamUrl, {
      headers: { Authorization: "Bearer valid-alice-token" },
    });
    assert.equal(redirRes.status, 403);

    // 9. HLS manifest rewrites child URIs and masks origin
    const hlsSess = await (
      await fetch(`${proxyBase}/api/stream/session`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: "Bearer valid-alice-token" },
        body: JSON.stringify({ url: `${origin.base}/hls/master.m3u8` }),
      })
    ).json();
    const hlsRes = await fetch(hlsSess.streamUrl, {
      headers: { Authorization: "Bearer valid-alice-token" },
    });
    assert.equal(hlsRes.status, 200);
    const playlist = await hlsRes.text();
    assert.equal(playlist.includes("seg-001.ts"), false);
    assert.equal(playlist.includes("secret-cdn.example"), false);
    assert.equal(playlist.includes("keys/enc.key"), false);
    assert.ok(playlist.includes(`URI="${proxyBase}/api/stream?token=`));

    // 10. Unlisted CORS origin rejected on preflight (no wildcard *)
    const badCors = await fetch(`${proxyBase}/api/stream`, {
      method: "OPTIONS",
      headers: { Origin: "https://evil.example" },
    });
    assert.equal(badCors.status, 403);
    assert.equal(badCors.headers.get("access-control-allow-origin"), null);
  } finally {
    await proxy.close();
    await origin.close();
  }
});
