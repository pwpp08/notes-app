#!/bin/bash
# Starts the virtual tablet and waits until it can be used.
set -euo pipefail
"$ANDROID_HOME/emulator/emulator" -avd tablet -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 4096 > emulator.log 2>&1 &
sleep 15
kill -0 $! || { cat emulator.log; exit 1; }
timeout 480 adb wait-for-device shell 'while [ -z "$(getprop sys.boot_completed)" ]; do sleep 2; done'
sleep 10
