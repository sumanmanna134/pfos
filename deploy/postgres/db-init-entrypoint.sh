#!/bin/sh
set -eu

read_pg_secret() {
  file="/run/secrets/$1"
  if [ ! -r "$file" ]; then
    echo "Missing secret: $file" >&2
    exit 1
  fi
  val="$(tr -d '\r\n' < "$file")"
  case "$val" in
    ""|*[!A-Za-z0-9_-]*)
      echo "Invalid characters in secret $1 (allowed: [A-Za-z0-9_-])" >&2
      exit 1
      ;;
  esac
  printf '%s' "$val"
}

PG_SUPERUSER_PASSWORD="$(read_pg_secret pg_superuser_password)"

export FLYWAY_PLACEHOLDERS_IDENTITY_SVC_PASSWORD="$(read_pg_secret pg_identity_svc_password)"
export FLYWAY_PLACEHOLDERS_IDENTITY_MIGRATOR_PASSWORD="$(read_pg_secret pg_identity_migrator_password)"
export FLYWAY_PLACEHOLDERS_LEDGER_SVC_PASSWORD="$(read_pg_secret pg_ledger_svc_password)"
export FLYWAY_PLACEHOLDERS_LEDGER_MIGRATOR_PASSWORD="$(read_pg_secret pg_ledger_migrator_password)"
export FLYWAY_PLACEHOLDERS_PLANNING_SVC_PASSWORD="$(read_pg_secret pg_planning_svc_password)"
export FLYWAY_PLACEHOLDERS_PLANNING_MIGRATOR_PASSWORD="$(read_pg_secret pg_planning_migrator_password)"
export FLYWAY_PLACEHOLDERS_INSIGHT_SVC_PASSWORD="$(read_pg_secret pg_insight_svc_password)"
export FLYWAY_PLACEHOLDERS_INSIGHT_MIGRATOR_PASSWORD="$(read_pg_secret pg_insight_migrator_password)"
export FLYWAY_PLACEHOLDERS_DOCUMENT_SVC_PASSWORD="$(read_pg_secret pg_document_svc_password)"
export FLYWAY_PLACEHOLDERS_DOCUMENT_MIGRATOR_PASSWORD="$(read_pg_secret pg_document_migrator_password)"
export FLYWAY_PLACEHOLDERS_SYNC_SVC_PASSWORD="$(read_pg_secret pg_sync_svc_password)"
export FLYWAY_PLACEHOLDERS_SYNC_MIGRATOR_PASSWORD="$(read_pg_secret pg_sync_migrator_password)"
export FLYWAY_PLACEHOLDERS_BACKUP_SVC_PASSWORD="$(read_pg_secret pg_backup_svc_password)"

exec flyway \
  -url="jdbc:postgresql://postgres:5432/pfos" \
  -user="postgres" \
  -password="$PG_SUPERUSER_PASSWORD" \
  -locations="filesystem:/flyway/sql" \
  -schemas="platform" \
  -defaultSchema="platform" \
  -table="flyway_platform_history" \
  migrate
