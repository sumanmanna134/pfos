#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

TAG="${1:-${IMAGE_TAG:-dev}}"
DOCKERFILE="deploy/docker/java-service.Dockerfile"
VCS_REF="$(git rev-parse --short=12 HEAD 2>/dev/null || echo unknown)"

if [ ! -f "$DOCKERFILE" ]; then
  echo "ERROR: Missing shared Dockerfile: $DOCKERFILE" >&2
  exit 1
fi

BUILT=0
for svc_dir in services/*; do
  [ -d "$svc_dir" ] || continue
  [ -f "$svc_dir/pom.xml" ] || continue

  jar_path="$(find "$svc_dir/target" -maxdepth 1 -type f -name '*.jar' \
    ! -name '*-sources.jar' \
    ! -name '*-javadoc.jar' \
    ! -name '*-tests.jar' \
    ! -name '*plain.jar' \
    2>/dev/null | sort | head -n1 || true)"

  if [ -z "$jar_path" ]; then
    echo "Skipping $svc_dir (no executable jar in $svc_dir/target)"
    continue
  fi

  svc="$(basename "$svc_dir" | tr '[:upper:]' '[:lower:]')"
  version="$(basename "$jar_path" .jar)"
  version="${version#"${svc}-"}"
  image="pfos-${svc}:${TAG}"

  echo "Building $image from $jar_path..."
  docker buildx build --load \
    -f "$DOCKERFILE" \
    --build-arg "JAR_PATH=$jar_path" \
    --build-arg "SERVICE_NAME=$svc" \
    --build-arg "VERSION=$version" \
    --build-arg "VCS_REF=$VCS_REF" \
    -t "$image" \
    .
  BUILT=$((BUILT + 1))
done

if [ "$BUILT" -eq 0 ]; then
  echo "No Java service jars found under services/*/target — nothing built."
fi
