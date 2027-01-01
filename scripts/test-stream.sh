#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; export PATH="$base/jdk17/bin:$base/cargo/bin:$PATH" RUSTUP_HOME="$base/rustup" CARGO_HOME="$base/cargo" RUSTUP_TOOLCHAIN=1.101.0; export HOME="$base/home" JAVA_HOME="$base/jdk17"
mkdir -p build/stream-tests .deps/test-libs
jar=.deps/test-libs/json.jar
if [[ ! -f $jar ]]; then curl -fLsS https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar -o "$jar"; fi
# This parser is ONLY for running Android's org.json-facing code on a Linux JVM.
echo "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796  $jar" | sha256sum -c -
python3 scripts/engine_source.py
RUSTFLAGS='-C relocation-model=pic' cargo build --manifest-path .deps/engine/Cargo.toml --target-dir build/native-host --offline --release --features c-api
g++ -std=c++17 -O2 -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I.deps/engine/include native/bridge.cpp build/native-host/release/libtinyasr.a -lpthread -ldl -lm -o build/stream-tests/libtinyasr_keyboard.so
pkg=io/github/hoomanjcode/tinyasrkeyboard
javac -cp "$jar" -d build/stream-tests app/src/main/java/$pkg/{NativeSpeech,MixedTail,StreamingText,VoiceComposition,AudioPipeline,QuietRetry,CaptureQueue}.java tests/$pkg/{LiveReplayTest,QuietRecoveryTest}.java
java -Djava.library.path="$PWD/build/stream-tests" -cp "build/stream-tests:$jar" io.github.hoomanjcode.tinyasrkeyboard.LiveReplayTest "$@"
