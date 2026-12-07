#!/bin/sh
set -eu

if [ ! -r /run/secrets/valkey_password ]; then
  echo "Missing /run/secrets/valkey_password" >&2
  exit 1
fi

PASS=$(tr -d '\r\n' < /run/secrets/valkey_password)
CONF="/tmp/valkey.conf"
umask 077
cat > "$CONF" <<EOF
bind 0.0.0.0
port 6379
protected-mode yes
dir /data
appendonly yes
appendfsync everysec
maxmemory 96mb
maxmemory-policy volatile-lru
requirepass $PASS
EOF

exec valkey-server "$CONF"
