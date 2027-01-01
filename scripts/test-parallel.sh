#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
base="$PWD/.deps/android-tools"; export PATH="$base/jdk17/bin:$PATH"
pkg=io/github/hoomanjcode/tinyasrkeyboard
jar=${JSON_JAR:-.deps/test-libs/json.jar}
echo "3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796  $jar" | sha256sum -c -
dst=build/parallel-tests
mkdir -p "$dst"
javac -cp "$jar" -d "$dst" app/src/main/java/$pkg/{AudioPipeline,LanguageRouter,MixedTail,PendingSpeech,ParallelSpeech,StreamingText}.java tests/$pkg/{Pipes,Regression,ParallelTest}.java
for suite in Regression ParallelTest; do
    java -Xmx32m -cp "$dst:$jar" io.github.hoomanjcode.tinyasrkeyboard.$suite
done
