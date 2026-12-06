#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

# Load local Sonar env if present (.env.sonar / .env are git-ignored)
for env_file in ".env.sonar" ".env"; do
  if [ -f "$env_file" ]; then
    set -a
    # shellcheck disable=SC1090
    source "$env_file"
    set +a
  fi
done

SONAR_HOST_URL="${SONAR_HOST_URL:-http://127.0.0.1:9000}"

if [ -z "${SONAR_TOKEN:-}" ]; then
  echo "Skipping Sonar scan: SONAR_TOKEN is not set (export it or put it in .env.sonar)."
  exit 0
fi

if ! curl --noproxy '*' -fsS --max-time 2 "${SONAR_HOST_URL}/api/system/status" >/dev/null 2>&1; then
  echo "Skipping Sonar scan: ${SONAR_HOST_URL} is not reachable."
  exit 0
fi

if [ -z "${JAVA_HOME:-}" ] || ! "$JAVA_HOME/bin/java" -version 2>&1 | grep -q '"25\.'; then
  JAVA25_HOME=$(/usr/libexec/java_home -v 25 2>/dev/null || true)
  if [ -z "$JAVA25_HOME" ]; then
    for candidate in "$HOME"/Library/Java/JavaVirtualMachines/*25*/Contents/Home; do
      if [ -x "$candidate/bin/java" ]; then
        JAVA25_HOME="$candidate"
        break
      fi
    done
  fi
  if [ -n "$JAVA25_HOME" ]; then
    export JAVA_HOME="$JAVA25_HOME"
  fi
fi

SONAR_ARGS=(-Dsonar.host.url="${SONAR_HOST_URL}")
if [ -n "${SONAR_PROJECT_KEY:-}" ]; then
  SONAR_ARGS+=(-Dsonar.projectKey="${SONAR_PROJECT_KEY}")
fi

NO_PROXY="127.0.0.1,localhost" no_proxy="127.0.0.1,localhost" \
  ./mvnw -B verify org.sonarsource.scanner.maven:sonar-maven-plugin:5.9.0.7382:sonar "${SONAR_ARGS[@]}"
