#!/usr/bin/env bash
# Sync the README version markers from android/version.properties.
# Copyright Le Ha. SPDX-License-Identifier: Apache-2.0
# Usage: scripts/update-readme.sh [version]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="${1:-$(grep '^versionName=' "$ROOT/android/version.properties" | cut -d= -f2- | tr -d ' \r')}"
[ -n "$VERSION" ] || { echo "No version given and none in version.properties" >&2; exit 1; }
python3 - "$ROOT/README.md" "$VERSION" <<'PY'
import re, sys, pathlib
path, version = pathlib.Path(sys.argv[1]), sys.argv[2]
text = path.read_text()
new, count = re.subn(
    r"<!--VERSION-->.*?<!--/VERSION-->",
    f"<!--VERSION-->{version}<!--/VERSION-->",
    text,
)
if count == 0:
    raise SystemExit("README.md has no <!--VERSION--> markers")
path.write_text(new)
print(f"README version markers ({count}) set to {version}")
PY
