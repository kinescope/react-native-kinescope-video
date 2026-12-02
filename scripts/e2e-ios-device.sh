#!/usr/bin/env bash
# Runs the self-test of the example app on a connected iPhone and fails on any failed step.
# The background step is done here when the self-test asks for it with `SELFTEST ACTION`.
#
# Usage: scripts/e2e-ios-device.sh <device id> [path/to/App.app]
# Device ids: `xcrun devicectl list devices`. The iPhone has to be unlocked.
# A Release build has the JS bundle inside and needs no Metro:
#   xcodebuild -workspace example/ios/ReactNativeKinescopeVideoExample.xcworkspace \
#     -scheme ReactNativeKinescopeVideoExample -configuration Release \
#     -destination "id=<device id>" -derivedDataPath example/ios/build-device \
#     -allowProvisioningUpdates DEVELOPMENT_TEAM=<team id>
# E2E_ONLY="load,ref.seek" runs only the steps whose names start with these.
# E2E_LOG=path keeps the whole app log there.
set -euo pipefail

DEVICE="${1:?device id, see: xcrun devicectl list devices}"
BUNDLE_ID="kinescope.reactnativekinescopevideo.example"
APP="${2:-example/ios/build-device/Build/Products/Release-iphoneos/ReactNativeKinescopeVideoExample.app}"
TIMEOUT_SECONDS="${E2E_TIMEOUT:-1500}"
LOG_FILE="$(mktemp -t kinescope-e2e-ios-device)"

ONLY_ARGS=()
if [ -n "${E2E_ONLY:-}" ]; then
  ONLY_ARGS=(-kinescopeSelfTestOnly "$E2E_ONLY")
fi

xcrun devicectl device install app --device "$DEVICE" "$APP" >/dev/null
# OS_ACTIVITY_DT_MODE copies the app log, console.log included, to stderr; --console brings
# it here. A launch argument goes to NSUserDefaults and starts the self-test.
xcrun devicectl device process launch --device "$DEVICE" --terminate-existing --console \
  -e '{"OS_ACTIVITY_DT_MODE":"YES"}' "$BUNDLE_ID" -- -kinescopeSelfTest 1 ${ONLY_ARGS[@]+"${ONLY_ARGS[@]}"} > "$LOG_FILE" 2>&1 &
CONSOLE_PID=$!
finish() {
  kill "$CONSOLE_PID" 2>/dev/null || true
  if [ -n "${E2E_LOG:-}" ]; then
    cp "$LOG_FILE" "$E2E_LOG"
  fi
  rm -f "$LOG_FILE"
}
trap finish EXIT

handled=" "
started=$(date +%s)
while true; do
  while read -r action number; do
    [ -z "$action" ] && continue
    key="$action-$number"
    case "$handled" in *" $key "*) continue ;; esac
    handled="$handled$key "
    echo "action: $action"
    case "$action" in
      background)
        # Another app in the foreground sends the example to the background.
        xcrun devicectl device process launch --device "$DEVICE" com.apple.Preferences >/dev/null
        sleep 8
        xcrun devicectl device process launch --device "$DEVICE" "$BUNDLE_ID" >/dev/null
        ;;
      *) echo "unknown action $action" ;;
    esac
  done < <(grep -oE "SELFTEST ACTION [a-z-]+ [0-9]+" "$LOG_FILE" | awk '{print $3, $4}' || true)

  if grep -q "SELFTEST DONE" "$LOG_FILE"; then
    break
  fi
  if ! kill -0 "$CONSOLE_PID" 2>/dev/null; then
    wait "$CONSOLE_PID" 2>/dev/null || true
    echo "the app stopped before the end of the self-test (a locked iPhone cannot launch it)"
    grep -oE "SELFTEST .*" "$LOG_FILE" | sed -E "s/['\"]//g"
    tail -20 "$LOG_FILE"
    exit 1
  fi
  if [ $(( $(date +%s) - started )) -gt "$TIMEOUT_SECONDS" ]; then
    echo "timed out after ${TIMEOUT_SECONDS}s"
    grep -oE "SELFTEST .*" "$LOG_FILE" | sed -E "s/['\"]//g"
    exit 1
  fi
  sleep 2
done

grep -oE "SELFTEST (PASS|FAIL|TRACE|SKIP|MANUAL|DONE) .*" "$LOG_FILE" | sed -E "s/['\"]//g" | awk '!seen[$0]++'
if grep -q "SELFTEST FAIL" "$LOG_FILE"; then
  exit 1
fi
