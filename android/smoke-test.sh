#!/usr/bin/env bash
# Emulator check: launch, press Play, turn the screen off, confirm the player is still going.
set -u
state() { adb shell dumpsys media_session | grep -A12 'app.wubz.player' | grep -m1 'state=PlaybackState'; }
mkdir -p smoke
adb install -r "$1" || exit 1
adb logcat -c
adb shell am start -W -n app.wubz.player/.MainActivity
sleep 8
adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb pull /sdcard/ui.xml smoke/ui.xml >/dev/null
adb exec-out screencap -p > smoke/launch.png
xy=$(python3 -c '
import re
s = open("smoke/ui.xml").read()
m = re.search(r"text=\"Play\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", s)
a = list(map(int, m.groups()))
print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)') || { adb logcat -d -b crash; exit 1; }
adb shell input tap $xy
sleep 25
adb exec-out screencap -p > smoke/playing.png
echo "screen on:  $(state)"
adb shell input keyevent KEYCODE_SLEEP
sleep 90
after=$(state)
echo "screen off: $after"
adb shell dumpsys power | grep -m1 mWakefulness=
adb shell input keyevent KEYCODE_WAKEUP
sleep 2
adb exec-out screencap -p > smoke/after.png
adb logcat -d > smoke/logcat.txt
adb logcat -d -b crash | grep app.wubz.player && exit 1
grep -E 'ExoPlayerImplInternal|No playable audio' smoke/logcat.txt | head -10
if grep -q "not a bot" smoke/logcat.txt; then
    echo "::warning::App launched without crashing, but YouTube blocks this server, so playback was NOT checked."
    exit 0
fi
echo "$after" | grep -qE 'state=(PLAYING|3)'
