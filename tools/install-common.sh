#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PARENT_POM="$ROOT_DIR/build/pfos-parent/pom.xml"
REPO_LOCAL="${MAVEN_REPO_LOCAL:-$HOME/.m2/repository}"

VERSION="${1:-}"
if [ -z "$VERSION" ]; then
  VERSION="$(sed -n 's:.*<finance-common\.release\.version>\(.*\)</finance-common\.release\.version>.*:\1:p' "$PARENT_POM" | head -n1 | tr -d '[:space:]')"
fi

if [ -z "$VERSION" ]; then
  echo "ERROR: finance-common release version is empty (pass <version> or set <finance-common.release.version> in build/pfos-parent/pom.xml)." >&2
  exit 1
fi

case "$VERSION" in
  *SNAPSHOT*)
    echo "ERROR: Refusing to install SNAPSHOT version '$VERSION'; services must consume a released finance-common tag." >&2
    exit 1
    ;;
esac

TAG="finance-common-v${VERSION}"
if ! git -C "$ROOT_DIR" rev-parse --verify "refs/tags/${TAG}^{commit}" >/dev/null 2>&1; then
  git -C "$ROOT_DIR" fetch --no-tags origin "refs/tags/${TAG}:refs/tags/${TAG}" >/dev/null 2>&1 || true
fi

if ! TAG_SHA="$(git -C "$ROOT_DIR" rev-parse --verify "refs/tags/${TAG}^{commit}" 2>/dev/null)"; then
  echo "ERROR: Git release tag '${TAG}' not found locally or on origin. Cannot install finance-common ${VERSION}." >&2
  exit 1
fi

PFOS_M2_DIR="$REPO_LOCAL/com/pfos"
CORE_JAR="$PFOS_M2_DIR/finance-common-core/${VERSION}/finance-common-core-${VERSION}.jar"
STARTER_JAR="$PFOS_M2_DIR/finance-common-spring-boot-starter/${VERSION}/finance-common-spring-boot-starter-${VERSION}.jar"
TEST_JAR="$PFOS_M2_DIR/finance-common-test/${VERSION}/finance-common-test-${VERSION}.jar"
MARKER_FILE="$PFOS_M2_DIR/.finance-common-${VERSION}.tag-sha"

MARKER_SHA=""
if [ -f "$MARKER_FILE" ]; then
  MARKER_SHA="$(tr -d '[:space:]' < "$MARKER_FILE")"
fi

if [ -f "$CORE_JAR" ] && [ -f "$STARTER_JAR" ] && [ -f "$TEST_JAR" ] && [ "$MARKER_SHA" = "$TAG_SHA" ]; then
  echo "finance-common ${VERSION} (${TAG_SHA:0:12}) already installed in ${REPO_LOCAL} (no-op)."
  exit 0
fi

if [ -f "$CORE_JAR" ] && [ "$MARKER_SHA" != "$TAG_SHA" ]; then
  echo "Detected missing or mismatched tag-sha marker for finance-common ${VERSION}; reinstalling from ${TAG} (${TAG_SHA:0:12})..."
fi

if [ -z "${JAVA_HOME:-}" ] || ! "$JAVA_HOME/bin/java" -version 2>&1 | grep -q '"25\.'; then
  JAVA25_HOME="$(/usr/libexec/java_home -v 25 2>/dev/null || true)"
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

WORKTREE_DIR="$(mktemp -d)"
cleanup() {
  git -C "$ROOT_DIR" worktree remove --force "$WORKTREE_DIR" >/dev/null 2>&1 || true
  rm -rf "$WORKTREE_DIR"
}
trap cleanup EXIT

echo "Installing com.pfos:finance-common:${VERSION} from tag ${TAG}..."
git -C "$ROOT_DIR" worktree add --detach "$WORKTREE_DIR" "refs/tags/${TAG}" >/dev/null

(
  cd "$WORKTREE_DIR"
  ./mvnw -B -N -f build/pfos-parent/pom.xml install -Dmaven.repo.local="$REPO_LOCAL"
  ./mvnw -B -f shared/finance-common/pom.xml install -DskipTests -Dmaven.repo.local="$REPO_LOCAL"
)

mkdir -p "$PFOS_M2_DIR"
printf '%s\n' "$TAG_SHA" > "$MARKER_FILE"

echo "Installed finance-common ${VERSION} (${TAG_SHA:0:12}) into ${REPO_LOCAL}."
