# MakeMyTV Nginx Reverse Proxy

Production-ready Nginx configuration sitting in front of `stream-proxy/` (port `8080`), bundled inside the project so it exports with your codebase.

## Included Files

- `nginx.conf` — Global configuration: `server_tokens off`, JSON access logs (path-only `$uri`, so stream tokens are never logged), per-IP rate limits (`api_limit`, `session_limit`, `stream_limit`), `/var/cache/nginx/api` cache zone, strict allowlisted CORS maps, header-aware cache-bypass maps (`Authorization`, `Cookie`, `Cache-Control`), and upstream keepalive pool.
- `snippets/proxy_params.conf` — HTTP/1.1 keepalive, forwarded headers, `Range`/`If-Range` forwarding, and `proxy_hide_header` to strip origin-identifying headers and duplicate upstream CORS/security headers.
- `snippets/security_headers.conf` — `X-Content-Type-Options`, `Referrer-Policy`, and `X-Frame-Options` (included inside locations so `add_header` rules never drop them).
- `snippets/cors.conf` — Handles `OPTIONS` preflight (`204` for allowlisted origins, `403` for unlisted origins) and emits allowlisted CORS headers without wildcard `*`.
- `conf.d/backend.conf` — Server block with `/healthz`, `/api/stream/session`, `/api/stream` (unbuffered streaming + `Range`), `/api/` (rate-limited + header-aware cache), HLS/DASH manifest blocks (`.m3u8`, `.mpd`), uncached `.key` encryption key block, and immutable media segment blocks (`.ts`, `.m4s`, `.mp4`, etc.).
- `install.sh` — Runs Steps 1–7 on a Linux server (creates `/etc/nginx/snippets` and `/var/cache/nginx/api` with correct ownership, installs configs, runs `nginx -t`, and reloads Nginx).
- `verify.sh` — Runs the `curl` verification checks for Step 7.
- `Dockerfile` — Container build paired with the root `docker-compose.yml`.

## Option A: Deploy on a Linux Server (Ubuntu/Debian/RHEL)

1. Start the Node.js `stream-proxy` service on `127.0.0.1:8080` (see `stream-proxy/README.md`).
2. Update `server_name` in `nginx/conf.d/backend.conf` (and add your custom web domain to the `$cors_origin` map in `nginx/nginx.conf` if different from Firebase Hosting).
3. Install, test, and reload Nginx:
   ```bash
   sudo bash nginx/install.sh
   ```
4. Verify with `curl`:
   ```bash
   bash nginx/verify.sh http://127.0.0.1
   ```
5. Enable HTTPS with Let's Encrypt:
   ```bash
   sudo certbot --nginx -d stream.yourdomain.com
   ```

## Option B: Deploy with Docker Compose

```bash
cp stream-proxy/.env.example stream-proxy/.env
# Fill in FIREBASE_PROJECT_ID, STREAM_PROXY_SECRET, ALLOWED_STREAM_HOSTS, and ALLOWED_ORIGINS
docker compose up -d --build
bash nginx/verify.sh http://127.0.0.1
```

## Connect to MakeMyTV

Open **Admin Studio → Promo & Share → Stream Proxy** in the Android app, paste your `https://stream.yourdomain.com` URL, save, and switch **Enable Stream Proxy** to **Yes**.
