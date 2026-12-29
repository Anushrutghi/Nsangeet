#!/usr/bin/env bash
# Runs the tests that need a real Android: its decoders, and how fast it finds voices.
# Usage: phone-test.sh folder-with-both-apks
set -u
adb uninstall app.wubz.player >/dev/null 2>&1 # it may be signed with another key
adb install -r "$1/app-debug.apk" && adb install -r "$1/app-debug-androidTest.apk" || exit 1
adb logcat -c
result=$(adb shell am instrument -w app.wubz.player.test/androidx.test.runner.AndroidJUnitRunner)
echo "$result"
adb logcat -d -s WUBZ
echo "$result" | grep -qE '^OK \([1-9]' || { echo "::error::The tests on Android failed"; exit 1; }
