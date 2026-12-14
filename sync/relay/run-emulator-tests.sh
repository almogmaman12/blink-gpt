#!/usr/bin/env bash
set -euo pipefail

node sync/relay/emulator-fixture.mjs > /tmp/blink-emulator-fixture.log 2>&1 &
fixture_pid=$!
trap 'kill "$fixture_pid" 2>/dev/null || true' EXIT
curl --fail --retry 10 --retry-connrefused --retry-delay 1 http://127.0.0.1:8787/health
adb reverse tcp:8787 tcp:8787
gradle --no-daemon :app:connectedDebugAndroidTest

mkdir -p ui-screens
for name in home portfolio insights chatgpt import tools; do
  adb exec-out run-as com.blinkgpt.app cat "cache/ui-screens/$name.png" > "ui-screens/$name.png"
  test -s "ui-screens/$name.png"
done
