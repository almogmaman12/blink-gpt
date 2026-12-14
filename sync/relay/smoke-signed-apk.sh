#!/usr/bin/env bash
set -euo pipefail

apk="$1"
package=com.blinkgpt.app
adb install "$apk"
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
adb shell dumpsys package "$package" | grep 'versionName=2.0.0'
adb install -r "$apk"
