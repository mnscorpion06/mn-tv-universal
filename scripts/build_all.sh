#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="$REPO_ROOT/dist"
mkdir -p "$DIST_DIR"

echo "Building MN TV..."
(
  cd "$REPO_ROOT/launchers/mn-tv"
  chmod +x gradlew 2>/dev/null || true
  if [[ -x ./gradlew ]]; then ./gradlew --no-daemon assembleRelease --console=plain
  else gradle --no-daemon assembleRelease --console=plain; fi
  cp app/build/outputs/apk/release/app-release.apk "$DIST_DIR/MN-TV-universal.apk"
)

echo "Building CleanFrame for Android TV..."
(
  cd "$REPO_ROOT/launchers/cleanframe-android"
  chmod +x gradlew 2>/dev/null || true
  if [[ -x ./gradlew ]]; then ./gradlew --no-daemon assembleRelease --console=plain
  else gradle --no-daemon assembleRelease --console=plain; fi
  cp app/build/outputs/apk/release/app-release.apk "$DIST_DIR/CleanFrame-AndroidTV.apk"
)

ls -lh "$DIST_DIR"
