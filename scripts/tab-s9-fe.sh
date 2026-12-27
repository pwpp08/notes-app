#!/usr/bin/env bash
# Launches a local Android Emulator matching the Samsung Galaxy Tab S9 FE (2304x1440, 249 dpi)
# and installs the newest compatible Notely APK (or a local .apk passed as the first argument).
# Usage: ./scripts/tab-s9-fe.sh [path/to/app.apk]
set -euo pipefail

AVD_NAME="Galaxy_Tab_S9_FE"
API_LEVEL="34"
REPO="pwpp08/notes-app"

# Locate Android SDK
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  if [ -d "$HOME/Library/Android/sdk" ]; then
    SDK="$HOME/Library/Android/sdk"
  elif [ -d "$HOME/android-sdk" ]; then
    SDK="$HOME/android-sdk"
  fi
fi

if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  echo "Android SDK not found. Set ANDROID_HOME or install Android Studio / Command Line Tools." >&2
  exit 1
fi

SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
AVDMANAGER="$SDK/cmdline-tools/latest/bin/avdmanager"
EMULATOR="$SDK/emulator/emulator"
ADB="$SDK/platform-tools/adb"

for bin in "$SDKMANAGER" "$AVDMANAGER" "$EMULATOR" "$ADB"; do
  if [ ! -x "$bin" ]; then
    echo "Missing required SDK tool: $bin" >&2
    echo "Open Android Studio -> SDK Manager (or install cmdline-tools, emulator, and platform-tools)." >&2
    exit 1
  fi
done

# Match host CPU architecture
ARCH="$(uname -m)"
if [ "$ARCH" = "arm64" ] || [ "$ARCH" = "aarch64" ]; then
  ABI="arm64-v8a"
else
  ABI="x86_64"
fi
SYS_IMG="system-images;android-${API_LEVEL};google_apis;${ABI}"

# Ensure system image is installed
if [ ! -d "$SDK/system-images/android-${API_LEVEL}/google_apis/${ABI}" ]; then
  echo "Installing $SYS_IMG..."
  yes | "$SDKMANAGER" --licenses >/dev/null || true
  "$SDKMANAGER" "$SYS_IMG"
fi

# Create AVD if missing
AVD_DIR="$HOME/.android/avd/${AVD_NAME}.avd"
CONFIG_INI="$AVD_DIR/config.ini"
if [ ! -d "$AVD_DIR" ]; then
  echo "Creating AVD $AVD_NAME..."
  echo "no" | "$AVDMANAGER" create avd -n "$AVD_NAME" -k "$SYS_IMG" --force
fi

# Apply exact Galaxy Tab S9 FE hardware/screen settings
set_prop() {
  local key="$1" val="$2"
  if grep -q "^${key}=" "$CONFIG_INI"; then
    # Portable in-place replacement (works on both macOS and Linux)
    local tmp
    tmp="$(mktemp)"
    awk -v k="$key" -v v="$val" 'BEGIN{FS=OFS="="} $1==k{$0=k"="v} {print}' "$CONFIG_INI" > "$tmp"
    mv "$tmp" "$CONFIG_INI"
  else
    printf '%s=%s\n' "$key" "$val" >> "$CONFIG_INI"
  fi
}

set_prop "hw.lcd.width" "2304"
set_prop "hw.lcd.height" "1440"
set_prop "hw.lcd.density" "249"
set_prop "hw.initialOrientation" "landscape"
set_prop "hw.ramSize" "6144"
set_prop "disk.dataPartition.size" "8G"
set_prop "hw.keyboard" "yes"
set_prop "hw.gpu.enabled" "yes"
set_prop "hw.gpu.mode" "auto"

# Boot emulator if none is currently running
if ! "$ADB" devices | awk 'NR>1 && $2=="device"{found=1} END{exit !found}'; then
  echo "Starting $AVD_NAME..."
  nohup "$EMULATOR" -avd "$AVD_NAME" -no-snapshot-load >/tmp/tab-s9-fe-emulator.log 2>&1 &
  "$ADB" wait-for-device
fi

echo "Waiting for Android to finish booting..."
while [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" != "1" ]; do
  sleep 2
done

# Pick local APK or download the newest compatible release APK
TMP_DIR=""
cleanup() { [ -n "$TMP_DIR" ] && rm -rf "$TMP_DIR"; }
trap cleanup EXIT

if [ "${1:-}" != "" ]; then
  APK_PATH="$1"
  if [ ! -f "$APK_PATH" ]; then
    echo "APK not found: $APK_PATH" >&2
    exit 1
  fi
  case "$(basename "$APK_PATH")" in
    *test*|*debug*) PKG="io.github.pwpp08.notes.test" ;;
    *) PKG="io.github.pwpp08.notes" ;;
  esac
else
  TMP_DIR="$(mktemp -d)"
  APK_PATH="$TMP_DIR/notely.apk"
  if [ "$ABI" = "arm64-v8a" ]; then
    URL="https://github.com/${REPO}/releases/latest/download/notes.apk"
    PKG="io.github.pwpp08.notes"
  else
    # Release builds only bundle ARM ABIs; x86_64 emulators use the newest test-* APK (includes x86_64).
    JSON="$(curl -fsSL "https://api.github.com/repos/${REPO}/releases?per_page=10")"
    URL=""
    if command -v python3 >/dev/null 2>&1; then
      URL="$(printf '%s' "$JSON" | python3 -c '
import json, sys
for rel in json.load(sys.stdin):
    for asset in rel.get("assets", []):
        name = asset.get("name", "")
        if name.startswith("notes-test-") and name.endswith(".apk"):
            print(asset["browser_download_url"])
            sys.exit(0)
')"
    elif command -v jq >/dev/null 2>&1; then
      URL="$(printf '%s' "$JSON" | jq -r '[.[].assets[] | select(.name | startswith("notes-test-") and endswith(".apk")) | .browser_download_url][0] // empty')"
    else
      URL="$(printf '%s' "$JSON" | grep -oE 'https://[^"]+/notes-test-[^"]+\.apk' | head -n 1 || true)"
    fi
    if [ -z "$URL" ]; then
      echo "Could not find a notes-test-*.apk release asset in ${REPO}." >&2
      exit 1
    fi
    PKG="io.github.pwpp08.notes.test"
  fi
  echo "Downloading $URL..."
  curl -fL -o "$APK_PATH" "$URL"
fi

echo "Installing $(basename "$APK_PATH")..."
"$ADB" install -r "$APK_PATH"

echo "Launching Notely ($PKG)..."
"$ADB" shell am start -n "${PKG}/io.github.pwpp08.notes.MainActivity"
