#!/usr/bin/env bash
# Run scripts/benchmark-language.sh first. No automatic weight downloads.
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="$PWD/.deps/android-tools/jdk17/bin:$PATH"
src=.deps/llama.cpp-b7300
lib=build/llama-b7300-host
test -s build/ai/libtiny_language.so
echo 'ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a  .deps/Qwen3-0.6B-Q4_K_M.gguf
0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3  .deps/gemma-3-270m-it-Q8_0.gguf' | sha256sum -c -
g++ -std=c++17 -I"$src/include" -I"$src/ggml/include" tests/persian/tokens.cpp -Wl,--start-group \
    "$lib/src/libllama.a" "$lib"/ggml/src/libggml*.a -Wl,--end-group -pthread -ldl -lm -o build/ai/tokens
build/ai/tokens .deps/{Qwen3-0.6B-Q4_K_M,gemma-3-270m-it-Q8_0}.gguf
javac --release 11 -d build/ai app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/{LanguageModel,NativeLanguage,Writing,PersianPairs}.java tests/persian/{Compare,HeldOut}.java
for model in GEMMA QWEN; do
    if [[ ${1:-} == --development ]]; then
        echo "$model"
        java -Djava.library.path=build/ai -cp build/ai io.github.hoomanjcode.tinyasrkeyboard.Compare "$model" dev
    else
        java -Djava.library.path=build/ai -cp build/ai io.github.hoomanjcode.tinyasrkeyboard.HeldOut "$model"
    fi
done
