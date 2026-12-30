#!/usr/bin/env bash
# Requires the built release APK plus the two public validation recordings and verified pack in .deps/smoke.
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; bt="$base/sdk/build-tools/34.0.0"; sdk="$base/sdk/platforms/android-34/android.jar"; export PATH="$base/jdk17/bin:$PATH" JAVA_HOME="$base/jdk17"
t="$PWD/build/device-test"; mkdir -p "$t"/{assets,classes,dex}
for f in jfk.pcm fa-sample.pcm en-fa.tzf silero_vad.onnx; do cp ".deps/smoke/$f" "$t/assets/"; done
"$bt/aapt2" link -I "$sdk" --manifest tests/device/AndroidManifest.xml -A "$t/assets" -o "$t/unsigned.apk"
javac --release 11 -cp "$sdk:build/classes" -d "$t/classes" tests/device/ReplayInstrumentation.java
jar cf "$t/classes.jar" -C "$t/classes" .
"$bt/d8" --lib "$sdk" --classpath build/classes.jar --min-api 29 --output "$t/dex" "$t/classes.jar"
(cd "$t/dex"; zip -q "$t/unsigned.apk" classes.dex)
"$bt/zipalign" -f 4 "$t/unsigned.apk" "$t/aligned.apk"
"$bt/apksigner" sign --ks "$base/test-signing.jks" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out "$t/instrumentation.apk" "$t/aligned.apk"
