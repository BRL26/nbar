#!/usr/bin/env bash
# Builds the OneFluid Bridge Xposed module with Android SDK build-tools directly (no Gradle).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"

BT="$(find "$SDK/build-tools" -maxdepth 1 -mindepth 1 -type d 2>/dev/null | sort -V | tail -1)"
JAR="$SDK/platforms/android-37/android.jar"
[ -f "$JAR" ] || JAR="$(find "$SDK/platforms" -maxdepth 2 -name android.jar 2>/dev/null | sort -V | tail -1)"
APP="$ROOT"
OUT="$ROOT/build"
XPOSED_API="${XPOSED_API:-$HOME/Projects/iconpeel/libs/libxposed-api-102.jar}"
KEYSTORE="$ROOT/onefluid-bridge.keystore"
APK="$ROOT/Nbar.apk"

for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$JAR" "$XPOSED_API"; do
    [ -e "$tool" ] || { echo "Missing: $tool" >&2; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> resources ($(basename "$BT"), $(basename "$JAR"))"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link \
    -o "$OUT/unaligned.apk" \
    -I "$JAR" \
    --manifest "$APP/AndroidManifest.xml" \
    --java "$OUT/gen" \
    --min-sdk-version 33 \
    --target-sdk-version 37 \
    "$OUT/res.zip"

echo "==> java"
find "$APP/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 8 -encoding UTF-8 -classpath "$JAR:$XPOSED_API" -d "$OUT/classes" @"$OUT/sources.txt"

echo "==> dex"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$JAR" --min-api 33 --output "$OUT/dex" @"$OUT/classes.txt"

python3 - "$OUT/unaligned.apk" "$OUT/dex/classes.dex" "$APP" <<'PY'
import os, sys, zipfile
apk, dex, app = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    for extra in (
        "assets/xposed_init",
        "assets/fluidcore.dex",
        "META-INF/xposed/module.prop",
        "META-INF/xposed/java_init.list",
        "META-INF/xposed/scope.list",
    ):
        src = os.path.join(app, extra)
        if not os.path.isfile(src):
            raise SystemExit("missing " + src)
        z.write(src, extra)
PY

echo "==> align + sign"
"$BT/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -alias nbar \
        -storepass android -keypass android -keyalg RSA -keysize 2048 \
        -validity 10000 -dname "CN=Nbar, O=Local, C=US" -noprompt
fi
ALIAS="onefluidbridge"
if ! keytool -list -keystore "$KEYSTORE" -storepass android -alias onefluidbridge >/dev/null 2>&1; then
    ALIAS="nbar"
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$ALIAS" \
    --ks-pass pass:android --key-pass pass:android \
    --out "$APK" "$OUT/aligned.apk"
"$BT/apksigner" verify "$APK"
echo "Built: $APK"
