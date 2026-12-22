#!/usr/bin/env bash
# Draft a CHANGELOG entry from git commit subjects.
# Copyright Le Ha. SPDX-License-Identifier: Apache-2.0
# Usage:
#   scripts/changelog-from-commits.sh [since-ref] [version]
#   scripts/changelog-from-commits.sh --insert [since-ref] [version]
# Without --insert the entry is printed to stdout. With --insert it is
# placed under the <!-- CHANGELOG:INSERT --> marker in CHANGELOG.md
# (used by the tag release workflow). Merge and [skip ci] commits are
# excluded.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
INSERT=0
if [ "${1:-}" = "--insert" ]; then INSERT=1; shift; fi
SINCE="${1:-}"
VERSION="${2:-$(grep '^versionName=' "$ROOT/android/version.properties" | cut -d= -f2- | tr -d ' \r')}"
cd "$ROOT"
if [ -z "$SINCE" ]; then
  SINCE="$(git describe --tags --abbrev=0 2>/dev/null || true)"
fi
if [ -n "$SINCE" ] && git rev-parse -q --verify "$SINCE" >/dev/null; then
  RANGE="$SINCE..HEAD"
else
  RANGE="HEAD"
fi
DATE="$(date +%F)"
ENTRY_FILE="$(mktemp)"
trap 'rm -f "$ENTRY_FILE"' EXIT
{
  echo "## [$VERSION] - $DATE"
  echo
  git log "$RANGE" --no-merges --pretty=format:'- %s' \
    | grep -v '\[skip ci\]' || true
  echo
} > "$ENTRY_FILE"
# A range with no commits still yields a valid placeholder entry.
if ! grep -q '^- ' "$ENTRY_FILE"; then
  printf '## [%s] - %s\n\n- Maintenance release.\n\n' "$VERSION" "$DATE" > "$ENTRY_FILE"
fi
if [ "$INSERT" = "1" ]; then
  python3 - "$ROOT/CHANGELOG.md" "$ENTRY_FILE" <<'PY'
import pathlib, sys
changelog = pathlib.Path(sys.argv[1])
entry = pathlib.Path(sys.argv[2]).read_text().rstrip() + "\n"
text = changelog.read_text()
marker = "<!-- CHANGELOG:INSERT -->"
if marker not in text:
    raise SystemExit("CHANGELOG.md has no insert marker")
changelog.write_text(text.replace(marker, marker + "\n\n" + entry, 1))
print("CHANGELOG.md updated")
PY
else
  cat "$ENTRY_FILE"
fi
