#!/usr/bin/env bash
set -euo pipefail

apk="$1"
package=com.blinkgpt.app
previous="${2:-}"
first_install_time() {
  adb shell dumpsys package "$package" | tr -d '\r' | sed -n 's/^[[:space:]]*firstInstallTime=//p' | head -n1
}
if [[ -n "$previous" && -f "$previous" ]]; then
  adb install "$previous"
  adb shell am start -W -n "$package/.MainActivity" | tee /tmp/blink-previous-start.log
  grep -q 'Status: ok' /tmp/blink-previous-start.log
  original_install="$(first_install_time)"
  test -n "$original_install"
  adb install -r "$apk"
  test "$(first_install_time)" = "$original_install"
  echo "Previous signed application upgraded without reinstalling."
else
  adb install "$apk"
fi
adb shell am start -W -n "$package/.MainActivity" | tee /tmp/blink-start.log
grep -q 'Status: ok' /tmp/blink-start.log
for attempt in {1..5}; do
  adb shell uiautomator dump /sdcard/blink-signed.xml >/dev/null
  adb shell cat /sdcard/blink-signed.xml > /tmp/blink-signed.xml
  if grep -q 'content-desc="Insights"' /tmp/blink-signed.xml; then
    break
  fi
  sleep 1
done
for screen in Home Portfolio Insights Settings; do
  grep -q "content-desc=\"$screen\"" /tmp/blink-signed.xml
done
version=$(sed -n "s/^[[:space:]]*versionName '\([^']*\)'/\1/p" app/build.gradle)
test -n "$version"
adb shell dumpsys package "$package" | grep -F "versionName=$version"
adb install -r "$apk"
