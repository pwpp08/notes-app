#!/bin/bash
# Puts an install file on the public page the app updates itself from.
# Only the file, its version and whats-new.txt go there, never code or screenshots.
# Usage: publish-update.sh [<file.apk> <build number>]. Without a file it only makes the page ready. Needs GH_TOKEN, which may write to that repository only.
set -euo pipefail
apk=${1:-} build=${2:-} page=pwpp08/notes-updates

if [ -z "${GH_TOKEN:-}" ]; then
  echo "::notice::The secret UPDATES_TOKEN is not set, so this build is not offered as an update."
  exit 0
fi

# A release needs something to hang on to, and a new repository is empty.
if ! gh api "repos/$page/readme" --silent 2>/dev/null; then
  text=$'# Notes\n\nInstall files of a note-taking app for Android tablets. Get notes.apk from the latest release.\n'
  gh api -X PUT "repos/$page/contents/README.md" -f message="Say what this is" -f content="$(printf %s "$text" | base64 -w0)" --silent
fi
[ -n "$apk" ] || { echo "$page is ready."; exit 0; }

folder=$(mktemp -d)
cp "$apk" "$folder/notes.apk"
"$(dirname "$0")/describe-update.sh" "$folder/notes.apk" "$build" > "$folder/version.json"

# gh uploads the files before it publishes, so the app never sees half a release.
gh release create "build-$build" --repo "$page" --latest --title "Version 0.1.$build" --notes-file whats-new.txt \
  "$folder/notes.apk" "$folder/version.json"
