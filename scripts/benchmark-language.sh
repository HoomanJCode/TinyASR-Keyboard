#!/usr/bin/env bash
# Place the two GGUFs in .deps manually. Never fetch weights from the app build.
set -euo pipefail
cd "$(dirname "$0")/.."
echo '8ccc5cd1f1b3602548715ae25a66ed73fd5dc68a210412eea643eb20eb75a135  .deps/gemma-3-1b-it-Q4_K_M.gguf
0ef57d2c838458a1952664260dcba38e5bdda37494f3af732f06e4add24068e3  .deps/gemma-3-270m-it-Q8_0.gguf' | sha256sum -c -
export JAVA_HOME="${JAVA_HOME:-$PWD/.deps/android-tools/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
scripts/build-language.sh host build/ai
javac --release 11 -d build/ai app/src/main/java/io/github/hoomanjcode/tinyasrkeyboard/{LanguageModel,NativeLanguage,Writing}.java tests/LanguageBench.java
for model in GEMMA GEMMA_1B; do
    echo "$model"
    java -Djava.library.path=build/ai -cp build/ai io.github.hoomanjcode.tinyasrkeyboard.LanguageBench "$model"
done
