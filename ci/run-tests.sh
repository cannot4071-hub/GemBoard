#!/usr/bin/env bash
set -euo pipefail
RUNNER=app.mrgemstar.keys.test/androidx.test.runner.AndroidJUnitRunner
adb install -r apks/debug/app-debug.apk
adb install -r apks/androidTest/debug/app-debug-androidTest.apk

# am instrument exits 0 even when tests fail, so inspect its output.
run() {
  local out
  out=$(adb shell am instrument -w "$@" "$RUNNER" | tr -d '\r')
  echo "$out"
  grep -qE '^OK \([1-9]' <<<"$out" || { adb logcat -d | tail -200;
    echo "===== CRASH REASON ====="
    adb logcat -d | grep -E -A25 'JNI DETECTED|Abort message|FATAL EXCEPTION|Fatal signal' | head -80 || true; echo "===== TEST OUTPUT ====="; echo "$out"; exit 1; }
}

run

# Two fresh processes must not produce the same layouts (catches fixed seeds).
fingerprint() {
  adb logcat -c
  run -e class app.mrgemstar.keys.ShufflerTest#fingerprint >&2
  adb logcat -d -v raw -s GemFingerprint:I | grep '^layouts=' | tr -d '\r'
}
first=$(fingerprint)
second=$(fingerprint)
if [ "$first" = "$second" ]; then
  echo "FAIL: layouts replay after a restart: $first"; exit 1
fi
echo "OK: layouts differ between processes"
