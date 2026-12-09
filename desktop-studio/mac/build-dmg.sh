#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
if [ -n "${JAVA_HOME:-}" ]; then
  JDK_HOME="$JAVA_HOME"
elif [ -d "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home" ]; then
  JDK_HOME="/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"
else
  JDK_HOME="/Users/pong/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"
fi
DIST_DIR="$ROOT_DIR/dist"

cd "$ROOT_DIR"
JAVA_HOME="$JDK_HOME" sh gradlew :desktop-studio:packageDmg --no-daemon --max-workers=1 --project-cache-dir /tmp/jaecoo-project-cache

DMG_OUT="$(find /tmp/jaecoo-media-build/desktop-studio/compose/binaries -name '*.dmg' | head -n 1)"
if [ -z "$DMG_OUT" ] || [ ! -f "$DMG_OUT" ]; then
  echo "DMG build output not found"
  exit 1
fi

DMG_NAME="$(basename "$DMG_OUT")"
mkdir -p "$DIST_DIR"
rm -f "$DIST_DIR"/JaecooStudio-*.dmg
cp "$DMG_OUT" "$DIST_DIR/$DMG_NAME"
ls -lh "$DIST_DIR/$DMG_NAME"
