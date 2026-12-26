#!/usr/bin/env bash
# MuseLEHA manual build pipeline: aapt2 + javac + d8 + zipalign + apksigner.
# No Gradle, no external dependencies. Pure Java + Android SDK.
#
# Layout expected:
#   src/       this directory (AndroidManifest.xml, res/, java/, build.sh)
#   signing/   PRIVATE: museleha.keystore + credentials.properties (never zipped)
#   build/     intermediates (recreated each run)
#   delivery/  final APK
set -euo pipefail

SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT_DIR="$(dirname "$SRC_DIR")"
SIGNING_DIR="$ROOT_DIR/signing"
BUILD_DIR="$ROOT_DIR/build"
DELIVERY_DIR="$ROOT_DIR/delivery"

export JAVA_HOME="${JAVA_HOME:-$HOME/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
ANDROID_SDK="${ANDROID_SDK:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}}"
BT="$ANDROID_SDK/build-tools/35.0.0"
PLATFORM="$ANDROID_SDK/platforms/android-34/android.jar"
VERSION_NAME="1.9.10"
APK_OUT="$DELIVERY_DIR/MuseLEHA-$VERSION_NAME.apk"

mkdir -p "$SIGNING_DIR" "$BUILD_DIR" "$DELIVERY_DIR"

# --- signing credentials (private, generated once, never printed) ---
CRED_FILE="$SIGNING_DIR/credentials.properties"
KEYSTORE="$SIGNING_DIR/museleha.keystore"
if [ ! -f "$CRED_FILE" ]; then
  umask 077
  PW="$(head -c 24 /dev/urandom | base64 | tr -d '/+=' | head -c 28)"
  {
    echo "alias=museleha"
    echo "storePassword=$PW"
    echo "keyPassword=$PW"
  } > "$CRED_FILE"
  chmod 600 "$CRED_FILE"
  echo "Generated new signing credentials in signing/ (private)."
fi
ALIAS="$(grep '^alias=' "$CRED_FILE" | cut -d= -f2-)"
STORE_PW="$(grep '^storePassword=' "$CRED_FILE" | cut -d= -f2-)"
KEY_PW="$(grep '^keyPassword=' "$CRED_FILE" | cut -d= -f2-)"
if [ -n "${KEYSTORE_PATH:-}" ]; then
  KEYSTORE="$KEYSTORE_PATH"
  ALIAS="${KEY_ALIAS:-$ALIAS}"
  STORE_PW="${KEYSTORE_PASSWORD:-$STORE_PW}"
  KEY_PW="${KEY_PASSWORD:-$KEY_PW}"
  echo "Release signing: configured keystore."
fi

if [ ! -f "$KEYSTORE" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -v \
    -keystore "$KEYSTORE" -alias "$ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Le Ha" \
    -storepass "$STORE_PW" -keypass "$KEY_PW" >/dev/null
  chmod 600 "$KEYSTORE"
  echo "Generated new keystore CN=Le Ha in signing/ (private)."
fi

# --- clean build ---
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/res-compiled" "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$BUILD_DIR/gen"

echo "[1/6] aapt2 compile resources"
"$BT/aapt2" compile --dir "$SRC_DIR/res" -o "$BUILD_DIR/res-compiled/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link \
  -o "$BUILD_DIR/unsigned.apk" \
  -I "$PLATFORM" \
  --manifest "$SRC_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  "$BUILD_DIR/res-compiled/res.zip"

echo "[3/6] javac"
find "$SRC_DIR/java" "$BUILD_DIR/gen" -name '*.java' > "$BUILD_DIR/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 11 -target 11 \
  -classpath "$PLATFORM" \
  -d "$BUILD_DIR/classes" \
  @"$BUILD_DIR/sources.txt"

echo "[4/6] d8"
(cd "$BUILD_DIR/classes" && "$JAVA_HOME/bin/jar" cf "$BUILD_DIR/classes.jar" .)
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

mkdir -p "$ROOT_DIR/dist"
cp "$APK_OUT" "$ROOT_DIR/dist/"
echo "Built: $APK_OUT"
ls -l "$APK_OUT"
sha256sum "$APK_OUT"
