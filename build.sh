#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="$SDK_DIR/build-tools/35.0.0"
PLATFORM_JAR="$SDK_DIR/platforms/android-35/android.jar"

SRC_DIR="$PROJECT_DIR/app/src/main/java"
RES_DIR="$PROJECT_DIR/app/src/main/res"
MANIFEST="$PROJECT_DIR/app/src/main/AndroidManifest.xml"

BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
CLASSES_DIR="$BUILD_DIR/classes"
DEX_DIR="$BUILD_DIR/dex"
RES_FLAT="$BUILD_DIR/res.zip"
UNSIGNED_APK="$BUILD_DIR/nota-flutuar-unsigned.apk"
ALIGNED_APK="$BUILD_DIR/nota-flutuar-aligned.apk"
FINAL_APK="$BUILD_DIR/NotaFlutuar-v1.0.0.apk"
KEYSTORE="$BUILD_DIR/release-local.jks"

rm -rf "$GEN_DIR" "$CLASSES_DIR" "$DEX_DIR" "$RES_FLAT" "$UNSIGNED_APK" "$ALIGNED_APK" "$FINAL_APK"
mkdir -p "$GEN_DIR" "$CLASSES_DIR" "$DEX_DIR"

echo "[1/6] Compilando recursos com aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$RES_DIR" -o "$RES_FLAT"

echo "[2/6] Vinculando recursos e gerando R.java..."
"$BUILD_TOOLS/aapt2" link \
    -o "$UNSIGNED_APK" \
    -I "$PLATFORM_JAR" \
    --manifest "$MANIFEST" \
    --java "$GEN_DIR" \
    --auto-add-overlay \
    --min-sdk-version 26 \
    --target-sdk-version 35 \
    "$RES_FLAT"

echo "[3/6] Compilando código Java (target 11)..."
mapfile -t JAVA_FILES < <(find "$SRC_DIR" "$GEN_DIR" -name "*.java" | sort)
javac \
    --release 11 \
    -Xlint:deprecation \
    -encoding UTF-8 \
    -classpath "$PLATFORM_JAR" \
    -d "$CLASSES_DIR" \
    "${JAVA_FILES[@]}"

echo "[4/6] Convertendo bytecode para DEX com d8..."
mapfile -t CLASS_FILES < <(find "$CLASSES_DIR" -name "*.class" | sort)
"$BUILD_TOOLS/d8" \
    --lib "$PLATFORM_JAR" \
    --min-api 26 \
    --release \
    --output "$DEX_DIR" \
    "${CLASS_FILES[@]}"

echo "[5/6] Empacotando classes.dex e alinhando APK..."
(cd "$DEX_DIR" && zip -q -u "$UNSIGNED_APK" classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"

echo "[6/6] Assinando APK (v1 + v2 + v3)..."
if [[ ! -f "$KEYSTORE" ]]; then
    keytool -genkeypair -v \
        -keystore "$KEYSTORE" \
        -storetype PKCS12 \
        -alias notaflutuar \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -storepass notaflutuar \
        -keypass notaflutuar \
        -dname "CN=Nota Flutuar, O=Open Source, C=BR" >/dev/null 2>&1
fi

"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" \
    --ks-key-alias notaflutuar \
    --ks-pass pass:notaflutuar \
    --key-pass pass:notaflutuar \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --v3-signing-enabled true \
    --out "$FINAL_APK" \
    "$ALIGNED_APK"

echo ""
echo "APK gerado com sucesso: $FINAL_APK"
ls -lh "$FINAL_APK"
