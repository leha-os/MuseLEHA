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
  "$PKG/VaultLogic.java" "$PKG/DeleteLogic.java" "$PKG/Sandbox.java" \
  "$PKG/Profiles.java" "$PKG/TabState.java" \
  "$PKG/Crypto.java" "$PKG/AdBlock.java" "$PKG/PinLock.java" \
  "$PKG/WireGuard.java" \
  "$PKG/Perf.java" "$PKG/UnreadChats.java" "$PKG/SwipeReply.java" \
  "$PKG/ScheduleLogic.java" \
  "$TEST/FileNamesTest.java" "$TEST/DownloadUrlTest.java" \
  "$TEST/TeamEngineTest.java" "$TEST/VaultLogicTest.java" \
  "$TEST/DeleteLogicTest.java" "$TEST/SandboxTest.java" \
  "$TEST/ProfilesTabsTest.java" "$TEST/Feature1915Test.java" "$TEST/PerfTest.java" \
  "$TEST/UnreadChatsTest.java" "$TEST/SwipeReplyTest.java" \
  "$TEST/ScheduleLogicTest.java"
for t in FileNamesTest DownloadUrlTest TeamEngineTest VaultLogicTest DeleteLogicTest SandboxTest ProfilesTabsTest Feature1915Test PerfTest UnreadChatsTest SwipeReplyTest ScheduleLogicTest; do
  echo "== $t =="
  "$JAVA" -cp "$OUT" "com.leha.museleha.$t"
done
# Syntax-check the Node harnesses when Node is available.
if command -v node >/dev/null 2>&1; then
  node --check "$TEST/AutoApproveHarness.js"
  node --check "$TEST/DownloadScriptHarness.js"
  node "$TEST/SwipeReplyHarness.js"
  node "$TEST/UnreadChatsHarness.js"
  echo "Node harness syntax: OK"
fi
echo "All unit tests passed."
