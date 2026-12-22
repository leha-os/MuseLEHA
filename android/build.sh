#!/usr/bin/env bash
# MuseLEHA Android build: aapt2 + javac + d8 + zipalign + apksigner.
# Copyright Le Ha. SPDX-License-Identifier: Apache-2.0
#
# No Gradle and no external dependencies: pure Java + Android SDK.
#
# Environment:
#   JAVA_HOME       JDK 17 home (default: ~/jdk if present, else PATH)
#   ANDROID_SDK     Android SDK root (aliases: ANDROID_HOME;
#                   default: ~/Android/Sdk)
#   BUILD_TOOLS_VERSION / PLATFORM_VERSION   optional overrides
#   KEYSTORE_PATH   Release keystore file, or a directory containing
#                   museleha.keystore (+ optional credentials.properties).
#   KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD
#                   Signing credentials. When KEYSTORE_PATH is absent an
#                   ephemeral debug keystore is generated under build/
#                   (CI / local smoke builds; not for distribution).
#   OUTPUT_DIR      APK output directory (default: <repo>/dist)
#   APK_OUT         Exact APK output path (overrides OUTPUT_DIR)
#
# Version comes from android/version.properties; the manifest copy used
# for linking is patched from it, so the two can never drift.
set -euo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT_DIR="$(dirname "$SRC_DIR")"
BUILD_DIR="$SRC_DIR/build"
OUTPUT_DIR="${OUTPUT_DIR:-$ROOT_DIR/dist}"

# --- version ---
VERSION_NAME="$(grep '^versionName=' "$SRC_DIR/version.properties" | cut -d= -f2- | tr -d ' \r')"
VERSION_CODE="$(grep '^versionCode=' "$SRC_DIR/version.properties" | cut -d= -f2- | tr -d ' \r')"
[ -n "$VERSION_NAME" ] && [ -n "$VERSION_CODE" ] || {
  echo "version.properties must define versionName and versionCode" >&2; exit 1; }
APK_OUT="${APK_OUT:-$OUTPUT_DIR/MuseLEHA-$VERSION_NAME.apk}"

# --- toolchain ---
if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/jdk/bin/javac" ]; then
  JAVA_HOME="$HOME/jdk"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
  JAVAC="$JAVA_HOME/bin/javac"; JAR="$JAVA_HOME/bin/jar"; KEYTOOL="$JAVA_HOME/bin/keytool"
else
  JAVAC="$(command -v javac)"; JAR="$(command -v jar)"; KEYTOOL="$(command -v keytool)"
fi
ANDROID_SDK="${ANDROID_SDK:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
[ -d "$ANDROID_SDK" ] || { echo "Android SDK not found: $ANDROID_SDK" >&2; exit 1; }
if [ -n "${BUILD_TOOLS_VERSION:-}" ]; then
  BT="$ANDROID_SDK/build-tools/$BUILD_TOOLS_VERSION"
elif [ -d "$ANDROID_SDK/build-tools/35.0.0" ]; then
  BT="$ANDROID_SDK/build-tools/35.0.0"
else
  BT="$(ls -d "$ANDROID_SDK"/build-tools/*/ | sort -V | tail -1)"
  BT="${BT%/}"
fi
if [ -n "${PLATFORM_VERSION:-}" ]; then
  PLATFORM="$ANDROID_SDK/platforms/$PLATFORM_VERSION/android.jar"
elif [ -f "$ANDROID_SDK/platforms/android-34/android.jar" ]; then
  PLATFORM="$ANDROID_SDK/platforms/android-34/android.jar"
else
  PLATFORM="$(ls "$ANDROID_SDK"/platforms/*/android.jar | sort -V | tail -1)"
fi
for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM"; do
  [ -e "$tool" ] || { echo "Missing build tool: $tool" >&2; exit 1; }
done
echo "MuseLEHA $VERSION_NAME (code $VERSION_CODE)"
echo "JDK: ${JAVA_HOME:-PATH} | SDK: $ANDROID_SDK | build-tools: $(basename "$BT")"

# --- signing (secrets come from the environment, never the repo) ---
KEYSTORE="${KEYSTORE_PATH:-}"
STORE_PW="${KEYSTORE_PASSWORD:-}"
KEY_PW="${KEY_PASSWORD:-}"
ALIAS="${KEY_ALIAS:-museleha}"
# KEYSTORE_PATH may point at a private signing directory.
if [ -n "$KEYSTORE" ] && [ -d "$KEYSTORE" ]; then
  CRED_FILE="$KEYSTORE/credentials.properties"
  KEYSTORE="$KEYSTORE/museleha.keystore"
