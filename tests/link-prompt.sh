#!/usr/bin/env bash
set -euo pipefail

dump_ui() {
    for attempt in $(seq 1 5); do
        if adb shell uiautomator dump /sdcard/onlytube-test.xml >/dev/null 2>&1 &&
           adb pull /sdcard/onlytube-test.xml prompt-ui.xml >/dev/null 2>&1; then
            return 0
        fi
        sleep 2
    done
    echo "Could not capture Android UI" >&2
    return 1
}

sleep 2
dump_ui
python3 - <<'PY' > prompt-button.txt
import re
import xml.etree.ElementTree as ET
nodes = list(ET.parse("prompt-ui.xml").iter("node"))
assert any(n.get("text", "").lower() == "open youtube links in onlytube" for n in nodes), "First-run link popup is missing"
button = next(n for n in nodes if n.get("text", "").lower() == "enable links")
x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.get("bounds")))
print((x1+x2)//2, (y1+y2)//2)
PY
read -r x y < prompt-button.txt
adb shell input tap "$x" "$y"
sleep 3
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | tee resumed-settings.txt
grep -F 'com.android.settings' resumed-settings.txt
dump_ui
python3 - <<'PY'
import xml.etree.ElementTree as ET
texts = [n.get("text", "").lower() for n in ET.parse("prompt-ui.xml").iter("node")]
assert any("open by default" in t or "open supported links" in t for t in texts), "Expected Android Open by default screen"
print("PASS: Enable links leads directly to Android link settings")
PY
adb shell input keyevent 4
adb shell am force-stop app.onlytube
adb shell am start -W -n app.onlytube/app.tubeonly.MainActivity
sleep 3
dump_ui
python3 - <<'PY'
import xml.etree.ElementTree as ET
texts = [n.get("text", "").lower() for n in ET.parse("prompt-ui.xml").iter("node")]
assert "open youtube links in onlytube" not in texts, "Popup repeated after restart"
print("PASS: first-run popup does not repeat")
PY
