#!/usr/bin/env bash
set -euo pipefail

# Direct CLI APK build script (no Gradle, no Google Play Services).
# Uses installed: aapt2, javac, d8, apksigner, keytool.
# Local dependencies in $HOME/.android-sdk:
#   - platforms/android-34/android.jar
#   - deps/tesseract4android-4.8.0.aar
#   - deps/eng.traineddata

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BUILD="$ROOT/build"
GEN="$BUILD/gen"
CLASSES="$BUILD/classes"
DEPS_DIR="$BUILD/deps"
ASSETS_DIR="$BUILD/assets"
RES_ZIP="$BUILD/res.zip"
UNSIGNED_APK="$BUILD/khata-unsigned.apk"
ALIGNED_APK="$BUILD/khata-aligned.apk"
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$ROOT/AndroidManifest.xml" | head -n1)"
VERSION_NAME="${VERSION_NAME:-0.7.0}"
APK_NAME="Khata-v${VERSION_NAME}.apk"
OUT_APK="$BUILD/$APK_NAME"
KEYSTORE="${KEYSTORE:-$HOME/.android-sdk/khata-debug.keystore}"
KEY_ALIAS="${KEY_ALIAS:-khata}"
STORE_PASS="${STORE_PASS:-android}"
KEY_PASS="${KEY_PASS:-android}"

ANDROID_JAR="${ANDROID_JAR:-}"
if [ -z "$ANDROID_JAR" ] && [ -n "${ANDROID_HOME:-}" ]; then
  ANDROID_JAR="$(find "$ANDROID_HOME/platforms" -name android.jar 2>/dev/null | sort -V | tail -n1 || true)"
fi
if [ -z "$ANDROID_JAR" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  ANDROID_JAR="$(find "$ANDROID_SDK_ROOT/platforms" -name android.jar 2>/dev/null | sort -V | tail -n1 || true)"
fi
if [ -z "$ANDROID_JAR" ] && [ -d "$HOME/.android-sdk/platforms" ]; then
  ANDROID_JAR="$(find "$HOME/.android-sdk/platforms" -name android.jar 2>/dev/null | sort -V | tail -n1 || true)"
fi

TESS_AAR="${TESS_AAR:-$HOME/.android-sdk/deps/tesseract4android-4.8.0.aar}"
ENG_DATA="${ENG_DATA:-$HOME/.android-sdk/deps/eng.traineddata}"

if [ -z "$ANDROID_JAR" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "ERROR: android.jar not found. Set ANDROID_JAR=/path/to/android.jar."
  exit 1
fi
if [ ! -f "$TESS_AAR" ]; then
  echo "ERROR: $TESS_AAR not found."
  exit 1
fi
if [ ! -f "$ENG_DATA" ]; then
  echo "ERROR: $ENG_DATA not found."
  exit 1
fi

rm -rf "$BUILD"
mkdir -p "$GEN" "$CLASSES" "$DEPS_DIR" "$ASSETS_DIR/tessdata"

echo "1/7 Unpacking Tesseract4Android AAR and traineddata..."
unzip -q "$TESS_AAR" "classes.jar" "jni/arm64-v8a/*.so" "jni/armeabi-v7a/*.so" -d "$DEPS_DIR"
mv "$DEPS_DIR/jni" "$DEPS_DIR/lib"
cp "$ENG_DATA" "$ASSETS_DIR/tessdata/eng.traineddata"

echo "2/7 Compiling resources with aapt2..."
aapt2 compile --dir "$ROOT/res" -o "$RES_ZIP"

echo "3/7 Linking resources, manifest, and tessdata asset..."
aapt2 link \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  -A "$ASSETS_DIR" \
  --java "$GEN" \
  -o "$UNSIGNED_APK" \
  "$RES_ZIP"

echo "4/7 Compiling Java sources..."
mapfile -t JAVA_FILES < <(find "$ROOT/src" "$GEN" -name '*.java' | sort)
javac --release 8 -cp "$ANDROID_JAR:$DEPS_DIR/classes.jar" -d "$CLASSES" "${JAVA_FILES[@]}"

echo "5/7 Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "$CLASSES" -name '*.class' | sort)
d8 --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD" "${CLASS_FILES[@]}" "$DEPS_DIR/classes.jar"

echo "6/7 Packaging classes.dex and native libs into APK..."
(cd "$BUILD" && jar uf "$UNSIGNED_APK" classes.dex)
(cd "$DEPS_DIR" && jar uf "$UNSIGNED_APK" lib/arm64-v8a/*.so lib/armeabi-v7a/*.so)

if command -v zipalign >/dev/null 2>&1; then
  zipalign -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"
else
  echo "WARN: zipalign not installed; skipping 4-byte alignment."
  cp "$UNSIGNED_APK" "$ALIGNED_APK"
fi

echo "7/7 Signing APK..."
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$STORE_PASS" \
    -alias "$KEY_ALIAS" \
    -keypass "$KEY_PASS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Khata,O=Khata,C=NP" >/dev/null 2>&1
fi

apksigner sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$STORE_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --out "$OUT_APK" \
  "$ALIGNED_APK"

apksigner verify "$OUT_APK"
echo "Built: $OUT_APK"

PHONE_APK="/storage/emulated/0/$APK_NAME"
if [ -d "/storage/emulated/0" ] && cp -f "$OUT_APK" "$PHONE_APK"; then
  echo "Copied: $PHONE_APK"
else
  echo "WARN: Could not copy APK to $PHONE_APK"
fi
