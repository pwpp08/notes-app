#!/bin/bash
# Lets one build of the app replace itself with the next on a virtual tablet, the way a person would.
# A web server on this machine stands in for the public page. Usage: check-update.sh <old.apk> <new.apk> <new build number>
set -euo pipefail
old=$1 new=$2 build=$3 app=io.github.pwpp08.notes.test
page=$(mktemp -d)
mkdir -p "$page/latest/download" "$page/download/build-$build" shots
cp "$new" "$page/download/build-$build/notes.apk"
"$(dirname "$0")/describe-update.sh" "$new" "$build" > "$page/latest/download/version.json"
python3 -m http.server 8000 --directory "$page" &
trap 'kill %1' EXIT

version() { adb shell dumpsys package $app | grep -m1 -o 'versionCode=[0-9]*' | cut -d= -f2; }
shot() { adb exec-out screencap -p > "shots/$1.png"; }
# Taps the middle of whatever shows this text.
tap() {
  for _ in $(seq 60); do
    adb shell uiautomator dump /sdcard/screen.xml >/dev/null 2>&1 || true
    at=$(adb shell cat /sdcard/screen.xml 2>/dev/null | tr '>' '\n' | grep -m1 "text=\"$1\"" | grep -o 'bounds="[^"]*"' | tr -c '0-9\n' ' ' || true)
    if [ -n "$at" ]; then
      read -r a b c d <<< "$at"
      shot "$2"
      adb shell input tap $(((a + c) / 2)) $(((b + d) / 2))
      return
    fi
    sleep 2
  done
  shot "no-$2"
  echo "::error::\"$1\" never showed"
  adb logcat -d -s Updates AndroidRuntime:E | tail -40
  return 1
}

# The virtual tablet is slow: its own "isn't responding" would cover the app, and fewer pixels help.
adb shell settings put global hide_error_dialogs 1
adb shell wm size 1280x800
adb shell wm density 160
sleep 10
adb install -r "$old"
echo "Installed build $(version)"
adb shell am start -W -n $app/io.github.pwpp08.notes.MainActivity
# Android's settings stay black on the slow virtual tablet, so the switch is turned by command. That they open is checked.
# A tap that comes while the popup is still arriving gets lost, so it is given again.
for _ in 1 2 3; do
  tap "Open the setting" 1-asks-for-the-setting
  for _ in $(seq 10); do
    top=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity || true)
    [[ $top == *com.android.settings* ]] && break 2
    sleep 2
  done
done
echo "On top: $top"
[[ $top == *com.android.settings* ]] || { shot no-setting; echo "::error::The setting did not open"; exit 1; }
adb shell appops set $app REQUEST_INSTALL_PACKAGES allow
adb shell input keyevent BACK
# Coming back is enough: the update goes on by itself.
for _ in $(seq 30); do [ "$(version)" = "$build" ] && break; sleep 2; done
shot 4-after
adb logcat -d -s Updates PackageInstallerSession | tail -20
[ "$(version)" = "$build" ] || { echo "::error::Still on build $(version)"; exit 1; }
# The new version hears that it was installed and deletes the file, without being opened.
start=$SECONDS
while left=$(adb shell run-as $app ls cache/updates | tr -d '\r'); [ -n "$left" ]; do
  if ((SECONDS - start > 120)); then
    echo "::error::Left behind: $left"
    adb shell dumpsys activity broadcasts history | grep -m3 -A6 "MY_PACKAGE_REPLACED" || true
    exit 1
  fi
  sleep 2
done
echo "The file was gone after $((SECONDS - start)) s"
adb shell am start -W -n $app/io.github.pwpp08.notes.MainActivity
sleep 5
shot 5-new-version
echo "Build $build replaced the old one and the install file is gone."
