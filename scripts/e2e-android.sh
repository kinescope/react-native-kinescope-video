#!/usr/bin/env bash
# Runs the self-test of the example app on a connected Android emulator or device and fails on
# any failed step. The steps that need the device (background, rotation) are done here when the
# self-test asks for them with `SELFTEST ACTION <name> <n>`.
#
# Usage: scripts/e2e-android.sh [path/to/app.apk]
# A debug APK needs Metro: `npm run example -- start`.
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$ANDROID_HOME/platform-tools/adb"
APP_ID="kinescope.reactnativekinescopevideo.example"
APK="${1:-example/android/app/build/outputs/apk/debug/app-debug.apk}"
TIMEOUT_SECONDS="${E2E_TIMEOUT:-1200}"

"$ADB" wait-for-device
# The test runs silent: the media volume is 0 and comes back at the end.
MEDIA_VOLUME=$("$ADB" shell cmd media_session volume --stream 3 --get 2>/dev/null \
  | sed -nE 's/.*volume is ([0-9]+).*/\1/p' | head -1)
set_media_volume() {
  # `cmd audio` (Android 14+) sets 0 too; `media_session` is there on older versions.
  "$ADB" shell cmd audio set-volume 3 "$1" >/dev/null 2>&1 ||
    "$ADB" shell cmd media_session volume --stream 3 --set "$1" >/dev/null 2>&1 || true
}
set_media_volume 0
trap '[ -n "$MEDIA_VOLUME" ] && set_media_volume "$MEDIA_VOLUME"' EXIT
"$ADB" install -r "$APK" >/dev/null
"$ADB" reverse tcp:8081 tcp:8081 >/dev/null 2>&1 || true
"$ADB" shell settings put system accelerometer_rotation 0
"$ADB" logcat -c
"$ADB" shell am force-stop "$APP_ID"
"$ADB" shell am start -W -a android.intent.action.VIEW -d "kinescopeexample://selftest" "$APP_ID" >/dev/null

log() { "$ADB" logcat -d -s ReactNativeJS:I; }

handled=" "
started=$(date +%s)
while true; do
  output=$(log)
  while read -r action number; do
    [ -z "$action" ] && continue
    key="$action-$number"
    case "$handled" in *" $key "*) continue ;; esac
    handled="$handled$key "
    echo "action: $action"
    case "$action" in
      background)
        "$ADB" shell input keyevent KEYCODE_HOME
        sleep 8
        "$ADB" shell am start -n "$APP_ID/.MainActivity" >/dev/null
        ;;
      rotate-landscape)
        "$ADB" shell settings put system accelerometer_rotation 1
        "$ADB" emu sensor set acceleration 9.81:0:0 >/dev/null
        ;;
      rotate-portrait)
        "$ADB" emu sensor set acceleration 0:9.81:0 >/dev/null
        sleep 3
        "$ADB" shell settings put system accelerometer_rotation 0
        ;;
      *) echo "unknown action $action" ;;
    esac
  done < <(grep -oE "SELFTEST ACTION [a-z-]+ [0-9]+" <<< "$output" | awk '{print $3, $4}' || true)

  if grep -q "SELFTEST DONE" <<< "$output"; then
    break
  fi
  if [ $(( $(date +%s) - started )) -gt "$TIMEOUT_SECONDS" ]; then
    echo "timed out after ${TIMEOUT_SECONDS}s"
    grep -oE "SELFTEST .*" <<< "$output" || true
    exit 1
  fi
  sleep 2
done

grep -oE "SELFTEST (PASS|FAIL|TRACE|SKIP|MANUAL|DONE) .*" <<< "$output"
if grep -q "SELFTEST FAIL" <<< "$output"; then
  exit 1
fi
