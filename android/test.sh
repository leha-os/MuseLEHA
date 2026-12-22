#!/usr/bin/env bash
# MuseLEHA JVM unit tests for the pure-logic classes (no Android runtime).
# Copyright Le Ha. SPDX-License-Identifier: Apache-2.0
set -euo pipefail
SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/jdk/bin/javac" ]; then
  JAVA_HOME="$HOME/jdk"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  JAVAC="$JAVA_HOME/bin/javac"; JAVA="$JAVA_HOME/bin/java"
else
  JAVAC="$(command -v javac)"; JAVA="$(command -v java)"
fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
PKG="$SRC_DIR/java/com/leha/museleha"
TEST="$SRC_DIR/test/com/leha/museleha"
"$JAVAC" -encoding UTF-8 -d "$OUT" \
  "$PKG/FileNames.java" "$PKG/TeamEngine.java" \
  "$PKG/VaultLogic.java" "$PKG/DeleteLogic.java" \
  "$TEST/FileNamesTest.java" "$TEST/DownloadUrlTest.java" \
  "$TEST/TeamEngineTest.java" "$TEST/VaultLogicTest.java" \
  "$TEST/DeleteLogicTest.java"
for t in FileNamesTest DownloadUrlTest TeamEngineTest VaultLogicTest DeleteLogicTest; do
  echo "== $t =="
  "$JAVA" -cp "$OUT" "com.leha.museleha.$t"
done
# Syntax-check the Node harnesses when Node is available.
if command -v node >/dev/null 2>&1; then
  node --check "$TEST/AutoApproveHarness.js"
  node --check "$TEST/DownloadScriptHarness.js"
  echo "Node harness syntax: OK"
fi
echo "All unit tests passed."
