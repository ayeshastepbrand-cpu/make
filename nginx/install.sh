#!/usr/bin/env bash
# Installs MakeMyTV's Nginx configuration on a Linux host (Debian/Ubuntu or RHEL/Alpine).
# Usage: sudo bash nginx/install.sh

set -euo pipefail

if [[ "${EUID:-$(id -u)}" -ne 0 ]]; then
  echo "Error: run this script with sudo (e.g. sudo bash nginx/install.sh)." >&2
  exit 1
fi

if ! command -v nginx >/dev/null 2>&1; then
  echo "Error: nginx is not installed. Install it first (e.g. apt-get install -y nginx)." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# Detect Nginx worker user/group
if id -u www-data >/dev/null 2>&1; then
  NGINX_USER="www-data"
  NGINX_GROUP="www-data"
elif id -u nginx >/dev/null 2>&1; then
  NGINX_USER="nginx"
  NGINX_GROUP="nginx"
else
  NGINX_USER="nobody"
  NGINX_GROUP="nogroup"
fi

echo "==> Step 1: Creating /etc/nginx/snippets, /etc/nginx/conf.d, and /var/cache/nginx/api (${NGINX_USER}:${NGINX_GROUP})"
install -d -m 0755 -o root -g root /etc/nginx/snippets /etc/nginx/conf.d
install -d -m 0750 -o "${NGINX_USER}" -g "${NGINX_GROUP}" /var/cache/nginx /var/cache/nginx/api
chown -R "${NGINX_USER}:${NGINX_GROUP}" /var/cache/nginx/api

if [[ -f /etc/nginx/nginx.conf && ! -f /etc/nginx/nginx.conf.bak ]]; then
  echo "==> Backing up existing /etc/nginx/nginx.conf to /etc/nginx/nginx.conf.bak"
  cp -a /etc/nginx/nginx.conf /etc/nginx/nginx.conf.bak
fi

echo "==> Step 2-6: Installing nginx.conf, snippets, and conf.d/backend.conf"
install -m 0644 -o root -g root "${SCRIPT_DIR}/nginx.conf" /etc/nginx/nginx.conf
sed -i "s/^user www-data;/user ${NGINX_USER};/" /etc/nginx/nginx.conf

install -m 0644 -o root -g root "${SCRIPT_DIR}/snippets/proxy_params.conf" /etc/nginx/snippets/proxy_params.conf
install -m 0644 -o root -g root "${SCRIPT_DIR}/snippets/security_headers.conf" /etc/nginx/snippets/security_headers.conf
install -m 0644 -o root -g root "${SCRIPT_DIR}/snippets/cors.conf" /etc/nginx/snippets/cors.conf

# Remove distro default site in conf.d to avoid duplicate default_server conflict
if [[ -f /etc/nginx/conf.d/default.conf ]]; then
  mv /etc/nginx/conf.d/default.conf /etc/nginx/conf.d/default.conf.disabled
fi
install -m 0644 -o root -g root "${SCRIPT_DIR}/conf.d/backend.conf" /etc/nginx/conf.d/backend.conf

echo "==> Step 7: Testing Nginx configuration (nginx -t)"
nginx -t

echo "==> Reloading Nginx"
if command -v systemctl >/dev/null 2>&1 && systemctl is-active --quiet nginx; then
  systemctl reload nginx
elif command -v systemctl >/dev/null 2>&1; then
  systemctl enable --now nginx
elif [[ -s /run/nginx.pid ]]; then
  nginx -s reload
else
  nginx
fi

echo "Done. Next run: bash nginx/verify.sh http://127.0.0.1"
