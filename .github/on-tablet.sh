# For scripts that use the app on a virtual tablet the way a person would. Source it once the tablet runs.
mkdir -p shots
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
