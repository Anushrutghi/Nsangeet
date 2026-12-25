#!/usr/bin/env bash
# Emulator check: open every screen, play a song, turn the screen off, confirm it is still going.
set -u
mkdir -p smoke
state() { adb shell dumpsys media_session | grep -A12 'app.wubz.player' | grep -m1 'state=PlaybackState'; }
shot() { adb exec-out screencap -p > "smoke/$1.png"; }
crashed() { adb logcat -d -b crash | grep -q app.wubz.player; }
fail() { echo "::error::$1"; adb logcat -d > smoke/logcat.txt; adb logcat -d -b crash | head -40; shot failed; exit 1; }
# Tap the first item whose text or description matches.
tap() {
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml smoke/ui.xml >/dev/null 2>&1
    local xy
    xy=$(python3 - "$1" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
for n in ET.parse("smoke/ui.xml").iter("node"):
    if sys.argv[1] in (n.get("text"), n.get("content-desc")):
        a = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
PY
)
    [ -n "$xy" ] || fail "Nothing on screen called '$1'"
    adb shell input tap $xy
    sleep "${2:-3}"
    ! crashed || fail "The app crashed after tapping '$1'"
}

adb install -r "$1" || exit 1
adb logcat -c
adb shell am start -W -n app.wubz.player/.MainActivity
sleep 10
! crashed || fail "The app crashed on launch"
shot home
tap Library; shot library
tap "Import playlist"; shot import
tap Remix; shot remix
tap Discover; shot discover
tap Home
tap Settings; shot settings
tap Back
tap Search
tap Search 1
adb shell input text komal
sleep 5; shot search
adb shell input keyevent KEYCODE_BACK; sleep 1
tap "More options for Komal Tyo Timro"; shot menu
tap "Play next" 1
tap "Komal Tyo Timro" 25; shot playing
echo "screen on:  $(state)"
# On the Remix tab only the small player shows the song, so this opens the big one.
tap Remix
tap "Komal Tyo Timro"; shot player
tap "Show video" 15; shot video
tap "Full screen" 5; shot fullscreen
adb shell dumpsys window displays | grep -m1 -o 'cur=[0-9x]*'
adb shell input keyevent KEYCODE_BACK; sleep 3
tap "Show video"
tap Sound; shot sound
tap Lyrics 6; shot lyrics
tap "Up next"; shot upnext
adb shell input keyevent KEYCODE_SLEEP
sleep 60
after=$(state)
echo "screen off: $after"
adb shell input keyevent KEYCODE_WAKEUP
adb logcat -d > smoke/logcat.txt
! crashed || fail "The app crashed with the screen off"
if grep -q "not a bot" smoke/logcat.txt; then
    echo "::warning::Every screen opened, but YouTube blocks this server, so playback was NOT checked."
    exit 0
fi
echo "$after" | grep -qE 'state=(PLAYING|3)' || fail "Not playing with the screen off"
