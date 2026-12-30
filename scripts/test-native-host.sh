#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."; base="$PWD/.deps/android-tools"; export PATH="$base/jdk17/bin:$base/cargo/bin:$PATH" RUSTUP_HOME="$base/rustup" CARGO_HOME="$base/cargo" RUSTUP_TOOLCHAIN=1.101.0; export HOME="$base/home" JAVA_HOME="$base/jdk17"; mkdir -p build/host-jni
python3 scripts/engine_source.py
RUSTFLAGS='-C relocation-model=pic' cargo build --manifest-path .deps/engine/Cargo.toml --target-dir build/native-host --offline --release --features c-api
# Same bridge as Android, compiled for the host. This does not substitute for a device test.
g++ -std=c++17 -O2 -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I.deps/engine/include native/bridge.cpp build/native-host/release/libtinyasr.a -lpthread -ldl -lm -o build/host-jni/libtinyasr_keyboard.so
javac -d build/host-jni tests/io/github/hoomanjcode/tinyasrkeyboard/NativeSpeech.java
java -Djava.library.path="$PWD/build/host-jni" -cp build/host-jni io.github.hoomanjcode.tinyasrkeyboard.NativeSpeech "$@"
