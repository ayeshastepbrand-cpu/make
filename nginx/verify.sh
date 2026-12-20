#!/usr/bin/env bash
# Step 7 verification script for MakeMyTV Nginx + stream-proxy deployment.
# Usage: bash nginx/verify.sh [BASE_URL] [ALLOWED_ORIGIN]

set -euo pipefail

BASE_URL="${1:-http://127.0.0.1}"
ALLOWED_ORIGIN="${2:-https://gen-lang-client-0531953026.web.app}"
BLOCKED_ORIGIN="https://evil.example"

pass() { echo "[PASS] $1"; }
fail() { echo "[FAIL] $1" >&2; exit 1; }

echo "Verifying Nginx deployment at ${BASE_URL}..."

# 1. Health endpoint & server_tokens off
TMP_BODY="$(mktemp)"
HEALTH_HEADERS="$(curl -sS -D - -o "${TMP_BODY}" "${BASE_URL}/healthz")"
HEALTH_CODE="$(printf '%s' "${HEALTH_HEADERS}" | awk 'NR==1{print $2}')"
HEALTH_BODY="$(cat "${TMP_BODY}")"
rm -f "${TMP_BODY}"
[[ "${HEALTH_CODE}" == "200" ]] || fail "/healthz returned ${HEALTH_CODE}"
grep -q '"ok":true' <<< "${HEALTH_BODY}" || fail "/healthz body unexpected: ${HEALTH_BODY}"
! grep -iE '^server:.*nginx/' <<< "${HEALTH_HEADERS}" || fail "Nginx version exposed in Server header"
grep -iq '^x-content-type-options: nosniff' <<< "${HEALTH_HEADERS}" || fail "Missing X-Content-Type-Options"
pass "/healthz returned 200, version hidden, security headers present"

# 2. Allowed CORS preflight -> 204 with exact origin
CORS_OK="$(curl -sS -o /dev/null -D - -X OPTIONS \
  -H "Origin: ${ALLOWED_ORIGIN}" \
  -H "Access-Control-Request-Method: POST" \
  -H "Access-Control-Request-Headers: Authorization, Content-Type" \
  "${BASE_URL}/api/stream/session")"
[[ "$(printf '%s' "${CORS_OK}" | awk 'NR==1{print $2}')" == "204" ]] || fail "Allowed OPTIONS did not return 204"
grep -iq "^access-control-allow-origin: ${ALLOWED_ORIGIN}" <<< "${CORS_OK}" || fail "Missing ACAO for allowed origin"
ACAO_COUNT="$(grep -ic '^access-control-allow-origin:' <<< "${CORS_OK}")"
[[ "${ACAO_COUNT}" -eq 1 ]] || fail "Expected 1 ACAO header, got ${ACAO_COUNT}"
pass "Allowlisted CORS preflight returned 204 with single ACAO header"

# 3. Blocked CORS preflight -> 403 without ACAO
CORS_BAD="$(curl -sS -o /dev/null -D - -X OPTIONS \
  -H "Origin: ${BLOCKED_ORIGIN}" \
  -H "Access-Control-Request-Method: POST" \
  "${BASE_URL}/api/stream/session")"
[[ "$(printf '%s' "${CORS_BAD}" | awk 'NR==1{print $2}')" == "403" ]] || fail "Blocked OPTIONS did not return 403"
! grep -iq '^access-control-allow-origin:' <<< "${CORS_BAD}" || fail "Blocked OPTIONS leaked ACAO"
pass "Unlisted CORS origin rejected with 403"

# 4. Unauthenticated session call -> 401
UNAUTH_CODE="$(curl -sS -o /dev/null -w '%{http_code}' -X POST \
  -H "Content-Type: application/json" \
  -d '{"url":"https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"}' \
  "${BASE_URL}/api/stream/session")"
[[ "${UNAUTH_CODE}" == "401" ]] || fail "Unauthenticated /api/stream/session returned ${UNAUTH_CODE}, expected 401"
pass "Unauthenticated /api/stream/session rejected with 401"

# 5. Dotfile blocked -> 403
DOT_CODE="$(curl -sS -o /dev/null -w '%{http_code}' "${BASE_URL}/.env")"
[[ "${DOT_CODE}" == "403" ]] || fail "/.env returned ${DOT_CODE}, expected 403"
pass "Hidden dotfiles blocked with 403"

# 6. Optional authenticated end-to-end stream check when FIREBASE_ID_TOKEN is exported
if [[ -n "${FIREBASE_ID_TOKEN:-}" ]]; then
  TEST_STREAM_URL="${TEST_STREAM_URL:-https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8}"
  SESS_RESP="$(curl -sS -w '\n%{http_code}' -X POST \
    -H "Authorization: Bearer ${FIREBASE_ID_TOKEN}" \
    -H "Content-Type: application/json" \
    -H "Origin: ${ALLOWED_ORIGIN}" \
    -d "{\"url\":\"${TEST_STREAM_URL}\"}" \
    "${BASE_URL}/api/stream/session")"
  SESS_CODE="$(tail -n1 <<< "${SESS_RESP}")"
  [[ "${SESS_CODE}" == "200" ]] || fail "Authenticated session returned ${SESS_CODE}: ${SESS_RESP}"
  pass "Authenticated /api/stream/session returned 200"
else
  echo "[INFO] Set FIREBASE_ID_TOKEN to also verify authenticated /api/stream/session and /api/stream."
fi

echo "All checks passed."
