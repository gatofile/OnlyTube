#!/usr/bin/env bash
# Upgrade, playback, menus, first-run popup and link delivery on a connected emulator:
# tests/device.sh PREVIOUS_APK PREVIOUS_VERSION APK VERSION TEST_APK
set -euo pipefail
previous=$1 previous_version=$2 apk=$3 version=$4 test_apk=$5
main=app.onlytube/app.tubeonly.MainActivity
mkdir -p device-results

finish() {
    status=$?
    timeout 60 adb wait-for-device || true
    adb logcat -d -t 4000 > device-results/logcat.txt 2>&1 || true
    adb pull /sdcard/Android/data/app.onlytube/files/menus device-results/ >/dev/null 2>&1 || true
    if [ "$status" -ne 0 ]; then
        adb exec-out screencap -p > device-results/at-failure.png || true
        echo "::error::Device test failed: ${step:-start}"
        adb shell df -h /data || true
        grep -E "AndroidRuntime|OnlyTube" device-results/logcat.txt | tail -60 || true
    fi
}
trap finish EXIT

wait_for_log() {
    for _ in $(seq 1 50); do
        if adb logcat -d -s OnlyTube:I | grep -F "$1"; then return 0; fi
        sleep 2
    done
    return 1
}
installed() { adb shell dumpsys package app.onlytube | grep -F "versionName=$1"; }
instrument() {
    local result="device-results/$1.txt"
    shift
    adb shell am instrument -w "$@" app.onlytube.test/app.tubeonly.SmokeInstrumentation | tee "$result"
    grep -F "PASS:" "$result" && grep -F "INSTRUMENTATION_CODE: -1" "$result"
}

step="install $previous_version"
adb install --no-streaming "$previous"
installed "$previous_version"
adb shell am start -W -n "$main"
sleep 8
adb shell am force-stop app.onlytube
adb shell sync

step="upgrade to $version"
adb push "$apk" /data/local/tmp/OnlyTube-update.apk
adb shell pm install -r /data/local/tmp/OnlyTube-update.apk | tee upgrade-result.txt
grep -Fx Success upgrade-result.txt
adb shell rm -f /data/local/tmp/OnlyTube-update.apk
installed "$version"
adb logcat -c
adb shell am start -W -n "$main"
for extension in ublock sponsorblock background appearance; do
    step="start extension $extension"
    wait_for_log "Started extension: $extension"
done
adb shell pidof app.onlytube
adb shell am force-stop app.onlytube

step="install the device test"
adb install --no-streaming "$test_apk"
step="playback"
failed=""
instrument playback || failed="playback"
sleep 3
step="menus"
instrument menus -e menus true || failed="$failed menus"
adb pull /sdcard/Android/data/app.onlytube/files/menus device-results/
# Both tests always run, so that one run shows everything that is wrong.
if [ -n "$failed" ]; then step="$failed"; exit 1; fi

step="first-run popup"
adb shell pm clear app.onlytube
adb shell am start -W -n "$main"
bash tests/link-prompt.sh

step="link settings"
for pkg in com.google.android.youtube com.google.android.apps.youtube.music; do
    if adb shell pm path "$pkg" | grep -q "^package:"; then
        adb shell pm set-app-links-allowed --user 0 --package "$pkg" false
    fi
done
adb shell pm set-app-links-allowed --user 0 --package app.onlytube true
adb shell pm set-app-links-user-selection --user 0 --package app.onlytube true youtube.com www.youtube.com m.youtube.com youtu.be
adb shell pm get-app-link-owners --user 0 youtube.com www.youtube.com m.youtube.com youtu.be | tee owners.txt
test "$(grep -c USER_SELECTION owners.txt)" -eq 4
test "$(grep -c app.onlytube owners.txt)" -eq 4

view=(-a android.intent.action.VIEW -c android.intent.category.DEFAULT -c android.intent.category.BROWSABLE)
step="link while closed"
adb shell am force-stop app.onlytube
adb logcat -c
adb shell am start -W "${view[@]}" -d https://youtu.be/dQw4w9WgXcQ -p app.onlytube
wait_for_log "Opened incoming YouTube link"
step="link while open"
adb logcat -c
adb shell am start -W "${view[@]}" -d https://www.youtube.com/shorts/dQw4w9WgXcQ -p app.onlytube
wait_for_log "Opened incoming YouTube link"
adb shell pidof app.onlytube
echo "PASS: device test"
