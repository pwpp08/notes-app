#!/bin/bash
# Uses the version for friends, whose unused code was cut away, to see that nothing needed is missing.
# Usage: check-friends.sh <file.apk> <some.pdf>
set -euo pipefail
. "$(dirname "$0")/on-tablet.sh"
app=io.github.pwpp08.notes
adb push "$2" /sdcard/Download/lecture.pdf
adb install -r "$1"
adb logcat -c
open() { adb shell am start -W -n $app/.MainActivity; sleep 8; }
open
tap "Start" 0-welcome
sleep 3
tap "New Notebook" 1-home
tap "Create" 2-create
sleep 8
# A finger would only move the page.
adb shell input stylus swipe 400 300 800 400 600
adb shell input stylus swipe 400 450 800 350 600
# Long enough for the pen to rest and the handwriting to be read.
sleep 10
shot 3-notebook
# Opened again, so what was saved is read back.
adb shell am force-stop $app
open
tap "Untitled Notebook" 4-again
sleep 8
shot 4-reopened
for place in "Flashcards" "AI Tutors" "You"; do
  adb shell am force-stop $app
  open
  tap "$place" 4-home
  sleep 5
  shot "4-${place// /-}"
done
adb shell am force-stop $app
open
tap "Import file" 5-import
tap "lecture.pdf" 6-picker
sleep 15
shot 7-pdf
# The same app on a phone.
adb shell am force-stop $app
adb shell wm size 1080x2340
adb shell wm density 440
sleep 5
open
# The notebook's name is below the edge of the screen, under the imported PDF.
adb shell input swipe 540 1700 540 700 500
sleep 2
tap "Untitled Notebook" 8-phone-home
sleep 8
# A phone only shows the notebook, so a finger moves it.
adb shell input swipe 540 1500 540 900 600
sleep 3
shot 9-phone-notebook
adb logcat -d > logcat.txt
if grep -E "FATAL EXCEPTION|ClassNotFoundException|NoClassDefFoundError|NoSuchMethodError|NoSuchFieldError|UnsatisfiedLinkError" -A25 logcat.txt | grep -B25 -A25 "io.github.pwpp08" | head -120 | grep .; then
  echo "::error::Something needed was cut away"
  exit 1
fi
adb shell pidof $app