else
  CRED_FILE=""
  [ -n "$KEYSTORE" ] && CRED_FILE="$(dirname "$KEYSTORE")/credentials.properties"
fi
# Local convenience: fill missing values from a sibling credentials file.
# Values are read into variables only; they are never printed.
if [ -n "$CRED_FILE" ] && [ -f "$CRED_FILE" ]; then
  [ -n "$STORE_PW" ] || STORE_PW="$(grep '^storePassword=' "$CRED_FILE" | cut -d= -f2- || true)"
  [ -n "$KEY_PW" ] || KEY_PW="$(grep '^keyPassword=' "$CRED_FILE" | cut -d= -f2- || true)"
  if [ -z "${KEY_ALIAS:-}" ]; then
    ALIAS="$(grep '^alias=' "$CRED_FILE" | cut -d= -f2- || echo museleha)"
  fi
fi

mkdir -p "$BUILD_DIR" "$(dirname "$APK_OUT")"
if [ -z "$KEYSTORE" ]; then
  # Ephemeral debug signing for CI smoke builds and forks.
  KEYSTORE="$BUILD_DIR/ephemeral.keystore"
  STORE_PW="ephemeral-debug"
  KEY_PW="ephemeral-debug"
  ALIAS="museleha-debug"
  if [ ! -f "$KEYSTORE" ]; then
    "$KEYTOOL" -genkeypair -v -keystore "$KEYSTORE" -alias "$ALIAS" \
      -keyalg RSA -keysize 2048 -validity 365 \
      -dname "CN=MuseLEHA Debug" \
      -storepass "$STORE_PW" -keypass "$KEY_PW" >/dev/null 2>&1
    chmod 600 "$KEYSTORE" || true
  fi
  echo "Signing: ephemeral debug keystore (no KEYSTORE_PATH set)"
else
  [ -f "$KEYSTORE" ] || { echo "Keystore not found: $KEYSTORE" >&2; exit 1; }
  [ -n "$STORE_PW" ] && [ -n "$KEY_PW" ] || {
    echo "KEYSTORE_PASSWORD and KEY_PASSWORD are required with KEYSTORE_PATH" >&2
    exit 1; }
  echo "Signing: release keystore from KEYSTORE_PATH (alias $ALIAS)"
fi

# --- clean build ---
rm -rf "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$BUILD_DIR/gen" \
       "$BUILD_DIR/res-compiled" "$BUILD_DIR/unsigned.apk" \
       "$BUILD_DIR/aligned.apk" "$BUILD_DIR/sources.txt" \
       "$BUILD_DIR/classes.jar" "$BUILD_DIR/AndroidManifest.xml"
mkdir -p "$BUILD_DIR/res-compiled" "$BUILD_DIR/classes" \
         "$BUILD_DIR/dex" "$BUILD_DIR/gen"

# Patch the manifest copy from version.properties.
sed -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VERSION_CODE\"/" \
    -e "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" \
    "$SRC_DIR/AndroidManifest.xml" > "$BUILD_DIR/AndroidManifest.xml"

echo "[1/6] aapt2 compile resources"
"$BT/aapt2" compile --dir "$SRC_DIR/res" -o "$BUILD_DIR/res-compiled/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link \
  -o "$BUILD_DIR/unsigned.apk" \
  -I "$PLATFORM" \
  --manifest "$BUILD_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  "$BUILD_DIR/res-compiled/res.zip"

echo "[3/6] javac"
find "$SRC_DIR/java" "$BUILD_DIR/gen" -name '*.java' > "$BUILD_DIR/sources.txt"
"$JAVAC" -encoding UTF-8 -source 11 -target 11 \
  -classpath "$PLATFORM" \
  -d "$BUILD_DIR/classes" \
  @"$BUILD_DIR/sources.txt"

echo "[4/6] d8"
(cd "$BUILD_DIR/classes" && "$JAR" cf "$BUILD_DIR/classes.jar" .)
"$BT/d8" --min-api 26 --output "$BUILD_DIR/dex" "$BUILD_DIR/classes.jar"

echo "[5/6] package + zipalign"
python3 - "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
PY
"$BT/zipalign" -f 4 "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/aligned.apk"

echo "[6/6] apksigner sign + verify"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias "$ALIAS" \
  --ks-pass "pass:$STORE_PW" --key-pass "pass:$KEY_PW" \
  --out "$APK_OUT" "$BUILD_DIR/aligned.apk"
"$BT/apksigner" verify --verbose "$APK_OUT"

echo "Built: $APK_OUT"
ls -l "$APK_OUT"
sha256sum "$APK_OUT" 2>/dev/null || shasum -a 256 "$APK_OUT"
