#!/usr/bin/env bash
# Update check: an old WUBZ must offer the version on the website, download it and open Android's installer.
set -u
mkdir -p smoke
seen() {
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml smoke/update.xml >/dev/null 2>&1
    python3 - "$1" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
for n in ET.parse("smoke/update.xml").iter("node"):
    if sys.argv[1] in (n.get("text"), n.get("content-desc")):
        a = list(map(int, re.findall(r"\d+", n.get("bounds"))))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break
PY
}
shot() { adb exec-out screencap -p > "smoke/$1.png"; }
fail() { echo "::error::$1"; shot update-failed; adb logcat -d > smoke/update-log.txt; adb uninstall app.wubz.player; exit 1; }
adb install -r "$1" || exit 1
adb shell am start -W -n app.wubz.player/.MainActivity
for _ in 1 2 3 4 5 6 7 8; do sleep 3; at=$(seen "Update now"); [ -n "$at" ] && break; done
[ -n "$at" ] || fail "The old version did not offer the update"
shot update-offer
adb shell input tap $at
for _ in $(seq 20); do
    sleep 3
    if adb shell dumpsys activity activities | grep -E 'ResumedActivity' | grep -q packageinstaller; then
        shot update-installer
        echo "The update was downloaded and Android's installer opened."
        adb uninstall app.wubz.player
        exit 0
    fi
done
fail "Android's installer did not open"
