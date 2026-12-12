#!/usr/bin/env bash
# Install the debug build on the connected phone, launch it, and save a Home screenshot.
set -euo pipefail
cd "$(dirname "$0")/.."
PKG="nz.volunteer.mowroute.debug"
ACT="nz.volunteer.mowroute.MainActivity"
OUT="screenshots/smoke-home.png"

./gradlew installDebug --console=plain
adb shell am force-stop "$PKG" || true
adb shell am start -n "$PKG/$ACT"
sleep 3
mkdir -p screenshots
adb exec-out screencap -p > "$OUT"
echo "Saved $OUT"
crashes=$(adb logcat -d -s AndroidRuntime:E | wc -l)
echo "AndroidRuntime error lines: $crashes"
