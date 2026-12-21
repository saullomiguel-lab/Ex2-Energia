#!/usr/bin/env bash
# Installs Energia EX2 onto the Geely EX2 (Flyme Auto) head unit via ADB.
# Usage: ./install_on_car.sh [192.168.1.157:5555]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
APK="$SCRIPT_DIR/releases/Ex2-Energia-v1.0.0-car.apk"
TARGET="${1:-}"

if [ ! -f "$APK" ]; then
  echo "APK not found: $APK" >&2
  exit 1
fi

ADB_ARGS=()
if [ -n "$TARGET" ]; then
  adb connect "$TARGET" || true
  ADB_ARGS=(-s "$TARGET")
fi

echo "Installing $APK (preserving database)..."
adb "${ADB_ARGS[@]}" install -r "$APK"

echo "Running ART AOT compilation (speed) for 60 FPS Compose..."
adb "${ADB_ARGS[@]}" shell cmd package compile -m speed -f com.energiaex2.app

adb "${ADB_ARGS[@]}" shell am start -n com.energiaex2.app/.MainActivity
echo "Done! Energia EX2 is running on the head unit."
