#!/usr/bin/env bash
# Put Moonhome on the Google TV Streamer. Each step is separate, so you can
# install and try it as a normal app before it replaces anything.
#
#   ./tv.sh pair    <ip:pairing-port> <code>   once
#   ./tv.sh connect <ip:port>
#   ./tv.sh install                            adds it as an app, changes nothing else
#   ./tv.sh make-home                          Home button opens Moonhome
#   ./tv.sh restore                            Google's home screen back
set -euo pipefail
cd "$(dirname "$0")"
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
APK="${APK:-app/build/outputs/apk/release/app-release.apk}"
# Google's home screen, and the setup app that switches it back on by itself.
GOOGLE="com.google.android.apps.tv.launcherx com.google.android.tungsten.setupwraith"

# The preview may be running too, and must never be mistaken for the TV.
pick_tv() {
    [ -n "${TV:-}" ] && return
    local found; found=$("$ADB" devices | awk 'NR > 1 && $2 == "device" && $1 !~ /^emulator-/ { print $1 }')
    # adb lists a paired TV twice: by address and by its wireless name.
    found=$(for d in $found; do echo "$("$ADB" -s "$d" shell getprop ro.serialno </dev/null | tr -d '\r') $d"; done | awk '!seen[$1]++ { print $2 }')
    case $(grep -c . <<<"$found") in
        1) TV=$found ;;
        0) echo "No TV connected. Run ./tv.sh connect <ip:port> first."; exit 1 ;;
        *) printf 'More than one device connected:\n%s\nChoose one, for example: TV=%s ./tv.sh %s\n' "$found" "$(head -1 <<<"$found")" "$1"; exit 1 ;;
    esac
}
tv() { "$ADB" -s "$TV" "$@"; }
home_app() { tv shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | tr -d '\r'; }
restore() { for p in $GOOGLE; do tv shell pm enable --user 0 "$p" || true; done; }

case "${1:-}" in install | make-home | restore) pick_tv "$1" ;; esac

case "${1:-}" in
    pair) "$ADB" pair "$2" "$3" ;;
    connect) "$ADB" connect "$2" ;;
    install)
        tv install -r "$APK"
        tv shell pm grant nl.moonhome android.permission.READ_TV_LISTINGS || echo "The TV will ask for this permission itself."
        # Remembering what plays in other apps, then the switches in Settings.
        tv shell cmd notification allow_listener nl.moonhome/nl.moonhome.PlaybackTracker || echo "Allow Moonhome under notification access on the TV."
        tv shell pm grant nl.moonhome android.permission.WRITE_SECURE_SETTINGS || echo "The screensaver has to be picked in the TV's own settings."
        tv shell appops set nl.moonhome WRITE_SETTINGS allow || true
        echo "Installed. Open Moonhome from your apps to try it."
        ;;
    make-home)
        tv shell pm path nl.moonhome >/dev/null || { echo "Run ./tv.sh install first."; exit 1; }
        tv shell cmd package set-home-activity nl.moonhome/.MainActivity
        for p in $GOOGLE; do
            if tv shell pm path "$p" >/dev/null; then tv shell pm disable-user --user 0 "$p"; else echo "$p isn't on this device, skipped"; fi
        done
        now=$(home_app)
        if [[ "$now" != nl.moonhome/* ]]; then
            echo "Home still goes to '$now', so I'm putting everything back."
            restore; exit 1
        fi
        tv shell input keyevent KEYCODE_HOME
        echo "Done. ./tv.sh restore undoes it."
        ;;
    restore) restore; tv shell input keyevent KEYCODE_HOME; echo "Google's home screen is back on. Now home: $(home_app)" ;;
    *) sed -n '2,9p' "$0" ;;
esac
