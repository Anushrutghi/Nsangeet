#!/usr/bin/env bash
# Update check: an old WUBZ must offer the new one, refuse a file with the wrong fingerprint,
# and put the right one in place after one tap.
# Usage: update-test.sh old.apk new.apk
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
new=$(grep -oE 'versionCode = [0-9]+' app/build.gradle.kts | head -1 | grep -oE '[0-9]+')
mkdir -p site && cp "$2" site/wubz.apk
offer() { echo "{ \"code\": $new, \"version\": \"new\", \"sha256\": \"$1\" }" > site/app.json; }
offer "$(printf '0%.0s' $(seq 64))"
python3 -m http.server 8000 --directory site >/dev/null 2>&1 &
server=$!
trap 'kill $server' EXIT
adb install -r "$1" || exit 1
adb shell appops set app.wubz.player REQUEST_INSTALL_PACKAGES allow
adb shell am start -W -n app.wubz.player/.MainActivity
for _ in 1 2 3 4 5 6 7 8; do sleep 3; at=$(seen "Update now"); [ -n "$at" ] && break; done
[ -n "$at" ] || fail "The old version did not offer the update"
shot update-offer
adb shell input tap $at
for _ in 1 2 3 4 5 6 7 8; do sleep 3; at=$(seen "Try again"); [ -n "$at" ] && break; done
[ -n "$at" ] || fail "A file with the wrong fingerprint was not refused"
adb shell dumpsys package app.wubz.player | grep -q "versionCode=$new " && fail "A file with the wrong fingerprint was installed"
echo "A file with the wrong fingerprint was refused."
shot update-refused
offer "$(sha256sum "$2" | cut -d' ' -f1)"
adb shell input tap $at
for _ in $(seq 20); do
    sleep 3
    if adb shell dumpsys package app.wubz.player | grep -q "versionCode=$new "; then
        echo "The app updated itself to version code $new after one tap."
        adb shell am start -W -n app.wubz.player/.MainActivity; sleep 8; shot update-done
        adb logcat -d -b crash | grep -q app.wubz.player && fail "The updated app crashed"
        adb uninstall app.wubz.player
        exit 0
    fi
done
fail "The app did not update itself"
