#!/usr/bin/env bash
# Tests on a connected emulator, after an update from the previous release. One part per emulator:
# "playback" also checks the first-run popup and link delivery, "menus" goes through the settings.
# tests/device.sh PART PREVIOUS_APK PREVIOUS_VERSION APK VERSION TEST_APK
set -euo pipefail
part=$1 previous=$2 previous_version=$3 apk=$4 version=$5 test_apk=$6
main=app.onlytube/app.tubeonly.MainActivity
mkdir -p device-results

# A step that never answers is named, instead of using up the time of the whole job.
adb() {
    local status=0
    timeout "${ADB_LIMIT:-120}" adb "$@" || status=$?
    if [ "$status" = 124 ]; then echo "::error::No answer from: adb $*" >&2; fi
    return "$status"
}

finish() {
    status=$?
    ADB_LIMIT=20
    kill "$logger" 2>/dev/null || true
    adb pull /sdcard/Android/data/app.onlytube/files/menus device-results/ >/dev/null 2>&1 || true
    if [ "$status" -ne 0 ]; then
        adb exec-out screencap -p > device-results/at-failure.png || true
        echo "::error::Device test failed: ${step:-start}"
        adb shell df -h /data || true
        grep -aE "AndroidRuntime|OnlyTube|Kill .app.onlytube|ANR in|GeckoConsole.*rror" device-results/logcat.txt | tail -120 || true
        echo "Sound and media:"
        grep -aiE "OnlyTubeTest|cubeb|AudioTrack|AAudio|MediaFocus|MediaSession|AudioFlinger|PlaybackService" device-results/logcat.txt | tail -60 || true
        echo "Last lines:"; tail -n 25 device-results/logcat.txt || true
    fi
}
# Written while it happens, so that it is there even if the emulator stops answering.
command adb logcat -v time > device-results/logcat.txt 2>&1 &
logger=$!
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
    ADB_LIMIT=600 adb shell am instrument -w "$@" app.onlytube.test/app.tubeonly.SmokeInstrumentation | tee "$result"
    grep -q "PASS:" "$result" && ! grep -q "FAIL:" "$result"
}

# Android's own messages about the emulator's launcher would cover the app. OnlyTube's own are checked for below.
adb shell settings put global hide_error_dialogs 1
# Android's explanation of fullscreen would cover the pictures of it.
adb shell settings put secure immersive_mode_confirmations confirmed
# One that is there already, from the start of the emulator, stays until its app is gone. Only the launcher's.
for _ in 1 2 3; do
    adb shell dumpsys window windows | grep -q "Application Not Responding: com.google.android.apps.nexuslauncher" || break
    echo "The emulator's launcher does not answer; it is started again."
    adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 5
done
healthy() {
    step="no crash or freeze of OnlyTube"
    sleep 2
    if grep -aE "ANR in (Window\{[^}]* )?(ActivityRecord\{[^}]* )?app\.onlytube|Process: app\.onlytube" device-results/logcat.txt; then return 1; fi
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
if [ "$part" = menus ]; then
    step="menus"
    instrument menus -e menus true
    grep -a "YouTube did not play\|YouTube in picture-in-picture\|Picture-in-picture" device-results/logcat.txt || true
    healthy
    echo "PASS: menus on a device"
    exit 0
fi
step="playback"
instrument playback
# Clearing the app takes its pictures along.
adb pull /sdcard/Android/data/app.onlytube/files/menus device-results/ >/dev/null || true
sleep 3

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
healthy
echo "PASS: playback, popup and links on a device"
