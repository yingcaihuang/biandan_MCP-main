#!/usr/bin/env bash
# usage: run-emulator.sh [avd=biandan_phone]; boots AVD, installs debug apk, launches app.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/env.sh"
AVD="${1:-biandan_phone}"
if ! adb devices | grep -q "emulator-"; then
  nohup emulator -avd "$AVD" -no-snapshot -no-audio -no-boot-anim >/tmp/biandan-emulator.log 2>&1 &
fi
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 3; done
adb install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk"
adb shell am start -n ai.racore.biandan/.MainActivity
