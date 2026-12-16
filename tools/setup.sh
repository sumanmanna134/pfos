#!/usr/bin/env bash
set -euo pipefail

CI_MODE=false
for arg in "$@"; do
  case "$arg" in
    --ci) CI_MODE=true ;;
    *)
      echo "Unknown option: $arg" >&2
      echo "Usage: $0 [--ci]" >&2
      exit 2
      ;;
  esac
done

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SECRETS_DIR="$ROOT_DIR/deploy/secrets"
TEMPLATE_FILE="$ROOT_DIR/deploy/rabbitmq/definitions.template.json"
DEFINITIONS_FILE="$SECRETS_DIR/rabbitmq-definitions.json"
ENV_EXAMPLE="$ROOT_DIR/.env.example"
ENV_FILE="$ROOT_DIR/.env"

command -v docker >/dev/null 2>&1 || { echo "ERROR: docker is required." >&2; exit 1; }
docker compose version >/dev/null 2>&1 || { echo "ERROR: Docker Compose v2 is required." >&2; exit 1; }
command -v python3 >/dev/null 2>&1 || { echo "ERROR: python3 is required." >&2; exit 1; }

OS_NAME="$(uname -s)"
if [ "$OS_NAME" = "Darwin" ]; then
  SECRET_MODE="600"
else
  SECRET_MODE="644"
fi

if [ "$CI_MODE" != "true" ]; then
  if mem_bytes="$(docker info --format '{{.MemTotal}}' 2>/dev/null || true)"; then
    if [ -n "$mem_bytes" ] && [ "$mem_bytes" -lt 6000000000 ] 2>/dev/null; then
      echo "WARNING: Docker memory is below 6 GB ($(awk "BEGIN {printf \"%.1f\", $mem_bytes/1073741824}") GB). Recommended: >= 6 GB." >&2
    fi
  fi

  avail_kb="$(df -k "$ROOT_DIR" | awk 'NR==2 {print $4}')"
  if [ -n "$avail_kb" ] && [ "$avail_kb" -lt 10485760 ] 2>/dev/null; then
    echo "WARNING: Free disk space is below 10 GB. Recommended: >= 10 GB." >&2
  fi

  if [ "$OS_NAME" = "Darwin" ] && command -v fdesetup >/dev/null 2>&1; then
    if ! fdesetup status 2>/dev/null | grep -qi "FileVault is On"; then
      echo "WARNING: macOS FileVault appears off; ADR-020 assumes full-disk encryption for local secrets." >&2
    fi
  fi
fi

mkdir -p "$SECRETS_DIR"
chmod 700 "$SECRETS_DIR"

PG_SECRETS=(
  pg_superuser_password
  pg_identity_svc_password
  pg_identity_migrator_password
  pg_ledger_svc_password
  pg_ledger_migrator_password
  pg_planning_svc_password
  pg_planning_migrator_password
  pg_insight_svc_password
  pg_insight_migrator_password
  pg_document_svc_password
  pg_document_migrator_password
  pg_sync_svc_password
  pg_sync_migrator_password
  pg_backup_svc_password
)

RABBIT_SECRETS=(
  rabbitmq_ledger_svc_password
  rabbitmq_planning_svc_password
  rabbitmq_insight_svc_password
  rabbitmq_document_svc_password
  rabbitmq_sync_svc_password
  rabbitmq_extraction_worker_password
  rabbitmq_ops_admin_password
)

IDENTITY_URLSAFE_SECRETS=(
  identity_gateway_client_secret
  identity_pii_pepper
)

CREATED=()
EXISTING=()
RABBIT_REGEN_NEEDED=false

generate_secret_if_missing() {
  local name="$1"
  local encoding="${2:-urlsafe}"
  local path="$SECRETS_DIR/$name"
  if [ -f "$path" ]; then
    chmod "$SECRET_MODE" "$path"
    EXISTING+=("$name")
    return 1
  fi
  if [ "$encoding" = "base64" ]; then
    python3 -c 'import base64, os; print(base64.b64encode(os.urandom(32)).decode("ascii"), end="")' > "$path"
  else
    python3 -c 'import base64, os; print(base64.urlsafe_b64encode(os.urandom(32)).rstrip(b"=").decode("ascii"), end="")' > "$path"
  fi
  chmod "$SECRET_MODE" "$path"
  CREATED+=("$name")
  return 0
}

for s in "${PG_SECRETS[@]}" valkey_password "${IDENTITY_URLSAFE_SECRETS[@]}"; do
  generate_secret_if_missing "$s" || true
done

generate_secret_if_missing "identity_kek" "base64" || true

for s in "${RABBIT_SECRETS[@]}"; do
  if generate_secret_if_missing "$s"; then
    RABBIT_REGEN_NEEDED=true
  fi
done

if [ ! -f "$DEFINITIONS_FILE" ] || [ "$TEMPLATE_FILE" -nt "$DEFINITIONS_FILE" ]; then
  RABBIT_REGEN_NEEDED=true
fi

if [ "$RABBIT_REGEN_NEEDED" = "true" ]; then
  python3 - "$SECRETS_DIR" "$TEMPLATE_FILE" "$DEFINITIONS_FILE" <<'PY'
import base64
import hashlib
import os
import sys

secrets_dir, template_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]

mapping = {
    "__HASH_LEDGER_SVC__": "rabbitmq_ledger_svc_password",
    "__HASH_PLANNING_SVC__": "rabbitmq_planning_svc_password",
    "__HASH_INSIGHT_SVC__": "rabbitmq_insight_svc_password",
    "__HASH_DOCUMENT_SVC__": "rabbitmq_document_svc_password",
    "__HASH_SYNC_SVC__": "rabbitmq_sync_svc_password",
    "__HASH_EXTRACTION_WORKER__": "rabbitmq_extraction_worker_password",
    "__HASH_OPS_ADMIN__": "rabbitmq_ops_admin_password",
}

with open(template_path, "r", encoding="utf-8") as fh:
    content = fh.read()

for placeholder, secret_name in mapping.items():
    with open(os.path.join(secrets_dir, secret_name), "r", encoding="utf-8") as sfh:
        password = sfh.read().strip()
    salt = os.urandom(4)
    digest = hashlib.sha256(salt + password.encode("utf-8")).digest()
    hashed = base64.b64encode(salt + digest).decode("ascii")
    content = content.replace(placeholder, hashed)

with open(out_path, "w", encoding="utf-8") as out:
    out.write(content)
PY
  chmod "$SECRET_MODE" "$DEFINITIONS_FILE"
  CREATED+=("rabbitmq-definitions.json")
else
  chmod "$SECRET_MODE" "$DEFINITIONS_FILE"
  EXISTING+=("rabbitmq-definitions.json")
fi

if [ ! -f "$ENV_FILE" ]; then
  cp "$ENV_EXAMPLE" "$ENV_FILE"
  CREATED+=(".env")
else
  EXISTING+=(".env")
fi

echo "=== PFOS Setup Checklist ==="
echo "Created (${#CREATED[@]}): ${CREATED[*]:-none}"
echo "Already existed (${#EXISTING[@]}): ${EXISTING[*]:-none}"
echo "Added in later tasks: Google OAuth & AWS credentials (TASK-AUTH-002 / S6)"
