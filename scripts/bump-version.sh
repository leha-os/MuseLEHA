#!/usr/bin/env bash
# Bump the MuseLEHA release version everywhere it is recorded.
# Copyright Le Ha. SPDX-License-Identifier: Apache-2.0
# Usage: scripts/bump-version.sh <versionName> [versionCode]
#   versionCode defaults to the current code + 1.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="${1:-}"
[ -n "$VERSION" ] || { echo "Usage: $0 <versionName> [versionCode]" >&2; exit 1; }
case "$VERSION" in
  *[!0-9.]*) echo "versionName must look like 1.7.5" >&2; exit 1 ;;
esac
CURRENT_CODE="$(grep '^versionCode=' "$ROOT/android/version.properties" | cut -d= -f2- | tr -d ' \r')"
CODE="${2:-$((CURRENT_CODE + 1))}"
for f in "$ROOT/android/version.properties" "$ROOT/version.properties"; do
  cat > "$f" <<EOF
# MuseLEHA version - single source of truth for Android and releases.
# SPDX-License-Identifier: Apache-2.0
versionName=$VERSION
versionCode=$CODE
EOF
done
python3 - "$ROOT" "$VERSION" "$CODE" <<'PY'
import json, re, sys, pathlib
root, version, code = pathlib.Path(sys.argv[1]), sys.argv[2], sys.argv[3]
manifest = root / "android/AndroidManifest.xml"
text = manifest.read_text()
text = re.sub(r'android:versionCode="[0-9]+"',
              f'android:versionCode="{code}"', text, count=1)
text = re.sub(r'android:versionName="[^"]+"',
              f'android:versionName="{version}"', text, count=1)
manifest.write_text(text)
pkg_path = root / "package.json"
pkg = json.loads(pkg_path.read_text())
pkg["version"] = version
pkg_path.write_text(json.dumps(pkg, indent=2) + "\n")
print(f"Manifest and package.json set to {version} (code {code})")
PY
"$ROOT/scripts/update-readme.sh" "$VERSION"
echo "Bumped to $VERSION (versionCode $CODE)."
echo "Next: update CHANGELOG.md, commit, then tag v$VERSION."
