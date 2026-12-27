#!/bin/bash
# The name of the version that people get: what version.txt says for the first build with that number,
# and with the build number behind it from then on, such as 1.0 and later 1.0.312. Usage: version-name.sh <build number>
set -euo pipefail
name=$(cat "$(dirname "$0")/../version.txt")
# On its own line, so that a build stops when GitHub does not answer.
there=$(gh api "repos/pwpp08/notes-app/releases?per_page=100" --jq '.[].name')
old=$(gh api "repos/pwpp08/notes-updates/releases?per_page=100" --jq '.[].name' 2>/dev/null || true)
if grep -qxF -e "Notely $name" -e "Notes $name" <<< "$there"$'\n'"$old"; then name="$name.$1"; fi
echo "$name"
