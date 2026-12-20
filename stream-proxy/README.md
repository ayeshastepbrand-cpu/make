# MakeMyTV Stream Proxy

Authenticated Node.js (20+) streaming proxy that fetches video streams on the server, masks the origin URL using AES-256-GCM encrypted session tokens, rewrites HLS (`.m3u8`) playlists, forwards `Range` headers (`206 Partial Content`) for smooth seeking, and strips origin-identifying headers.

## Endpoints

- `GET /healthz` — health probe (`{ "ok": true }`).
- `POST /api/stream/session` — requires `Authorization: Bearer <Firebase ID token>` and JSON `{ "url": "https://..." }`. Returns `{ "streamUrl": "https://.../api/stream?token=...", "expiresInSec": 7200 }`.
- `GET` / `HEAD /api/stream?token=<opaque>` (or `?url=<encoded>`) — requires `Authorization: Bearer <Firebase ID token>`. Verifies token ownership, expiry, host allowlist, and resolved IP, strips origin headers, rewrites HLS manifests, and pipes media bytes with `Range` support.

- `POST /api/admin/forgot-password` — rate-limited endpoint that emails an expiring (15-minute), single-use signed PIN reset link to configured `ADMIN_EMAIL` accounts via SMTP.
- `POST /api/admin/reset-password` — consumes the single-use reset token, updates the 6–8 digit PIN scrypt hash, and revokes all active sessions.

## Built-In Safeguards

- **Verified sign-in required**: Validates Firebase Auth RS256 ID tokens against Google's public X.509 certificates for `FIREBASE_PROJECT_ID`.
- **Encrypted, user-bound tokens**: Origin URLs are encrypted with AES-256-GCM using `STREAM_PROXY_SECRET` and bound to the signed-in user's UID and expiration time.
- **Host allowlist & private-address blocking**: Rejects unlisted hosts by default, blocks loopback/private/link-local/metadata IP ranges (including IPv4-mapped IPv6), pins outbound sockets to the vetted IP, and re-validates every HTTP redirect.
- **Media-only responses & header stripping**: Only permits video/audio/HLS/DASH content types and drops upstream `Server`, `Via`, `X-Powered-By`, `X-Amz-*`, `X-Goog-*`, `CF-Ray`, and `Set-Cookie` headers.
- **Per-user rate limits & strict CORS**: Never sends wildcard `*` CORS headers on authenticated routes.

## Deploy to Cloud Run (with Gmail SMTP)

1. In your Google Account for `delhi.stepbrand@gmail.com`, open **Security → 2-Step Verification → App passwords** and generate a 16-character **Mail** App Password (remove any spaces).
2. Store sensitive values in Google Cloud Secret Manager (`STREAM_PROXY_SECRET`, `RESET_TOKEN_SECRET`, and `SMTP_PASS`). Never paste passwords into source code or chat.
3. Deploy `stream-proxy` from your terminal:

```bash
cd stream-proxy
gcloud run deploy makemytv-stream-proxy \
  --source . \
  --project gen-lang-client-0531953026 \
  --region asia-south1 \
  --allow-unauthenticated \
  --set-env-vars "FIREBASE_PROJECT_ID=gen-lang-client-0531953026,ALLOWED_STREAM_HOSTS=commondatastorage.googleapis.com,test-streams.mux.dev,ALLOWED_ORIGINS=https://makemytv.app,https://gen-lang-client-0531953026.web.app,PROXY_PUBLIC_BASE_URL=https://makemytv.app,PUBLIC_APP_URL=https://makemytv.app,APP_RESET_URL=https://makemytv.app/admin/forgot-password/,ADMIN_EMAIL=delhi.stepbrand@gmail.com,SMTP_HOST=smtp.gmail.com,SMTP_PORT=587,SMTP_SECURE=false,SMTP_USER=delhi.stepbrand@gmail.com,SMTP_FROM=delhi.stepbrand@gmail.com" \
  --set-secrets "STREAM_PROXY_SECRET=STREAM_PROXY_SECRET:latest,RESET_TOKEN_SECRET=RESET_TOKEN_SECRET:latest,SMTP_PASS=SMTP_PASS:latest"
```

Then open **Admin Studio → Promo & Share → Stream Proxy** in the MakeMyTV Android app, paste your Cloud Run `https://...` URL, save, and switch **Enable Stream Proxy** to **Yes**.

> Note: AI Studio provisions Firestore and Firebase Auth automatically, so Cloud Run must be deployed from your Google Cloud project using the command above. For complete end-to-end concealment (so the app never sees raw catalog URLs in Firestore either), store raw URLs in a server-only collection and resolve them by media ID inside `/api/stream/session`.
