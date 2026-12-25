#!/bin/bash
# The text of a release on the public page: which file to tap comes first, since GitHub adds two of its own to each.
set -euo pipefail
cat <<'T'
**To install, tap `notes.apk` below** and open it on your tablet or phone. If you have Notely or Notes already, it goes over it and your notes stay.

The files called "Source code" are added by GitHub. They hold nothing to install.

### What is in it

T
sed 's/^/- /' "$(dirname "$0")/../whats-new.txt"
