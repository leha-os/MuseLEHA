#!/usr/bin/env bash
# MuseLEHA manual build pipeline: aapt2 + javac + d8 + zipalign + apksigner.
# No Gradle. Pure Java + Android SDK + two vendored AndroidX jars
# (1.9.13, android/vendor/, Apache-2.0, see vendor/PROVENANCE.md):
# androidx.webkit (ProxyController/document-start) and
# androidx.annotation-jvm (annotations referenced by webkit).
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
ANDROID_SDK="${ANDROID_SDK:-${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}}"
BT="$ANDROID_SDK/build-tools/35.0.0"
PLATFORM="$ANDROID_SDK/platforms/android-34/android.jar"
VERSION_NAME="1.9.16"
APK_OUT="$DELIVERY_DIR/MuseLEHA-$VERSION_NAME.apk"

mkdir -p "$SIGNING_DIR" "$BUILD_DIR" "$DELIVERY_DIR"

# --- vendored AndroidX jars (pinned, hash-checked) ---
WEBKIT_JAR="$SRC_DIR/vendor/androidx-webkit-1.12.1/webkit-1.12.1-classes.jar"
ANNOTATION_JAR="$SRC_DIR/vendor/androidx-annotation-jvm-1.8.1/annotation-jvm-1.8.1.jar"
echo "b03291b19348fdb4e7c5a97b316a19d71a583f45e68fd2b9ea2ea0a867e25cad  $WEBKIT_JAR" | sha256sum -c - >/dev/null
echo "9aab326d9492800991854360ac248f493ce7f7c3183519309b78ace9e240f6f6  $ANNOTATION_JAR" | sha256sum -c - >/dev/null
echo "Vendored jars OK: androidx.webkit 1.12.1 + annotation-jvm 1.8.1"

# --- signing credentials (private, generated once, never printed) ---
if [ -n "${KEYSTORE_PATH:-}" ] && [ -f "$KEYSTORE_PATH" ]; then
  umask 077
  mkdir -p "$SIGNING_DIR"
  cp "$KEYSTORE_PATH" "$SIGNING_DIR/museleha.keystore"
  printf 'alias=%s\nstorePassword=%s\nkeyPassword=%s\n' "${KEY_ALIAS:-museleha}" "$KEYSTORE_PASSWORD" "$KEY_PASSWORD" > "$SIGNING_DIR/credentials.properties"
  chmod 600 "$SIGNING_DIR/credentials.properties" "$SIGNING_DIR/museleha.keystore"
  echo "Using configured CI keystore for release signing."
fi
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
  -classpath "$PLATFORM:$WEBKIT_JAR:$ANNOTATION_JAR" \
  -d "$BUILD_DIR/classes" \
  @"$BUILD_DIR/sources.txt"

echo "[4/6] d8"
(cd "$BUILD_DIR/classes" && "$JAVA_HOME/bin/jar" cf "$BUILD_DIR/classes.jar" .)
"$BT/d8" --min-api 26 --lib "$PLATFORM" --output "$BUILD_DIR/dex" \
  "$BUILD_DIR/classes.jar" "$WEBKIT_JAR" "$ANNOTATION_JAR"

echo "[5/6] package + zipalign"
python3 - "$BUILD_DIR/unsigned.apk" "$BUILD_DIR/dex" <<'PY'
import os, sys, zipfile
apk, dex_dir = sys.argv[1], sys.argv[2]
# d8 may split into classes2.dex etc. once library jars are
# included; package every dex it produced, in name order.
dexes = sorted(f for f in os.listdir(dex_dir)
               if f.startswith('classes') and f.endswith('.dex'))
assert dexes, 'd8 produced no dex'
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    for name in dexes:
        z.write(os.path.join(dex_dir, name), name)
print('Packaged dex:', ', '.join(dexes))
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
sha256sum "$APK_OUT"

mkdir -p "$ROOT_DIR/dist"
cp "$APK_OUT" "$ROOT_DIR/dist/"
