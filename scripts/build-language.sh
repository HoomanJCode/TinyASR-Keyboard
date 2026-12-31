#!/usr/bin/env bash
# Build the offline CPU bridge. No model fetch, network backend or CLI.
set -euo pipefail
cd "$(dirname "$0")/.."
tag=b7300
src="$PWD/.deps/llama.cpp-$tag"
archive=.deps/llama-$tag.tar.gz
mkdir -p .deps
if [[ ! -s "$archive" ]]; then
    curl -fsSL --retry 2 "https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/$tag" -o "$archive.part"
    mv "$archive.part" "$archive"
fi
echo "6a026c820b2b7d833cacd0d62aebb2c4dadfc83ea7e4f0e399379534dd068718  $archive" | sha256sum -c -
if [[ ! -d "$src" ]]; then tar xzf "$archive" -C .deps; fi
cmp "$src/LICENSE" app/src/main/assets/llama-LICENSE.txt
abi=${1:?host, arm64-v8a or x86_64}
out=${2:?output directory}
mkdir -p "$out"
build="$PWD/build/llama-$tag-$abi"
flags=(-DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DBUILD_SHARED_LIBS=OFF
       -DGGML_OPENMP=OFF -DLLAMA_CURL=OFF -DLLAMA_BUILD_COMMON=OFF)
if [[ "$abi" == host ]]; then
    cxx=(g++ -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -pthread)
    flags+=(-DGGML_NATIVE=ON)
    if [[ "${TINYASR_LANGUAGE_PROFILE:-0}" == 1 ]]; then cxx+=(-DTINYASR_LANGUAGE_PROFILE); fi
else
    ndk=${ANDROID_NDK:-$PWD/.deps/android-tools/sdk/ndk/29.0.14206865}
    flags+=(-DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI="$abi"
        -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static -DGGML_NATIVE=OFF -DGGML_LLAMAFILE=OFF
        -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_FMA=OFF -DGGML_F16C=OFF -DGGML_BMI2=OFF)
    bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
    case "$abi" in arm64-v8a) target=aarch64;; x86_64) target=x86_64;; *) exit 2;; esac
    cxx=("$bin/${target}-linux-android29-clang++" -static-libstdc++ -Wl,-z,max-page-size=16384)
fi
cmake -S "$src" -B "$build" -G Ninja "${flags[@]}"
cmake --build "$build" -j "${JOBS:-4}" --target llama
so="$out/libtiny_language.so"
"${cxx[@]}" -std=c++17 -O2 -fPIC -shared -fvisibility=hidden -I"$src/include" -I"$src/ggml/include" \
    native/language.cpp -Wl,--exclude-libs,ALL,--gc-sections,--no-undefined,--start-group \
    "$build/src/libllama.a" "$build"/ggml/src/libggml*.a -Wl,--end-group -ldl -lm -o "$so"
if [[ "$abi" != host ]]; then
    "$bin/llvm-strip" --strip-unneeded "$so"
    "$bin/llvm-readelf" -lW "$so" | awk '$1=="LOAD"{n++;if($NF!="0x4000")exit 1}END{if(!n)exit 1}'
fi
