#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${TV_OUTPUT:-/tmp/android-tv}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/tmp/android/sdk}}"
BT="$SDK/build-tools/34.0.0"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/assets" "$OUT/compiled"
cd "$ROOT"
TV_ASSETS="$OUT/assets" bun android-tv/build-web.ts
"$BT/aapt2" compile --dir android-tv/res -o "$OUT/compiled/resources.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$SDK/platforms/android-34/android.jar" --manifest android-tv/AndroidManifest.xml -A "$OUT/assets" "$OUT/compiled/resources.zip"
javac -source 8 -target 8 -classpath "$SDK/platforms/android-34/android.jar" -d "$OUT/classes" android-tv/src/com/tivi/tvpreview/MainActivity.java
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --min-api 26 --lib "$SDK/platforms/android-34/android.jar" --output "$OUT/dex" "$OUT/classes.jar"
cp "$OUT/base.apk" "$OUT/with-dex.apk"
(cd "$OUT/dex" && zip -q "$OUT/with-dex.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/with-dex.apk" "$OUT/aligned.apk"
# Test-release signing only; keep production signing keys outside the repository.
if [ ! -f "$OUT/preview.keystore" ]; then
 keytool -genkeypair -keystore "$OUT/preview.keystore" -alias androiddebugkey -storepass android -keypass android -dname 'CN=TiVi TV Preview' -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$OUT/preview.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$OUT/TiVi-1.8.0-AndroidTV-preview.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/TiVi-1.8.0-AndroidTV-preview.apk"
"$BT/aapt2" dump badging "$OUT/TiVi-1.8.0-AndroidTV-preview.apk" | head -22
sha256sum "$OUT/TiVi-1.8.0-AndroidTV-preview.apk" > "$OUT/SHA256SUMS.txt"
