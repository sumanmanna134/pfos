#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="${1:-$ROOT_DIR/deploy/compose/compose.yaml}"
ENV_FILE="$ROOT_DIR/.env"

if [ -f "$ENV_FILE" ]; then
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
fi

EXPECTED_BIND="${EDGE_BIND:-127.0.0.1}"
EXPECTED_PORT="${EDGE_PORT:-8080}"

CONFIG_JSON="$(docker compose --profile '*' -f "$COMPOSE_FILE" config --format json)"
export CONFIG_JSON

python3 - "$EXPECTED_BIND" "$EXPECTED_PORT" <<'PY'
import json
import os
import sys

expected_bind, expected_port = sys.argv[1], int(sys.argv[2])
cfg = json.loads(os.environ["CONFIG_JSON"])
services = cfg.get("services", {})

bad = []
published = []

for svc_name, svc_cfg in services.items():
    ports = svc_cfg.get("ports") or []
    for p in ports:
        if isinstance(p, dict):
            host_ip = p.get("host_ip") or ""
            host_port = p.get("published")
            target = p.get("target")
        else:
            host_ip, host_port, target = "", str(p), str(p)
        published.append((svc_name, host_ip, host_port, target))
        if svc_name != "edge":
            bad.append(f"{svc_name}: unexpected published port {host_ip}:{host_port}->{target}")
        elif host_ip != expected_bind or str(host_port) != str(expected_port):
            bad.append(
                f"edge: expected {expected_bind}:{expected_port} but found {host_ip}:{host_port}->{target}"
            )

if not any(s == "edge" for s, _, _, _ in published):
    bad.append("edge: missing required published port 127.0.0.1:8080")

if bad:
    print("PORT EXPOSURE CHECK FAILED:", file=sys.stderr)
    for err in bad:
        print(f"  - {err}", file=sys.stderr)
    sys.exit(1)

print(f"Port check passed: only edge publishes {expected_bind}:{expected_port} -> 8080")
PY
