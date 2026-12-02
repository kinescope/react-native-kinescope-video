#!/usr/bin/env bash
# Runs the self-test of the example app in a booted iOS Simulator and fails on any failed step.
# The background step is done here when the self-test asks for it with `SELFTEST ACTION`.
#
# Usage: scripts/e2e-ios.sh [path/to/App.app]
# A Debug build needs Metro: `npm run example -- start`.
set -euo pipefail

BUNDLE_ID="kinescope.reactnativekinescopevideo.example"
APP="${1:-example/ios/build/Build/Products/Debug-iphonesimulator/ReactNativeKinescopeVideoExample.app}"
TIMEOUT_SECONDS="${E2E_TIMEOUT:-1200}"
LOG_FILE="$(mktemp -t kinescope-e2e-ios)"

if ! xcrun simctl list devices booted | grep -q Booted; then
  echo "Boot a simulator first: xcrun simctl boot <device>"
  exit 1
fi

xcrun simctl install booted "$APP"
xcrun simctl terminate booted "$BUNDLE_ID" >/dev/null 2>&1 || true
xcrun simctl spawn booted log stream --level debug \
  --predicate 'eventMessage CONTAINS "SELFTEST"' > "$LOG_FILE" 2>&1 &
LOG_PID=$!
trap 'kill $LOG_PID 2>/dev/null || true; rm -f "$LOG_FILE"' EXIT
sleep 2
# A launch argument goes to NSUserDefaults; `simctl openurl` would stop at a confirmation dialog.
# The Simulator plays through the Mac speakers: `-kinescopeSelfTestSilent` keeps the players at
# volume 0.
# E2E_ONLY="load,downloads" runs only the steps whose names start with these.
ONLY_ARGS=()
if [ -n "${E2E_ONLY:-}" ]; then
  ONLY_ARGS=(-kinescopeSelfTestOnly "$E2E_ONLY")
fi
xcrun simctl launch booted "$BUNDLE_ID" -kinescopeSelfTest 1 -kinescopeSelfTestSilent 1 \
  ${ONLY_ARGS[@]+"${ONLY_ARGS[@]}"} >/dev/null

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
        xcrun simctl launch booted com.apple.Preferences >/dev/null
        sleep 8
        xcrun simctl launch booted "$BUNDLE_ID" >/dev/null
        ;;
      *) echo "unknown action $action" ;;
    esac
  done < <(grep -oE "SELFTEST ACTION [a-z-]+ [0-9]+" "$LOG_FILE" | awk '{print $3, $4}' || true)

  if grep -q "SELFTEST DONE" "$LOG_FILE"; then
    break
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
