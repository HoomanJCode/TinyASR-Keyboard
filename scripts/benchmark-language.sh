#!/usr/bin/env bash
# Place the two GGUFs in .deps manually. Never fetch weights from the app build.
set -euo pipefail
cd "$(dirname "$0")/.."
echo 'ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a  .deps/Qwen3-0.6B-Q4_K_M.gguf
0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3  .deps/gemma-3-270m-it-Q8_0.gguf' | sha256sum -c -
export JAVA_HOME="${JAVA_HOME:-$PWD/.deps/android-tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
scripts/build-language.sh host build/ai
javac --release 11 -d build/ai app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/{LanguageModel,NativeLanguage,Writing}.java tests/LanguageBench.java
for model in QWEN GEMMA; do
    echo "$model"
    java -Djava.library.path=build/ai -cp build/ai io.github.hoomanjcode.tinyasrkeyboard.LanguageBench "$model"
done
