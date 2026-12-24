#!/usr/bin/env bash
# Try Moonhome in a TV-sized window on this computer. Doesn't touch your TV.
#
#   ./preview.sh          start it
#   ./preview.sh stop     close it
#
# Arrow keys = remote, Enter = OK (hold for the menu), Esc or Backspace = Back,
# Home = Home. DemoFlix is a pretend streaming app: leave it playing for a
# minute and it turns up in Continue Watching.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
SERIAL=emulator-5580
APK=app/build/outputs/apk/release/app-release.apk
DEMO=preview/demoflix/build/outputs/apk/debug/demoflix-debug.apk
adb() { "$SDK/platform-tools/adb" -s "$SERIAL" "$@"; }

if [ "${1:-}" = stop ]; then
    adb emu kill || true
    pkill -f 'python3 preview/fake_jellyfin.py' || true
    exit
fi

[ -f "$APK" ] && [ -f "$DEMO" ] || JAVA_HOME="${JAVA_HOME:-/opt/android-studio/jbr}" ./gradlew :app:assembleRelease :demoflix:assembleDebug
pgrep -f 'python3 preview/fake_jellyfin.py' >/dev/null || nohup python3 preview/fake_jellyfin.py >/dev/null 2>&1 &
if ! adb get-state >/dev/null 2>&1; then
    nohup "$SDK/emulator/emulator" -avd Moonhome_TV -port 5580 -no-boot-anim -no-snapshot "${@}" >/tmp/moonhome-preview.log 2>&1 &
fi
echo "Starting the TV, this takes about a minute…"
for _ in $(seq 120); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 1
done
# DemoFlix first: it stands in for the TV permission that Moonhome asks for.
adb install -r "$DEMO" >/dev/null
adb install -r "$APK" >/dev/null
adb shell pm grant nl.moonhome android.permission.READ_TV_LISTINGS || true
adb shell pm grant nl.moonhome android.permission.WRITE_SECURE_SETTINGS
adb shell appops set nl.moonhome WRITE_SETTINGS allow
adb shell cmd notification allow_listener nl.moonhome/nl.moonhome.PlaybackTracker
# Esc and Backspace as Back, in every app.
adb shell settings put secure enabled_accessibility_services nl.demoflix/nl.demoflix.Keys
adb shell settings put secure accessibility_enabled 1
adb shell cmd package set-home-activity nl.moonhome/.MainActivity >/dev/null
adb shell am start -n nl.moonhome/.MainActivity >/dev/null
echo "Ready. Demo server: connect to 10.0.2.2. Your own: type its normal address."
