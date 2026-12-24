#!/bin/bash
# Writes the version.json that Update.of in the app reads. Usage: describe-update.sh <file.apk> <build number> <name>
set -euo pipefail
jq -n --argjson version "$2" --arg name "$3" --argjson size "$(stat -c %s "$1")" \
  --arg sha256 "$(sha256sum "$1" | cut -d' ' -f1)" --rawfile notes "$(dirname "$0")/../whats-new.txt" \
  '{version: $version, name: $name, size: $size, sha256: $sha256, notes: $notes}'
