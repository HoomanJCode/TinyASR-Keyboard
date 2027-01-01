#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."; root="$PWD"; base="$root/.deps/android-tools"; sdk="$base/sdk"; bt="$sdk/build-tools/34.0.0"; ndk="$sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64/bin"
export JAVA_HOME="$base/jdk17" PATH="$base/jdk17/bin:$base/cargo/bin:$PATH" RUSTUP_HOME="$base/rustup" CARGO_HOME="$base/cargo" RUSTUP_TOOLCHAIN=1.101.0
export HOME="$base/home" JAVA_TOOL_OPTIONS="-Duser.home=$base/home"
previous=build/TinyASR-Keyboard-v0.9.0.apk
if [[ -f "$previous" && ! -s "$base/test-signing.jks" ]]; then
    echo "Previous release present but its local signing key is missing" >&2
    exit 1
fi
python3 scripts/engine_source.py
work=build/v092
mkdir -p build/native $work/classes $work/dex $work/package/lib/arm64-v8a
# Include the desktop-emulator ABI so runtime tests can use the same release APK as ARM64 phones.
for pair in 'aarch64-linux-android arm64-v8a' 'x86_64-linux-android x86_64'; do
 read -r target abi <<< "$pair"; mkdir -p "$work/package/lib/$abi"
 scripts/build-language.sh "$abi" "$work/package/lib/$abi"
 cargo build --manifest-path .deps/engine/Cargo.toml --target-dir build/native --release --offline --features c-api --target "$target"
 so="$work/package/lib/$abi/libtinyasr_keyboard.so"
 "$ndk/${target}29-clang++" -std=c++17 -O2 -fPIC -shared -static-libstdc++ -fvisibility=hidden -Wl,-z,max-page-size=16384,--exclude-libs,ALL,--gc-sections,--no-undefined -I.deps/engine/include native/bridge.cpp "build/native/$target/release/libtinyasr.a" -llog -ldl -lm -o "$so"
 "$ndk/llvm-strip" --strip-unneeded "$so"
 "$ndk/llvm-readelf" -lW "$so" | awk '$1=="LOAD"{n++;if($NF!="0x4000")exit 1}END{if(!n)exit 1}'
done
"$bt/aapt2" compile --dir app/src/main/res -o $work/resources.zip
"$bt/aapt2" link -I "$sdk/platforms/android-34/android.jar" --manifest app/src/main/AndroidManifest.xml --java "$work" -A app/src/main/assets -o $work/unsigned.apk $work/resources.zip
find $work/classes -type f -name '*.class' -delete
find app/src/main/java $work/io -name '*.java' -print > $work/java-sources.txt
javac --release 11 -cp "$sdk/platforms/android-34/android.jar" -d $work/classes @$work/java-sources.txt
jar cf $work/classes.jar -C $work/classes .
"$bt/d8" --lib "$sdk/platforms/android-34/android.jar" --min-api 29 --output $work/dex $work/classes.jar
cp $work/dex/classes.dex $work/package/classes.dex
test -s $work/package/classes.dex
(cd $work/package; zip -q ../unsigned.apk classes.dex lib/arm64-v8a/libtinyasr_keyboard.so lib/x86_64/libtinyasr_keyboard.so lib/arm64-v8a/libtiny_language.so lib/x86_64/libtiny_language.so)
unzip -Z1 $work/unsigned.apk | grep -Fxq classes.dex
"$bt/zipalign" -f 4 $work/unsigned.apk $work/aligned.apk
# Standard development-only signing key. Never reuse any third-party identity or key.
if [ ! -f "$base/test-signing.jks" ]; then keytool -genkeypair -keystore "$base/test-signing.jks" -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=TinyASR Keyboard Development,O=Development Build,C=US'; fi
apk=build/TinyASR-Keyboard-v0.10.19-parallel-cloud.apk
"$bt/apksigner" sign --ks "$base/test-signing.jks" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out "$apk" $work/aligned.apk
"$bt/apksigner" verify --verbose "$apk"
"$bt/aapt" dump badging "$apk" | head -40
if [[ -f "$previous" ]]; then
    signer() { "$bt/apksigner" verify --print-certs "$1" | grep 'certificate SHA-256 digest:'; }
    old=$(signer "$previous")
    new=$(signer "$apk")
    [[ -n $old && "$old" == "$new" ]] || { echo 'Signing identity changed' >&2; exit 1; }
    echo 'Signing certificate matches v0.9.0'
fi
sha256sum "$apk"
