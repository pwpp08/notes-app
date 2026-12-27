#!/bin/bash
# Puts an install file on GitHub releases so the app can update itself.
# Publishes to pwpp08/notes-app using GH_TOKEN, and mirrors to pwpp08/notes-updates while it still exists if MIRROR_TOKEN is set.
# Usage: publish-update.sh <file.apk> <build number> <name>
set -euo pipefail
apk=${1:-} build=${2:-} name=${3:-}
page=pwpp08/notes-app
old_page=pwpp08/notes-updates

if [ -z "${GH_TOKEN:-}" ]; then
  echo "::notice::GH_TOKEN is not set, so this build is not offered as an update."
  exit 0
fi
[ -n "$apk" ] || { echo "Usage: publish-update.sh <file.apk> <build number> <name>"; exit 1; }

folder=$(mktemp -d)
trap 'rm -rf "$folder"' EXIT
cp "$apk" "$folder/notes.apk"
"$(dirname "$0")/describe-update.sh" "$folder/notes.apk" "$build" "$name" > "$folder/version.json"
"$(dirname "$0")/release-notes.sh" > "$folder/notes.md"

target_args=()
if [ -n "${GITHUB_SHA:-}" ]; then
  target_args=(--target "$GITHUB_SHA")
fi

# The app looks for the file under build-<number>, so the name of the version is only in the title.
# gh uploads the files before it publishes, so the app never sees half a release.
gh release create "build-$build" --repo "$page" "${target_args[@]}" --latest --title "Notely $name" --notes-file "$folder/notes.md" \
  "$folder/notes.apk" "$folder/version.json"

# Transition mirror so older installs still checking notes-updates receive the update pointing here.
if [ -n "${MIRROR_TOKEN:-}" ] && GH_TOKEN="$MIRROR_TOKEN" gh api "repos/$old_page" --silent 2>/dev/null; then
  GH_TOKEN="$MIRROR_TOKEN" gh release create "build-$build" --repo "$old_page" --latest --title "Notely $name" --notes-file "$folder/notes.md" \
    "$folder/notes.apk" "$folder/version.json"
fi
